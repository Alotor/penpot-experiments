;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.layer-bookmarks.workspace
  "Layer bookmarks: under the layers, the page's bookmarked layers, a
  button that bookmarks the selected ones, and one per bookmark that
  removes it. Clicking a bookmark selects its layer."
  (:require-macros [app.main.style :as stl])
  (:require
   [app.kitchen.runtime :as kitchen]
   [app.main.data.changes :as dch]
   [app.main.data.workspace.selection :as dws]
   [app.main.refs :as refs]
   [app.main.store :as st]
   [app.main.ui.components.title-bar :refer [title-bar*]]
   [app.main.ui.ds.buttons.icon-button :refer [icon-button*]]
   [app.main.ui.ds.foundations.assets.icon :as i]
   [app.util.i18n :refer [tr]]
   [rumext.v2 :as mf]))

(def contribution
  {})

(defn- bookmark-changes
  [type page-id ids]
  (mapv (fn [id] {:type type :page-id page-id :id id}) ids))

(defn add-bookmarks
  "Bookmarks the layers `ids` of the page `page`, leaving out those it
  has bookmarked already, so undo doesn't remove them."
  [page ids]
  (let [ids (remove (set (:exp.layer-bookmarks/bookmarks page)) ids)]
    (dch/commit-changes
     {:origin ::add-bookmarks
      :redo-changes (bookmark-changes :exp.layer-bookmarks/add-bookmark (:id page) ids)
      :undo-changes (bookmark-changes :exp.layer-bookmarks/remove-bookmark (:id page) ids)})))

(defn remove-bookmark
  "Removes the bookmark of the layer `id` of the page `page-id`."
  [page-id id]
  (dch/commit-changes
   {:origin ::remove-bookmark
    :redo-changes (bookmark-changes :exp.layer-bookmarks/remove-bookmark page-id [id])
    :undo-changes (bookmark-changes :exp.layer-bookmarks/add-bookmark page-id [id])}))

(mf/defc bookmarks-panel*
  {::mf/private true}
  []
  (let [page     (mf/deref refs/workspace-page)
        objects  (mf/deref refs/workspace-page-objects)
        selected (mf/deref refs/selected-shapes)
        page-id  (:id page)
        ;; A bookmark of a deleted layer stays until removed, but isn't shown
        ids      (filter #(contains? objects %) (:exp.layer-bookmarks/bookmarks page))]
    [:section {:class (stl/css :panel)
               :aria-label (tr "exp.layer-bookmarks.title")
               :data-testid "exp-layer-bookmarks"}
     [:div {:class (stl/css :bar)}
      [:> title-bar* {:collapsable false
                      :class (stl/css :bar-title)
                      :title (tr "exp.layer-bookmarks.title")}
       [:> icon-button* {:variant "ghost"
                         :aria-label (tr "exp.layer-bookmarks.add")
                         :disabled (empty? selected)
                         :on-click #(st/emit! (add-bookmarks page selected))
                         :icon i/add}]]]
     (if (empty? ids)
       [:p {:class (stl/css :empty)} (tr "exp.layer-bookmarks.empty")]
       [:ul {:class (stl/css :list)}
        (for [id ids]
          [:li {:key (str id) :class (stl/css :row)}
           [:button {:class (stl/css :link)
                     :on-click #(st/emit! (dws/select-shape id))}
            [:span {:class (stl/css :ellipsis)} (get-in objects [id :name])]]
           [:> icon-button* {:variant "ghost"
                             :aria-label (tr "exp.layer-bookmarks.remove")
                             :on-click #(st/emit! (remove-bookmark page-id id))
                             :icon i/remove}]])])]))

(mf/defc layers-toolbox*
  "Core's layers, and the page's bookmarks under them."
  []
  [:*
   [:> kitchen/next*]
   [:> bookmarks-panel*]])
