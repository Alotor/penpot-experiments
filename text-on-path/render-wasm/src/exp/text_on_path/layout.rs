//! Text on path: the versions of core's text layout. A text on a curve
//! lays out at the curve's length on unwrapped lines; a warped text
//! keeps the flat frame of its layout, and its bounds and caret go
//! through the warp.

use std::borrow::Cow;
use std::cell::Cell;
use std::collections::HashSet;
use std::rc::Rc;

use skia_safe::{
    self as skia,
    textlayout::{RectHeightStyle, RectWidthStyle},
    Rect,
};
use unicode_segmentation::UnicodeSegmentation;

use super::paint::{glyph_clusters, warped_clusters_bounds, WarpFrame};
use super::{get, get_mut, keeps_lines_unwrapped, layout_width, paint_rect, warp, TextWarp};
use crate::math::Point;
use crate::render::text::{decoration_segments, list_marker};
use crate::shapes::{
    self, direction_to_int, vertical_align_offset, ListMarker, ParagraphBuilderGroup,
    ParagraphLayout, PositionData, Shape, TextContent, TextContentLayoutResult, TextContentSize,
    TextLayoutData, TextPositionWithAffinity, VerticalAlign,
};
use crate::uuid::Uuid;

thread_local! {
    /// Set while core lays out a text that keeps its lines unwrapped.
    static UNWRAPPED: Cell<bool> = const { Cell::new(false) };
    /// Set while core builds the paragraphs of a text on a curve, whose
    /// shaders span the curve's length.
    static PAINT_RECT: Cell<Option<Rect>> = const { Cell::new(None) };
}

/// Runs `f` with lines unwrapped when `content` keeps them so.
fn with_unwrapped<T>(content: &TextContent, f: impl FnOnce() -> T) -> T {
    let previous = UNWRAPPED.with(|cell| cell.replace(keeps_lines_unwrapped(content)));
    let result = f();
    UNWRAPPED.with(|cell| cell.set(previous));
    result
}

/// Lays out `paragraph` at `width`. With `unwrapped`, a paragraph wider
/// than `width` stays on one line and overflows it.
pub fn layout_paragraph(paragraph: &mut skia::textlayout::Paragraph, width: f32, unwrapped: bool) {
    paragraph.layout(width);
    if unwrapped && paragraph.max_intrinsic_width() > width {
        paragraph.layout(paragraph.max_intrinsic_width().ceil() + 1.0);
    }
}

type BuildParagraphs =
    fn(&mut [ParagraphBuilderGroup], f32) -> Vec<Vec<skia::textlayout::Paragraph>>;

/// Version of `build_paragraphs_from_paragraph_builders`: unwrapped
/// while a text on a curve lays out.
pub fn build_paragraphs_from_paragraph_builders(
    paragraph_builders: &mut [ParagraphBuilderGroup],
    width: f32,
    next: BuildParagraphs,
    _: u8,
) -> Vec<Vec<skia::textlayout::Paragraph>> {
    if !UNWRAPPED.with(Cell::get) {
        return next(paragraph_builders, width);
    }
    paragraph_builders
        .iter_mut()
        .map(|group| {
            group
                .iter_mut()
                .map(|builder| {
                    let mut paragraph = builder.build();
                    layout_paragraph(&mut paragraph, width, true);
                    paragraph
                })
                .collect()
        })
        .collect()
}

type UpdateLayout = fn(&mut TextContent, Rect) -> TextContentSize;

/// Version of `TextContent::update_layout`.
pub fn update_layout(
    content: &mut TextContent,
    selrect: Rect,
    next: UpdateLayout,
    _: u8,
) -> TextContentSize {
    let unwrapped = keeps_lines_unwrapped(content);
    let previous = UNWRAPPED.with(|cell| cell.replace(unwrapped));
    let size = next(content, selrect);
    UNWRAPPED.with(|cell| cell.set(previous));
    size
}

type GetHeight = fn(&TextContent, f32) -> f32;

/// Version of `TextContent::get_height`.
pub fn get_height(content: &TextContent, width: f32, next: GetHeight, _: u8) -> f32 {
    with_unwrapped(content, || next(content, width))
}

type IntersectPositionInText = fn(&TextContent, &Shape, f32, f32) -> bool;

/// Version of `TextContent::intersect_position_in_text`.
pub fn intersect_position_in_text(
    content: &TextContent,
    shape: &Shape,
    x: f32,
    y: f32,
    next: IntersectPositionInText,
    _: u8,
) -> bool {
    with_unwrapped(content, || next(content, shape, x, y))
}

type GetWidth = fn(&TextContent, f32) -> f32;

/// Version of `TextContent::get_width`: a text on a curve lays out at
/// the curve's length.
pub fn get_width(content: &TextContent, width: f32, next: GetWidth, _: u8) -> f32 {
    layout_width(content).unwrap_or_else(|| next(content, width))
}

