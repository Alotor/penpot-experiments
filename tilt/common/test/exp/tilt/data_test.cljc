;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.tilt.data-test
  (:require
   [app.common.schema :as sm]
   [clojure.test :as t]
   [exp.tilt.data :as data]))

(t/deftest update-tilt-sets-one-key
  (t/is (= {:rotate-x 30 :rotate-y 0 :z 0} (data/update-tilt nil :rotate-x 30)))
  (t/is (= {:rotate-x 30 :rotate-y -10 :z 0}
           (data/update-tilt {:rotate-x 30 :rotate-y 0 :z 0} :rotate-y -10))))

(t/deftest update-tilt-keeps-the-limits
  (t/is (= data/max-angle (:rotate-x (data/update-tilt nil :rotate-x 500))))
  (t/is (= (- data/max-depth) (:z (data/update-tilt nil :z -99999)))))

(t/deftest a-flat-layer-has-no-tilt
  (t/is (nil? (data/update-tilt {:rotate-x 30 :rotate-y 0 :z 0} :rotate-x 0))))

(t/deftest a-tilt-fits-its-schema
  (t/is (sm/validate data/schema:tilt (data/update-tilt nil :z 120))))

(t/deftest clamp-perspective-keeps-the-nearest-viewer
  (t/is (= data/min-perspective (data/clamp-perspective 10)))
  (t/is (= 800 (data/clamp-perspective 800)))
  (t/is (nil? (data/clamp-perspective 0)))
  (t/is (nil? (data/clamp-perspective nil))))
