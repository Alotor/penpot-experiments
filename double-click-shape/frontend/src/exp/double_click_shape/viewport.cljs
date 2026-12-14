;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.double-click-shape.viewport
  "Double click to create the last shape: a double click on empty
  space (the canvas, or a board's empty area) creates a shape with the
  last box tool used, centered on the cursor; a rectangle when nothing
  was drawn yet. Variant `default-size` makes it 100 by 100, as a
  single click with the tool would; `last-size` reuses the size last
  drawn."
  (:require
   [app.common.files.helpers :as cfh]
   [app.common.types.shape.layout :as ctl]
   [app.main.data.helpers :as dsh]
   [app.main.data.workspace.shapes :as dwsh]
   [app.main.store :as st]
   [app.main.streams :as ms]
   [exp.double-click-shape.drawing :as drawing]))

(def contribution
  {})

(def ^:private default-size 100)

(def ^:private first-shape
  {:type :rect :width default-size :height default-size})

(defn- get-size
  [variant {:keys [width height]}]
  (if (= variant :last-size)
    [width height]
    [default-size default-size]))

(defn- empty-space?
  "True when the cursor is over nothing, or only over the empty area of
  one board. Core handles the rest: shapes, nested boards and grid
  layouts."
  [hover hover-ids]
  (let [objects (dsh/lookup-page-objects @st/state)
        ids     @hover-ids]
    (and (nil? @hover)
         (<= (count ids) 1)
         (every? (fn [id]
                   (and (cfh/frame-shape? (get objects id))
                        (not (ctl/grid-layout? objects id))))
                 ids))))

(defn- create-shape
  [variant last-shape point]
  (let [[width height] (get-size variant last-shape)]
    (st/emit! (dwsh/create-and-add-shape (:type last-shape)
                                         (:x point)
                                         (:y point)
                                         {:x      (- (:x point) (/ width 2))
                                          :y      (- (:y point) (/ height 2))
                                          :width  width
                                          :height height}))))

;; Core's version calls a React hook, so this one calls `next` on every
;; render, as core's caller expects, and adds no hook of its own. The
;; wrapper is cached by core's handler, which only changes when its
;; dependencies do.
(def ^:private handlers
  (js/WeakMap.))

(defn- wrap-handler
  [core-handler variant hover hover-ids drawing-path? edition drawing-tool z? read-only?]
  (fn [event]
    (let [last-shape (or (drawing/get-last-shape @st/state) first-shape)
          point      @ms/mouse-position]
      (if (and (some? point)
               (empty-space? hover hover-ids)
               (nil? edition)
               (nil? drawing-tool)
               (not drawing-path?)
               (not @z?)
               (not read-only?))
        (create-shape variant last-shape point)
        (core-handler event)))))

(defn on-double-click
  [{:keys [next variant]} hover hover-ids selected hover-top-frame-id drawing-path? objects edition drawing-tool z? read-only?]
  (let [core-handler (next hover hover-ids selected hover-top-frame-id drawing-path? objects edition drawing-tool z? read-only?)
        cached       (.get handlers core-handler)]
    (if (= variant (:variant cached))
      (:handler cached)
      (let [handler (wrap-handler core-handler variant hover hover-ids drawing-path? edition drawing-tool z? read-only?)]
        (.set handlers core-handler {:variant variant :handler handler})
        handler))))