type ParagraphBuilders = fn(
    &TextContent,
    Option<bool>,
    bool,
    Option<skia::textlayout::TextAlign>,
    Option<usize>,
    Option<(usize, &shapes::ImageFill)>,
    Option<&HashSet<Uuid>>,
) -> Vec<ParagraphBuilderGroup>;

/// Version of `TextContent::paragraph_builders`: the paints of a text on
/// a curve span its length, through [`bounds`].
#[allow(clippy::too_many_arguments)]
pub fn paragraph_builders(
    content: &TextContent,
    use_shadow: Option<bool>,
    opaque: bool,
    align_override: Option<skia::textlayout::TextAlign>,
    fill_layer: Option<usize>,
    opaque_image_layer: Option<(usize, &shapes::ImageFill)>,
    skip_image_ids: Option<&HashSet<Uuid>>,
    next: ParagraphBuilders,
    _: u8,
) -> Vec<ParagraphBuilderGroup> {
    let rect = layout_width(content).map(|_| paint_rect(content, content.bounds));
    let previous = PAINT_RECT.with(|cell| cell.replace(rect));
    let builders = next(
        content,
        use_shadow,
        opaque,
        align_override,
        fill_layer,
        opaque_image_layer,
        skip_image_ids,
    );
    PAINT_RECT.with(|cell| cell.set(previous));
    builders
}

type Bounds = fn(&TextContent) -> Rect;

/// Version of `TextContent::bounds`: the box the paints of a text on a
/// curve span, while its paragraphs are built.
pub fn bounds(content: &TextContent, next: Bounds, _: u8) -> Rect {
    PAINT_RECT.with(Cell::get).unwrap_or_else(|| next(content))
}

/// The first paragraph of each group, stacked from the origin.
fn stacked_paragraphs(
    groups: &mut [Vec<skia::textlayout::Paragraph>],
) -> impl Iterator<Item = (&mut skia::textlayout::Paragraph, Point)> {
    let mut top = 0.0;
    groups
        .iter_mut()
        .filter_map(|group| group.first_mut())
        .map(move |paragraph| {
            let origin = Point::new(0.0, top);
            top += paragraph.height();
            (paragraph, origin)
        })
}

type SetLayoutFromResult = fn(&mut TextContent, TextContentLayoutResult, f32, f32);

/// Version of `TextContent::set_layout_from_result`: a warped text keeps
/// the flat frame and glyph clusters of its layout.
pub fn set_layout_from_result(
    content: &mut TextContent,
    result: TextContentLayoutResult,
    default_width: f32,
    default_height: f32,
    next: SetLayoutFromResult,
    _: u8,
) {
    next(content, result, default_width, default_height);
    let Some(bends) = warp(content).map(TextWarp::bends_glyphs) else {
        return;
    };
    let (frame, clusters) = match Rc::get_mut(&mut content.layout.paragraphs) {
        Some(paragraphs) => (
            WarpFrame::new(stacked_paragraphs(paragraphs), bends),
            glyph_clusters(stacked_paragraphs(paragraphs)),
        ),
        None => (None, Vec::new()),
    };
    if let Some(warped) = get_mut(content) {
        warped.frame = frame;
        warped.clusters = Rc::new(clusters);
    }
}

/// Top of the first laid-out paragraph, vertical alignment included.
fn paragraphs_top(content: &TextContent, selrect: &Rect, valign: VerticalAlign) -> f32 {
    let total_height: f32 = content
        .layout
        .paragraphs
        .iter()
        .filter_map(|group| group.first())
        .map(|p| p.height())
        .sum();
    selrect.y() + vertical_align_offset(selrect.height(), total_height, valign)
}

/// The warp framed for the cached layout in `selrect`, with its anchor.
fn framed_warp<'a>(
    content: &'a TextContent,
    selrect: &Rect,
    valign: VerticalAlign,
) -> Option<(Cow<'a, TextWarp>, Point)> {
    let warped = get(content)?;
    let frame = warped.frame?.at(Point::new(
        selrect.x(),
        paragraphs_top(content, selrect, valign),
    ));
    Some((warped.warp.framed(frame.flat_box), frame.anchor))
}

/// Warp, anchor and selrect origin of a warped text laid out for `shape`.
pub fn warp_frame<'a>(
    content: &'a TextContent,
    shape: &Shape,
) -> Option<(Cow<'a, TextWarp>, Point, Point)> {
    let selrect = shape.selrect();
    let (warp, anchor) = framed_warp(content, &selrect, shape.vertical_align())?;
    Some((warp, anchor, Point::new(selrect.x(), selrect.y())))
}

