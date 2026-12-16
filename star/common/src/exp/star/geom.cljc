;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.star.geom
  "The outline of a star, in the coordinates of its box before its
  transform."
  (:require
   [app.common.geom.point :as gpt]
   [app.common.math :as mth]
   [exp.star.data :as data]))

(defn get-outline
  "Returns the corners of the star `shape`, outer and inner in turn,
  from the top one, clockwise."
  [{:keys [x y width height] :as shape}]
  (let [points (data/get-points shape)
        ratio  (data/get-ratio shape)
        rx     (/ width 2)
        ry     (/ height 2)
        cx     (+ x rx)
        cy     (+ y ry)
        step   (/ mth/PI points)]
    (mapv (fn [index]
            (let [angle  (- (* index step) (/ mth/PI 2))
                  factor (if (even? index) 1 ratio)]
              (gpt/point (+ cx (* rx factor (mth/cos angle)))
                         (+ cy (* ry factor (mth/sin angle))))))
          (range (* 2 points)))))
