;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.shadow-presets.workspace-test
  (:require
   [app.common.time :as ct]
   [app.common.uuid :as uuid]
   [app.kitchen.runtime :as kitchen]
   [app.main.ui.workspace.sidebar.assets :as assets]
   [cljs.test :as t]
   [exp.shadow-presets.workspace :as workspace]))

(def ^:private file-id (uuid/next))
(def ^:private library-id (uuid/next))

(defn- preset
  [name]
  {:id (uuid/next) :name name :modified-at (ct/now) :shadow []})

(def ^:private soft (preset "Soft"))
(def ^:private hard (preset "Hard"))
(def ^:private brand (preset "Brand"))

(def ^:private libraries
  {library-id {:id library-id :name "Library"
               :data {:exp.shadow-presets/presets {(:id brand) brand}}}
   file-id    {:id file-id :name "File"
               :data {:exp.shadow-presets/presets {(:id soft) soft (:id hard) hard}}}})

(t/deftest the-open-file-presets-come-first-by-name
  (t/is (= ["Hard" "Soft" "Library / Brand"]
           (mapv :label (workspace/get-options libraries file-id)))))

(t/deftest an-option-finds-its-preset-and-file
  (let [option (first (workspace/get-options libraries file-id))]
    (t/is (= [file-id hard] (workspace/find-preset libraries (:id option))))))

(t/deftest a-common-reference-needs-every-shape
  (let [ref     {:id (:id soft) :file-id file-id}
        objects {1 {:exp.shadow-presets/ref ref}
                 2 {:exp.shadow-presets/ref ref}
                 3 {}}]
    (t/is (= ref (workspace/get-common-ref objects [1 2])))
    (t/is (nil? (workspace/get-common-ref objects [1 3])))))

(t/deftest the-filter-lists-the-presets-with-the-experiment-on
  (kitchen/use-experiments {:shadow-presets :default})
  (try
    (t/is (= workspace/section-id (:id (last (assets/get-section-options identity)))))
    (finally
      (kitchen/use-experiments nil))))

(t/deftest the-filter-stays-as-core-without-it
  (t/is (= ["all" "components" "colors" "typographies"]
           (mapv :id (assets/get-section-options identity)))))
