;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.tilt.data
  "3D tilt: a layer turned about its own X and Y axes and brought
  towards the viewer, by `:exp.tilt/tilt` (`:rotate-x` and `:rotate-y`
  in degrees, `:z` in px), seen with the perspective of its board,
  `:exp.tilt/perspective` in px. Only the wasm renderer draws it; the
  shape's geometry stays flat, so a file without the experiment draws
  the layer flat."
  (:require
   [app.common.math :as mth]
   [app.common.schema :as sm]))

(def max-angle
  "The largest angle, in degrees, either way: at 90 the layer would be
  edge on."
  85)

(def max-depth
  "The furthest a layer comes towards the viewer or goes back, in px."
  5000)

(def min-perspective
  "The nearest the viewer of a board can be, in px."
  50)

(def schema:tilt
  [:map {:title "Tilt"}
   [:rotate-x [::sm/number {:min (- max-angle) :max max-angle}]]
   [:rotate-y [::sm/number {:min (- max-angle) :max max-angle}]]
   [:z [::sm/number {:min (- max-depth) :max max-depth}]]])

(def schema:perspective
  [::sm/number {:min min-perspective :max 100000}])

(def contribution
  {:shape-attrs {:exp.tilt/tilt {:schema schema:tilt
                                 :sync-group :geometry-group}
                 :exp.tilt/perspective {:schema schema:perspective
                                        :sync-group :geometry-group}}})

(def ^:private limits
  {:rotate-x max-angle
   :rotate-y max-angle
   :z max-depth})

(defn update-tilt
  "Returns `tilt` with its `key` (`:rotate-x`, `:rotate-y` or `:z`) set
  to `value`, within its limits, or nil when the layer lies flat."
  [tilt key value]
  (let [limit (get limits key)
        tilt  (assoc (or tilt {:rotate-x 0 :rotate-y 0 :z 0})
                     key (mth/clamp value (- limit) limit))]
    (when-not (every? zero? (vals tilt))
      tilt)))

(defn clamp-perspective
  "Returns `perspective` within the perspectives a board takes, or nil
  for none."
  [perspective]
  (when (and (number? perspective) (pos? perspective))
    (max perspective min-perspective)))
