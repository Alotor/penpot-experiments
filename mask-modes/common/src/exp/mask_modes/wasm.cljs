;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.mask-modes.wasm
  "Mask modes: sends a group's mode to the renderer."
  (:require
   [app.common.render-wasm.helpers :as h]
   [app.common.render-wasm.wasm :as wasm]))

(defn get-mode-value
  "The value of `mode` the renderer takes: 0 for core's way."
  [mode]
  (case mode
    :alpha-inverted 1
    :luma 2
    :luma-inverted 3
    0))

(defn feed-mode
  "Sends `mode` to the renderer's current shape; nil takes it away."
  [mode _shape]
  (h/call wasm/internal-module "_exp_mask_modes_set_mode" (get-mode-value mode)))
