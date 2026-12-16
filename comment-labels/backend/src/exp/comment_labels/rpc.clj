;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.comment-labels.rpc
  "Comment labels on the backend: the label core's create-comment-thread
  receives, stored in the experiment's own table, and a command that
  reads a file's labels back."
  (:require
   [app.common.schema :as sm]
   [app.db :as db]
   [app.rpc :as-alias rpc]
   [app.rpc.commands.files :as files]
   [app.rpc.doc :as-alias doc]
   [app.util.services :as sv]))

(def ^:private sql:insert-label
  "INSERT INTO exp_comment_labels.thread_label (thread_id, label) VALUES (?, ?)")

(defn create-comment-thread
  "Core's thread creation, then the thread's label, when the request
  carries one. Runs in core's transaction."
  [{:keys [next]} {:keys [::db/conn] :as cfg} params]
  (let [thread (next cfg params)
        label  (:exp.comment-labels/label params)]
    (if (some? label)
      (do
        (db/exec-one! conn [sql:insert-label (:id thread) (name label)])
        (assoc thread :exp.comment-labels/label label))
      thread)))

(def ^:private sql:get-labels
  "SELECT tl.thread_id, tl.label
     FROM exp_comment_labels.thread_label AS tl
     JOIN comment_thread AS ct ON (ct.id = tl.thread_id)
    WHERE ct.file_id = ?")

(def ^:private schema:comment-labels-get
  [:map {:title "comment-labels-get"}
   [:file-id ::sm/uuid]
   [:share-id {:optional true} [:maybe ::sm/uuid]]])

(sv/defmethod ::comment-labels-get
  "Returns the labels of a file's comment threads, by thread id, for
  whoever can read its comments."
  {::doc/added "kitchen"
   ::sm/params schema:comment-labels-get}
  [cfg {:keys [::rpc/profile-id file-id share-id]}]
  (db/run! cfg (fn [{:keys [::db/conn] :as cfg}]
                 (files/check-comment-permissions! cfg profile-id file-id share-id)
                 (into {}
                       (map (fn [{:keys [thread-id label]}] [thread-id (keyword label)]))
                       (db/exec! conn [sql:get-labels file-id])))))
