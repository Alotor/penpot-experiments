;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.layer-bookmarks.workspace
  "Layer bookmarks: under the layers, the page's bookmarked layers, a
  button that bookmarks the selected ones, and one per bookmark that
  removes it. Clicking a bookmark selects its layer."
  (:require
   [app.kitchen.runtime :as kitchen]
   [app.main.data.changes :as dch]
   [app.main.data.workspace.selection :as dws]
   [app.main.refs :as refs]
   [app.main.store :as st]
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

(def ^:private panel-style
  #js {:display "grid"
       :gap "var(--sp-xs)"
       :maxHeight "30%"
       :overflowY "auto"
       :padding "var(--sp-s) var(--sp-m)"
       :borderTop "1px solid var(--color-background-quaternary)"})

(def ^:private header-style
  #js {:display "flex"
       :justifyContent "space-between"
       :alignItems "center"
       :color "var(--color-foreground-primary)"
       :fontSize "var(--font-size-s)"
       :textTransform "uppercase"})

(def ^:private row-style
  #js {:display "flex"
       :justifyContent "space-between"
       :alignItems "center"
       :gap "var(--sp-xs)"})

(def ^:private link-style
  #js {:flex "1"
       :padding "var(--sp-xs)"
       :background "none"
       :border "none"
       :textAlign "start"
       :cursor "pointer"
       :color "var(--color-foreground-primary)"
       :fontSize "var(--font-size-s)"})

(def ^:private small-button-style
  #js {:background "none"
       :border "none"
       :cursor "pointer"
       :color "var(--color-foreground-secondary)"
       :fontSize "var(--font-size-s)"})

(mf/defc bookmarks-panel*
  {::mf/private true}
  []
  (let [page     (mf/deref refs/workspace-page)
        objects  (mf/deref refs/workspace-page-objects)
        selected (mf/deref refs/selected-shapes)
        page-id  (:id page)
        ;; A bookmark of a deleted layer stays until removed, but isn't shown
        ids      (filter #(contains? objects %) (:exp.layer-bookmarks/bookmarks page))]
    [:section {:style panel-style :data-testid "exp-layer-bookmarks"}
     [:div {:style header-style}
      [:span (tr "exp.layer-bookmarks.title")]
      [:button {:style small-button-style
                :disabled (empty? selected)
                :on-click #(st/emit! (add-bookmarks page selected))}
       (tr "exp.layer-bookmarks.add")]]
     (if (empty? ids)
       [:span {:style small-button-style} (tr "exp.layer-bookmarks.empty")]
       (for [id ids]
         [:div {:key (str id) :style row-style}
          [:button {:style link-style
                    :on-click #(st/emit! (dws/select-shape id))}
           (get-in objects [id :name])]
          [:button {:style small-button-style
                    :title (tr "exp.layer-bookmarks.remove")
                    :aria-label (tr "exp.layer-bookmarks.remove")
                    :on-click #(st/emit! (remove-bookmark page-id id))}
           "×"]]))]))

(mf/defc layers-toolbox*
  "Core's layers, and the page's bookmarks under them."
  []
  [:*
   [:> kitchen/next*]
   [:> bookmarks-panel*]])
