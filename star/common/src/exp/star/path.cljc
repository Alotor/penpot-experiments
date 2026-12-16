;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.star.path
  "A star turned into a path: for booleans, for flattening, and as its
  fallback when the experiment leaves a file."
  (:require
   [app.common.data :as d]
   [app.common.geom.matrix :as gmt]
   [app.common.geom.point :as gpt]
   [app.common.geom.shapes.common :as gco]
   [app.common.types.path.helpers :as helpers]
   [app.common.types.path.impl :as path.impl]
   [app.common.types.path.segment :as segm]
   [exp.star.data :as data]
   [exp.star.geom :as geom]))

(def ^:private star-attrs
  ;; What a path doesn't keep: the box and the star's own attributes
  [:x :y :width :height :exp.star/points :exp.star/ratio])

(defn get-content
  "Returns the outline of the star `shape` as path content, placed by
  its transform, as core places a rect's."
  [shape]
  (let [[head & tail] (geom/get-outline shape)
        content       (path.impl/from-plain
                       (-> [(helpers/make-move-to head)]
                           (into (map helpers/make-line-to) tail)
                           (conj (helpers/make-line-to head))))
        transform     (cond-> (:transform shape (gmt/matrix))
                        (:flip-x shape) (gmt/scale (gpt/point -1 1))
                        (:flip-y shape) (gmt/scale (gpt/point 1 -1)))]
    (segm/transform-content content
                            (gmt/transform-in (gco/shape->center shape) transform))))

(defn star->path
  "Returns the star `shape` as a path shape with the same outline."
  [shape]
  (-> shape
      (assoc :type :path)
      (assoc :content (get-content shape))
      (d/without-keys star-attrs)))

(defn convert-to-path
  "Version of `app.common.types.path.shape-to-path/convert-to-path`,
  which returns a shape of a type it doesn't know as it is."
  [{:keys [next]} shape objects]
  (if (data/star? shape)
    (star->path shape)
    (next shape objects)))

(defn to-path
  "The star's fallback: a path with the same outline. It doesn't go
  through `convert-to-path`, whose version only runs while the
  experiment is on."
  [shape _objects]
  (star->path shape))
