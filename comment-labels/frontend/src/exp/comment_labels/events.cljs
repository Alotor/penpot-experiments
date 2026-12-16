;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.comment-labels.events
  "Comment labels: the labels of the file's threads, kept in the state
  under `:exp.comment-labels/labels`, and the overrides of core's
  comment events that load them. Core's `app.main.data.comments` loads
  this namespace, so it can't load that one back."
  (:require
   [app.common.data :as d]
   [app.common.logging :as log]
   [app.main.repo :as rp]
   [beicon.v2.core :as rx]
   [potok.v2.core :as ptk]))

(defn- labels-fetched
  [labels]
  (ptk/reify ::labels-fetched
    ptk/UpdateEvent
    (update [_ state]
      (update state :exp.comment-labels/labels merge labels))))

(defn fetch-labels
  "Loads the labels of the threads of the file `file-id`."
  [file-id]
  (ptk/reify ::fetch-labels
    ptk/WatchEvent
    (watch [_ state _]
      (let [share-id (-> state :viewer-local :share-id)]
        (->> (rp/cmd! :comment-labels-get (d/without-nils {:file-id file-id :share-id share-id}))
             (rx/map labels-fetched)
             (rx/catch (fn [cause]
                         (log/wrn :hint "comment labels: unable to load the labels" :cause cause)
                         (rx/empty))))))))

(defn set-draft-label
  "Sets the label the draft thread is created with, or none."
  [label]
  (ptk/reify ::set-draft-label
    ptk/UpdateEvent
    (update [_ state]
      (d/update-in-when state [:comments-local :draft]
                        (fn [draft]
                          (if (some? label)
                            (assoc draft :exp.comment-labels/label label)
                            (dissoc draft :exp.comment-labels/label)))))))

(defn retrieve-comment-threads
  "Core's retrieval of the file's threads, with their labels."
  [{:keys [next]} file-id]
  (ptk/reify ::retrieve-comment-threads
    ptk/WatchEvent
    (watch [_ _ _]
      (rx/of (next file-id) (fetch-labels file-id)))))

(defn created-thread-on-workspace
  "Core's handling of a thread created in the workspace, then the
  labels again, with the new one."
  [{:keys [next]} thread & args]
  (ptk/reify ::created-thread-on-workspace
    ptk/WatchEvent
    (watch [_ _ _]
      (rx/of (apply next thread args) (fetch-labels (:file-id thread))))))

(defn created-thread-on-viewer
  "Core's handling of a thread created in the viewer, then the labels
  again, with the new one."
  [{:keys [next]} thread]
  (ptk/reify ::created-thread-on-viewer
    ptk/WatchEvent
    (watch [_ _ _]
      (rx/of (next thread) (fetch-labels (:file-id thread))))))
