//! Fill only the image: a colour or gradient fill flagged image-only
//! paints only where the shape's image fills are visible, by their
//! alpha. The flag is bit 0 of the fill's Kitchen flags byte.
//!
//! Each of the renderer's three fill paths gets the same steps: the
//! workspace (`fills::render`), raster and PDF export
//! (`VectorRenderer::draw_fills`) and SVG export (`emit_fills`). A
//! flagged fill draws in a layer of its own, and the image fills are
//! drawn over it with `DstIn`, which keeps the fill where they are.
//! The SVG export puts the image fills in an alpha `<mask>` instead.
//!
//! Text fills, stroke fills and shadows draw as core draws them.

use std::ops::Range;

use skia_safe::{self as skia, Matrix};

use crate::error::Result;
use crate::render::svg::document::SvgLayerCanvas;
use crate::render::vector::VectorRenderer;
use crate::render::{RenderResources, RenderState, SurfaceId};
use crate::shapes::{Fill, Shape};
use crate::state::ShapesPoolRef;

/// The bit of a fill's Kitchen flags that makes it image-only: the
/// `:fill-bit` of `:exp.image-only-fills/image-only`.
const IMAGE_ONLY: u8 = 1 << 0;

/// A step in drawing a shape's fills.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Step {
    /// Draws these fills, core's way.
    Draw(Range<usize>),
    /// Starts the layer of an image-only fill.
    Begin,
    /// Keeps what the layer holds where the image fills are.
    Mask,
    /// Ends the layer.
    End,
}

fn is_image(fill: &Fill) -> bool {
    matches!(fill, Fill::Image(_))
}

/// Whether the fill at `index` of `shape`'s fills paints only the image.
fn is_image_only(shape: &Shape, fills: &[Fill], index: usize) -> bool {
    !is_image(&fills[index]) && shape.kitchen_fill_flag(index) & IMAGE_ONLY != 0
}

/// The steps that draw `fills` bottom to top (`fills[0]` is the top);
/// `None` when core draws them: they aren't `shape`'s own, the ones its
/// flags are for, none is image-only, or no image fill masks them.
pub fn get_steps(shape: &Shape, fills: &[Fill]) -> Option<Vec<Step>> {
    if fills != shape.fills.as_slice() || !fills.iter().any(is_image) {
        return None;
    }
    let mut steps = Vec::new();
    // The fills above the last image-only one, not drawn yet: `..top`
    let mut top = fills.len();
    for index in (0..fills.len()).rev() {
        if is_image_only(shape, fills, index) {
            if index + 1 < top {
                steps.push(Step::Draw(index + 1..top));
            }
            steps.extend([
                Step::Begin,
                Step::Draw(index..index + 1),
                Step::Mask,
                Step::End,
            ]);
            top = index;
        }
    }
    if top == fills.len() {
        return None;
    }
    if top > 0 {
        steps.push(Step::Draw(0..top));
    }
    Some(steps)
}

/// The image fills of `fills`: the mask of an image-only fill.
fn get_mask_fills(fills: &[Fill]) -> Vec<Fill> {
    fills
        .iter()
        .filter(|fill| is_image(fill))
        .cloned()
        .collect()
}

fn mask_paint() -> skia::Paint {
    let mut paint = skia::Paint::default();
    paint.set_blend_mode(skia::BlendMode::DstIn);
    paint
}

/// Runs `steps` on the canvas `canvas` gives, drawing fills with `draw`.
/// The canvas ends as it began, even when a draw fails.
fn run_steps<C>(
    context: &mut C,
    steps: Vec<Step>,
    fills: &[Fill],
    canvas: impl Fn(&mut C) -> &skia::Canvas,
    draw: impl Fn(&mut C, &[Fill]) -> Result<()>,
) -> Result<()> {
    let mask_fills = get_mask_fills(fills);
    let count = canvas(context).save_count();
    let mut result = Ok(());
    for step in steps {
        result = match step {
            Step::Draw(range) => draw(context, &fills[range]),
            Step::Begin => {
                canvas(context).save_layer(&skia::canvas::SaveLayerRec::default());
                Ok(())
            }
            Step::Mask => {
                let paint = mask_paint();
                canvas(context).save_layer(&skia::canvas::SaveLayerRec::default().paint(&paint));
                let result = draw(context, &mask_fills);
                canvas(context).restore();
                result
            }
            Step::End => {
                canvas(context).restore();
                Ok(())
            }
        };
        if result.is_err() {
            break;
        }
    }
    canvas(context).restore_to_count(count);
    result
}

