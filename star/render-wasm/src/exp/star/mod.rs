//! Star primitive: a shape type of its own. Its outline fills the
//! shape's box, as a circle's does: outer corners touch the box's edges
//! and inner ones sit at `ratio` of the way from the center.
//!
//! Core draws each type in its own branch of many `match`es, and Kitchen
//! weaves a panicking arm into those that list every type. The versions
//! here give the star a branch where it needs one:
//!
//! - Its outline, in the box's coordinates, is `get_skia_path`'s answer,
//!   which most `_` arms already draw with.
//! - Fills and shadows draw that outline with core's `draw_path_to`.
//! - Core's stroke helpers for paths are private: the stroke versions
//!   hand core's function a copy of the shape typed as a path, with the
//!   star's outline, so it takes the path branch.
//! - The export walkers list leaf types and keep their leaf code
//!   private: the star's versions copy what runs before a leaf, and the
//!   leaf itself, with items Kitchen opens.

use std::borrow::Cow;

use skia_safe::{self as skia, Canvas, ImageFilter, Paint};

use crate::error::Result;
use crate::render::shape_renderer::ShapeRenderer;
use crate::render::vector::{
    render_background_blur_backdrop, render_background_blur_image, silhouette_shape, TreeOpts,
    VectorRenderer,
};
use crate::render::{RenderResources, RenderState, SurfaceId};
use crate::shapes::{Fill, ImageFill, Path, Segment, Shape, Stroke, Type};
use crate::state::ShapesPoolRef;
use crate::uuid::Uuid;

/// The data of a star shape.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct Star {
    pub points: u8,
    pub ratio: f32,
}

impl Default for Star {
    fn default() -> Self {
        Star {
            points: 5,
            ratio: 0.5,
        }
    }
}

pub const MIN_POINTS: u8 = 3;
pub const MAX_POINTS: u8 = 30;

impl Star {
    /// A star from the values the frontend sends, kept within bounds.
    pub fn new(points: u8, ratio: f32) -> Self {
        Star {
            points: points.clamp(MIN_POINTS, MAX_POINTS),
            ratio: if ratio.is_finite() {
                ratio.clamp(0.05, 1.0)
            } else {
                0.5
            },
        }
    }
}

fn get_star(shape: &Shape) -> Option<&Star> {
    match &shape.shape_type {
        Type::ExpStarStar(star) => Some(star),
        _ => None,
    }
}

/// The corners of `star` in `rect`, outer and inner in turn, from the
/// top one, clockwise.
pub fn get_corners(rect: &skia::Rect, star: &Star) -> Vec<(f32, f32)> {
    let rx = rect.width() / 2.0;
    let ry = rect.height() / 2.0;
    let (cx, cy) = (rect.left + rx, rect.top + ry);
    let count = usize::from(star.points) * 2;
    let step = std::f32::consts::PI / f32::from(star.points);
    (0..count)
        .map(|index| {
            let angle = index as f32 * step - std::f32::consts::FRAC_PI_2;
            let factor = if index % 2 == 0 { 1.0 } else { star.ratio };
            (
                cx + rx * factor * angle.cos(),
                cy + ry * factor * angle.sin(),
            )
        })
        .collect()
}

/// The outline of the star `shape`, in its box's coordinates.
pub fn get_local_segments(shape: &Shape, star: &Star) -> Vec<Segment> {
    let corners = get_corners(&shape.selrect, star);
    let mut segments = Vec::with_capacity(corners.len() + 1);
    for (index, corner) in corners.into_iter().enumerate() {
        segments.push(if index == 0 {
            Segment::MoveTo(corner)
        } else {
            Segment::LineTo(corner)
        });
    }
    segments.push(Segment::Close);
    segments
}

