;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.comment-reactions.events-test
  (:require
   [cljs.test :as t :include-macros true]
   [exp.comment-reactions.events :as events]
   [potok.v2.core :as ptk]))

(def ^:private comment-id #uuid "00000000-0000-0000-0000-000000000001")
(def ^:private ana #uuid "00000000-0000-0000-0000-00000000000a")
(def ^:private bea #uuid "00000000-0000-0000-0000-00000000000b")

(t/deftest a-reaction-adds-the-person
  (t/is (= {comment-id {"👍" #{ana bea}}}
           (events/update-reaction {comment-id {"👍" #{ana}}} comment-id "👍" bea true))))

(t/deftest removing-the-last-reaction-drops-the-emoji
  (t/is (= {comment-id {"🎉" #{bea}}}
           (events/update-reaction {comment-id {"👍" #{ana} "🎉" #{bea}}} comment-id "👍" ana false))))

(t/deftest toggling-flips-the-person-s-reaction-at-once
  (let [state {:profile-id ana :exp.comment-reactions/reactions {comment-id {"👍" #{ana}}}}]
    (t/is (= {comment-id {"👍" #{ana} "👀" #{ana}}}
             (:exp.comment-reactions/reactions (ptk/update (events/toggle-reaction comment-id "👀") state))))
    (t/is (= {}
             (:exp.comment-reactions/reactions (ptk/update (events/toggle-reaction comment-id "👍") state))))))
