//! Text on path: the versions of core's text exports. A warped text
//! converts to bent outlines, and the SVG export paints its image fills
//! with the glyphs instead of linking them.
//!
//! The PDF export's selectable text lays its paragraphs out flat.

use skia_safe::{
    self as skia,
    textlayout::{paragraph::VisitorInfo, Paragraph as SkiaParagraph},
    Point,
};

use super::layout::layout_paragraph;
use super::paint::{glyph_matrix, place_glyphs, WarpFrame};
use super::{get, keeps_lines_unwrapped, warp, TextWarp};
use crate::render::text::{decoration_segments, list_markers};
use crate::render::RenderResources;
use crate::shapes::text_paths::TextPaths;
use crate::shapes::{vertical_align_offset, ImageFill, Paragraph, TextContent, VerticalAlign};

/// Bent vector outlines stay this close to their true shape.
const EXPORT_TOLERANCE: f32 = 0.05;

type GetPaths = fn(&TextPaths, VerticalAlign) -> Vec<skia::Path>;

/// Version of `TextPaths::get_paths`: core's, through the warp. Glyphs
/// on a curve move whole, as they are painted; the rest bends.
pub fn get_paths(
    text_paths: &TextPaths,
    vertical_align: VerticalAlign,
    next: GetPaths,
    _: u8,
) -> Vec<skia::Path> {
    let content: &TextContent = &text_paths.0;
    let Some(warp) = warp(content) else {
        return next(text_paths, vertical_align);
    };
    let bounds = content.bounds;
    let layout_width = content.get_width(bounds.width());
    let mut paragraph_builders = content.paragraph_builder_group_from_text(None);
    let mut paragraphs: Vec<SkiaParagraph> = paragraph_builders
        .iter_mut()
        .filter_map(|group| group.first_mut())
        .map(|paragraph_builder| {
            let mut paragraph = paragraph_builder.build();
            layout_paragraph(&mut paragraph, layout_width, keeps_lines_unwrapped(content));
            paragraph
        })
        .collect();

    let total_height: f32 = paragraphs.iter().map(|p| p.height()).sum();
    let top = bounds.y() + vertical_align_offset(bounds.height(), total_height, vertical_align);

    let mut paths: Vec<skia::Path> = list_markers(
        paragraphs.iter().map(Some),
        content.paragraphs(),
        bounds.x(),
        top,
        layout_width,
    )
    .into_iter()
    .map(|marker| {
        let mut builder = skia::PathBuilder::new();
        builder.add_circle(marker.center, marker.radius, None);
        builder.detach()
    })
    .collect();

    let frame = {
        let mut offset_y = top;
        let stacked = paragraphs.iter_mut().map(|paragraph| {
            let origin = Point::new(bounds.x(), offset_y);
            offset_y += paragraph.height();
            (paragraph, origin)
        });
        WarpFrame::new(stacked, warp.bends_glyphs())
    };

    let rigid = frame
        .filter(|_| !warp.bends_glyphs())
        .map(|frame| (warp, frame));
    let mut placed: Vec<skia::Path> = Vec::new();
    let mut offset_y = top;
    for (paragraph, text_paragraph) in paragraphs.iter_mut().zip(content.paragraphs()) {
        let origin = Point::new(bounds.x(), offset_y);
        collect_paragraph_paths(
            paragraph,
            text_paragraph,
            origin,
            rigid,
            &mut paths,
            &mut placed,
        );
        offset_y += paragraph.height();
    }

    let mut paths = match frame {
        Some(frame) => {
            let warp = warp.framed(frame.flat_box);
            paths
                .iter()
                .map(|path| {
                    warp.warp_path(
                        &path.with_offset((-frame.anchor.x, -frame.anchor.y)),
                        EXPORT_TOLERANCE,
                    )
                })
                .collect()
        }
        None => paths,
    };
    paths.append(&mut placed);
    paths
}

