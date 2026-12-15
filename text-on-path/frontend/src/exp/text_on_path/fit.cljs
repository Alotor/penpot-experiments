;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.text-on-path.fit
  "Text on path: the box of a text on a curve holds its bent glyphs."
  (:require
   [app.common.geom.matrix :as gmt]
   [app.common.geom.rect :as grc]
   [app.common.geom.shapes :as gsh]
   [app.main.data.helpers :as dsh]
   [app.main.data.workspace.shapes :as dwsh]
   [app.render-wasm.api :as wasm.api]
   [beicon.v2.core :as rx]
   [exp.text-on-path.renderer :as renderer]
   [exp.text-on-path.types :as types]
   [potok.v2.core :as ptk]))

(defn- get-text-bounds
  "Bounds of the bent glyphs of text `shape` in shape coordinates, from
  its layout in the renderer."
  [{:keys [id selrect transform] :as shape}]
  (when-let [{:keys [x y width height]} (renderer/get-bounds id)]
    (let [rect (grc/make-rect (+ (:x selrect) x) (+ (:y selrect) y) width height)]
      (if (or (nil? transform) (gmt/unit? transform))
        rect
        (-> (grc/rect->points rect)
            (gsh/transform-points (gsh/shape->center shape) transform)
            (grc/points->rect))))))

(defn fit-box
  "Grow the box of text `id` on a curve to hold its bent glyphs.
  `opts` are forwarded to `update-shapes`."
  ([id]
   (fit-box id nil))
  ([id opts]
   (ptk/reify ::fit-box
     ptk/WatchEvent
     (watch [_ state _]
       (let [shape (get (dsh/lookup-page-objects state) id)]
         (when (and (types/has-text-path? shape) (wasm.api/initialized?))
           (let [bounds (get-text-bounds shape)
                 fitted (types/fit-box shape bounds)]
             (when-not (and (= 0 (:rotation shape))
                            (grc/close-rect? (:selrect shape) (:selrect fitted)))
               (rx/of (dwsh/update-shapes [id]
                                          #(types/fit-box % bounds)
                                          (merge {:ignore-touched true} opts)))))))))))
