;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.tilt.workspace-test
  (:require
   [app.common.test-helpers.files :as cthf]
   [app.common.test-helpers.shapes :as cths]
   [cljs.test :as t :include-macros true]
   [exp.tilt.workspace :as workspace]
   [frontend-tests.helpers.state :as ths]))

(defn- get-shape
  [state label]
  (cths/get-shape (ths/get-file-from-state state) label))

(t/deftest set-tilt-turns-the-layer
  (t/async
    done
    (let [file  (cths/add-sample-shape (cthf/sample-file :file1) :rect1 :type :rect)
          id    (:id (cths/get-shape file :rect1))
          store (ths/setup-store file)]
      (ths/run-store
       store done [(workspace/set-tilt [id] :rotate-x 30)
                   (workspace/set-tilt [id] :z 40)]
       (fn [state]
         (t/is (= {:rotate-x 30 :rotate-y 0 :z 40}
                  (:exp.tilt/tilt (get-shape state :rect1)))))))))

(t/deftest a-flat-tilt-is-taken-away
  (t/async
    done
    (let [file  (cths/add-sample-shape (cthf/sample-file :file1) :rect1 :type :rect)
          id    (:id (cths/get-shape file :rect1))
          store (ths/setup-store file)]
      (ths/run-store
       store done [(workspace/set-tilt [id] :rotate-y 20)
                   (workspace/set-tilt [id] :rotate-y 0)]
       (fn [state]
         (t/is (not (contains? (get-shape state :rect1) :exp.tilt/tilt))))))))

(t/deftest set-perspective-sets-the-board-viewer
  (t/async
    done
    (let [file  (cths/add-sample-shape (cthf/sample-file :file1) :board1 :type :frame)
          id    (:id (cths/get-shape file :board1))
          store (ths/setup-store file)]
      (ths/run-store
       store done [(workspace/set-perspective [id] 600)]
       (fn [state]
         (t/is (= 600 (:exp.tilt/perspective (get-shape state :board1)))))))))
