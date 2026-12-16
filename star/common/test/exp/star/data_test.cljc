;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.star.data-test
  (:require
   [app.common.geom.point :as gpt]
   [app.common.kitchen.runtime :as rt]
   [app.common.math :as mth]
   [app.common.types.path :as path]
   [app.common.types.shape :as cts]
   [app.common.uuid :as uuid]
   [clojure.test :as t]
   [exp.star.geom :as geom]
   [exp.star.path :as star.path]))

(t/use-fixtures :each
  (fn [f]
    (binding [rt/*active* {:star :default}]
      (f))))

(defn- make-star
  [attrs]
  (cts/setup-shape (merge {:type :exp.star/star :x 0 :y 0 :width 100 :height 100
                           :id (uuid/next) :parent-id uuid/zero :frame-id uuid/zero}
                          attrs)))

(defn- close?
  [a b]
  (and (mth/close? (:x a) (:x b)) (mth/close? (:y a) (:y b))))

(t/deftest a-new-star-is-a-valid-shape
  (let [star (make-star {})]
    (t/is (= :exp.star/star (:type star)))
    (t/is (= 5 (:exp.star/points star)))
    (t/is (cts/valid-shape? star))))

(t/deftest a-star-with-too-few-points-is-not-valid
  (t/is (not (cts/valid-shape? (make-star {:exp.star/points 2})))))

(t/deftest the-outline-alternates-outer-and-inner-corners-from-the-top
  (let [outline (geom/get-outline (make-star {:exp.star/points 4 :exp.star/ratio 0.5}))]
    (t/is (= 8 (count outline)))
    (t/is (close? (gpt/point 50 0) (first outline)))
    (t/is (close? (gpt/point 50 100) (nth outline 4)))
    ;; The inner corner between the top and right points
    (t/is (close? (gpt/point (+ 50 (* 25 (mth/cos (/ mth/PI -4))))
                             (+ 50 (* 25 (mth/sin (/ mth/PI -4)))))
                  (nth outline 1)))))

(t/deftest a-star-turns-into-a-path-with-its-outline
  (let [star  (make-star {:exp.star/points 5})
        shape (path/convert-to-path star {})]
    (t/is (= :path (:type shape)))
    ;; A move to the top corner, a line to each other corner and back
    (t/is (= 11 (count (vec (:content shape)))))
    (t/is (not (contains? shape :exp.star/points)))
    (t/is (cts/valid-shape? shape))))

(t/deftest the-fallback-keeps-the-outline-without-the-experiment-on
  (let [star  (make-star {:exp.star/points 3})
        shape (star.path/to-path star {})]
    (t/is (= :path (:type shape)))
    (t/is (= (:id star) (:id shape)))
    (t/is (= 7 (count (vec (:content shape)))))))
