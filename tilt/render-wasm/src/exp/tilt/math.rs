//! The 3D tilt of a layer: it turns about its own X and Y axes, seen
//! with a perspective. A trimmed copy of the fork's `math/tilt.rs`,
//! with the parts the probe uses: the matrices of space, the model of
//! one layer and the homography of the page it shows through.
//!
//! The tilt turns the layer in its own axes, before its turn in the
//! plane, the top edge going back for a positive X, the right edge for
//! a positive Y, as CSS's `perspective(d) rotateX(a) rotateY(b)`; a
//! point `z` towards the viewer shows at `vp + (p - vp) * d / (d - z)`.

use skia_safe::{Matrix, Point, Rect};

/// The distance of the viewer, px, of a board with no perspective of
/// its own.
pub const DEFAULT_PERSPECTIVE: f32 = 1000.0;

/// The least depth factor a point shows at: a point nearer the viewer
/// (or behind) does not show.
const MIN_W: f64 = 0.01;

/// A matrix of space, by rows, turning column vectors `[x y z 1]`.
pub type M44 = [f64; 16];

fn mul44(a: &M44, b: &M44) -> M44 {
    let mut out = [0.0; 16];
    for r in 0..4 {
        for c in 0..4 {
            out[r * 4 + c] = (0..4).map(|k| a[r * 4 + k] * b[k * 4 + c]).sum();
        }
    }
    out
}

fn translate44(x: f64, y: f64, z: f64) -> M44 {
    [
        1.0, 0.0, 0.0, x, //
        0.0, 1.0, 0.0, y, //
        0.0, 0.0, 1.0, z, //
        0.0, 0.0, 0.0, 1.0,
    ]
}

fn rotate_x44(deg: f64) -> M44 {
    let (s, c) = deg.to_radians().sin_cos();
    [
        1.0, 0.0, 0.0, 0.0, //
        0.0, c, -s, 0.0, //
        0.0, s, c, 0.0, //
        0.0, 0.0, 0.0, 1.0,
    ]
}

fn rotate_y44(deg: f64) -> M44 {
    let (s, c) = deg.to_radians().sin_cos();
    [
        c, 0.0, s, 0.0, //
        0.0, 1.0, 0.0, 0.0, //
        -s, 0.0, c, 0.0, //
        0.0, 0.0, 0.0, 1.0,
    ]
}

fn perspective44(d: f64) -> M44 {
    [
        1.0,
        0.0,
        0.0,
        0.0, //
        0.0,
        1.0,
        0.0,
        0.0, //
        0.0,
        0.0,
        1.0,
        0.0, //
        0.0,
        0.0,
        -1.0 / d,
        1.0,
    ]
}

/// The plane matrix `m` (affine) in space: depth stays.
fn matrix44(m: &Matrix) -> M44 {
    [
        m.scale_x() as f64,
        m.skew_x() as f64,
        0.0,
        m.translate_x() as f64,
        m.skew_y() as f64,
        m.scale_y() as f64,
        0.0,
        m.translate_y() as f64,
        0.0,
        0.0,
        1.0,
        0.0,
        0.0,
        0.0,
        0.0,
        1.0,
    ]
}

/// `m` around the point `[x y z]`.
fn about44(m: &M44, [x, y, z]: [f64; 3]) -> M44 {
    mul44(&translate44(x, y, z), &mul44(m, &translate44(-x, -y, -z)))
}

/// The homography `m` makes of the plane `z = 0`.
fn restrict(m: &M44) -> Matrix {
    Matrix::new_all(
        m[0] as f32,
        m[1] as f32,
        m[3] as f32,
        m[4] as f32,
        m[5] as f32,
        m[7] as f32,
        m[12] as f32,
        m[13] as f32,
        m[15] as f32,
    )
}

/// Where a layer with the box `selrect`, drawn through `transform` (its
/// transform around its middle), takes the points of the page in space:
/// turned `rotate_x` and `rotate_y` degrees about its middle in its own
/// axes, then `z` px towards the viewer.
pub fn model44(selrect: &Rect, transform: &Matrix, rotate_x: f32, rotate_y: f32, z: f32) -> M44 {
    let center = [selrect.center_x() as f64, selrect.center_y() as f64, 0.0];
    let rotation = mul44(&rotate_x44(rotate_x as f64), &rotate_y44(rotate_y as f64));
    let inverse = transform.invert().unwrap_or_default();
    [
        matrix44(transform),
        about44(&rotation, center),
        matrix44(&inverse),
    ]
    .iter()
    .fold(translate44(0.0, 0.0, z as f64), |acc, m| mul44(&acc, m))
}

/// The homography of the page the points of `m` show at, seen from
/// `distance` px with the vanishing point `vp`.
pub fn seen(m: &M44, distance: f32, vp: Point) -> Matrix {
    let camera = about44(
        &perspective44(distance.max(1.0) as f64),
        [vp.x as f64, vp.y as f64, 0.0],
    );
    restrict(&mul44(&camera, m))
}

