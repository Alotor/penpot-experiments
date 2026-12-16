;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.notes-list.workspace
  "Notes list: under the layers, the layers of the page that have a
  shape note, with the note. Clicking one selects the layer."
  (:require-macros [app.main.style :as stl])
  (:require
   [app.kitchen.runtime :as kitchen]
   [app.main.data.workspace.selection :as dws]
   [app.main.refs :as refs]
   [app.main.store :as st]
   [app.main.ui.components.title-bar :refer [title-bar*]]
   [app.util.i18n :refer [tr]]
   [rumext.v2 :as mf]))

(def contribution
  {})

(defn get-notes
  "Returns the shapes of `objects` that have a note, as `{:id :name
  :note}` maps sorted by name."
  [objects]
  (->> (vals objects)
       (keep (fn [shape]
               (when-let [note (:exp.shape-notes/note shape)]
                 {:id (:id shape) :name (:name shape) :note note})))
       (sort-by (juxt :name :id))))

(mf/defc notes-panel*
  {::mf/private true}
  []
  (let [objects (mf/deref refs/workspace-page-objects)
        notes   (mf/with-memo [objects] (get-notes objects))]
    [:section {:class (stl/css :panel)
               :aria-label (tr "exp.notes-list.title")
               :data-testid "exp-notes-list"}
     [:div {:class (stl/css :bar)}
      [:> title-bar* {:collapsable false
                      :class (stl/css :bar-title)
                      :title (tr "exp.notes-list.title")}]]
     (if (empty? notes)
       [:p {:class (stl/css :empty)} (tr "exp.notes-list.empty")]
       [:ul {:class (stl/css :list)}
        (for [{:keys [id name note]} notes]
          [:li {:key (str id) :class (stl/css :row)}
           [:button {:class (stl/css :link)
                     :on-click #(st/emit! (dws/select-shape id))}
            [:span {:class (stl/css :ellipsis)} name]
            [:span {:class (stl/css :ellipsis :secondary)} note]]])])]))

(mf/defc layers-toolbox*
  "Core's layers, and the notes of the page under them."
  []
  [:*
   [:> kitchen/next*]
   [:> notes-panel*]])
