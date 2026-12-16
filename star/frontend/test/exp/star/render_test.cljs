;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.star.render-test
  (:require
   [cljs.test :as t]
   [cuerdas.core :as str]
   [exp.star.data :as data]
   [exp.star.render :as render]))

(def ^:private star
  {:type :exp.star/star :x 0 :y 0 :width 100 :height 100
   :exp.star/points 4 :exp.star/ratio 0.5})

(t/deftest the-workspace-hands-a-star-to-the-rect-branch
  (let [given (render/render-shape-content {:next (fn [shape _] shape)} star false)]
    (t/is (= :rect (:type given)))
    (t/is (data/drawn-as-rect? given))))

(t/deftest the-workspace-hands-other-shapes-as-they-are
  (let [rect {:type :rect}]
    (t/is (= rect (render/render-shape-content {:next (fn [shape _] shape)} rect false)))))

(t/deftest a-container-gets-a-star-typed-as-a-rect
  (let [props (#'render/as-rect-props #js {:shape star :frame nil})]
    (t/is (= :rect (:type (unchecked-get props "shape"))))
    (t/is (= "frame" (some #{"frame"} (js/Object.keys props))))))

(t/deftest a-container-gets-other-shapes-as-they-are
  (let [props #js {:shape {:type :circle}}]
    (t/is (identical? props (#'render/as-rect-props props)))))

(t/deftest the-svg-path-follows-the-outline
  (let [path (render/get-path star)]
    (t/is (str/starts-with? path "M50,0L"))
    (t/is (str/ends-with? path "Z"))
    ;; A line to each corner after the first
    (t/is (= 7 (count (re-seq #"L" path))))))
