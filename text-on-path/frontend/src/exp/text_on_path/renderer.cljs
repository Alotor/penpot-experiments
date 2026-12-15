;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.text-on-path.renderer
  "Text on path: what the workspace asks the renderer."
  (:require
   [app.common.render-wasm.api.select :as wselect]
   [app.common.render-wasm.api.text :as text-api]
   [app.common.render-wasm.helpers :as h]
   [app.common.render-wasm.mem :as mem]
   [app.common.render-wasm.wasm :as wasm]
   [app.render-wasm.api :as wasm.api]
   [exp.text-on-path.types :as types]
   [exp.text-on-path.wasm :as exp.wasm]))

(defn get-bounds
  "Bounds of the bent glyphs of text `id`, relative to its selrect
  origin and unrotated. nil when the text is not on a curve."
  [id]
  (when (wasm.api/initialized?)
    (wselect/use-shape id)
    (let [ptr (h/call wasm/internal-module "_exp_text_on_path_get_bounds")]
      (when-not (zero? ptr)
        (let [offset  (mem/->offset-32 ptr)
              heapf32 (mem/get-heap-f32)
              result  {:x (aget heapf32 offset)
                       :y (aget heapf32 (+ offset 1))
                       :width (aget heapf32 (+ offset 2))
                       :height (aget heapf32 (+ offset 3))}]
          (mem/free)
          result)))))

(defn show
  "Shows text `shape` in the renderer on its curve, without committing
  it: while the curve is edited, and to restore it after."
  [shape]
  (when (wasm.api/initialized?)
    (wselect/use-shape (:id shape))
    (wasm.api/set-shape-hidden false)
    (exp.wasm/feed-path (types/get-path shape) shape)
    (text-api/update-layout-for (:id shape))
    (wasm.api/request-render "exp-text-on-path")))
