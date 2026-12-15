//! 3D tilt, as a probe: a layer turns about its own X and Y axes and
//! comes towards the viewer, seen with the perspective of its board.
//! The angles and the depth live in the shape's `kitchen` field; a
//! board's perspective lives in `PERSPECTIVES`, by board id.
//!
//! The probe tries the mechanisms the full port of the fork needs: a
//! whole copy of `render_shape` (`render`), a small override in the
//! tree walker (`sort_z_index`) and the projected bounds that keep tile
//! culling right (`calculate_extrect_uncached`). Unlike the fork, a
//! layer's tilt doesn't carry to what it holds, and the vanishing point
//! is the layer's own middle, not its board's.

pub mod math;
pub mod render;

use std::cell::RefCell;
use std::collections::HashMap;

use skia_safe::{Matrix, Rect};

use crate::kitchen::installed::TILT;
use crate::shapes::Shape;
use crate::state::ShapesPoolRef;
use crate::uuid::Uuid;

/// A shape's tilt: degrees about its X and Y axes, and px towards the
/// viewer.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct Tilt {
    pub rotate_x: f32,
    pub rotate_y: f32,
    pub z: f32,
}

impl Tilt {
    fn is_flat(&self) -> bool {
        self.rotate_x.abs() < 1e-6 && self.rotate_y.abs() < 1e-6 && self.z.abs() < 1e-6
    }
}

thread_local! {
    /// The perspective of each board that has one, px.
    static PERSPECTIVES: RefCell<HashMap<Uuid, f32>> = RefCell::new(HashMap::new());
}

/// The distance of the viewer of the shapes in the board `id`.
fn get_perspective(id: Option<Uuid>) -> f32 {
    id.and_then(|id| PERSPECTIVES.with(|p| p.borrow().get(&id).copied()))
        .unwrap_or(math::DEFAULT_PERSPECTIVE)
}

fn get_tilt(shape: &Shape) -> Option<Tilt> {
    shape.kitchen.get::<Tilt>(TILT).copied()
}

/// The homography of the page `shape` is drawn through for its tilt;
/// `None` when it has none.
pub fn projection(shape: &Shape) -> Option<Matrix> {
    if !crate::kitchen::is_active(TILT) {
        return None;
    }
    let tilt = get_tilt(shape)?;
    let model = math::model44(
        &shape.selrect(),
        &shape.centered_transform(),
        tilt.rotate_x,
        tilt.rotate_y,
        tilt.z,
    );
    Some(math::seen(
        &model,
        get_perspective(shape.parent_id),
        shape.center(),
    ))
}

/// How near the viewer `id` is, for the depth order.
fn get_depth(tree: ShapesPoolRef, id: &Uuid) -> f32 {
    tree.get(id)
        .and_then(get_tilt)
        .map(|tilt| tilt.z)
        .unwrap_or(0.0)
}

type SortZIndex = fn(ShapesPoolRef, &Shape, Vec<Uuid>) -> Vec<Uuid>;

/// Version of `sort_z_index`: core's order, top first, with the
/// children nearer the viewer before those further back. Children at
/// one depth keep core's order.
pub fn sort_z_index(
    tree: ShapesPoolRef,
    element: &Shape,
    children_ids: Vec<Uuid>,
    next: SortZIndex,
    _variant: u8,
) -> Vec<Uuid> {
    let mut ids = next(tree, element, children_ids);
    if ids.iter().any(|id| get_depth(tree, id) != 0.0) {
        ids.sort_by(|a, b| get_depth(tree, b).total_cmp(&get_depth(tree, a)));
    }
    ids
}

type CalculateExtrectUncached = fn(&Shape, ShapesPoolRef, f32) -> Rect;

/// Version of `Shape::calculate_extrect_uncached`: a tilted shape spans
/// what its tilt shows of core's bounds, so tiles keep it.
pub fn calculate_extrect_uncached(
    shape: &Shape,
    shapes_pool: ShapesPoolRef,
    scale: f32,
    next: CalculateExtrectUncached,
    _variant: u8,
) -> Rect {
    let bounds = next(shape, shapes_pool, scale);
    match projection(shape) {
        Some(projection) => math::project_rect(&projection, &bounds).unwrap_or_default(),
        None => bounds,
    }
}

fn set_tilt(shape: &mut Shape, tilt: Tilt) {
    if tilt.is_flat() {
        shape.kitchen.remove(TILT);
    } else {
        shape.kitchen.set(TILT, tilt);
    }
    shape.invalidate_extrect();
}

