;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.skew.wasm
  "Skew: sends a shape's angles to the renderer, with its transform,
  which the renderer slants again from upright."
  (:require
   [app.common.data.macros :as dm]
   [app.common.geom.matrix :as gmt]
   [app.common.render-wasm.helpers :as h]
   [app.common.render-wasm.wasm :as wasm]))

(defn feed-skew
  "Sends `skew` of `shape` to the renderer's current shape; nil takes
  it away."
  [skew shape]
  (let [transform (or (get shape :transform) (gmt/matrix))]
    (h/call wasm/internal-module "_exp_skew_set_skew"
            (or (:x skew) 0)
            (or (:y skew) 0)
            (dm/get-prop transform :a)
            (dm/get-prop transform :b)
            (dm/get-prop transform :c)
            (dm/get-prop transform :d)
            (dm/get-prop transform :e)
            (dm/get-prop transform :f))))
