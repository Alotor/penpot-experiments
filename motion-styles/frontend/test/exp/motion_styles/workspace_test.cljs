;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.motion-styles.workspace-test
  (:require
   [app.common.time :as ct]
   [app.common.uuid :as uuid]
   [app.kitchen.runtime :as kitchen]
   [app.main.ui.workspace.sidebar.assets :as assets]
   [cljs.test :as t]
   [exp.motion-styles.data :as data]
   [exp.motion-styles.workspace :as workspace]))

(def ^:private file-id (uuid/next))
(def ^:private library-id (uuid/next))

(defn- style
  [name]
  {:id (uuid/next) :name name :modified-at (ct/now) :entries [(data/make-entry :fade [])]})

(def ^:private enter (style "Enter"))
(def ^:private brand (style "Brand"))

(def ^:private libraries
  {library-id {:id library-id :name "Library"
               :data {:exp.motion-styles/styles {(:id brand) brand}}}
   file-id    {:id file-id :name "File"
               :data {:exp.motion-styles/styles {(:id enter) enter}}}})

(t/deftest the-open-file-styles-come-first
  (t/is (= ["Enter" "Library / Brand"]
           (mapv :label (workspace/get-options libraries file-id)))))

(t/deftest an-option-finds-its-style-and-file
  (let [option (second (workspace/get-options libraries file-id))]
    (t/is (= [library-id brand] (workspace/find-style libraries (:id option))))))

(t/deftest the-filter-lists-each-experiment-asset-type
  (kitchen/use-experiments {:shadow-presets :default :motion-styles :default})
  (try
    ;; The first experiment in the registry wraps the others, so its
    ;; entry comes last
    (t/is (= ["all" "components" "colors" "typographies" "exp.motion-styles" "exp.shadow-presets"]
             (mapv :id (assets/get-section-options identity))))
    (finally
      (kitchen/use-experiments nil))))
