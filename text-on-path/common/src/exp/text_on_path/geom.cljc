;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.text-on-path.geom
  "Text on path: the curve of a text moves and turns with it."
  (:require
   [app.common.data :as d]
   [app.common.geom.point :as gpt]
   [app.common.types.path :as path]))

(defn move
  "Version of core's `move`: the curve of a text moves with it."
  [{:keys [next]} shape point]
  (let [result (next shape point)]
    (if (some? (get result :exp.text-on-path/path))
      (let [mvec (gpt/point (d/check-num (:x point) 0)
                            (d/check-num (:y point) 0))]
        (update-in result [:exp.text-on-path/path :content] path/move-content mvec))
      result)))

(defn apply-transform
  "Version of core's `apply-transform`: the curve of a text takes the
  transform the text takes. A transform core skips, as it would leave
  the text with an invalid geometry, leaves the curve as well."
  [{:keys [next]} shape transform-mtx]
  (let [result (next shape transform-mtx)]
    (if (and (some? transform-mtx)
             (not (identical? result shape))
             (some? (get result :exp.text-on-path/path)))
      (update-in result [:exp.text-on-path/path :content] path/transform-content transform-mtx)
      result)))
