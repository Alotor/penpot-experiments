;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.star.data
  "Star primitive: a shape type of its own, `:exp.star/star`, with box
  geometry like a rect. The star fills its box: its outer points touch
  the box's edges. `:exp.star/points` is how many points it has, and
  `:exp.star/ratio` the radius of its inner corners as a share of the
  outer one."
  (:require
   [app.common.math :as mth]
   [app.common.schema :as sm]))

(def min-points 3)
(def max-points 30)
(def default-points 5)

(def min-ratio 0.05)
(def max-ratio 1)
(def default-ratio 0.5)

(def ^:private schema:points
  [::sm/int {:min min-points :max max-points}])

(def ^:private schema:ratio
  [::sm/number {:min min-ratio :max max-ratio}])

(def contribution
  {:shape-types {:exp.star/star {:schema [:map {:title "StarAttrs"}
                                          [:exp.star/points schema:points]
                                          [:exp.star/ratio schema:ratio]]
                                 ;; A star edits and rotates as a rect, without
                                 ;; its corner radius
                                 :editable-attrs (fn [editable]
                                                   (disj (:rect editable) :r1 :r2 :r3 :r4))
                                 :read-mode (fn [read-mode] (:rect read-mode))}}
   :shape-attrs {:exp.star/points {:schema schema:points
                                   :sync-group :geometry-group}
                 :exp.star/ratio {:schema schema:ratio
                                  :sync-group :geometry-group}}})

(defn star?
  [shape]
  (= :exp.star/star (:type shape)))

(defn get-points
  [shape]
  (get shape :exp.star/points default-points))

(defn get-ratio
  [shape]
  (get shape :exp.star/ratio default-ratio))

(defn set-attr
  "Sets the star attribute `attr` of `shape` to `value`, kept within its
  bounds: points are whole."
  [shape attr value]
  (case attr
    :exp.star/points (assoc shape attr (-> (mth/round value) (max min-points) (min max-points)))
    :exp.star/ratio  (assoc shape attr (-> value (max min-ratio) (min max-ratio)))))

(defn as-rect
  "Returns the star `shape` typed as a rect, for core's code that picks
  what to draw by type and keeps what draws a rect in the namespace an
  override can't require. `:exp.star/as-rect` tells the rect's drawing
  that it is a star."
  [shape]
  (-> shape
      (assoc :type :rect)
      (assoc :exp.star/as-rect true)))

(defn drawn-as-rect?
  [shape]
  (true? (:exp.star/as-rect shape)))
