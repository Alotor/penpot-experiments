;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.image-only-fills.workspace-test
  (:require
   [app.common.test-helpers.compositions :as ctho]
   [app.common.test-helpers.files :as cthf]
   [app.common.test-helpers.ids-map :as cthi]
   [app.common.uuid :as uuid]
   [app.kitchen.runtime :as kitchen]
   [app.main.data.workspace.undo :as dwu]
   [cljs.test :as t :include-macros true]
   [exp.image-only-fills.data :as data]
   [exp.image-only-fills.workspace :as workspace]
   [frontend-tests.helpers.async :as async]
   [frontend-tests.helpers.state :as ths]
   [frontend-tests.tokens.helpers.state :as tohs]
   [potok.v2.core :as ptk]))

(t/use-fixtures :each
  {:before (fn []
             (cthi/reset-idmap!)
             (kitchen/use-experiments {:image-only-fills :default}))
   :after  #(kitchen/use-experiments nil)})

(def ^:private fills
  [{:fill-color "#ff0000" :fill-opacity 1}
   {:fill-opacity 1
    :fill-image {:id (uuid/next) :width 10 :height 10 :mtype "image/png"}}])

(defn- get-fills
  "The fills of the shape `label` of the first page of the open file."
  [state label]
  (let [data (get-in state [:files (:current-file-id state) :data])]
    (vec (get-in data [:pages-index (first (:pages data)) :objects (cthi/id label) :fills]))))

(defn- sample-file
  []
  (-> (cthf/sample-file :file)
      (ctho/add-rect :rect :fills fills)))

;; Scenario: the checkbox ticked under the colour fill of a rect with an
;; image fill.
;; Proves: the colour fill paints only the image; the image keeps its
;; fill as it was.
(t/deftest ticking-the-box-flags-the-fill
  (t/async done
    (let [store (ths/setup-store (sample-file))]
      (ths/run-store
       store done
       [(workspace/set-image-only [(cthi/id :rect)] 0 true)]
       (fn [state]
         (let [[colour image] (get-fills state :rect)]
           (t/is (data/image-only? colour))
           (t/is (= (second fills) image))))))))

;; Scenario: the box ticked, then undone.
;; Proves: undo takes the flag away, as any change to a fill.
(t/deftest ^:async undo-takes-the-flag-away
  (let [store   (ths/setup-store (sample-file))
        flagged #(data/image-only? (first (get-fills @store :rect)))]
    (ptk/emit! store (tohs/watch-undo-stack))
    (ptk/emit! store (workspace/set-image-only [(cthi/id :rect)] 0 true))
    (await (async/wait-for-store
            store #(and (flagged) (seq (get-in @store [:workspace-undo :items])))
            "flag set"))
    (ptk/emit! store dwu/undo)
    (await (async/wait-for-store store #(not (flagged)) "flag undone"))
    (t/is (= fills (get-fills @store :rect)))))