/// The outline of the star `shape` in document coordinates, as core keeps
/// a path's.
pub fn get_document_path(shape: &Shape, star: &Star) -> Path {
    let mut path = Path::new(get_local_segments(shape, star));
    let mut matrix = shape.transform;
    let center = shape.center();
    matrix.post_translate(center);
    matrix.pre_translate(-center);
    if !matrix.is_identity() {
        path.transform(&matrix);
    }
    path
}

/// A copy of the star `shape` typed as a path with its outline, for
/// core's functions whose path branch uses private helpers.
fn as_path(shape: &Shape, star: &Star) -> Shape {
    let mut copy = shape.clone();
    copy.shape_type = Type::Path(get_document_path(shape, star));
    copy
}

// ---- Geometry

/// Version of `Shape::get_skia_path`: a star's outline, in its box's
/// coordinates, as core gives a path's.
pub fn get_skia_path(
    shape: &Shape,
    next: fn(&Shape) -> Option<skia::Path>,
    _variant: u8,
) -> Option<skia::Path> {
    match get_star(shape) {
        Some(star) => Some(Path::new(get_local_segments(shape, star)).to_skia_path(None)),
        None => next(shape),
    }
}

/// Version of `ToPath::to_path`, which booleans use: a star's outline.
pub fn to_path(
    shape: &Shape,
    shapes: ShapesPoolRef,
    next: fn(&Shape, ShapesPoolRef) -> Path,
    _variant: u8,
) -> Path {
    match get_star(shape) {
        Some(star) => get_document_path(shape, star),
        None => next(shape, shapes),
    }
}

// ---- Fills and shadows

fn clip_to_outline(canvas: &Canvas, shape: &Shape, antialias: bool) {
    if let Some(path) = shape.get_skia_path() {
        canvas.clip_path(&path, skia::ClipOp::Intersect, antialias);
    }
}

/// Version of `render/fills.rs::clip_to_shape`.
pub fn fills_clip_to_shape(
    canvas: &Canvas,
    shape: &Shape,
    container: &skia::Rect,
    antialias: bool,
    next: fn(&Canvas, &Shape, &skia::Rect, bool),
    _variant: u8,
) {
    if get_star(shape).is_some() {
        clip_to_outline(canvas, shape, antialias);
    } else {
        next(canvas, shape, container, antialias);
    }
}

type DrawFill = fn(&mut RenderState, &Shape, SurfaceId, &Paint, Option<f32>, Option<f32>);

/// Version of `render/fills.rs::draw_fill_to_surface`.
#[allow(clippy::too_many_arguments)]
pub fn draw_fill_to_surface(
    state: &mut RenderState,
    shape: &Shape,
    surface_id: SurfaceId,
    paint: &Paint,
    outset: Option<f32>,
    inset: Option<f32>,
    next: DrawFill,
    _variant: u8,
) {
    if get_star(shape).is_some() {
        state
            .surfaces
            .draw_path_to(surface_id, shape, paint, outset, inset);
    } else {
        next(state, shape, surface_id, paint, outset, inset);
    }
}

type DrawSingleFill =
    fn(&mut RenderState, &Shape, &Fill, bool, SurfaceId, &Paint, Option<f32>, Option<f32>);

/// Version of `render/fills.rs::draw_single_fill_to_surface`: image
/// fills clip to the star through `clip_to_shape`.
#[allow(clippy::too_many_arguments)]
pub fn draw_single_fill_to_surface(
    state: &mut RenderState,
    shape: &Shape,
    fill: &Fill,
    antialias: bool,
    surface_id: SurfaceId,
    paint: &Paint,
    outset: Option<f32>,
    inset: Option<f32>,
    next: DrawSingleFill,
    _variant: u8,
) {
    if get_star(shape).is_some() && !matches!(fill, Fill::Image(_)) {
        state
            .surfaces
            .draw_path_to(surface_id, shape, paint, outset, inset);
    } else {
        next(
            state, shape, fill, antialias, surface_id, paint, outset, inset,
        );
    }
}

