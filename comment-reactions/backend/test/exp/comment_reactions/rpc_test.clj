;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.comment-reactions.rpc-test
  (:require
   [app.common.geom.point :as gpt]
   [app.common.uuid :as uuid]
   [app.db :as db]
   [app.rpc :as-alias rpc]
   [backend-tests.helpers :as th]
   [clojure.test :as t]))

(t/use-fixtures :once th/state-init)
(t/use-fixtures :each th/database-reset)

(def ^:private active
  {"x-penpot-experiments" "comment-reactions:default"})

(defn- command
  "Runs a command with the request `headers`."
  ([data] (command data active))
  ([data headers]
   (th/command! (with-meta data {:app.http/request (th/make-dummy-request {:headers headers})}))))

(defn- setup
  "A profile, a file of theirs and a comment on it."
  []
  (let [profile (th/create-profile* 1 {:is-active true})
        file    (th/create-file* 1 {:profile-id (:id profile)
                                    :project-id (:default-project-id profile)})
        thread  (:result (command {::th/type :create-comment-thread
                                   ::rpc/profile-id (:id profile)
                                   :file-id (:id file)
                                   :page-id (get-in file [:data :pages 0])
                                   :position (gpt/point 0)
                                   :content "hello"
                                   :frame-id uuid/zero}))]
    {:profile    profile
     :file       file
     :comment-id (:comment-id thread)}))

(defn- react
  [{:keys [profile comment-id]} type emoji]
  (command {::th/type type
            ::rpc/profile-id (:id profile)
            :comment-id comment-id
            :emoji emoji}))

(defn- get-reactions
  [{:keys [profile file]}]
  (:result (command {::th/type :comment-reactions-get
                     ::rpc/profile-id (:id profile)
                     :file-id (:id file)})))

(t/deftest a-person-reacts-once-per-emoji
  (let [{:keys [profile comment-id] :as ctx} (setup)]
    (t/is (th/success? (react ctx :comment-reactions-add "👍")))
    (t/is (th/success? (react ctx :comment-reactions-add "👍")))
    (t/is (th/success? (react ctx :comment-reactions-add "🎉")))
    (t/is (= {comment-id {"👍" #{(:id profile)} "🎉" #{(:id profile)}}}
             (get-reactions ctx)))))

(t/deftest a-person-takes-their-reaction-back
  (let [{:keys [comment-id] :as ctx} (setup)]
    (react ctx :comment-reactions-add "👍")
    (react ctx :comment-reactions-add "👀")
    (t/is (th/success? (react ctx :comment-reactions-remove "👍")))
    (t/is (= [comment-id] (keys (get-reactions ctx))))
    (t/is (= ["👀"] (keys (get (get-reactions ctx) comment-id))))))

(t/deftest only-the-listed-emoji-are-reactions
  (let [out (react (setup) :comment-reactions-add "🦄")]
    (t/is (= :validation (th/ex-type (:error out))))))

(t/deftest reacting-needs-access-to-the-comment-s-file
  (let [ctx      (setup)
        outsider (th/create-profile* 2 {:is-active true})
        out      (react (assoc ctx :profile outsider) :comment-reactions-add "👍")]
    (t/is (= :not-found (th/ex-type (:error out))))))

(t/deftest reacting-to-a-missing-comment-fails
  (let [out (react (assoc (setup) :comment-id (uuid/next)) :comment-reactions-add "👍")]
    (t/is (= :not-found (th/ex-type (:error out))))))

(t/deftest reactions-need-the-experiment
  (let [{:keys [profile file]} (setup)
        out (command {::th/type :comment-reactions-get
                      ::rpc/profile-id (:id profile)
                      :file-id (:id file)}
                     {})]
    (t/is (= :experiment-not-active (th/ex-code (:error out))))))

(t/deftest deleting-a-comment-deletes-its-reactions
  (let [{:keys [comment-id] :as ctx} (setup)]
    (react ctx :comment-reactions-add "👍")
    (db/delete! th/*pool* :comment {:id comment-id})
    (t/is (= [] (db/exec! th/*pool* ["SELECT * FROM exp_comment_reactions.reaction"])))))
