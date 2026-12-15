;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.mask-modes.geom
  "Mask modes: an inverted masked group spans all its children, as a
  group that is not masked does. Each version below gives core's
  function the group as one, or its children as its mask.

  A version can't require the namespace of the function it replaces,
  which requires it: these use the geometry under them only."
  (:require
   [app.common.data.macros :as dm]
   [app.common.files.helpers :as cfh]
   [app.common.geom.matrix :as gmt]
   [app.common.geom.rect :as grc]
   [app.common.geom.shapes.common :as gco]
   [app.common.uuid :as uuid]
   [exp.mask-modes.data :as data]))

(defn- unmask
  [shape]
  (cond-> shape
    (data/inverted? shape)
    (dissoc :masked-group)))

(defn- get-children-box
  "A stand-in mask spanning `children`, in the rotation of `group`, as
  `update-group-selrect` sizes a group."
  [group children]
  (let [points       (mapcat :points children)
        points       (if (empty? points) (:points group) points)
        center       (gco/points->center points)
        base-points  (gco/transform-points points center (:transform-inverse group (gmt/matrix)))
        new-points   (-> (grc/points->rect base-points)
                         (grc/rect->points)
                         (gco/transform-points center (:transform group (gmt/matrix))))
        sr-transform (gmt/transform-in (gco/points->center new-points)
                                       (:transform-inverse group (gmt/matrix)))
        selrect      (-> new-points
                         (gco/transform-points sr-transform)
                         (grc/points->rect))]
    {:selrect selrect
     :points  new-points
     :flip-x  false
     :flip-y  false}))

(defn update-mask-selrect
  "Version of `app.common.geom.shapes.transforms/update-mask-selrect`:
  an inverted group takes the box of all its children."
  [{:keys [next]} group children]
  (if (data/inverted? group)
    (next group [(get-children-box group children)])
    (next group children)))

(defn create-bounds
  "Version of `app.common.geom.bounds-map/create-bounds`."
  [{:keys [next]} shape & args]
  (apply next (unmask shape) args))

(defn get-object-bounds
  "Version of `app.common.geom.shapes.bounds/get-object-bounds`."
  [{:keys [next]} objects shape & args]
  (apply next objects (unmask shape) args))

(defn get-clip-parents
  "Version of `app.common.files.indices/get-clip-parents`: the mask of
  an inverted group clips nothing, as what it keeps is out of it."
  [_ objects shape-id]
  (let [parent->clips
        (fn [parent]
          (cond-> []
            (or (and (cfh/frame-shape? parent)
                     (not (:show-content parent))
                     (not= uuid/zero (dm/get-prop parent :id)))
                (cfh/bool-shape? parent))
            (conj parent)

            (and (:masked-group parent)
                 (not (data/inverted? parent)))
            (conj (get objects (->> parent :shapes first)))))]
    (into []
          (comp (map #(get objects %))
                (mapcat parent->clips))
          (cfh/get-parent-ids objects shape-id))))