/// Version of `render/shadows.rs::render_shadow_paint`, which draws no
/// shadow for a type it doesn't know.
pub fn render_shadow_paint(
    state: &mut RenderState,
    shape: &Shape,
    paint: &Paint,
    surface_id: SurfaceId,
    next: fn(&mut RenderState, &Shape, &Paint, SurfaceId),
    _variant: u8,
) {
    if get_star(shape).is_some() {
        state
            .surfaces
            .draw_path_to(surface_id, shape, paint, None, None);
    } else {
        next(state, shape, paint, surface_id);
    }
}

// ---- Strokes

type DrawImageStroke =
    fn(&mut RenderState, &Shape, &Stroke, &ImageFill, bool, SurfaceId) -> Result<()>;

/// Version of `render/strokes.rs::draw_image_stroke_in_container`.
#[allow(clippy::too_many_arguments)]
pub fn draw_image_stroke_in_container(
    state: &mut RenderState,
    shape: &Shape,
    stroke: &Stroke,
    image_fill: &ImageFill,
    antialias: bool,
    surface_id: SurfaceId,
    next: DrawImageStroke,
    _variant: u8,
) -> Result<()> {
    match get_star(shape) {
        Some(star) => next(
            state,
            &as_path(shape, star),
            stroke,
            image_fill,
            antialias,
            surface_id,
        ),
        None => next(state, shape, stroke, image_fill, antialias, surface_id),
    }
}

type RenderMerged = fn(
    &mut RenderState,
    &Shape,
    &[&Stroke],
    Option<SurfaceId>,
    bool,
    bool,
    Option<f32>,
) -> Result<()>;

/// Version of `render/strokes.rs::render_merged`.
#[allow(clippy::too_many_arguments)]
pub fn render_merged(
    state: &mut RenderState,
    shape: &Shape,
    strokes: &[&Stroke],
    surface_id: Option<SurfaceId>,
    antialias: bool,
    bypass_filter: bool,
    outset: Option<f32>,
    next: RenderMerged,
    _variant: u8,
) -> Result<()> {
    let copy = get_star(shape).map(|star| as_path(shape, star));
    next(
        state,
        copy.as_ref().unwrap_or(shape),
        strokes,
        surface_id,
        antialias,
        bypass_filter,
        outset,
    )
}

type RenderSingle = fn(
    &mut RenderState,
    &Shape,
    &Stroke,
    Option<SurfaceId>,
    Option<&ImageFilter>,
    bool,
    bool,
    bool,
    Option<f32>,
) -> Result<()>;

/// Version of `render/strokes.rs::render_single_internal`.
#[allow(clippy::too_many_arguments)]
pub fn render_single_internal(
    state: &mut RenderState,
    shape: &Shape,
    stroke: &Stroke,
    surface_id: Option<SurfaceId>,
    shadow: Option<&ImageFilter>,
    antialias: bool,
    bypass_filter: bool,
    skip_blur: bool,
    outset: Option<f32>,
    next: RenderSingle,
    _variant: u8,
) -> Result<()> {
    let copy = get_star(shape).map(|star| as_path(shape, star));
    next(
        state,
        copy.as_ref().unwrap_or(shape),
        stroke,
        surface_id,
        shadow,
        antialias,
        bypass_filter,
        skip_blur,
        outset,
    )
}

// ---- Raster, PDF and SVG exports

/// Version of `render/vector.rs::draw_shape_geometry`.
pub fn draw_shape_geometry(
    canvas: &Canvas,
    shape: &Shape,
    paint: &Paint,
    next: fn(&Canvas, &Shape, &Paint),
    _variant: u8,
) {
    match (get_star(shape), shape.get_skia_path()) {
        (Some(_), Some(path)) => {
            canvas.draw_path(&path, paint);
        }
        _ => next(canvas, shape, paint),
    }
}

