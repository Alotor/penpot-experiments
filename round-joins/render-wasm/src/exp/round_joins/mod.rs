//! Round joins: the corners of strokes drawn rounded (variant 0) or
//! bevelled (variant 1). A join an SVG sets on its own shape wins.

use skia_safe::{self as skia, Rect};

use crate::shapes::{Stroke, StrokeLineJoin, SvgAttrs};

const BEVEL: u8 = 1;

type ToPaint = fn(&Stroke, &Rect, Option<&SvgAttrs>, bool) -> skia::Paint;

fn has_own_join(svg_attrs: Option<&SvgAttrs>) -> bool {
    svg_attrs.is_some_and(|attrs| attrs.stroke_linejoin != StrokeLineJoin::Miter)
}

/// Version of `Stroke::to_paint`: the paint core gives, with the join
/// of the variant.
pub fn to_paint(
    stroke: &Stroke,
    rect: &Rect,
    svg_attrs: Option<&SvgAttrs>,
    antialias: bool,
    next: ToPaint,
    variant: u8,
) -> skia::Paint {
    let mut paint = next(stroke, rect, svg_attrs, antialias);
    if !has_own_join(svg_attrs) {
        paint.set_stroke_join(if variant == BEVEL {
            skia::paint::Join::Bevel
        } else {
            skia::paint::Join::Round
        });
    }
    paint
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::shapes::StrokeStyle;

    fn core(
        stroke: &Stroke,
        rect: &Rect,
        svg_attrs: Option<&SvgAttrs>,
        antialias: bool,
    ) -> skia::Paint {
        stroke.to_paint(rect, svg_attrs, antialias)
    }

    fn paint(svg_attrs: Option<&SvgAttrs>, variant: u8) -> skia::Paint {
        let stroke = Stroke::new_center_stroke(2.0, StrokeStyle::Solid, None, None, None, None);
        to_paint(
            &stroke,
            &Rect::from_wh(10.0, 10.0),
            svg_attrs,
            true,
            core,
            variant,
        )
    }

    #[test]
    fn the_first_variant_rounds_the_joins() {
        assert_eq!(skia::paint::Join::Round, paint(None, 0).stroke_join());
    }

    #[test]
    fn the_second_variant_bevels_the_joins() {
        assert_eq!(skia::paint::Join::Bevel, paint(None, BEVEL).stroke_join());
    }

    #[test]
    fn an_svg_join_wins() {
        let attrs = SvgAttrs {
            stroke_linejoin: StrokeLineJoin::Bevel,
            ..SvgAttrs::default()
        };
        assert_eq!(
            skia::paint::Join::Bevel,
            paint(Some(&attrs), 0).stroke_join()
        );
    }
}