fn get9(h: &Matrix) -> [f64; 9] {
    let mut v = [0.0f32; 9];
    h.get_9(&mut v);
    v.map(|x| x as f64)
}

/// `point` through the homography `h`, `None` where it reaches the
/// viewer.
pub fn project_point(h: &Matrix, point: Point) -> Option<Point> {
    let m = get9(h);
    let (x, y) = (point.x as f64, point.y as f64);
    let w = m[6] * x + m[7] * y + m[8];
    if w <= MIN_W {
        return None;
    }
    Some(Point::new(
        ((m[0] * x + m[1] * y + m[2]) / w) as f32,
        ((m[3] * x + m[4] * y + m[5]) / w) as f32,
    ))
}

/// The depth factor `visible_polygon` cuts a layer at.
const CLIP_W: f64 = MIN_W * 2.0;

/// The part of the convex polygon `points` that shows through `h`: cut
/// along the line where it comes too near the viewer.
fn visible_polygon(h: &Matrix, points: &[Point]) -> Vec<Point> {
    let m = get9(h);
    let w = |p: &Point| m[6] * p.x as f64 + m[7] * p.y as f64 + m[8] - CLIP_W;
    if points.iter().all(|p| w(p) > 0.0) {
        return points.to_vec();
    }
    let mut out = Vec::with_capacity(points.len() + 1);
    for (i, a) in points.iter().enumerate() {
        let b = &points[(i + 1) % points.len()];
        let (wa, wb) = (w(a), w(b));
        if wa > 0.0 {
            out.push(*a);
        }
        if (wa > 0.0) != (wb > 0.0) {
            let t = (wa / (wa - wb)) as f32;
            out.push(Point::new(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t));
        }
    }
    out
}

/// The box around `rect` as `h` shows it; `None` when none of it shows.
pub fn project_rect(h: &Matrix, rect: &Rect) -> Option<Rect> {
    let corners = [
        Point::new(rect.left, rect.top),
        Point::new(rect.right, rect.top),
        Point::new(rect.right, rect.bottom),
        Point::new(rect.left, rect.bottom),
    ];
    let shown = visible_polygon(h, &corners);
    if shown.is_empty() {
        return None;
    }
    let mut out = Rect::new(f32::MAX, f32::MAX, f32::MIN, f32::MIN);
    for corner in shown {
        let p = project_point(h, corner)?;
        out.left = out.left.min(p.x);
        out.top = out.top.min(p.y);
        out.right = out.right.max(p.x);
        out.bottom = out.bottom.max(p.y);
    }
    Some(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn close(a: Point, b: Point) -> bool {
        (a - b).length() < 0.01
    }

    fn page(rotate_x: f32, rotate_y: f32, z: f32) -> Matrix {
        let selrect = Rect::from_xywh(0.0, 0.0, 100.0, 100.0);
        let m = model44(&selrect, &Matrix::new_identity(), rotate_x, rotate_y, z);
        seen(&m, DEFAULT_PERSPECTIVE, selrect.center())
    }

    #[test]
    fn a_flat_layer_shows_as_it_is() {
        let h = page(0.0, 0.0, 0.0);
        let p = Point::new(10.0, 20.0);
        assert!(close(project_point(&h, p).unwrap(), p));
    }

    #[test]
    fn a_positive_x_tilt_takes_the_top_edge_back() {
        let h = page(30.0, 0.0, 0.0);
        let top = project_rect(&h, &Rect::from_xywh(0.0, 0.0, 100.0, 1.0)).unwrap();
        let bottom = project_rect(&h, &Rect::from_xywh(0.0, 99.0, 100.0, 1.0)).unwrap();
        assert!(top.width() < bottom.width(), "{top:?} {bottom:?}");
    }

    #[test]
    fn a_positive_y_tilt_takes_the_right_edge_back() {
        let h = page(0.0, 30.0, 0.0);
        let left = project_rect(&h, &Rect::from_xywh(0.0, 0.0, 1.0, 100.0)).unwrap();
        let right = project_rect(&h, &Rect::from_xywh(99.0, 0.0, 1.0, 100.0)).unwrap();
        assert!(right.height() < left.height(), "{left:?} {right:?}");
    }

    #[test]
    fn a_layer_nearer_the_viewer_shows_bigger() {
        let rect = Rect::from_xywh(0.0, 0.0, 100.0, 100.0);
        let near = project_rect(&page(0.0, 0.0, 100.0), &rect).unwrap();
        assert!(near.width() > 100.0, "{near:?}");
        assert!(close(near.center(), rect.center()));
    }

    #[test]
    fn the_middle_of_a_tilted_layer_stays() {
        let h = page(40.0, -25.0, 0.0);
        let middle = Point::new(50.0, 50.0);
        assert!(close(project_point(&h, middle).unwrap(), middle));
    }

    #[test]
    fn a_layer_past_the_viewer_does_not_show() {
        let h = page(0.0, 0.0, 2.0 * DEFAULT_PERSPECTIVE);
        assert!(project_rect(&h, &Rect::from_xywh(0.0, 0.0, 100.0, 100.0)).is_none());
    }
}