/// Version of `render/vector.rs::clip_to_shape`.
pub fn vector_clip_to_shape(
    canvas: &Canvas,
    shape: &Shape,
    antialias: bool,
    next: fn(&Canvas, &Shape, bool),
    _variant: u8,
) {
    if get_star(shape).is_some() {
        clip_to_outline(canvas, shape, antialias);
    } else {
        next(canvas, shape, antialias);
    }
}

/// Version of `render/vector.rs::svg_stroke_shape_path`.
pub fn svg_stroke_shape_path(
    shape: &Shape,
    next: fn(&Shape) -> Option<Path>,
    _variant: u8,
) -> Option<Path> {
    match get_star(shape) {
        Some(star) => Some(Path::new(get_local_segments(shape, star))),
        None => next(shape),
    }
}

/// Version of `render/vector.rs::draw_stroke_geometry`.
#[allow(clippy::too_many_arguments)]
pub fn draw_stroke_geometry(
    canvas: &Canvas,
    scale: f32,
    shape: &Shape,
    stroke: &Stroke,
    opaque: bool,
    next: fn(&Canvas, f32, &Shape, &Stroke, bool),
    _variant: u8,
) {
    let copy = get_star(shape).map(|star| as_path(shape, star));
    next(
        canvas,
        scale,
        copy.as_ref().unwrap_or(shape),
        stroke,
        opaque,
    );
}

/// A star leaf, as `render/vector.rs::render_leaf` draws one: its
/// content is `render_leaf_content`'s, which is generic, so no version
/// can reach it.
fn render_star_leaf(
    shared: &mut RenderResources,
    canvas: &Canvas,
    element: &Shape,
    fills: &[Fill],
    scale: f32,
    silhouette: Option<f32>,
) -> Result<()> {
    let needs_layer = element.needs_layer();
    canvas.save();
    canvas.concat(&element.centered_transform());
    if needs_layer {
        let mut paint = Paint::default();
        paint.set_blend_mode(element.blend_mode().into());
        paint.set_alpha_f(element.opacity());
        let layer_bounds = element.layer_bounds();
        let layer_rec = skia::canvas::SaveLayerRec::default()
            .bounds(&layer_bounds)
            .paint(&paint);
        canvas.save_layer(&layer_rec);
    }

    let mut renderer = VectorRenderer::new(canvas, shared, scale, true);
    let blur_layer = renderer.apply_blur_layer(element);
    renderer.blur_in_layer = blur_layer;
    renderer.silhouette = silhouette;

    renderer.draw_drop_shadows(element)?;
    renderer.draw_fills(element, fills)?;
    renderer.draw_fill_inner_shadows(element)?;
    let strokes: Vec<&Stroke> = element.visible_strokes().collect();
    if !strokes.is_empty() {
        renderer.draw_strokes(element, &strokes)?;
        if !element.has_fills() {
            for stroke in &strokes {
                renderer.draw_stroke_inner_shadows(element, stroke)?;
            }
        }
    }

    if blur_layer {
        renderer.restore_blur_layer();
    }
    if needs_layer {
        canvas.restore();
    }
    canvas.restore();
    Ok(())
}

type RenderTreeInner =
    fn(&mut RenderResources, &Canvas, &Uuid, ShapesPoolRef, f32, &TreeOpts) -> Result<()>;

