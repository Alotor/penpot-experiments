;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.comment-labels.events-test
  (:require
   [beicon.v2.core :as rx]
   [cljs.test :as t :include-macros true]
   [exp.comment-labels.events :as events]
   [potok.v2.core :as ptk]))

(def ^:private state
  {:comments-local {:draft {:content "hello"}}})

(t/deftest the-draft-keeps-its-label
  (t/is (= :question
           (-> (ptk/update (events/set-draft-label :question) state)
               (get-in [:comments-local :draft :exp.comment-labels/label])))))

(t/deftest picking-no-label-clears-it
  (let [state (ptk/update (events/set-draft-label :to-do) state)]
    (t/is (= {:content "hello"}
             (get-in (ptk/update (events/set-draft-label nil) state) [:comments-local :draft])))))

(t/deftest a-label-needs-a-draft
  (t/is (= {} (ptk/update (events/set-draft-label :question) {}))))

(t/deftest retrieving-threads-loads-their-labels-too
  (t/async
    done
    (let [core   (ptk/data-event ::core-retrieve)
          event  (events/retrieve-comment-threads {:next (constantly core)} :file-id)
          result (atom [])]
      (rx/subscribe (ptk/watch event {} (rx/empty))
                    #(swap! result conj %)
                    nil
                    (fn []
                      (t/is (= [::core-retrieve ::events/fetch-labels]
                               (map ptk/type @result)))
                      (done))))))
