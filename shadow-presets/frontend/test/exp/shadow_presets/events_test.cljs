;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.shadow-presets.events-test
  (:require
   [app.common.test-helpers.compositions :as ctho]
   [app.common.test-helpers.files :as cthf]
   [app.common.test-helpers.ids-map :as cthi]
   [app.common.uuid :as uuid]
   [app.kitchen.runtime :as kitchen]
   [cljs.test :as t :include-macros true]
   [exp.shadow-presets.data :as data]
   [exp.shadow-presets.events :as events]
   [frontend-tests.helpers.state :as ths]))

(t/use-fixtures :each
  {:before (fn []
             (cthi/reset-idmap!)
             (kitchen/use-experiments {:shadow-presets :default}))
   :after  #(kitchen/use-experiments nil)})

(def ^:private shadow
  {:id (uuid/next)
   :style :drop-shadow
   :offset-x 4
   :offset-y 4
   :blur 8
   :spread 0
   :hidden false
   :color {:color "#000000" :opacity 0.2}})

(defn- get-file-data
  [state]
  (get-in state [:files (:current-file-id state) :data]))

(defn- get-shape
  "Returns the shape `id` of the first page of the open file."
  [state id]
  (let [data (get-file-data state)]
    (get-in data [:pages-index (first (:pages data)) :objects id])))

(t/deftest saving-a-preset-adds-it-to-the-file
  (t/async done
    (let [file  (-> (cthf/sample-file :file)
                    (ctho/add-rect :rect))
          store (ths/setup-store file)
          id    (uuid/next)]
      (ths/run-store
       store done
       [(events/add-preset id "Soft" [shadow])]
       (fn [state]
         (let [preset (data/get-preset (get-file-data state) id)]
           (t/is (= "Soft" (:name preset)))
           (t/is (= [shadow] (:shadow preset)))))))))

(t/deftest using-a-preset-copies-its-shadows-and-links-it
  (t/async done
    (let [file  (-> (cthf/sample-file :file)
                    (ctho/add-rect :rect))
          store (ths/setup-store file)
          id    (uuid/next)
          rect  (cthi/id :rect)]
      (ths/run-store
       store done
       [(events/add-preset id "Soft" [shadow])
        (events/apply-preset #{rect} {:id id :shadow [shadow]} (:id file))]
       (fn [state]
         (let [shape (get-shape state rect)]
           (t/is (= [shadow] (:shadow shape)))
           (t/is (= {:id id :file-id (:id file)} (data/get-ref shape)))))))))

(t/deftest changing-a-preset-syncs-the-shapes-that-use-it
  (t/async done
    (let [file  (-> (cthf/sample-file :file)
                    (ctho/add-rect :rect))
          store (ths/setup-store file)
          id    (uuid/next)
          rect  (cthi/id :rect)
          hard  (assoc shadow :blur 0)]
      (ths/run-store
       store done
       [(events/add-preset id "Soft" [shadow])
        (events/apply-preset #{rect} {:id id :shadow [shadow]} (:id file))
        (events/update-preset id #(assoc % :shadow [hard]))]
       (fn [state]
         (t/is (= [hard] (:shadow (get-shape state rect)))))))))

(t/deftest detaching-keeps-the-shadows
  (t/async done
    (let [file  (-> (cthf/sample-file :file)
                    (ctho/add-rect :rect))
          store (ths/setup-store file)
          id    (uuid/next)
          rect  (cthi/id :rect)]
      (ths/run-store
       store done
       [(events/add-preset id "Soft" [shadow])
        (events/apply-preset #{rect} {:id id :shadow [shadow]} (:id file))
        (events/detach-preset #{rect})]
       (fn [state]
         (let [shape (get-shape state rect)]
           (t/is (= [shadow] (:shadow shape)))
           (t/is (nil? (data/get-ref shape)))))))))
