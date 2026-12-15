//! Text on path: a text laid on a curve (its glyphs follow it) or
//! stretched between a shape's edges (an envelope bends them). Ported
//! from the `elenatorro-text-on-path` branch.
//!
//! The warp lives in the text's `kitchen` field, with what the layout
//! derives from it. Core's functions that a warp changes are replaced
//! by versions in [`layout`], [`render`] and [`export`]: each handles a
//! warped text and leaves the rest to core.

use std::cell::{Cell, RefCell};
use std::rc::Rc;

use skia_safe::{self as skia, Matrix, Rect};

use crate::kitchen::installed::TEXT_ON_PATH;
use crate::math::Point;
use crate::mem;
use crate::shapes::{Path, Segment, Shape, TextContent, Type, VerticalAlign};

pub mod export;
pub mod layout;
pub mod paint;
pub mod render;
pub mod warp;

pub use paint::{BentGlyphs, GlyphCluster, WarpFrame};
pub use warp::{TextWarp, DEFAULT_TOLERANCE};

thread_local! {
    /// Gives each warp set its own version.
    static VERSIONS: Cell<u64> = const { Cell::new(0) };
}

fn next_version() -> u64 {
    VERSIONS.with(|versions| {
        let version = versions.get().wrapping_add(1);
        versions.set(version);
        version
    })
}

/// A text's warp, and what its layout derives from it.
#[derive(Debug)]
pub struct Warped {
    pub warp: TextWarp,
    /// The text's vertical alignment: the caret needs it and only gets
    /// the text.
    pub valign: VerticalAlign,
    /// Changes when the warp changes other than by a move.
    version: u64,
    /// Flat frame and glyph clusters of the layout, from the origin.
    pub frame: Option<WarpFrame>,
    pub clusters: Rc<Vec<GlyphCluster>>,
    /// Bent glyph outlines kept between paints.
    pub bent: RefCell<BentGlyphs>,
}

impl Warped {
    fn new(warp: TextWarp, valign: VerticalAlign) -> Self {
        Self {
            warp,
            valign,
            version: next_version(),
            frame: None,
            clusters: Rc::new(Vec::new()),
            bent: RefCell::new(BentGlyphs::default()),
        }
    }
}

impl Clone for Warped {
    /// A copy draws its own bent glyphs.
    fn clone(&self) -> Self {
        Self {
            warp: self.warp.clone(),
            valign: self.valign,
            version: self.version,
            frame: self.frame,
            clusters: Rc::clone(&self.clusters),
            bent: RefCell::new(BentGlyphs::default()),
        }
    }
}

impl PartialEq for Warped {
    fn eq(&self, other: &Self) -> bool {
        self.version == other.version && self.valign == other.valign && self.frame == other.frame
    }
}

/// The warp of `content` and what derives from it.
pub fn get(content: &TextContent) -> Option<&Warped> {
    content.kitchen.get::<Warped>(TEXT_ON_PATH)
}

pub fn get_mut(content: &mut TextContent) -> Option<&mut Warped> {
    content.kitchen.get_mut::<Warped>(TEXT_ON_PATH)
}

pub fn warp(content: &TextContent) -> Option<&TextWarp> {
    get(content).map(|warped| &warped.warp)
}

/// The width a text on a curve lays out at: the curve's length.
pub fn layout_width(content: &TextContent) -> Option<f32> {
    warp(content).and_then(TextWarp::layout_width)
}

/// Whether a paragraph wider than the layout stays on one line: text on
/// a curve runs along it and hides past an open end.
pub fn keeps_lines_unwrapped(content: &TextContent) -> bool {
    layout_width(content).is_some()
}

/// Box that fill and stroke shaders cover for a text in `rect`. Text on
/// a curve is laid out flat at the curve's length, so its shaders span
/// that length and bend with the glyphs.
pub fn paint_rect(content: &TextContent, rect: Rect) -> Rect {
    match layout_width(content) {
        Some(width) => Rect::from_xywh(rect.left(), rect.top(), width, rect.height()),
        None => rect,
    }
}

/// Changes when the painted geometry of a warped text changes.
pub fn cache_version(content: &TextContent, warped: &Warped) -> u64 {
    content.content_version ^ warped.version.rotate_left(32)
}

/// Sets the warp of `shape`'s text, or takes it away.
fn set_warp(shape: &mut Shape, warp: Option<TextWarp>) {
    let valign = shape.vertical_align();
    let Type::Text(content) = &mut shape.shape_type else {
        return;
    };
    match warp {
        Some(warp) => content.kitchen.set(TEXT_ON_PATH, Warped::new(warp, valign)),
        None => content.kitchen.remove(TEXT_ON_PATH),
    }
    content.content_version = content.content_version.wrapping_add(1);
    content.layout.cached_extrect.set(None);
    shape.invalidate_extrect();
}

/// Moves the warp by `transform`, in the text's unrotated selrect space.
fn transform_warp(content: &mut TextContent, transform: &Matrix) {
    content.layout.cached_extrect.set(None);
    let Some(warped) = get_mut(content) else {
        return;
    };
    warped.warp.transform(transform);
    if crate::math::is_move_only_matrix(transform) {
        warped.bent.get_mut().translate(skia::Vector::new(
            transform.translate_x(),
            transform.translate_y(),
        ));
    } else {
        warped.version = next_version();
    }
}

type ApplyTransform = fn(&mut Shape, &Matrix);