/// Outline of a flat shape-local `rect` (vertical alignment included)
/// once bent, shape-local. `None` when the text is not warped.
pub fn bend_local_rect(content: &TextContent, shape: &Shape, rect: Rect) -> Option<skia::Path> {
    let (warp, anchor, origin) = warp_frame(content, shape)?;
    let flat = skia::Path::rect(
        rect.with_offset((origin.x - anchor.x, origin.y - anchor.y)),
        None,
    );
    Some(
        warp.warp_path(&flat, super::DEFAULT_TOLERANCE)
            .with_offset((-origin.x, -origin.y)),
    )
}

type GetCaret = fn(&TextContent, &Point) -> Option<TextPositionWithAffinity>;

/// Version of `TextContent::get_caret_position_from_shape_coords`, which
/// only the text editor calls: a warped text takes selrect-local points
/// on the bent glyphs.
pub fn get_caret_position_from_shape_coords(
    content: &TextContent,
    point: &Point,
    next: GetCaret,
    _: u8,
) -> Option<TextPositionWithAffinity> {
    let Some(valign) = get(content).map(|warped| warped.valign) else {
        return next(content, point);
    };
    let selrect = content.bounds;
    let Some((warp, anchor)) = framed_warp(content, &selrect, valign) else {
        return next(content, point);
    };
    let origin = Point::new(selrect.x(), selrect.y());
    let flat = warp.invert_point(*point + origin)? + anchor;
    let top = paragraphs_top(content, &selrect, valign);
    next(content, &Point::new(flat.x - origin.x, flat.y - top))
}

/// Bounds of the glyphs as they are painted through the warp.
fn warped_glyphs_rect(content: &TextContent) -> Option<Rect> {
    let warped = get(content)?;
    warped_clusters_bounds(&warped.clusters, &warped.frame?, &warped.warp)
}

fn warped_rect(content: &TextContent, shape: &Shape, selrect: &Rect) -> Rect {
    let layout_matches_container = content
        .layout_width
        .is_some_and(|w| w.ceil() == content.get_width(selrect.width()).ceil());
    if !content.layout.paragraphs.is_empty() && layout_matches_container {
        warped_glyphs_rect(content)
    } else {
        let mut content = content.clone();
        content.update_layout(shape.selrect);
        warped_glyphs_rect(&content)
    }
    .unwrap_or(*selrect)
}

type ComputeExtrect = fn(&TextContent, &Shape, &Rect, VerticalAlign) -> Rect;

/// Version of `TextContent::compute_and_cache_extrect`: a warped text's
/// bounds depend on the curve too, so they skip the cache.
pub fn compute_and_cache_extrect(
    content: &TextContent,
    shape: &Shape,
    selrect: &Rect,
    valign: VerticalAlign,
    next: ComputeExtrect,
    _: u8,
) -> Rect {
    if get(content).is_some() {
        content.layout.cached_extrect.set(None);
        warped_rect(content, shape, selrect)
    } else {
        next(content, shape, selrect, valign)
    }
}

type CalculateTextLayoutData =
    fn(&Shape, &TextContent, &mut [ParagraphBuilderGroup], bool) -> TextLayoutData;

/// Version of `calculate_text_layout_data`: see [`layout_data`].
pub fn calculate_text_layout_data(
    shape: &Shape,
    text_content: &TextContent,
    paragraph_builder_groups: &mut [ParagraphBuilderGroup],
    skip_position_data: bool,
    next: CalculateTextLayoutData,
    _: u8,
) -> TextLayoutData {
    if get(text_content).is_none() {
        return next(
            shape,
            text_content,
            paragraph_builder_groups,
            skip_position_data,
        );
    }
    layout_data(
        shape,
        text_content,
        paragraph_builder_groups,
        skip_position_data,
    )
    .0
}

