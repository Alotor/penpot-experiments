;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.image-only-fills.data
  "Fill only the image: a colour or gradient fill with
  `:exp.image-only-fills/image-only` paints only where the layer's
  image fills are visible, by their alpha. Without it the fill paints
  the whole layer, core's way. The renderer reads the attribute from
  bit 0 of the fill's flags byte.")

(def attr :exp.image-only-fills/image-only)

(def contribution
  {:fill-attrs {attr {:schema :boolean
                      :fill-bit 0}}})

(defn image-fill?
  [fill]
  (contains? fill :fill-image))

(defn paint-fill?
  "Whether `fill` is a colour or a gradient: a fill that can paint only
  the image."
  [fill]
  (or (contains? fill :fill-color)
      (contains? fill :fill-color-gradient)))

(defn has-image-fill?
  "Whether `fills` hold an image fill, the mask of an image-only fill."
  [fills]
  (and (sequential? fills)
       (boolean (some image-fill? fills))))

(defn image-only?
  [fill]
  (true? (get fill attr)))