/// Version of `render/vector.rs::render_tree_inner`, the raster and PDF
/// walker: what core does before a leaf, then the star's leaf.
#[allow(clippy::too_many_arguments)]
pub fn render_tree_inner(
    shared: &mut RenderResources,
    canvas: &Canvas,
    id: &Uuid,
    tree: ShapesPoolRef,
    scale: f32,
    opts: &TreeOpts,
    next: RenderTreeInner,
    _variant: u8,
) -> Result<()> {
    let Some(element) = tree.get(id).filter(|shape| get_star(shape).is_some()) else {
        return next(shared, canvas, id, tree, scale, opts);
    };
    if opts.skip == Some(id) || element.hidden {
        return Ok(());
    }
    let silhouette: Option<Cow<Shape>> = opts
        .silhouette
        .map(|spread| silhouette_shape(element, spread));
    let element: &Shape = silhouette.as_deref().unwrap_or(element);

    if let Some(blur) = element.visible_background_blur() {
        if blur.value > 0.0 {
            if opts.embed_bg_blur {
                render_background_blur_image(shared, canvas, element, tree, scale, opts)?;
            } else {
                render_background_blur_backdrop(canvas, element, blur.value * scale);
            }
        }
    }

    let fills = if element.inherits_fills() {
        opts.inherited_fills
    } else {
        element.fills.as_slice()
    };
    render_star_leaf(shared, canvas, element, fills, scale, opts.silhouette)
}

type SvgRenderTree = fn(
    &mut crate::render::svg::document::SvgLayerCanvas,
    &mut RenderResources,
    &Uuid,
    ShapesPoolRef,
    f32,
) -> Result<()>;

/// Version of `render/svg/mod.rs::render_tree`, the SVG walker: a star
/// is a leaf.
#[allow(clippy::too_many_arguments)]
pub fn svg_render_tree(
    builder: &mut crate::render::svg::document::SvgLayerCanvas,
    shared: &mut RenderResources,
    id: &Uuid,
    tree: ShapesPoolRef,
    scale: f32,
    next: SvgRenderTree,
    _variant: u8,
) -> Result<()> {
    match tree.get(id) {
        Some(element) if get_star(element).is_some() => {
            if element.hidden {
                return Ok(());
            }
            crate::render::svg::render_leaf(builder, shared, element, tree, scale)
        }
        _ => next(builder, shared, id, tree, scale),
    }
}

// ---- Upload