/// Core's `calculate_text_layout_data` for a warped text: lines stay
/// unwrapped on a curve, the layout gets its flat frame, and the
/// position data has one box per grapheme on its bent glyph.
pub fn layout_data(
    shape: &Shape,
    text_content: &TextContent,
    paragraph_builder_groups: &mut [ParagraphBuilderGroup],
    skip_position_data: bool,
) -> (TextLayoutData, Option<WarpFrame>) {
    let selrect_width = shape.selrect().width();
    let text_width = text_content.get_width(selrect_width);
    let selrect_height = shape.selrect().height();
    let x = shape.selrect.x();
    let base_y = shape.selrect.y();
    let mut position_data: Vec<PositionData> = Vec::new();
    let mut previous_line_height = text_content.normalized_line_height();
    let text_paragraphs = text_content.paragraphs();
    let unwrapped = keeps_lines_unwrapped(text_content);

    // 1. Build + layout each paragraph once, recording heights as we go.
    let mut paragraph_heights: Vec<f32> = Vec::new();
    let mut built_groups: Vec<Vec<skia::textlayout::Paragraph>> =
        Vec::with_capacity(paragraph_builder_groups.len());
    for paragraph_builder_group in paragraph_builder_groups.iter_mut() {
        let group_len = paragraph_builder_group.len();
        let mut paragraph_offset_y = previous_line_height;
        let mut group_paragraphs: Vec<skia::textlayout::Paragraph> = Vec::with_capacity(group_len);
        for (builder_index, paragraph_builder) in paragraph_builder_group.iter_mut().enumerate() {
            let mut skia_paragraph = paragraph_builder.build();
            layout_paragraph(&mut skia_paragraph, text_width, unwrapped);
            if builder_index == group_len - 1 {
                if skia_paragraph.get_line_metrics().is_empty() {
                    paragraph_offset_y = skia_paragraph.ideographic_baseline();
                } else {
                    paragraph_offset_y = skia_paragraph.height();
                }
            }
            if builder_index == 0 {
                paragraph_heights.push(skia_paragraph.height());
            }
            group_paragraphs.push(skia_paragraph);
        }
        previous_line_height = paragraph_offset_y;
        built_groups.push(group_paragraphs);
    }

    // 2. Position each built paragraph using the heights from step 1.
    let total_text_height: f32 = paragraph_heights.iter().sum();
    let vertical_offset =
        vertical_align_offset(selrect_height, total_text_height, shape.vertical_align());
    let mut paragraph_layouts: Vec<ParagraphLayout> = Vec::new();
    let mut y_accum = base_y + vertical_offset;
    // Last list marker of each builder, so an empty item borrows its pass' paint.
    let mut previous_markers: Vec<Option<ListMarker>> = Vec::new();
    let mut first_in_group: Vec<bool> = Vec::new();
    for (i, group_paragraphs) in built_groups.into_iter().enumerate() {
        for (builder_index, skia_paragraph) in group_paragraphs.into_iter().enumerate() {
            if previous_markers.len() <= builder_index {
                previous_markers.resize(builder_index + 1, None);
            }
            let decorations = text_paragraphs
                .get(i)
                .map(|text_paragraph| {
                    decoration_segments(&skia_paragraph, text_paragraph, x, y_accum)
                })
                .unwrap_or_default();
            let marker = text_paragraphs.get(i).and_then(|text_paragraph| {
                list_marker(
                    &skia_paragraph,
                    text_paragraph,
                    x,
                    y_accum,
                    text_width,
                    previous_markers[builder_index].as_ref(),
                )
            });
            if marker.is_some() {
                previous_markers[builder_index] = marker.clone();
            }
            first_in_group.push(builder_index == 0);
            paragraph_layouts.push(ParagraphLayout {
                paragraph: skia_paragraph,
                x,
                y: y_accum,
                decorations,
                marker,
            });
        }
        y_accum += paragraph_heights[i];
    }

    let warp_frame = warp(text_content).and_then(|warp| {
        let firsts = paragraph_layouts
            .iter_mut()
            .zip(&first_in_group)
            .filter(|(_, first)| **first)
            .map(|(layout, _)| (&mut layout.paragraph, Point::new(layout.x, layout.y)));
        WarpFrame::new(firsts, warp.bends_glyphs())
    });

    // 3. One box per grapheme, on its bent glyph.
    if !skip_position_data {
        let warped = warp_frame.and_then(|frame| {
            warp(text_content).map(|warp| (warp.framed(frame.flat_box), frame.anchor))
        });
        for (paragraph_index, para_layout) in paragraph_layouts.iter().enumerate() {
            let current_y = para_layout.y;
            let Some(text_para) = text_paragraphs.get(paragraph_index) else {
                continue;
            };
            let Some((warp, anchor)) = &warped else {
                continue;
            };
            let mut cur = 0;
            for (span_index, span) in text_para.children().iter().enumerate() {
                let text: String = span.apply_text_transform();
                let start = cur;
                cur += text.encode_utf16().count();
                let mut offset = start;
                for grapheme in text.graphemes(true) {
                    let next = offset + grapheme.encode_utf16().count();
                    for textbox in para_layout.paragraph.get_rects_for_range(
                        offset..next,
                        RectHeightStyle::Tight,
                        RectWidthStyle::Tight,
                    ) {
                        let rect =
                            warp.bend_rect(textbox.rect.with_offset((x, current_y)), *anchor);
                        position_data.push(PositionData {
                            paragraph: paragraph_index as u32,
                            span: span_index as u32,
                            start_pos: (offset - start) as u32,
                            end_pos: (next - start) as u32,
                            x: rect.x(),
                            y: rect.y(),
                            width: rect.width(),
                            height: rect.height(),
                            direction: direction_to_int(textbox.direct),
                        });
                    }
                    offset = next;
                }
            }
        }
    }

    (
        TextLayoutData {
            position_data,
            paragraphs: paragraph_layouts,
        },
        warp_frame,
    )
}
