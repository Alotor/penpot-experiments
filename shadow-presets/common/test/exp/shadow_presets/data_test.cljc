;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.shadow-presets.data-test
  (:require
   [app.common.schema :as sm]
   [app.common.time :as ct]
   [app.common.types.shape.shadow :as ctss]
   [app.common.uuid :as uuid]
   [clojure.test :as t]
   [exp.shadow-presets.data :as data]))

(def ^:private shadow
  {:id (uuid/next)
   :style :drop-shadow
   :offset-x 4
   :offset-y 4
   :blur 8
   :spread 0
   :hidden false
   :color {:color "#000000" :opacity 0.2}})

(def ^:private preset
  {:id (uuid/next)
   :name "Soft"
   :modified-at (ct/now)
   :shadow [shadow]})

(t/deftest a-preset-is-valid
  (t/is (sm/validate data/schema:preset preset)))

(t/deftest every-preset-shadow-is-a-core-shadow
  ;; The preset schema copies core's: what it allows, core must too
  (doseq [preset (sm/generate [:map-of {:gen/min 2 :gen/max 3} :uuid data/schema:preset])
          shadow (:shadow (val preset))]
    (t/is (ctss/valid-shadow? shadow) (pr-str shadow))))

(t/deftest set-adds-and-replaces
  (let [data  (data/set-preset {} {:preset preset})
        data' (data/set-preset data {:preset (assoc preset :name "Hard")})]
    (t/is (= preset (data/get-preset data (:id preset))))
    (t/is (= "Hard" (:name (data/get-preset data' (:id preset)))))))

(t/deftest delete-removes-the-key-with-the-last-one
  (let [data (data/set-preset {} {:preset preset})]
    (t/is (= {} (data/delete-preset data {:id (:id preset)})))))

(t/deftest a-shape-uses-a-preset-and-detaches
  (let [file-id (uuid/next)
        shape   (data/use-preset {:id (uuid/next) :shadow []} preset file-id)]
    (t/is (= [shadow] (:shadow shape)))
    (t/is (= {:id (:id preset) :file-id file-id} (data/get-ref shape)))
    (t/is (= [shadow] (:shadow (data/detach shape))))
    (t/is (nil? (data/get-ref (data/detach shape))))))
