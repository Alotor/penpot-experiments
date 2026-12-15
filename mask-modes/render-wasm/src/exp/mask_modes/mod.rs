//! Mask modes: a masked group keeps what its mask covers by the mask's
//! opacity (core's way) or brightness, or keeps what the mask leaves
//! out. The mode lives in the group's `kitchen` field. An inverted mask
//! keeps what is out of it, so the group spans all its children, not
//! its mask only.
//!
//! The shadows of a masked group come from its silhouette, which core
//! draws with the mask kept in: an inverted group's shadows are wrong.

use std::cell::RefCell;
use std::collections::HashMap;

use skia_safe::{self as skia, Matrix, Rect};

use crate::kitchen::installed::MASK_MODES;
use crate::math::{Bounds, Point};
use crate::render::{RenderState, SurfaceId};
use crate::shapes::modifiers::common::GetBounds;
use crate::shapes::{Corners, Group, Shape, Type};
use crate::state::ShapesPoolRef;
use crate::uuid::Uuid;

/// How a mask keeps what its group holds.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Mode {
    /// Where the mask is not.
    AlphaInverted = 1,
    /// By the brightness of the mask.
    Luma = 2,
    /// By the darkness of the mask.
    LumaInverted = 3,
}

impl Mode {
    /// The mode of a value the frontend sends: `None` for 0, the opacity
    /// of the mask, core's way.
    pub fn from_value(value: u8) -> Option<Mode> {
        match value {
            1 => Some(Mode::AlphaInverted),
            2 => Some(Mode::Luma),
            3 => Some(Mode::LumaInverted),
            _ => None,
        }
    }

    pub fn inverted(self) -> bool {
        matches!(self, Mode::AlphaInverted | Mode::LumaInverted)
    }

    /// The paint of the layer of the mask, drawn over what the group
    /// holds: it keeps that where the mask is (`DstIn`) or where it is
    /// not (`DstOut`), by its brightness for a luma mode.
    pub fn paint(self) -> skia::Paint {
        let mut paint = skia::Paint::default();
        paint.set_blend_mode(if self.inverted() {
            skia::BlendMode::DstOut
        } else {
            skia::BlendMode::DstIn
        });
        if matches!(self, Mode::Luma | Mode::LumaInverted) {
            paint.set_color_filter(skia::luma_color_filter::new());
        }
        paint
    }
}

/// The mode of `shape`, when it is a masked group with one.
fn get_mode(shape: &Shape) -> Option<Mode> {
    match shape.shape_type {
        Type::Group(Group { masked: true }) => shape.kitchen.get::<Mode>(MASK_MODES).copied(),
        _ => None,
    }
}

fn is_inverted(shape: &Shape) -> bool {
    get_mode(shape).is_some_and(Mode::inverted)
}

thread_local! {
    /// The mode of each mask, by its id, from the group drawn around it.
    /// The tree walker enters a masked group before its mask.
    static MASKS: RefCell<HashMap<Uuid, Mode>> = RefCell::new(HashMap::new());
}

type ClipStack = Vec<(Rect, Option<Corners>, Matrix)>;
type RenderShapeEnter = fn(&mut RenderState, &Shape, bool, Option<&ClipStack>, SurfaceId);

/// Version of `RenderState::render_shape_enter`: a mask with a mode
/// opens the layer of its mode, in place of core's.
pub fn render_shape_enter(
    state: &mut RenderState,
    element: &Shape,
    mask: bool,
    clip_bounds: Option<&ClipStack>,
    target_surface: SurfaceId,
    next: RenderShapeEnter,
    _variant: u8,
) {
    if let Some(mask_id) = element.mask_id() {
        if matches!(element.shape_type, Type::Group(Group { masked: true })) {
            MASKS.with(|masks| match get_mode(element) {
                Some(mode) => masks.borrow_mut().insert(mask_id, mode),
                None => masks.borrow_mut().remove(&mask_id),
            });
        }
    }
    let mode = mask
        .then(|| MASKS.with(|masks| masks.borrow().get(&element.id).copied()))
        .flatten();
    match mode {
        Some(mode) => {
            let paint = mode.paint();
            let rec = skia::canvas::SaveLayerRec::default().paint(&paint);
            state.surfaces.canvas(target_surface).save_layer(&rec);
            // Core restores the mask's layer with the group's: it closes
            // this one as it would its own.
            next(state, element, false, clip_bounds, target_surface);
        }
        None => next(state, element, mask, clip_bounds, target_surface),
    }
}

/// `shape` as a group that is not masked.
fn unmasked(shape: &Shape) -> Shape {
    let mut shape = shape.clone();
    shape.shape_type = Type::Group(Group { masked: false });
    shape
}

type ApplyChildrenBounds = fn(&Shape, Bounds, ShapesPoolRef, f32) -> Bounds;

/// Version of `Shape::apply_children_bounds`: an inverted group spans
/// all its children, as a group that is not masked does.
pub fn apply_children_bounds(
    shape: &Shape,
    bounds: Bounds,
    shapes_pool: ShapesPoolRef,
    scale: f32,
    next: ApplyChildrenBounds,
    _variant: u8,
) -> Bounds {
    if is_inverted(shape) {
        next(&unmasked(shape), bounds, shapes_pool, scale)
    } else {
        next(shape, bounds, shapes_pool, scale)
    }
}

