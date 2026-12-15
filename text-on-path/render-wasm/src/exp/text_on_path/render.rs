//! Text on path: the versions of core's text drawing. A warped text
//! paints its glyphs through the warp, skips the caches and stand-ins
//! that paint flat, and the editor bends its caret and selection.

use skia_safe::{
    textlayout::ParagraphBuilder, BlendMode, Canvas, Color, ImageFilter, Paint, Point, Rect,
};

use super::{bend_local_point, cache_version, get, layout, paint, paint_rect};
use crate::error::Result;
use crate::render::text_editor::{calculate_cursor_rect, calculate_selection_rects};
use crate::render::{RenderState, SurfaceId};
use crate::shapes::{ParagraphBuilderGroup, Shape, Stroke, TextContent};
use crate::state::TextEditorState;

type StrokeBuilders =
    fn(&TextContent, &Stroke, &Rect, Option<bool>) -> (Vec<ParagraphBuilderGroup>, Option<f32>);

/// Version of `stroke_paragraph_builder_group_from_text`: the stroke
/// paints of a text on a curve span its length.
pub fn stroke_paragraph_builder_group_from_text(
    text_content: &TextContent,
    stroke: &Stroke,
    bounds: &Rect,
    use_shadow: Option<bool>,
    next: StrokeBuilders,
    _: u8,
) -> (Vec<ParagraphBuilderGroup>, Option<f32>) {
    let bounds = paint_rect(text_content, *bounds);
    next(text_content, stroke, &bounds, use_shadow)
}

type TryPaintFromLayoutCache =
    fn(Option<&mut RenderState>, Option<&Canvas>, &Shape, Option<SurfaceId>, bool) -> Result<bool>;

/// Version of `try_paint_from_layout_cache`: the cache paints flat
/// paragraphs, so a warped text never uses it.
pub fn try_paint_from_layout_cache(
    render_state: Option<&mut RenderState>,
    canvas: Option<&Canvas>,
    shape: &Shape,
    surface_id: Option<SurfaceId>,
    layout_cache_rotation_only: bool,
    next: TryPaintFromLayoutCache,
    _: u8,
) -> Result<bool> {
    if get(shape.get_text_content()).is_some() {
        return Ok(false);
    }
    next(
        render_state,
        canvas,
        shape,
        surface_id,
        layout_cache_rotation_only,
    )
}

type OverviewStandIn = for<'a> fn(&'a Shape, f32) -> Option<&'a TextContent>;

/// Version of `overview_stand_in`: the overview's blocks are flat, so a
/// warped text keeps its glyphs.
pub fn overview_stand_in(
    shape: &Shape,
    scale: f32,
    next: OverviewStandIn,
    _: u8,
) -> Option<&TextContent> {
    let content = next(shape, scale)?;
    if get(content).is_some() {
        None
    } else {
        Some(content)
    }
}

type PaintTextWithEmojiOverlay = fn(&Canvas, &Shape, &mut [Vec<ParagraphBuilder>], bool);

/// Version of `paint_text_with_emoji_overlay`: a warped text paints its
/// glyphs, emoji included, decorations and markers through the warp.
pub fn paint_text_with_emoji_overlay(
    canvas: &Canvas,
    shape: &Shape,
    paragraph_builder_groups: &mut [Vec<ParagraphBuilder>],
    overlay_emoji: bool,
    next: PaintTextWithEmojiOverlay,
    _: u8,
) {
    let text_content = shape.get_text_content();
    let Some(warped) = get(text_content) else {
        return next(canvas, shape, paragraph_builder_groups, overlay_emoji);
    };
    let (mut layout_info, frame) =
        layout::layout_data(shape, text_content, paragraph_builder_groups, true);
    if let Some(frame) = frame {
        paint::paint_warped_layout(
            canvas,
            &mut layout_info.paragraphs,
            &frame,
            &warped.warp,
            &mut warped.bent.borrow_mut(),
            cache_version(text_content, warped),
        );
    }
}

type RenderEmojiOverlay = fn(
    &mut RenderState,
    &Shape,
    &mut [Vec<ParagraphBuilder>],
    &mut [Vec<ParagraphBuilder>],
    SurfaceId,
    Option<&ImageFilter>,
);