/// Sets the tilt of the current shape; `0, 0, 0` takes it away.
#[no_mangle]
pub extern "C" fn exp_tilt_set_tilt(rotate_x: f32, rotate_y: f32, z: f32) {
    crate::with_current_shape_mut!(state, |shape: &mut Shape| {
        set_tilt(
            shape,
            Tilt {
                rotate_x,
                rotate_y,
                z,
            },
        );
    });
}

fn set_perspective(id: Uuid, perspective: f32) {
    PERSPECTIVES.with(|p| {
        let mut p = p.borrow_mut();
        if perspective > 0.0 {
            p.insert(id, perspective);
        } else {
            p.remove(&id);
        }
    });
}

/// Sets the perspective of the current board, px; `0` takes it away.
/// Its layers draw and measure with it, so they are drawn again.
#[no_mangle]
pub extern "C" fn exp_tilt_set_perspective(perspective: f32) {
    crate::with_state!(state, {
        let Some(id) = state.current_id else {
            return;
        };
        set_perspective(id, perspective);
        let children = state
            .shapes
            .get(&id)
            .map(|board| board.children.clone())
            .unwrap_or_default();
        for child in children {
            if let Some(shape) = state.shapes.get_mut(&child) {
                shape.invalidate_extrect();
            }
            state.touch_shape(child);
        }
    });
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::shapes::Type;
    use crate::state::ShapesPool;

    fn active() -> std::sync::MutexGuard<'static, ()> {
        crate::kitchen::with_active(&[TILT])
    }

    fn rect(id: Uuid) -> Shape {
        let mut shape = Shape::new(id);
        shape.set_shape_type(Type::Rect(Default::default()));
        shape.set_selrect(0.0, 0.0, 100.0, 100.0);
        shape
    }

    fn tilted(id: Uuid, rotate_x: f32, z: f32) -> Shape {
        let mut shape = rect(id);
        set_tilt(
            &mut shape,
            Tilt {
                rotate_x,
                rotate_y: 0.0,
                z,
            },
        );
        shape
    }

    #[test]
    fn a_flat_tilt_takes_the_entry_away() {
        let _active = active();
        let mut shape = tilted(Uuid::new_v4(), 10.0, 0.0);
        set_tilt(
            &mut shape,
            Tilt {
                rotate_x: 0.0,
                rotate_y: 0.0,
                z: 0.0,
            },
        );
        assert!(projection(&shape).is_none());
    }

    #[test]
    fn a_tilted_shape_has_a_projection_only_while_active() {
        let shape = tilted(Uuid::new_v4(), 30.0, 0.0);
        {
            let _active = active();
            assert!(projection(&shape).is_some());
        }
        let _none = crate::kitchen::with_active(&[]);
        assert!(projection(&shape).is_none());
    }

    #[test]
    fn a_shape_nearer_the_viewer_has_bigger_bounds() {
        let _active = active();
        let shape = tilted(Uuid::new_v4(), 0.0, 100.0);
        let pool = ShapesPool::new();
        let core = |_: &Shape, _: ShapesPoolRef, _: f32| Rect::from_xywh(0.0, 0.0, 100.0, 100.0);
        let bounds = calculate_extrect_uncached(&shape, &pool, 1.0, core, 0);
        assert!(bounds.width() > 100.0, "{bounds:?}");
    }

    #[test]
    fn a_board_perspective_changes_the_projection() {
        let _active = active();
        let board = Uuid::new_v4();
        let mut shape = tilted(Uuid::new_v4(), 0.0, 100.0);
        shape.parent_id = Some(board);
        let far = projection(&shape).unwrap();
        set_perspective(board, 200.0);
        let near = projection(&shape).unwrap();
        set_perspective(board, 0.0);
        assert_ne!(far, near);
    }

    #[test]
    fn nearer_children_come_first() {
        let _active = active();
        let (a, b, c) = (Uuid::new_v4(), Uuid::new_v4(), Uuid::new_v4());
        let mut pool = ShapesPool::new();
        pool.initialize(3);
        for (id, z) in [(a, 0.0), (b, 50.0), (c, -50.0)] {
            *pool.add_shape(id) = tilted(id, 0.0, z);
        }
        let core = |_: ShapesPoolRef, _: &Shape, ids: Vec<Uuid>| ids;
        let ids = sort_z_index(&pool, &rect(Uuid::new_v4()), vec![c, a, b], core, 0);
        assert_eq!(ids, vec![b, a, c]);
    }
}