/// Version of `Shape::apply_transform`: the warp lives in the text's
/// unrotated selrect space, so it moves by the change seen from inside
/// the shape, not by `transform`.
pub fn apply_transform(shape: &mut Shape, transform: &Matrix, next: ApplyTransform, _: u8) {
    let warped = matches!(&shape.shape_type, Type::Text(content) if get(content).is_some());
    if !warped {
        return next(shape, transform);
    }
    let old_centered = shape.centered_transform();
    next(shape, transform);
    let local = shape.centered_transform().invert().map(|mut local| {
        local.pre_concat(transform);
        local.pre_concat(&old_centered);
        local
    });
    if let (Type::Text(content), Some(local)) = (&mut shape.shape_type, local) {
        transform_warp(content, &local);
    }
}

type ClearText = fn(&mut Shape);

/// Version of `Shape::clear_text`: the new text keeps the warp.
pub fn clear_text(shape: &mut Shape, next: ClearText, _: u8) {
    let warped = match &shape.shape_type {
        Type::Text(content) => get(content).cloned(),
        _ => None,
    };
    next(shape);
    if let (Type::Text(content), Some(warped)) = (&mut shape.shape_type, warped) {
        content.kitchen.set(TEXT_ON_PATH, warped);
    }
}

type SetVerticalAlign = fn(&mut Shape, VerticalAlign);

/// Version of `Shape::set_vertical_align`: the warp keeps the alignment
/// for the caret.
pub fn set_vertical_align(shape: &mut Shape, align: VerticalAlign, next: SetVerticalAlign, _: u8) {
    next(shape, align);
    if let Type::Text(content) = &mut shape.shape_type {
        if let Some(warped) = get_mut(content) {
            warped.valign = align;
        }
    }
}

/// Decodes and empties the segments core's path upload holds, as
/// `set_shape_path_buffer` does.
fn take_path_upload_segments() -> crate::error::Result<Vec<Segment>> {
    use crate::wasm::paths::{get_path_upload_buffer, RawSegmentData};
    let buffer = get_path_upload_buffer();
    let mut buffer = buffer.lock().map_err(|_| {
        crate::error::Error::CriticalError("Failed to lock path buffer".to_string())
    })?;
    let segments = buffer
        .chunks(size_of::<RawSegmentData>())
        .filter_map(|chunk| RawSegmentData::try_from(chunk).ok())
        .map(Segment::from)
        .collect();
    buffer.clear();
    Ok(segments)
}

/// Lays the current text on the curve uploaded with core's
/// `start_shape_path_buffer` and `set_shape_path_chunk_buffer`, or with
/// `envelope` stretches it between the curve's edges. The curve is in
/// the text's unrotated selrect space.
#[no_mangle]
#[macros::wasm_error]
pub extern "C" fn exp_text_on_path_set_path(
    start_offset: f32,
    flip: bool,
    envelope: bool,
) -> crate::error::Result<()> {
    let curve = Path::new(take_path_upload_segments()?);
    crate::with_current_shape_mut!(state, |shape: &mut Shape| {
        let warp = if envelope {
            TextWarp::new_envelope(curve)
        } else {
            Some(TextWarp::new_path(curve, start_offset, flip))
        };
        set_warp(shape, warp);
    });
    Ok(())
}

#[no_mangle]
pub extern "C" fn exp_text_on_path_clear_path() {
    crate::with_current_shape_mut!(state, |shape: &mut Shape| {
        set_warp(shape, None);
    });
}

/// Bounds of the bent glyphs of the current text, relative to its
/// selrect origin and unrotated: `[x, y, width, height]` as f32. NULL
/// when the text is not warped.
#[no_mangle]
pub extern "C" fn exp_text_on_path_get_bounds() -> *mut u8 {
    let mut ptr = std::ptr::null_mut();
    crate::with_current_shape!(state, |shape: &Shape| {
        if let Type::Text(content) = &shape.shape_type {
            if get(content).is_some() {
                let selrect = shape.selrect();
                let rect = content.calculate_bounds(shape, false).to_rect();
                let mut bytes = Vec::with_capacity(16);
                bytes.extend_from_slice(&(rect.x() - selrect.x()).to_le_bytes());
                bytes.extend_from_slice(&(rect.y() - selrect.y()).to_le_bytes());
                bytes.extend_from_slice(&rect.width().to_le_bytes());
                bytes.extend_from_slice(&rect.height().to_le_bytes());
                ptr = mem::write_bytes(bytes);
            }
        }
    });
    ptr
}

/// A flat point of `shape`'s text once bent, both shape-local.
pub fn bend_local_point(content: &TextContent, shape: &Shape, point: Point) -> Point {
    match layout::warp_frame(content, shape) {
        Some((warp, anchor, origin)) => warp.map_point(point + origin - anchor) - origin,
        None => point,
    }
}

#[cfg(test)]
pub(crate) mod tests {
    use super::*;

    /// Switches the experiment on, for the length of a test.
    pub fn active() -> std::sync::MutexGuard<'static, ()> {
        crate::kitchen::with_active(&[TEXT_ON_PATH])
    }

    /// Sets `warp` on `content`, top-aligned.
    pub fn set_content_warp(content: &mut TextContent, warp: Option<TextWarp>) {
        match warp {
            Some(warp) => content
                .kitchen
                .set(TEXT_ON_PATH, Warped::new(warp, VerticalAlign::Top)),
            None => content.kitchen.remove(TEXT_ON_PATH),
        }
        content.content_version = content.content_version.wrapping_add(1);
    }
}
