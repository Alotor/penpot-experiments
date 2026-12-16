;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.star.wasm
  "Stars in the renderer: their type and their data."
  (:require
   [app.common.render-wasm.helpers :as h]
   [app.common.render-wasm.wasm :as wasm]
   [exp.star.data :as data]))

(def ^:private shared-key
  ;; The star's key in the renderer's shape types: Kitchen names it after
  ;; the type, in kebab case
  "exp-star-star")

(defn translate-shape-type
  "Version of `app.common.render-wasm.serializers/translate-shape-type`,
  which looks a type up by its name alone and gives a rect for one it
  doesn't find."
  [{:keys [next]} type]
  (if (= :exp.star/star type)
    (unchecked-get (unchecked-get wasm/serializers "shape-type") shared-key)
    (next type)))

(defn feed-star
  "Sends the points and the inner ratio of the star `shape` to the
  renderer's current shape. Both attributes feed it, with both values."
  [_value shape]
  (h/call wasm/internal-module "_exp_star_set_star"
          (data/get-points shape)
          (data/get-ratio shape)))
