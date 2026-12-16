;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.comment-reactions.rpc
  "Comment reactions on the backend: commands that add and remove a
  person's reaction to a comment, and read a file's reactions, kept in
  the experiment's own table. Each checks that the person can comment
  on the file, as core's comment commands do."
  (:require
   [app.common.exceptions :as ex]
   [app.common.schema :as sm]
   [app.db :as db]
   [app.rpc :as-alias rpc]
   [app.rpc.commands.files :as files]
   [app.rpc.doc :as-alias doc]
   [app.util.services :as sv]
   [exp.comment-reactions.emoji :as emoji]))

(def ^:private sql:get-comment-file-id
  "SELECT ct.file_id
     FROM comment AS c
     JOIN comment_thread AS ct ON (ct.id = c.thread_id)
    WHERE c.id = ?")

(defn- get-comment-file-id
  [conn comment-id]
  (or (:file-id (db/exec-one! conn [sql:get-comment-file-id comment-id]))
      (ex/raise :type :not-found
                :code :object-not-found
                :hint "comment not found")))

(defn- check-comment-permissions
  [{:keys [::db/conn] :as cfg} profile-id comment-id share-id]
  (let [file-id (get-comment-file-id conn comment-id)]
    (files/check-comment-permissions! cfg profile-id file-id share-id)))

(def ^:private schema:reaction
  [:map {:title "comment-reaction"}
   [:comment-id ::sm/uuid]
   [:emoji emoji/schema:emoji]
   [:share-id {:optional true} [:maybe ::sm/uuid]]])

(def ^:private sql:add-reaction
  "INSERT INTO exp_comment_reactions.reaction (comment_id, profile_id, emoji)
   VALUES (?, ?, ?)
   ON CONFLICT DO NOTHING")

(sv/defmethod ::comment-reactions-add
  "Adds the person's reaction to a comment; adding it twice keeps one."
  {::doc/added "kitchen"
   ::sm/params schema:reaction
   ::db/transaction true}
  [{:keys [::db/conn] :as cfg} {:keys [::rpc/profile-id comment-id emoji share-id]}]
  (check-comment-permissions cfg profile-id comment-id share-id)
  (db/exec-one! conn [sql:add-reaction comment-id profile-id emoji])
  nil)

(def ^:private sql:remove-reaction
  "DELETE FROM exp_comment_reactions.reaction
    WHERE comment_id = ? AND profile_id = ? AND emoji = ?")

(sv/defmethod ::comment-reactions-remove
  "Removes the person's reaction to a comment, if there is one."
  {::doc/added "kitchen"
   ::sm/params schema:reaction
   ::db/transaction true}
  [{:keys [::db/conn] :as cfg} {:keys [::rpc/profile-id comment-id emoji share-id]}]
  (check-comment-permissions cfg profile-id comment-id share-id)
  (db/exec-one! conn [sql:remove-reaction comment-id profile-id emoji])
  nil)

(def ^:private sql:get-reactions
  "SELECT r.comment_id, r.emoji, r.profile_id
     FROM exp_comment_reactions.reaction AS r
     JOIN comment AS c ON (c.id = r.comment_id)
     JOIN comment_thread AS ct ON (ct.id = c.thread_id)
    WHERE ct.file_id = ?
    ORDER BY r.created_at")

(def ^:private schema:comment-reactions-get
  [:map {:title "comment-reactions-get"}
   [:file-id ::sm/uuid]
   [:share-id {:optional true} [:maybe ::sm/uuid]]])

(sv/defmethod ::comment-reactions-get
  "Returns the reactions to a file's comments: by comment id, each
  emoji with the ids of the people who reacted with it."
  {::doc/added "kitchen"
   ::sm/params schema:comment-reactions-get}
  [cfg {:keys [::rpc/profile-id file-id share-id]}]
  (db/run! cfg (fn [{:keys [::db/conn] :as cfg}]
                 (files/check-comment-permissions! cfg profile-id file-id share-id)
                 (reduce (fn [result {:keys [comment-id emoji profile-id]}]
                           (update-in result [comment-id emoji] (fnil conj #{}) profile-id))
                         {}
                         (db/exec! conn [sql:get-reactions file-id])))))
