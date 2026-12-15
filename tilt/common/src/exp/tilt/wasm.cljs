;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.tilt.wasm
  "3D tilt: sends a layer's tilt and a board's perspective to the
  renderer."
  (:require
   [app.common.render-wasm.helpers :as h]
   [app.common.render-wasm.wasm :as wasm]))

(defn feed-tilt
  "Sends `tilt` to the renderer's current shape; nil takes it away."
  [tilt _shape]
  (h/call wasm/internal-module "_exp_tilt_set_tilt"
          (or (:rotate-x tilt) 0)
          (or (:rotate-y tilt) 0)
          (or (:z tilt) 0)))

(defn feed-perspective
  "Sends `perspective` to the renderer's current board; nil takes it
  away."
  [perspective _shape]
  (h/call wasm/internal-module "_exp_tilt_set_perspective" (or perspective 0)))