type Render = fn(&mut RenderState, &Shape, &[Fill], bool, SurfaceId, Option<f32>) -> Result<()>;

/// Version of `fills::render`, the workspace's.
#[allow(clippy::too_many_arguments)]
pub fn render(
    state: &mut RenderState,
    shape: &Shape,
    fills: &[Fill],
    antialias: bool,
    surface_id: SurfaceId,
    outset: Option<f32>,
    next: Render,
    _variant: u8,
) -> Result<()> {
    let Some(steps) = get_steps(shape, fills) else {
        return next(state, shape, fills, antialias, surface_id, outset);
    };
    run_steps(
        state,
        steps,
        fills,
        |state| state.surfaces.canvas(surface_id),
        |state, fills| next(state, shape, fills, antialias, surface_id, outset),
    )
}

/// Core's `draw_fills` belongs to one `VectorRenderer<'a>`, so `next`
/// takes that `'a`, not any.
type DrawFills<'a> = fn(&mut VectorRenderer<'a>, &Shape, &[Fill]) -> Result<()>;

/// Version of `VectorRenderer::draw_fills`, raster and PDF export's.
/// The SVG export's layers are lost in SVG: `emit_fills` writes a mask.
pub fn draw_fills<'a>(
    renderer: &mut VectorRenderer<'a>,
    shape: &Shape,
    fills: &[Fill],
    next: DrawFills<'a>,
    _variant: u8,
) -> Result<()> {
    let steps = match get_steps(shape, fills) {
        Some(steps) if renderer.compose_fills => steps,
        _ => return next(renderer, shape, fills),
    };
    let canvas = renderer.canvas;
    run_steps(
        renderer,
        steps,
        fills,
        |_| canvas,
        |renderer, fills| next(renderer, shape, fills),
    )
}

type EmitFills = fn(
    &mut SvgLayerCanvas,
    &mut RenderResources,
    &Shape,
    &[Fill],
    ShapesPoolRef,
    f32,
    Option<Matrix>,
) -> Result<()>;

