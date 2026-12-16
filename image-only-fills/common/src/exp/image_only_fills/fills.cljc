;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.image-only-fills.fills
  "Changes to the fills of a layer. Apart from the data namespace,
  which core's fill schema reads, so it can't require core's fills."
  (:require
   [app.common.types.fills :as types.fills]
   [exp.image-only-fills.data :as data]))

(defn set-image-only
  "Returns `shape` with its fill at `index` painting only the image, or
  the whole layer when `image-only?` is false. A fill that is no
  colour or gradient, or an index out of the fills, leaves `shape` as
  it was."
  [shape index image-only?]
  (let [fill (nth (:fills shape) index nil)]
    (if (data/paint-fill? fill)
      (update shape :fills types.fills/update
              update index #(if image-only?
                              (assoc % data/attr true)
                              (dissoc % data/attr)))
      shape)))
