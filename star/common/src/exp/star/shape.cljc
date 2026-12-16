;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.star.shape
  "Versions of `app.common.types.shape` for stars."
  (:require
   [app.common.types.shape.attrs :refer [default-color]]
   [exp.star.data :as data]))

(def ^:private minimal-star-attrs
  {:type :exp.star/star
   :name "Star"
   :fills [{:fill-color default-color
            :fill-opacity 1}]
   :strokes []
   :exp.star/points data/default-points
   :exp.star/ratio data/default-ratio})

(defn get-minimal-shape
  "Version of `get-minimal-shape`, which throws on a type it doesn't
  know: what a new star starts with."
  [{:keys [next]} type]
  (if (= :exp.star/star type)
    minimal-star-attrs
    (next type)))