/// Version of `emit_fills`, SVG export's: an image-only fill goes in a
/// group under an alpha `<mask>` of the image fills.
#[allow(clippy::too_many_arguments)]
pub fn emit_fills(
    builder: &mut SvgLayerCanvas,
    shared: &mut RenderResources,
    shape: &Shape,
    fills: &[Fill],
    tree: ShapesPoolRef,
    scale: f32,
    draw_matrix: Option<Matrix>,
    next: EmitFills,
    _variant: u8,
) -> Result<()> {
    let Some(steps) = get_steps(shape, fills) else {
        return next(builder, shared, shape, fills, tree, scale, draw_matrix);
    };
    let mask_fills = get_mask_fills(fills);
    for step in steps {
        match step {
            Step::Draw(range) => next(
                builder,
                shared,
                shape,
                &fills[range],
                tree,
                scale,
                draw_matrix,
            )?,
            Step::Begin => {
                let id = builder.unique("imageonly");
                let body = builder.capture_body(|builder| {
                    next(
                        builder,
                        shared,
                        shape,
                        &mask_fills,
                        tree,
                        scale,
                        draw_matrix,
                    )
                })?;
                builder.defs.push_str(&format!(
                    r#"<mask id="{id}" maskUnits="userSpaceOnUse" mask-type="alpha">{body}</mask>"#
                ));
                builder.open_group(&format!("mask=\"url(#{id})\""));
            }
            Step::Mask => {}
            Step::End => builder.close_group(),
        }
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::shapes::{ImageFill, SolidColor, Type};
    use crate::uuid::Uuid;

    fn solid(color: skia::Color) -> Fill {
        Fill::Solid(SolidColor(color))
    }

    fn image(id: Uuid) -> Fill {
        Fill::Image(ImageFill::new(id, 255, 2, 1, false))
    }

    fn shape_with(fills: Vec<Fill>, flags: Vec<u8>) -> Shape {
        let mut shape = Shape::new(Uuid::new_v4());
        shape.set_shape_type(Type::Rect(Default::default()));
        shape.set_selrect(0.0, 0.0, 2.0, 1.0);
        shape.set_fills_with_kitchen_flags(fills, flags);
        shape
    }

    #[test]
    fn a_flagged_fill_draws_in_a_layer_masked_by_the_images() {
        // From the top: a plain colour, an image-only one, the image,
        // another image-only one.
        let fills = vec![
            solid(skia::Color::BLUE),
            solid(skia::Color::RED),
            image(Uuid::new_v4()),
            solid(skia::Color::GREEN),
        ];
        let shape = shape_with(fills.clone(), vec![0, 1, 0, 1]);
        assert_eq!(
            Some(vec![
                Step::Begin,
                Step::Draw(3..4),
                Step::Mask,
                Step::End,
                Step::Draw(2..3),
                Step::Begin,
                Step::Draw(1..2),
                Step::Mask,
                Step::End,
                Step::Draw(0..1),
            ]),
            get_steps(&shape, &fills)
        );
    }

    #[test]
    fn core_draws_fills_without_a_flag_or_an_image() {
        let fills = vec![solid(skia::Color::RED), image(Uuid::new_v4())];
        // No flag
        assert_eq!(None, get_steps(&shape_with(fills.clone(), vec![]), &fills));
        // A flagged image is no colour
        assert_eq!(
            None,
            get_steps(&shape_with(fills.clone(), vec![0, 1]), &fills)
        );
        // No image
        let colours = vec![solid(skia::Color::RED)];
        assert_eq!(
            None,
            get_steps(&shape_with(colours.clone(), vec![1]), &colours)
        );
        // Fills that aren't the shape's own, as a group's
        let shape = shape_with(fills.clone(), vec![1, 0]);
        assert_eq!(None, get_steps(&shape, &fills[..1]));
    }

    /// A 2 by 1 PNG: the pixel at `opaque` white, the other transparent.
    fn half_transparent_png(opaque: f32) -> Vec<u8> {
        let mut surface = skia::surfaces::raster_n32_premul((2, 1)).unwrap();
        surface.canvas().clear(skia::Color::TRANSPARENT);
        let mut paint = skia::Paint::default();
        paint.set_color(skia::Color::WHITE);
        surface
            .canvas()
            .draw_rect(skia::Rect::from_xywh(opaque, 0.0, 1.0, 1.0), &paint);
        surface
            .image_snapshot()
            .encode(None, skia::EncodedImageFormat::PNG, None)
            .unwrap()
            .as_bytes()
            .to_vec()
    }

    /// The two pixels of a raster export of a 2 by 1 rect with a red
    /// fill over the half-transparent image, the red fill with `flags`.
    fn export(flags: u8) -> (skia::Color, skia::Color) {
        export_over(&[0.0], flags)
    }

    /// The two pixels of a raster export of a 2 by 1 rect with a red
    /// fill, with `flags`, over a half-transparent image for each pixel
    /// in `opaque`.
    fn export_over(opaque: &[f32], flags: u8) -> (skia::Color, skia::Color) {
        let mut resources = RenderResources::try_new_headless().unwrap();
        let mut fills = vec![solid(skia::Color::RED)];
        for pixel in opaque {
            let image_id = Uuid::new_v4();
            resources
                .images
                .add(image_id, false, &half_transparent_png(*pixel))
                .unwrap();
            fills.push(image(image_id));
        }
        let mut flags = vec![flags];
        flags.resize(fills.len(), 0);
        let mut pool = crate::state::ShapesPool::new();
        pool.initialize(1);
        let id = Uuid::new_v4();
        let shape = pool.add_shape(id);
        shape.set_shape_type(Type::Rect(Default::default()));
        shape.set_selrect(0.0, 0.0, 2.0, 1.0);
        shape.set_fills_with_kitchen_flags(fills, flags);
        let _guard = crate::kitchen::with_active(&[crate::kitchen::installed::IMAGE_ONLY_FILLS]);
        let (png, _, _) = crate::render::raster::render_to_raster(
            &mut resources,
            &id,
            &pool,
            1.0,
            crate::render::raster::RasterFormat::Png,
        )
        .unwrap();
        let image = skia::Image::from_encoded(skia::Data::new_copy(&png)).unwrap();
        let raster = image.make_raster_image(None, None).unwrap();
        let pixels = raster.peek_pixels().unwrap();
        (pixels.get_color((0, 0)), pixels.get_color((1, 0)))
    }

    #[test]
    fn an_image_only_fill_paints_only_the_visible_image() {
        let (image, empty) = export(IMAGE_ONLY);
        assert_eq!(skia::Color::RED, image);
        assert_eq!(0, empty.a());
    }

    #[test]
    fn every_image_fill_adds_to_where_the_fill_paints() {
        // One image is opaque on the left pixel, the other on the right
        let (left, right) = export_over(&[0.0, 1.0], IMAGE_ONLY);
        assert_eq!(skia::Color::RED, left);
        assert_eq!(skia::Color::RED, right);
    }

    #[test]
    fn a_plain_fill_paints_the_whole_layer() {
        let (image, empty) = export(0);
        assert_eq!(skia::Color::RED, image);
        assert_eq!(skia::Color::RED, empty);
    }
}
