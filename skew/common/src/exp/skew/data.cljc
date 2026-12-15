;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.skew.data
  "Skew: a shape slanted along each axis by `:exp.skew/skew`, its angles
  in degrees. Only the wasm renderer draws it; the shape's transform
  stays as it was, so a file without the experiment draws the shape
  upright."
  (:require
   [app.common.math :as mth]
   [app.common.schema :as sm]))

(def max-angle
  "The largest angle, in degrees, either way: at 90 the shape would be
  flat."
  80)

(def skewable-types
  "The shape types skew applies to."
  #{:rect :circle :frame :image})

(def schema:skew
  [:map {:title "Skew"}
   [:x [::sm/number {:min (- max-angle) :max max-angle}]]
   [:y [::sm/number {:min (- max-angle) :max max-angle}]]])

(def contribution
  {:shape-attrs {:exp.skew/skew {:schema schema:skew
                                 :sync-group :geometry-group}}})

(defn clamp-angle
  "Returns `angle` within the angles skew takes."
  [angle]
  (mth/clamp angle (- max-angle) max-angle))

(defn update-skew
  "Returns `skew` with its `axis` (`:x` or `:y`) set to `angle`, or nil
  when both angles are 0: an upright shape has no skew."
  [skew axis angle]
  (let [skew (assoc (or skew {:x 0 :y 0}) axis (clamp-angle angle))]
    (when-not (and (zero? (:x skew)) (zero? (:y skew)))
      skew)))
