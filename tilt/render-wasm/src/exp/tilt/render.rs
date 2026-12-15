//! The probe's copy of `RenderState::render_shape`, the largest render
//! function: the shape's matrix takes its tilt in the middle of it, so
//! the version can't call `next`. Copied from core whole; the only
//! changes are marked "The experiment".

use skia_safe as skia;
use std::borrow::Cow;

use crate::error::Result;
use crate::get_resources;
use crate::render::{debug, fills, shadows, strokes, text};
use crate::render::{ClipStack, RenderState, SurfaceId};
use crate::shapes::{BlurType, Shape, Stroke, StrokeKind, Type};

type RenderShape = fn(
    &mut RenderState,
    &Shape,
    Option<&ClipStack>,
    SurfaceId,
    SurfaceId,
    SurfaceId,
    SurfaceId,
    bool,
    Option<(f32, f32)>,
    Option<Vec<skia_safe::Paint>>,
    Option<f32>,
    SurfaceId,
    bool,
) -> Result<()>;

/// Version of `RenderState::render_shape`: core's, with a tilted shape
/// drawn through its homography.
#[allow(clippy::too_many_arguments)]
pub fn render_shape(
    state: &mut RenderState,
    shape: &Shape,
    clip_bounds: Option<&ClipStack>,
    fills_surface_id: SurfaceId,
    strokes_surface_id: SurfaceId,
    innershadows_surface_id: SurfaceId,
    text_drop_shadows_surface_id: SurfaceId,
    apply_to_current_surface: bool,
    offset: Option<(f32, f32)>,
    parent_shadows: Option<Vec<skia_safe::Paint>>,
    outset: Option<f32>,
    target_surface: SurfaceId,
    text_layout_cache_rotation_only: bool,
    _next: RenderShape,
    _variant: u8,
) -> Result<()> {
    let projection = super::projection(shape);
    #[cfg(feature = "stats")]
    state.stats.count(shape.id);

    let surface_ids = fills_surface_id as u32
        | strokes_surface_id as u32
        | innershadows_surface_id as u32
        | text_drop_shadows_surface_id as u32;

    let fast_mode = state.options.is_fast_mode();
    let skip_drop_shadows = state.should_skip_drop_shadows();
    // Skip anti-aliasing entirely during fast_mode (interactive
    // gestures + pan/zoom). AA edge sampling is per-pixel and adds
    // up across many shapes; reverts to full quality on commit.
    let antialias = !fast_mode
        && shape.should_use_antialias(state.get_scale(), state.options.antialias_threshold);
    let skip_effects = fast_mode;

    let has_nested_fills = state
        .nested_fills
        .last()
        .is_some_and(|fills| !fills.is_empty());
    let has_inherited_blur =
        !state.ignore_nested_blurs
            && state.nested_blurs.iter().flatten().any(|blur| {
                !blur.hidden && blur.blur_type == BlurType::LayerBlur && blur.value > 0.0
            });

    // Empty non-masked groups paint nothing here (children are separate walker
    // nodes). Skip the layered Fills/Strokes path entirely.
    if matches!(shape.shape_type, Type::Group(g) if !g.masked)
        && shape.fills.is_empty()
        && !shape.has_visible_strokes()
        && shape.shadows.is_empty()
        && shape.blur.is_none()
        && shape.background_blur.is_none()
        && !has_inherited_blur
        && parent_shadows.is_none()
    {
        return Ok(());
    }

    // Only perceptible shadows need the layered Fills/Strokes path. Use the
    // same footprint LOD as when painting drop and inner shadows.
    let scale = state.get_scale();
    let shadows_need_layered = !skip_drop_shadows
        && (shape
            .drop_shadows_visible()
            .any(|s| s.is_perceptible_at_scale_for(scale, shape.is_recursive()))
            || shape
                .inner_shadows_visible()
                .any(|s| s.is_perceptible_at_scale_for(scale, shape.is_recursive())));

    // Clip is allowed: we apply the same stack on Current after scale+translate.
    // Opacity < 1 with SrcOver is OK: render_shape_enter already opened a
    // save_layer on Current; painting fills/strokes into that layer matches
    // the layered path without Fills/Strokes blits.
    // Non-SrcOver blend, frame clip blur, and masked groups stay layered.
    // Stroke-only (fills_none) can go direct: empty fills are a no-op and
    // strokes paint into Current. Large files need mid-walk GPU drains so
    // release builds do not backlog a huge ops buffer in one Partial.
    //
    // Plain text (no strokes / effects) also paints into Current: span styles
    // live in Skia Paragraph TextStyles, so multi-style text is fine.
    // Text skips the nested_fills guard because fills are on spans, not
    // shape.fills. Strokes stay layered (masking needs save_layers).
    let is_direct_geometry = matches!(
        shape.shape_type,
        Type::Rect(_) | Type::Circle | Type::Path(_) | Type::Bool(_) | Type::Frame(_)
    ) && !(shape.fills.is_empty() && has_nested_fills);
    let is_direct_text = matches!(shape.shape_type, Type::Text(_)) && !shape.has_visible_strokes();
    let can_render_directly = apply_to_current_surface
        && offset.is_none()
        && parent_shadows.is_none()
        && shape.blend_mode().0 == skia::BlendMode::SrcOver
        && !shape.has_frame_clip_layer_blur()
        && !matches!(shape.shape_type, Type::Group(g) if g.masked)
        && shape.blur.is_none()
        && shape.background_blur.is_none()
        && !has_inherited_blur
        && !shadows_need_layered
        && (is_direct_geometry || is_direct_text)
        && target_surface != SurfaceId::Export;

    if can_render_directly {
        let translation = state
            .surfaces
            .get_render_context_translation(state.render_area, scale);

        state.surfaces.apply_mut(target_surface as u32, |s| {
            let canvas = s.canvas();
            canvas.save();
            canvas.scale((scale, scale));
            canvas.translate(translation);
        });

        if let Some(clips) = clip_bounds {
            state.apply_clip_stack_to_surfaces(clips, target_surface as u32, scale, None);
        }

        if !shape.transform.is_identity() || projection.is_some() {
            let center = shape.center();
            let mut matrix = shape.transform;
            matrix.post_translate(center);
            matrix.pre_translate(-center);
            // The experiment: a tilted shape shows through its homography.
            if let Some(projection) = projection {
                matrix.post_concat(&projection);
            }
            state.surfaces.apply_mut(target_surface as u32, |s| {
                s.canvas().concat(&matrix);
            });
        }

        if let Type::Text(stored_text_content) = &shape.shape_type {
            // Glyph uploads need a GPU sync before the tile snapshot. The
            // letter stand-in does not upload glyphs, so it must not.
            let overview = text::paint_overview_block(state, shape, target_surface);
            if !overview {
                state.tile_atlas_flushed = true;
            }

            if !overview
                && !text::try_paint_from_layout_cache(
                    Some(state),
                    None,
                    shape,
                    Some(target_surface),
                    text_layout_cache_rotation_only,
                )?
            {
                let rebound_text_content =
                    stored_text_content.paint_content_for_selrect(shape.selrect());
                let text_content = rebound_text_content.as_ref();
                let mut paragraph_builders = text_content.paragraph_builder_group_from_text(None);
                text::render(
                    Some(state),
                    None,
                    shape,
                    &mut paragraph_builders,
                    Some(target_surface),
                    None,
                    None,
                    None,
                    None,
                )?;
            }
        } else {
            fills::render(state, shape, &shape.fills, antialias, target_surface, None)?;

            // Clipped frames draw strokes in render_shape_exit over children.
            let skip_strokes = matches!(shape.shape_type, Type::Frame(_)) && shape.clip_content;
            if !skip_strokes {
                // Pass strokes in natural order; stroke merging handles top-most ordering internally.
                let visible_strokes: Vec<&Stroke> = shape.visible_strokes().collect();
                strokes::render(
                    state,
                    shape,
                    &visible_strokes,
                    Some(target_surface),
                    antialias,
                    outset,
                )?;
            }
        }

        state.surfaces.apply_mut(target_surface as u32, |s| {
            s.canvas().restore();
        });

        if state.options.is_debug_visible() {
            let shape_selrect_bounds = state.get_shape_selrect_bounds(shape);
            debug::render_debug_shape(state, Some(shape_selrect_bounds), None);
        }

        return Ok(());
    }

    // Only save canvas state if we have clipping or transforms
    // For simple shapes without clipping, skip expensive save/restore
    let needs_save = clip_bounds.is_some()
        || offset.is_some()
        || !shape.transform.is_identity()
        || projection.is_some();

    if needs_save {
        state.surfaces.apply_mut(surface_ids, |s| {
            s.canvas().save();
        });
    }

    // set clipping
    if let Some(clips) = clip_bounds {
        let scale = state.get_scale();
        state.apply_clip_stack_to_surfaces(clips, surface_ids, scale, Some(fills_surface_id));
    }

    // We don't want to change the value in the global state
    let mut shape: Cow<Shape> = Cow::Borrowed(shape);

    // Background blur is stored separately (shape.background_blur) and is
    // rendered before the save_layer in render_background_blur(), so here
    // shape.blur only ever holds a layer blur.

    let frame_has_blur = RenderState::frame_clip_layer_blur(&shape).is_some();
    let shape_has_blur = shape.blur.is_some();

    if state.ignore_nested_blurs {
        if frame_has_blur && shape_has_blur {
            shape.to_mut().set_blur(None);
        }
    } else if !frame_has_blur {
        if let Some(blur) = state.combined_layer_blur(shape.blur) {
            shape.to_mut().set_blur(Some(blur));
        }
    } else if shape_has_blur {
        shape.to_mut().set_blur(None);
    }
    if skip_effects {
        shape.to_mut().set_blur(None);
    }

    // For non-text, non-SVG shapes in the normal rendering path, apply blur
    // via a single save_layer on each render surface
    // Clip correctness is preserved
    let blur_sigma_for_layers: Option<f32> = if !skip_effects
        && apply_to_current_surface
        && fills_surface_id == SurfaceId::Fills
        && !matches!(shape.shape_type, Type::Text(_))
        && !matches!(shape.shape_type, Type::SVGRaw(_))
    {
        if let Some(blur) = shape.blur.filter(|b| !b.hidden) {
            shape.to_mut().set_blur(None);
            Some(blur.sigma())
        } else {
            None
        }
    } else {
        None
    };

    let center = shape.center();
    let mut matrix = shape.transform;
    matrix.post_translate(center);
    matrix.pre_translate(-center);

    // Apply the additional transformation matrix if exists
    if let Some(offset) = offset {
        matrix.pre_translate(offset);
    }

    // The experiment: a tilted shape shows through its homography.
    if let Some(projection) = projection {
        matrix.post_concat(&projection);
    }

    match &shape.shape_type {
        Type::SVGRaw(sr) => {
            if let Some(svg_transform) = shape.svg_transform() {
                matrix.pre_concat(&svg_transform);
            }

            state
                .surfaces
                .canvas_and_mark_dirty(fills_surface_id)
                .concat(&matrix);

            if let Some(svg) = shape.svg.as_ref() {
                svg.render(state.surfaces.canvas_and_mark_dirty(fills_surface_id));
            } else {
                let font_manager =
                    skia::FontMgr::from(get_resources().fonts.font_provider().clone());
                let dom_result = skia::svg::Dom::from_str(&sr.content, font_manager);
                match dom_result {
                    Ok(dom) => {
                        dom.render(state.surfaces.canvas_and_mark_dirty(fills_surface_id));
                        shape.to_mut().set_svg(dom);
                    }
                    Err(e) => {
                        eprintln!("Error parsing SVG. Error: {}", e);
                    }
                }
            }
        }

        Type::Text(stored_text_content) => {
            state.surfaces.apply_mut(surface_ids, |s| {
                s.canvas().concat(&matrix);
            });

            // Plain fill (no strokes / parent shadows): reuse cached layout
            // paragraphs when valid. Skip builder rebuild + Skia layout.
            let can_use_layout_cache = !shape.has_visible_strokes()
                && parent_shadows.is_none()
                && (skip_effects
                    || (shape.blur.is_none()
                        && !shape
                            .drop_shadows_visible()
                            .any(|s| s.is_perceptible_at_scale(state.get_scale()))
                        && shape.inner_shadow_paints().is_empty()));
            let overview = parent_shadows.is_none()
                && text::paint_overview_block(state, &shape, fills_surface_id);
            if !overview {
                // Glyph uploads need a GPU sync before the tile snapshot.
                state.tile_atlas_flushed = true;
            }
            if !overview
                && !(can_use_layout_cache
                    && text::try_paint_from_layout_cache(
                        Some(state),
                        None,
                        &shape,
                        Some(fills_surface_id),
                        text_layout_cache_rotation_only,
                    )?)
            {
                let rebound_text_content =
                    stored_text_content.paint_content_for_selrect(shape.selrect());
                let text_content = rebound_text_content.as_ref();
                let count_inner_strokes = shape.count_visible_inner_strokes();
                // Erode the main text fill by 1px when there are inner strokes, to avoid a visible seam at the glyph edge.
                let text_fill_inset = (count_inner_strokes > 0).then(|| 1.0 / state.get_scale());
                let text_stroke_blur_outset =
                    Stroke::max_bounds_width(shape.visible_strokes(), false);
                let mut paragraph_builders = text_content.paragraph_builder_group_from_text(None);
                let stroke_kinds: Vec<StrokeKind> =
                    shape.visible_strokes().rev().map(|s| s.kind).collect();
                let (mut stroke_paragraphs_list, stroke_opacities): (Vec<_>, Vec<_>) = shape
                    .visible_strokes()
                    .rev()
                    .map(|stroke| {
                        text::stroke_paragraph_builder_group_from_text(
                            text_content,
                            stroke,
                            &shape.selrect(),
                            None,
                        )
                    })
                    .unzip();
                if skip_effects {
                    // Fast path: render fills and strokes only (skip shadows/blur).
                    text::render(
                        Some(state),
                        None,
                        &shape,
                        &mut paragraph_builders,
                        Some(fills_surface_id),
                        None,
                        None,
                        text_fill_inset,
                        None,
                    )?;

                    for (i, (stroke_paragraphs, layer_opacity)) in stroke_paragraphs_list
                        .iter_mut()
                        .zip(stroke_opacities.iter())
                        .enumerate()
                    {
                        if stroke_kinds[i] == StrokeKind::Inner {
                            let mut fill_builders =
                                text_content.paragraph_builder_group_from_text(None);
                            text::render_inner_stroke(
                                Some(state),
                                None,
                                &shape,
                                stroke_paragraphs,
                                &mut fill_builders,
                                Some(strokes_surface_id),
                                None,
                                text_stroke_blur_outset,
                                *layer_opacity,
                            )?;
                        } else if stroke_kinds[i] == StrokeKind::Outer {
                            text::render_outer_stroke(
                                Some(state),
                                None,
                                &shape,
                                stroke_paragraphs,
                                Some(strokes_surface_id),
                                None,
                                text_stroke_blur_outset,
                                *layer_opacity,
                            )?;
                        } else {
                            text::render_with_bounds_outset(
                                Some(state),
                                None,
                                &shape,
                                stroke_paragraphs,
                                Some(strokes_surface_id),
                                None,
                                None,
                                text_stroke_blur_outset,
                                None,
                                *layer_opacity,
                            )?;
                        }
                    }

                    if shape.has_visible_strokes() && text_content.has_non_ascii() {
                        let mut emoji_builders = text_content.paragraph_builder_group_opaque();
                        let mut deco_builders =
                            text_content.paragraph_builder_group_from_text(None);
                        text::render_emoji_overlay(
                            state,
                            &shape,
                            &mut emoji_builders,
                            &mut deco_builders,
                            strokes_surface_id,
                            None,
                        );
                    }
                } else {
                    let shape_scale = state.get_scale();
                    let drop_shadows = if skip_drop_shadows {
                        Vec::new()
                    } else {
                        shape
                            .drop_shadows_visible()
                            .filter(|s| s.is_perceptible_at_scale(shape_scale))
                            .map(|shadow| {
                                let mut paint = skia_safe::Paint::default();
                                paint.set_image_filter(shadow.get_drop_shadow_filter());
                                paint
                            })
                            .collect()
                    };

                    let inner_shadows = shape.inner_shadow_paints();
                    let blur_filter = shape.image_filter(1.);
                    let mut paragraphs_with_shadows =
                        text_content.paragraph_builder_group_from_text(Some(true));
                    let (mut stroke_paragraphs_with_shadows_list, _shadow_opacities): (
                        Vec<_>,
                        Vec<_>,
                    ) = shape
                        .visible_strokes()
                        .rev()
                        .map(|stroke| {
                            text::stroke_paragraph_builder_group_from_text(
                                text_content,
                                stroke,
                                &shape.selrect(),
                                Some(true),
                            )
                        })
                        .unzip();

                    if let Some(parent_shadows) = parent_shadows {
                        if !skip_drop_shadows {
                            if !shape.has_visible_strokes() {
                                for shadow in parent_shadows {
                                    text::render(
                                        Some(state),
                                        None,
                                        &shape,
                                        &mut paragraphs_with_shadows,
                                        text_drop_shadows_surface_id.into(),
                                        Some(&shadow),
                                        blur_filter.as_ref(),
                                        None,
                                        None,
                                    )?;
                                }
                            } else {
                                shadows::render_text_shadows(
                                    state,
                                    &shape,
                                    &mut paragraphs_with_shadows,
                                    &mut stroke_paragraphs_with_shadows_list,
                                    text_drop_shadows_surface_id.into(),
                                    &parent_shadows,
                                    &blur_filter,
                                    &stroke_kinds,
                                    text_content,
                                )?;
                            }
                        }
                    } else {
                        // 1. Text drop shadows
                        if !shape.has_visible_strokes() {
                            for shadow in &drop_shadows {
                                text::render(
                                    Some(state),
                                    None,
                                    &shape,
                                    &mut paragraphs_with_shadows,
                                    text_drop_shadows_surface_id.into(),
                                    Some(shadow),
                                    blur_filter.as_ref(),
                                    None,
                                    None,
                                )?;
                            }
                        }

                        // 2. Text fills
                        text::render(
                            Some(state),
                            None,
                            &shape,
                            &mut paragraph_builders,
                            Some(fills_surface_id),
                            None,
                            blur_filter.as_ref(),
                            text_fill_inset,
                            None,
                        )?;

                        // 3. Stroke drop shadows
                        shadows::render_text_shadows(
                            state,
                            &shape,
                            &mut paragraphs_with_shadows,
                            &mut stroke_paragraphs_with_shadows_list,
                            text_drop_shadows_surface_id.into(),
                            &drop_shadows,
                            &blur_filter,
                            &stroke_kinds,
                            text_content,
                        )?;

                        // 4. Stroke fills
                        for (i, (stroke_paragraphs, layer_opacity)) in stroke_paragraphs_list
                            .iter_mut()
                            .zip(stroke_opacities.iter())
                            .enumerate()
                        {
                            if stroke_kinds[i] == StrokeKind::Inner {
                                let mut fill_builders =
                                    text_content.paragraph_builder_group_from_text(None);
                                text::render_inner_stroke(
                                    Some(state),
                                    None,
                                    &shape,
                                    stroke_paragraphs,
                                    &mut fill_builders,
                                    Some(strokes_surface_id),
                                    blur_filter.as_ref(),
                                    text_stroke_blur_outset,
                                    *layer_opacity,
                                )?;
                            } else if stroke_kinds[i] == StrokeKind::Outer {
                                text::render_outer_stroke(
                                    Some(state),
                                    None,
                                    &shape,
                                    stroke_paragraphs,
                                    Some(strokes_surface_id),
                                    blur_filter.as_ref(),
                                    text_stroke_blur_outset,
                                    *layer_opacity,
                                )?;
                            } else {
                                text::render_with_bounds_outset(
                                    Some(state),
                                    None,
                                    &shape,
                                    stroke_paragraphs,
                                    Some(strokes_surface_id),
                                    None,
                                    blur_filter.as_ref(),
                                    text_stroke_blur_outset,
                                    None,
                                    *layer_opacity,
                                )?;
                            }
                        }

                        if shape.has_visible_strokes() && text_content.has_non_ascii() {
                            let mut emoji_builders = text_content.paragraph_builder_group_opaque();
                            let mut deco_builders =
                                text_content.paragraph_builder_group_from_text(None);
                            text::render_emoji_overlay(
                                state,
                                &shape,
                                &mut emoji_builders,
                                &mut deco_builders,
                                strokes_surface_id,
                                blur_filter.as_ref(),
                            );
                        }

                        // 5. Stroke inner shadows
                        shadows::render_text_shadows(
                            state,
                            &shape,
                            &mut paragraphs_with_shadows,
                            &mut stroke_paragraphs_with_shadows_list,
                            Some(innershadows_surface_id),
                            &inner_shadows,
                            &blur_filter,
                            &stroke_kinds,
                            text_content,
                        )?;

                        // 6. Fill Inner shadows
                        if !shape.has_visible_strokes() {
                            for shadow in &inner_shadows {
                                text::render(
                                    Some(state),
                                    None,
                                    &shape,
                                    &mut paragraphs_with_shadows,
                                    Some(innershadows_surface_id),
                                    Some(shadow),
                                    blur_filter.as_ref(),
                                    None,
                                    None,
                                )?;
                            }
                        }
                    }
                }
            } // end layout-cache miss fallback
        }
        _ => {
            state.surfaces.apply_mut(surface_ids, |s| {
                s.canvas().concat(&matrix);
            });

            // Wrap ALL fill/stroke/shadow rendering so a single GPU blur pass calls
            let blur_filter_for_layers: Option<skia::ImageFilter> = blur_sigma_for_layers
                .and_then(|sigma| skia::image_filters::blur((sigma, sigma), None, None, None));
            if let Some(ref filter) = blur_filter_for_layers {
                let mut layer_paint = skia::Paint::default();
                layer_paint.set_image_filter(filter.clone());
                let layer_rec = skia::canvas::SaveLayerRec::default().paint(&layer_paint);
                state
                    .surfaces
                    .canvas(fills_surface_id)
                    .save_layer(&layer_rec);
                state
                    .surfaces
                    .canvas(strokes_surface_id)
                    .save_layer(&layer_rec);
                state
                    .surfaces
                    .canvas(innershadows_surface_id)
                    .save_layer(&layer_rec);
            }

            let shape = &shape;

            if shape.inherits_fills() {
                if let Some(fills_to_render) = state.nested_fills.last() {
                    let fills_to_render = fills_to_render.clone();
                    fills::render(
                        state,
                        shape,
                        &fills_to_render,
                        antialias,
                        fills_surface_id,
                        outset,
                    )?;
                }
            } else {
                fills::render(
                    state,
                    shape,
                    &shape.fills,
                    antialias,
                    fills_surface_id,
                    outset,
                )?;
            }

            // Skip stroke rendering for clipped frames - they are drawn in render_shape_exit
            // over the children. Drawing twice would cause incorrect opacity blending.
            let skip_strokes = matches!(shape.shape_type, Type::Frame(_)) && shape.clip_content;
            if !skip_strokes {
                // Pass strokes in natural order; stroke merging handles top-most ordering internally.
                let visible_strokes: Vec<&Stroke> = shape.visible_strokes().collect();
                strokes::render(
                    state,
                    shape,
                    &visible_strokes,
                    Some(strokes_surface_id),
                    antialias,
                    outset,
                )?;
                if !skip_effects {
                    for stroke in &visible_strokes {
                        shadows::render_stroke_inner_shadows(
                            state,
                            shape,
                            stroke,
                            antialias,
                            innershadows_surface_id,
                        )?;
                    }
                }
            }

            if !skip_effects {
                shadows::render_fill_inner_shadows(
                    state,
                    shape,
                    antialias,
                    innershadows_surface_id,
                );
            }

            if blur_filter_for_layers.is_some() {
                state.surfaces.canvas(innershadows_surface_id).restore();
                state.surfaces.canvas(strokes_surface_id).restore();
                state.surfaces.canvas(fills_surface_id).restore();
            }
        }
    };

    if state.options.is_debug_visible() {
        let shape_selrect_bounds = state.get_shape_selrect_bounds(&shape);
        debug::render_debug_shape(state, Some(shape_selrect_bounds), None);
    }

    if apply_to_current_surface {
        state.draw_shape_surface_stack_into(Some(&shape), target_surface);
    }

    // Only restore if we saved (optimization for simple shapes)
    if needs_save {
        state.surfaces.apply_mut(surface_ids, |s| {
            s.canvas().restore();
        });
    }
    Ok(())
}
