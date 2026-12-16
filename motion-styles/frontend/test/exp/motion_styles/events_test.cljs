;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.motion-styles.events-test
  (:require
   [app.common.test-helpers.compositions :as ctho]
   [app.common.test-helpers.files :as cthf]
   [app.common.test-helpers.ids-map :as cthi]
   [app.common.uuid :as uuid]
   [app.kitchen.runtime :as kitchen]
   [cljs.test :as t :include-macros true]
   [exp.motion-styles.data :as data]
   [exp.motion-styles.events :as events]
   [frontend-tests.helpers.state :as ths]))

(t/use-fixtures :each
  {:before (fn []
             (cthi/reset-idmap!)
             (kitchen/use-experiments {:motion-styles :default}))
   :after  #(kitchen/use-experiments nil)})

(defn- get-file-data
  [state]
  (get-in state [:files (:current-file-id state) :data]))

(defn- get-shape
  [state id]
  (let [data (get-file-data state)]
    (get-in data [:pages-index (first (:pages data)) :objects id])))

(t/deftest a-new-style-fades-in
  (t/async done
    (let [store (ths/setup-store (cthf/sample-file :file))
          id    (uuid/next)]
      (ths/run-store
       store done
       [(events/add-style id "Enter")]
       (fn [state]
         (t/is (= [:fade] (mapv :type (:entries (data/get-style (get-file-data state) id))))))))))

(t/deftest a-layer-follows-the-style-it-uses
  (t/async done
    (let [file  (-> (cthf/sample-file :file)
                    (ctho/add-rect :rect))
          store (ths/setup-store file)
          id    (uuid/next)
          rect  (cthi/id :rect)]
      (ths/run-store
       store done
       [(events/add-style id "Enter")
        (events/apply-style #{rect} {:id id :entries [(data/make-entry :fade [])]} (:id file))
        (events/add-entry id :move)]
       (fn [state]
         (let [shape (get-shape state rect)]
           (t/is (= {:id id :file-id (:id file)} (data/get-ref shape)))
           (t/is (= [:fade :move] (mapv :type (:exp.motion-styles/entries shape))))))))))
