;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.star.render
  "Stars in the SVG renderer: the workspace, the viewer, inspect and the
  render page, which thumbnails and exports use.

  Each of them picks what draws a shape with a `case` on its type, and
  keeps the wrappers it picks from in its own namespace, which an
  override can't require. So the versions of the four dispatchers hand
  a star to core's rect branch, typed as a rect, and the version of the
  rect's drawing, which all four share, draws it as a star."
  (:require
   [app.common.geom.shapes :as gsh]
   [app.kitchen.runtime :as kitchen]
   [app.main.ui.shapes.custom-stroke :refer [shape-custom-strokes]]
   [app.util.object :as obj]
   [cuerdas.core :as str]
   [exp.star.data :as data]
   [exp.star.geom :as geom]
   [rumext.v2 :as mf]))

(defn get-path
  "Returns the SVG path of the outline of the star `shape`, before its
  transform."
  [shape]
  (let [[head & tail] (geom/get-outline shape)]
    (str "M" (:x head) "," (:y head)
         (str/join (map #(str "L" (:x %) "," (:y %)) tail))
         "Z")))

(mf/defc star-shape
  {::mf/wrap-props false}
  [props]
  (let [shape (unchecked-get props "shape")
        props (mf/with-memo [shape]
                #js {:d (get-path shape)
                     :transform (gsh/transform-str shape)})]
    [:& shape-custom-strokes {:shape shape}
     [:> :path props]]))

(mf/defc rect-shape
  "Version of `app.main.ui.shapes.rect/rect-shape`: draws a star handed
  to the rect branch."
  {::mf/wrap-props false}
  [props]
  (if (data/drawn-as-rect? (unchecked-get props "shape"))
    [:> star-shape props]
    [:> kitchen/next*]))

(defn- as-rect-props
  "Returns `props` with the star they carry typed as a rect."
  [props]
  (let [shape (unchecked-get props "shape")]
    (if (data/star? shape)
      (obj/merge #js {} props #js {:shape (data/as-rect shape)})
      props)))

(defn- wrap-container
  "Returns a component that renders `container` with a star typed as a
  rect."
  [container]
  (mf/fnc star-container
    {::mf/wrap-props false}
    [props]
    [:> container (as-rect-props props)]))

(defn render-shape-content
  "Version of `app.main.ui.workspace.shapes/render-shape-content`."
  [{:keys [next]} shape thumbnail?]
  (next (cond-> shape (data/star? shape) data/as-rect) thumbnail?))

(defn viewer-shape-container-factory
  "Version of `app.main.ui.viewer.shapes/shape-container-factory`."
  [{:keys [next]} objects all-objects]
  (wrap-container (next objects all-objects)))

(defn inspect-shape-container-factory
  "Version of `app.main.ui.inspect.render/shape-container-factory`."
  [{:keys [next]} objects]
  (wrap-container (next objects)))

(defn shape-wrapper-factory
  "Version of `app.main.render/shape-wrapper-factory`, which thumbnails
  and exports draw with."
  [{:keys [next]} objects]
  (wrap-container (next objects)))
