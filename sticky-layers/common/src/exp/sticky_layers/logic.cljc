;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.sticky-layers.logic
  "Sticky layers in the viewer: which layers of a board stick, the
  objects each render draws, and how far a sticky layer moves for a
  given scroll."
  (:require
   [app.common.files.helpers :as cfh]
   [app.common.math :as mth]))

(defn sticky?
  [shape]
  (contains? #{:top :bottom} (:exp.sticky-layers/edge shape)))

(defn get-sticky-ids
  "Returns the ids of the layers of the board `frame-id` of `objects`
  that stick: with an edge, not fixed when scrolling, not hidden, and
  without a sticky layer around them (that one carries them)."
  [objects frame-id]
  (into []
        (filter (fn [id]
                  (let [shape   (get objects id)
                        parents (cfh/get-parent-ids objects id)]
                    (and (sticky? shape)
                         (not (:fixed-scroll shape))
                         (not (:hidden shape))
                         (some #{frame-id} parents)
                         (not-any? #(sticky? (get objects %)) parents)))))
        (cfh/get-children-ids objects frame-id)))

(defn hide-layers
  "Returns `objects` with the layers `ids` hidden."
  [objects ids]
  (reduce #(assoc-in %1 [%2 :hidden] true) objects ids))

(defn- without-paint
  [shape]
  (assoc shape :fills [] :strokes [] :shadow [] :blur nil))

(defn get-layer-objects
  "Returns `objects` with only the layer `id` drawn: its descendants as
  they are, the layers around it without fills, strokes, shadows or
  blur, and every other layer hidden."
  [objects id]
  (let [shown     (into #{id} (cfh/get-children-ids objects id))
        ancestors (set (cfh/get-parent-ids objects id))]
    (reduce-kv (fn [result shape-id shape]
                 (cond
                   (contains? shown shape-id)     result
                   (contains? ancestors shape-id) (assoc result shape-id (without-paint shape))
                   :else                          (assoc result shape-id (assoc shape :hidden true))))
               objects
               objects)))

(defn get-shift
  "Returns how far, px on screen, a sticky layer moves down (positive)
  or up (negative). `layer-top` and `layer-bottom` are where it would
  be, `board-top` and `board-bottom` where its board is, and
  `view-top` and `view-bottom` the part of the screen that scrolls, all
  in px on screen; `offset` is its gap to the edge, in px on screen.
  It never leaves its board."
  [{:keys [edge offset layer-top layer-bottom board-top board-bottom view-top view-bottom]}]
  (case edge
    :top    (mth/clamp (- (+ view-top offset) layer-top)
                       0
                       (max 0 (- board-bottom layer-bottom)))
    :bottom (mth/clamp (- (- view-bottom offset) layer-bottom)
                       (min 0 (- board-top layer-top))
                       0)
    0))