type CalculateMaskedGroupBounds =
    fn(&Shape, ShapesPoolRef, &HashMap<Uuid, Bounds>) -> Option<Bounds>;

/// Version of `calculate_masked_group_bounds`: an inverted group spans
/// the bounds of all its children.
pub fn calculate_masked_group_bounds(
    shape: &Shape,
    shapes: ShapesPoolRef,
    bounds: &HashMap<Uuid, Bounds>,
    next: CalculateMaskedGroupBounds,
    _variant: u8,
) -> Option<Bounds> {
    if !is_inverted(shape) {
        return next(shape, shapes, bounds);
    }
    let points: Vec<Point> = shape
        .children_ids_iter(true)
        .filter_map(|id| shapes.get(id))
        .flat_map(|child| bounds.find(child).points())
        .collect();
    bounds.find(shape).with_points(points)
}

fn apply_mode(shape: &mut Shape, value: u8) {
    match Mode::from_value(value) {
        Some(mode) => shape.kitchen.set(MASK_MODES, mode),
        None => shape.kitchen.remove(MASK_MODES),
    }
}

/// Sets the mask mode of the current shape: 0 for core's, 1 alpha
/// inverted, 2 luma, 3 luma inverted.
#[no_mangle]
#[macros::wasm_error]
pub extern "C" fn exp_mask_modes_set_mode(value: u8) -> crate::error::Result<()> {
    crate::with_current_shape_mut!(state, |shape: &mut Shape| {
        apply_mode(shape, value);
    });
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn masked_group(value: u8) -> Shape {
        let mut shape = Shape::new(Uuid::nil());
        shape.shape_type = Type::Group(Group { masked: true });
        apply_mode(&mut shape, value);
        shape
    }

    #[test]
    fn the_value_gives_the_mode() {
        assert_eq!(None, Mode::from_value(0));
        assert_eq!(Some(Mode::AlphaInverted), Mode::from_value(1));
        assert_eq!(Some(Mode::Luma), Mode::from_value(2));
        assert_eq!(Some(Mode::LumaInverted), Mode::from_value(3));
    }

    #[test]
    fn an_inverted_mask_keeps_what_is_out_of_it() {
        let paint = Mode::AlphaInverted.paint();
        assert_eq!(
            skia::BlendMode::DstOut,
            paint.blend_mode_or(skia::BlendMode::Clear)
        );
        assert!(paint.color_filter().is_none());
        let paint = Mode::Luma.paint();
        assert_eq!(
            skia::BlendMode::DstIn,
            paint.blend_mode_or(skia::BlendMode::Clear)
        );
        assert!(paint.color_filter().is_some());
    }

    #[test]
    fn only_a_masked_group_has_a_mode() {
        assert_eq!(Some(Mode::LumaInverted), get_mode(&masked_group(3)));
        assert_eq!(None, get_mode(&masked_group(0)));
        let mut group = masked_group(1);
        group.shape_type = Type::Group(Group { masked: false });
        assert_eq!(None, get_mode(&group));
    }

    /// A pool with a 4 by 4 mask over a 10 by 10 content, in a masked
    /// group with the mode of `value`; and the group's id.
    fn masked_pool(value: u8) -> (crate::state::ShapesPool, Uuid) {
        let mut shapes = crate::state::ShapesPool::new();
        shapes.initialize(10);
        let mask_id = Uuid::new_v4();
        shapes.add_shape(mask_id).set_selrect(1.0, 1.0, 5.0, 5.0);
        let content_id = Uuid::new_v4();
        shapes
            .add_shape(content_id)
            .set_selrect(0.0, 0.0, 10.0, 10.0);
        let group_id = Uuid::new_v4();
        let group = shapes.add_shape(group_id);
        group.set_shape_type(Type::Group(Group { masked: true }));
        group.add_child(mask_id);
        group.add_child(content_id);
        group.set_selrect(1.0, 1.0, 5.0, 5.0);
        apply_mode(group, value);
        (shapes, group_id)
    }

    fn core_bounds(_: &Shape, _: ShapesPoolRef, _: &HashMap<Uuid, Bounds>) -> Option<Bounds> {
        None
    }

    #[test]
    fn an_inverted_group_spans_all_its_children() {
        let (shapes, group_id) = masked_pool(1);
        let group = shapes.get(&group_id).unwrap();
        let bounds =
            calculate_masked_group_bounds(group, &shapes, &HashMap::new(), core_bounds, 0).unwrap();
        assert_eq!(10.0, bounds.width());
        assert_eq!(10.0, bounds.height());
    }

    #[test]
    fn other_groups_keep_cores_bounds() {
        let (shapes, group_id) = masked_pool(2);
        let group = shapes.get(&group_id).unwrap();
        assert!(
            calculate_masked_group_bounds(group, &shapes, &HashMap::new(), core_bounds, 0)
                .is_none()
        );
    }

    #[test]
    fn an_unmasked_copy_keeps_the_id() {
        let group = masked_group(1);
        let copy = unmasked(&group);
        assert_eq!(group.id, copy.id);
        assert!(matches!(
            copy.shape_type,
            Type::Group(Group { masked: false })
        ));
    }
}