/// Adds the decorations and glyphs of `paragraph` to `paths`, or its
/// glyphs already moved onto the curve to `placed` with a `rigid` warp.
fn collect_paragraph_paths(
    paragraph: &mut SkiaParagraph,
    text_paragraph: &Paragraph,
    origin: Point,
    rigid: Option<(&TextWarp, WarpFrame)>,
    paths: &mut Vec<skia::Path>,
    placed: &mut Vec<skia::Path>,
) {
    for deco in decoration_segments(paragraph, text_paragraph, origin.x, origin.y) {
        let mut builder = skia::PathBuilder::new();
        builder.add_rect(deco.rect(), None, None);
        paths.push(builder.detach());
    }

    paragraph.visit(|_: usize, info: Option<&VisitorInfo>| {
        let Some(info) = info else {
            return;
        };

        let font = info.font();
        let run_origin = origin + info.origin();
        let mut builder = skia::PathBuilder::new();
        let mut has_glyphs = false;

        if let Some((warp, frame)) = rigid {
            for glyph in place_glyphs(info, run_origin, frame.anchor, warp) {
                let Some(glyph_path) = font.get_path(glyph.glyph) else {
                    continue;
                };
                let on_curve = glyph_path
                    .with_offset(glyph.flat_origin)
                    .with_transform(&glyph_matrix(&glyph.xform, glyph.flat_origin));
                builder.add_path(&on_curve, None);
                has_glyphs = true;
            }
            if has_glyphs {
                placed.push(builder.detach());
            }
            return;
        }

        for (glyph, position) in info.glyphs().iter().zip(info.positions().iter()) {
            let Some(glyph_path) = font.get_path(*glyph) else {
                continue;
            };
            builder.add_path(&glyph_path.with_offset(run_origin + *position), None);
            has_glyphs = true;
        }

        if has_glyphs {
            paths.push(builder.detach());
        }
    });
}

type LinkedImageFills = for<'a> fn(&'a TextContent, usize, &RenderResources) -> Vec<&'a ImageFill>;

/// Version of the SVG export's `linked_image_fills_at_layer`: a linked
/// `<image>` can't bend with the glyphs of a warped text, so Skia
/// paints its shader glyph by glyph instead.
pub fn linked_image_fills_at_layer<'a>(
    text_content: &'a TextContent,
    layer: usize,
    shared: &RenderResources,
    next: LinkedImageFills,
    _: u8,
) -> Vec<&'a ImageFill> {
    if get(text_content).is_some() {
        Vec::new()
    } else {
        next(text_content, layer, shared)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::exp::text_on_path::tests::{active, set_content_warp};
    use crate::globals::TestRenderResourcesGuard;
    use crate::math::Rect;
    use crate::shapes::{
        FontFamily, FontStyle, GrowType, Path, Segment, TextAlign, TextDirection, TextSpan,
    };
    use crate::uuid::Uuid;

    #[test]
    fn text_on_a_vertical_curve_converts_to_vertical_outlines() {
        let _active = active();
        let mut resources = RenderResources::try_new_headless().expect("headless resources");
        let _guard = TestRenderResourcesGuard::install(&mut resources);
        let mut content =
            TextContent::new(Rect::from_xywh(0.0, 0.0, 200.0, 100.0), GrowType::Fixed);
        let span = TextSpan::new(
            "hello world".to_string(),
            FontFamily::new(Uuid::nil(), 400, FontStyle::Normal),
            14.0,
            1.2,
            0.0,
            None,
            None,
            TextDirection::LTR,
            400,
            Uuid::nil(),
            vec![],
        );
        content.add_paragraph(Paragraph::new(
            TextAlign::Left,
            TextDirection::LTR,
            None,
            None,
            1.2,
            0.0,
            vec![span],
        ));
        set_content_warp(
            &mut content,
            Some(TextWarp::new_path(
                Path::new(vec![
                    Segment::MoveTo((50.0, 0.0)),
                    Segment::LineTo((50.0, 300.0)),
                ]),
                0.0,
                false,
            )),
        );

        let paths = TextPaths::new(content).get_paths(VerticalAlign::Top);
        let mut bounds = Rect::new_empty();
        for path in &paths {
            bounds.join(path.bounds());
        }
        assert!(!paths.is_empty());
        assert!(bounds.height() > bounds.width() * 2.0, "{bounds:?}");
    }

    #[test]
    fn a_warped_text_links_no_images_in_svg() {
        let _active = active();
        let mut resources = RenderResources::try_new_headless().expect("headless resources");
        let _guard = TestRenderResourcesGuard::install(&mut resources);
        let mut content =
            TextContent::new(Rect::from_xywh(0.0, 0.0, 200.0, 100.0), GrowType::Fixed);
        set_content_warp(
            &mut content,
            Some(TextWarp::new_path(
                Path::new(vec![
                    Segment::MoveTo((0.0, 0.0)),
                    Segment::LineTo((100.0, 0.0)),
                ]),
                0.0,
                false,
            )),
        );
        let fail = |_: &TextContent, _: usize, _: &RenderResources| -> Vec<&ImageFill> {
            panic!("core's must not run")
        };
        assert!(linked_image_fills_at_layer(&content, 0, &resources, fail, 0).is_empty());
    }
}
