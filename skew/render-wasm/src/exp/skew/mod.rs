//! Skew: shapes slanted along each axis. The angles live in the shape's
//! `kitchen` field. `Shape::set_transform` slants the transform it sets
//! while the experiment is active, so moving or turning a slanted shape
//! keeps it slanted.

use skia_safe::Matrix;

use crate::kitchen::installed::SKEW;
use crate::shapes::Shape;

/// A shape's angles, in degrees.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct Skew {
    pub x: f32,
    pub y: f32,
}

impl Skew {
    fn to_matrix(self) -> Matrix {
        Matrix::new_all(
            1.0,
            self.x.to_radians().tan(),
            0.0,
            self.y.to_radians().tan(),
            1.0,
            0.0,
            0.0,
            0.0,
            1.0,
        )
    }
}

type SetTransform = fn(&mut Shape, f32, f32, f32, f32, f32, f32);

/// Version of `Shape::set_transform`: core's transform, slanted by the
/// shape's angles.
#[allow(clippy::too_many_arguments)]
pub fn set_transform(
    shape: &mut Shape,
    a: f32,
    b: f32,
    c: f32,
    d: f32,
    e: f32,
    f: f32,
    next: SetTransform,
    _variant: u8,
) {
    next(shape, a, b, c, d, e, f);
    if let Some(skew) = shape.kitchen.get::<Skew>(SKEW).copied() {
        shape.transform.pre_concat(&skew.to_matrix());
    }
}

fn apply_skew(shape: &mut Shape, x: f32, y: f32, transform: [f32; 6]) {
    if x == 0.0 && y == 0.0 {
        shape.kitchen.remove(SKEW);
    } else {
        shape.kitchen.set(SKEW, Skew { x, y });
    }
    let [a, b, c, d, e, f] = transform;
    shape.set_transform(a, b, c, d, e, f);
}

/// Sets the angles of the current shape, `0, 0` for none, and its
/// upright transform, which it slants again.
#[no_mangle]
#[macros::wasm_error]
#[allow(clippy::too_many_arguments)]
pub extern "C" fn exp_skew_set_skew(
    x: f32,
    y: f32,
    a: f32,
    b: f32,
    c: f32,
    d: f32,
    e: f32,
    f: f32,
) -> crate::error::Result<()> {
    crate::with_current_shape_mut!(state, |shape: &mut Shape| {
        apply_skew(shape, x, y, [a, b, c, d, e, f]);
    });
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::kitchen;
    use crate::uuid::Uuid;

    const UPRIGHT: [f32; 6] = [1.0, 0.0, 0.0, 1.0, 10.0, 20.0];

    fn with_skew_active(test: impl FnOnce()) {
        let _guard = kitchen::with_active(&[SKEW]);
        test();
    }

    #[test]
    fn a_skewed_shape_gets_a_slanted_transform() {
        with_skew_active(|| {
            let mut shape = Shape::new(Uuid::nil());
            apply_skew(&mut shape, 45.0, 0.0, UPRIGHT);
            assert!((shape.transform.skew_x() - 1.0).abs() < 1e-5);
            assert_eq!(10.0, shape.transform.translate_x());
        });
    }

    #[test]
    fn moving_a_skewed_shape_keeps_it_slanted() {
        with_skew_active(|| {
            let mut shape = Shape::new(Uuid::nil());
            apply_skew(&mut shape, 0.0, 45.0, UPRIGHT);
            shape.set_transform(1.0, 0.0, 0.0, 1.0, 50.0, 60.0);
            assert!((shape.transform.skew_y() - 1.0).abs() < 1e-5);
            assert_eq!(50.0, shape.transform.translate_x());
        });
    }

    #[test]
    fn no_angles_make_the_shape_upright() {
        with_skew_active(|| {
            let mut shape = Shape::new(Uuid::nil());
            apply_skew(&mut shape, 30.0, 0.0, UPRIGHT);
            apply_skew(&mut shape, 0.0, 0.0, UPRIGHT);
            assert_eq!(0.0, shape.transform.skew_x());
            assert!(shape.kitchen.is_empty());
        });
    }

    #[test]
    fn an_inactive_skew_keeps_the_shape_upright() {
        let _guard = kitchen::with_active(&[]);
        let mut shape = Shape::new(Uuid::nil());
        apply_skew(&mut shape, 30.0, 0.0, UPRIGHT);
        assert_eq!(0.0, shape.transform.skew_x());
    }
}