/// Version of `render_emoji_overlay`: a warped text draws its emoji in
/// the main pass.
#[allow(clippy::too_many_arguments)]
pub fn render_emoji_overlay(
    render_state: &mut RenderState,
    shape: &Shape,
    emoji_builders: &mut [Vec<ParagraphBuilder>],
    deco_builders: &mut [Vec<ParagraphBuilder>],
    surface_id: SurfaceId,
    blur: Option<&ImageFilter>,
    next: RenderEmojiOverlay,
    _: u8,
) {
    if get(shape.get_text_content()).is_some() {
        return;
    }
    next(
        render_state,
        shape,
        emoji_builders,
        deco_builders,
        surface_id,
        blur,
    );
}

/// Draws `rect`, shape-local, bent when the text is warped.
fn draw_local_rect(
    canvas: &Canvas,
    text_content: &TextContent,
    shape: &Shape,
    rect: Rect,
    paint: &Paint,
) {
    match layout::bend_local_rect(text_content, shape, rect) {
        Some(bent) => canvas.draw_path(&bent, paint),
        None => canvas.draw_rect(rect, paint),
    };
}

type RenderCursor = fn(&Canvas, f32, f32, &TextEditorState, &TextContent, &Shape);

/// Version of `render_cursor`, core's with the caret bent.
#[allow(clippy::too_many_arguments)]
pub fn render_cursor(
    canvas: &Canvas,
    zoom: f32,
    dpr: f32,
    editor_state: &TextEditorState,
    text_content: &TextContent,
    shape: &Shape,
    next: RenderCursor,
    _: u8,
) {
    if get(text_content).is_none() {
        return next(canvas, zoom, dpr, editor_state, text_content, shape);
    }
    let Some(rect) = calculate_cursor_rect(editor_state, text_content, shape) else {
        return;
    };

    let mut cursor_rect = Rect::new_empty();
    cursor_rect.set_xywh(
        rect.x(),
        rect.y(),
        if editor_state.is_overtype_mode {
            rect.width()
        } else {
            editor_state.theme.cursor_width / zoom * dpr
        },
        rect.height(),
    );

    let mut paint = Paint::default();
    paint.set_anti_alias(false);
    if editor_state.is_overtype_mode {
        paint.set_blend_mode(BlendMode::Exclusion);
        paint.set_color(Color::WHITE);
    } else if editor_state.theme.cursor_invert {
        paint.set_blend_mode(BlendMode::Difference);
        paint.set_color(editor_state.theme.cursor_color);
    } else {
        paint.set_blend_mode(BlendMode::SrcOver);
        paint.set_color(editor_state.theme.cursor_color);
    }

    let shape_matrix = shape.get_matrix();
    canvas.save();
    canvas.concat(&shape_matrix);
    draw_local_rect(canvas, text_content, shape, cursor_rect, &paint);
    canvas.restore();
}

type RenderSelection = fn(&Canvas, &TextEditorState, &TextContent, &Shape);

/// Version of `render_selection`, core's with the boxes bent.
pub fn render_selection(
    canvas: &Canvas,
    editor_state: &TextEditorState,
    text_content: &TextContent,
    shape: &Shape,
    next: RenderSelection,
    _: u8,
) {
    if get(text_content).is_none() {
        return next(canvas, editor_state, text_content, shape);
    }
    let rects = calculate_selection_rects(&editor_state.selection, text_content, shape);
    if rects.is_empty() {
        return;
    }

    let mut paint = Paint::default();
    paint.set_blend_mode(BlendMode::default());
    paint.set_color(editor_state.theme.selection_color);
    paint.set_anti_alias(true);

    let shape_matrix = shape.get_matrix();
    canvas.save();
    canvas.concat(&shape_matrix);
    for rect in rects {
        draw_local_rect(canvas, text_content, shape, rect, &paint);
    }
    canvas.restore();
}

type RangeOrigin = fn((usize, usize), (usize, usize), &TextContent, &Shape) -> Option<Point>;

/// Version of `range_origin`: the origin on the bent glyphs.
pub fn range_origin(
    start: (usize, usize),
    end: (usize, usize),
    text_content: &TextContent,
    shape: &Shape,
    next: RangeOrigin,
    _: u8,
) -> Option<Point> {
    next(start, end, text_content, shape).map(|point| bend_local_point(text_content, shape, point))
}