/// Sets the points and the inner ratio of the current shape, when it is
/// a star.
#[no_mangle]
#[macros::wasm_error]
pub extern "C" fn exp_star_set_star(points: u8, ratio: f32) -> crate::error::Result<()> {
    crate::with_current_shape_mut!(state, |shape: &mut Shape| {
        if let Type::ExpStarStar(star) = &mut shape.shape_type {
            *star = Star::new(points, ratio);
        }
    });
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::kitchen::installed::STAR;
    use crate::render::raster::{render_to_raster, RasterFormat};
    use crate::render::svg::render_to_svg;
    use crate::shapes::{Fill, SolidColor};
    use crate::state::ShapesPool;

    const RED: skia::Color = skia::Color::from_rgb(255, 0, 0);

    fn star_shape(points: u8) -> Shape {
        let mut shape = Shape::new(Uuid::new_v4());
        shape.set_shape_type(Type::ExpStarStar(Star::new(points, 0.5)));
        shape.set_selrect(0.0, 0.0, 100.0, 100.0);
        shape
    }

    fn core_path(_: &Shape) -> Option<skia::Path> {
        panic!("a star doesn't reach core's version")
    }

    fn close(a: f32, b: f32) -> bool {
        (a - b).abs() < 0.01
    }

    #[test]
    fn a_star_has_two_corners_per_point_from_the_top() {
        let corners = get_corners(
            &skia::Rect::from_xywh(0.0, 0.0, 100.0, 100.0),
            &Star::new(4, 0.5),
        );
        assert_eq!(8, corners.len());
        assert!(close(50.0, corners[0].0) && close(0.0, corners[0].1));
        assert!(close(100.0, corners[2].0) && close(50.0, corners[2].1));
        // An inner corner, at half the outer radius
        let inner = 25.0 * std::f32::consts::FRAC_1_SQRT_2;
        assert!(close(50.0 + inner, corners[1].0) && close(50.0 - inner, corners[1].1));
    }

    #[test]
    fn a_star_keeps_its_points_and_ratio_within_bounds() {
        assert_eq!(Star::new(MIN_POINTS, 0.05), Star::new(1, 0.0));
        assert_eq!(Star::new(MAX_POINTS, 1.0), Star::new(200, 4.0));
        assert_eq!(0.5, Star::new(5, f32::NAN).ratio);
    }

    #[test]
    fn the_outline_is_in_the_box_coordinates() {
        let mut shape = star_shape(4);
        shape.set_selrect(10.0, 20.0, 110.0, 120.0);
        let path = get_skia_path(&shape, core_path, 0).unwrap();
        let bounds = *path.bounds();
        assert!(close(10.0, bounds.left) && close(110.0, bounds.right));
        assert!(close(20.0, bounds.top) && close(120.0, bounds.bottom));
    }

    #[test]
    fn other_shapes_get_core_outline() {
        let mut shape = Shape::new(Uuid::new_v4());
        shape.set_shape_type(Type::Circle);
        assert!(get_skia_path(&shape, |_| None, 0).is_none());
    }

    #[test]
    fn the_document_outline_follows_the_transform() {
        let mut shape = star_shape(4);
        shape.set_selrect(0.0, 0.0, 200.0, 100.0);
        shape.transform = skia::Matrix::rotate_deg(90.0);
        let bounds = *get_document_path(&shape, &Star::new(4, 0.5))
            .to_skia_path(None)
            .bounds();
        // Turned a quarter around its center, the 200 x 100 star stands up
        assert!(close(50.0, bounds.left) && close(150.0, bounds.right));
        assert!(close(-50.0, bounds.top) && close(150.0, bounds.bottom));
    }

    fn pool_with_star() -> (ShapesPool, Uuid) {
        let mut pool = ShapesPool::new();
        let id = Uuid::new_v4();
        let shape = pool.add_shape(id);
        shape.set_parent(Uuid::nil());
        shape.set_shape_type(Type::ExpStarStar(Star::new(4, 0.3)));
        shape.set_selrect(0.0, 0.0, 100.0, 100.0);
        shape.set_fills(vec![Fill::Solid(SolidColor(RED))]);
        (pool, id)
    }

    fn pixel(png: &[u8], (x, y): (i32, i32)) -> skia::Color {
        let image = skia::Image::from_encoded(skia::Data::new_copy(png)).expect("decode png");
        let info = skia::ImageInfo::new(
            (1, 1),
            skia::ColorType::RGBA8888,
            skia::AlphaType::Unpremul,
            None,
        );
        let mut px = [0u8; 4];
        assert!(image.read_pixels(
            &info,
            &mut px,
            4,
            (x, y),
            skia::image::CachingHint::Disallow
        ));
        skia::Color::from_argb(px[3], px[0], px[1], px[2])
    }

    #[test]
    fn a_raster_export_draws_the_star() {
        // Only star shapes take the star's versions: other tests keep
        // core's way
        crate::kitchen::set_active(1 << STAR);
        let (pool, id) = pool_with_star();
        let mut resources = RenderResources::try_new_headless().expect("headless resources");
        let (png, _, _) = render_to_raster(&mut resources, &id, &pool, 1.0, RasterFormat::Png)
            .expect("raster export");
        assert_eq!(RED, pixel(&png, (50, 50)));
        assert_eq!(RED, pixel(&png, (50, 12)));
        // Between two points, out of the star
        assert_eq!(0, pixel(&png, (85, 15)).a());
    }

    #[test]
    fn an_svg_export_draws_the_star_outline() {
        crate::kitchen::set_active(1 << STAR);
        let (pool, id) = pool_with_star();
        let mut resources = RenderResources::try_new_headless().expect("headless resources");
        let svg =
            String::from_utf8(render_to_svg(&mut resources, &id, &pool, 1.0).unwrap()).unwrap();
        assert!(svg.contains("<path"), "{svg}");
        assert!(!svg.contains("<rect"), "{svg}");
    }
}
