;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.layer-bookmarks.data
  "Layer bookmarks: each page keeps the ids of its bookmarked layers.
  Two change types add and remove one, so two people can bookmark at
  once and undo works."
  (:require
   [app.common.schema :as sm]))

(def ^:private schema:bookmark-change
  [:map
   [:page-id ::sm/uuid]
   [:id ::sm/uuid]])

(defn add-bookmark
  "Returns `data` with the layer `id` bookmarked in the page `page-id`."
  [data {:keys [page-id id]}]
  (if (contains? (:pages-index data) page-id)
    (update-in data [:pages-index page-id :exp.layer-bookmarks/bookmarks]
               (fn [ids]
                 (let [ids (or ids [])]
                   (if (some #(= id %) ids) ids (conj ids id)))))
    data))

(defn remove-bookmark
  "Returns `data` without the bookmark of the layer `id` in the page
  `page-id`."
  [data {:keys [page-id id]}]
  (if (contains? (:pages-index data) page-id)
    (update-in data [:pages-index page-id]
               (fn [page]
                 (let [ids (into [] (remove #(= id %)) (:exp.layer-bookmarks/bookmarks page))]
                   (if (empty? ids)
                     (dissoc page :exp.layer-bookmarks/bookmarks)
                     (assoc page :exp.layer-bookmarks/bookmarks ids)))))
    data))

(def contribution
  {:page-attrs   {:exp.layer-bookmarks/bookmarks {:schema [:vector ::sm/uuid]}}
   :change-types {:exp.layer-bookmarks/add-bookmark    {:schema schema:bookmark-change
                                                        :process add-bookmark}
                  :exp.layer-bookmarks/remove-bookmark {:schema schema:bookmark-change
                                                        :process remove-bookmark}}})
