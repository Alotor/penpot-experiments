;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.skew.data-test
  (:require
   [app.common.schema :as sm]
   [clojure.test :as t]
   [exp.skew.data :as data]))

(t/deftest an-angle-sets-its-axis
  (t/is (= {:x 20 :y 0} (data/update-skew nil :x 20)))
  (t/is (= {:x 20 :y -5} (data/update-skew {:x 20 :y 0} :y -5))))

(t/deftest angles-stay-within-the-limit
  (t/is (= {:x data/max-angle :y 0} (data/update-skew nil :x 200))))

(t/deftest an-upright-shape-has-no-skew
  (t/is (nil? (data/update-skew {:x 20 :y 0} :x 0))))

(t/deftest the-schema-takes-the-skews-update-skew-gives
  (t/is (sm/validate data/schema:skew (data/update-skew nil :y -200))))
