;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.comment-reactions.events
  "Comment reactions: the reactions to the file's comments, kept in the
  state under `:exp.comment-reactions/reactions` (comment id to emoji to
  the ids of the people who reacted), the events that change them and
  the override of core's comment event that loads them. Core's
  `app.main.data.comments` loads this namespace, so it can't load that
  one back."
  (:require
   [app.common.data :as d]
   [app.common.logging :as log]
   [app.main.repo :as rp]
   [beicon.v2.core :as rx]
   [potok.v2.core :as ptk]))

(defn- reactions-fetched
  [reactions]
  (ptk/reify ::reactions-fetched
    ptk/UpdateEvent
    (update [_ state]
      (assoc state :exp.comment-reactions/reactions reactions))))

(defn- get-share-id
  [state]
  (-> state :viewer-local :share-id))

(defn fetch-reactions
  "Loads the reactions to the comments of the file `file-id`."
  [file-id]
  (ptk/reify ::fetch-reactions
    ptk/WatchEvent
    (watch [_ state _]
      (->> (rp/cmd! :comment-reactions-get (d/without-nils {:file-id file-id
                                                            :share-id (get-share-id state)}))
           (rx/map reactions-fetched)
           (rx/catch (fn [cause]
                       (log/wrn :hint "comment reactions: unable to load the reactions" :cause cause)
                       (rx/empty)))))))

(defn update-reaction
  "Returns `reactions` with the reaction `emoji` of `profile-id` to
  `comment-id` added, or removed when `add?` is false."
  [reactions comment-id emoji profile-id add?]
  (if add?
    (update-in reactions [comment-id emoji] (fnil conj #{}) profile-id)
    (let [reactions (d/update-in-when reactions [comment-id emoji] disj profile-id)]
      (cond-> reactions
        (empty? (get-in reactions [comment-id emoji]))
        (d/dissoc-in [comment-id emoji])))))

(defn toggle-reaction
  "Adds the person's reaction `emoji` to the comment `comment-id`, or
  removes it when they had it. The state changes at once, and goes back
  if the backend refuses."
  [comment-id emoji]
  (ptk/reify ::toggle-reaction
    ptk/UpdateEvent
    (update [_ state]
      (let [profile-id (:profile-id state)
            add?       (not (contains? (get-in state [:exp.comment-reactions/reactions comment-id emoji]) profile-id))]
        (update state :exp.comment-reactions/reactions update-reaction comment-id emoji profile-id add?)))

    ptk/WatchEvent
    (watch [_ state _]
      (let [profile-id (:profile-id state)
            added?     (contains? (get-in state [:exp.comment-reactions/reactions comment-id emoji]) profile-id)
            command    (if added? :comment-reactions-add :comment-reactions-remove)]
        (->> (rp/cmd! command (d/without-nils {:comment-id comment-id
                                               :emoji emoji
                                               :share-id (get-share-id state)}))
             (rx/ignore)
             (rx/catch (fn [cause]
                         (log/wrn :hint "comment reactions: the backend refused the reaction" :cause cause)
                         (rx/of (ptk/data-event ::reaction-refused)
                                (ptk/reify ::undo-reaction
                                  ptk/UpdateEvent
                                  (update [_ state]
                                    (update state :exp.comment-reactions/reactions
                                            update-reaction comment-id emoji profile-id (not added?))))))))))))

(defn retrieve-comment-threads
  "Core's retrieval of the file's threads, with the reactions to their
  comments."
  [{:keys [next]} file-id]
  (ptk/reify ::retrieve-comment-threads
    ptk/WatchEvent
    (watch [_ _ _]
      (rx/of (next file-id) (fetch-reactions file-id)))))
