;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.notes-list.workspace
  "Notes list: under the layers, the layers of the page that have a
  shape note, with the note. Clicking one selects the layer."
  (:require
   [app.kitchen.runtime :as kitchen]
   [app.main.data.workspace.selection :as dws]
   [app.main.refs :as refs]
   [app.main.store :as st]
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

(def ^:private panel-style
  #js {:display "grid"
       :gap "var(--sp-xs)"
       :maxHeight "30%"
       :overflowY "auto"
       :padding "var(--sp-s) var(--sp-m)"
       :borderTop "1px solid var(--color-background-quaternary)"})

(def ^:private title-style
  #js {:color "var(--color-foreground-primary)"
       :fontSize "var(--font-size-s)"
       :textTransform "uppercase"})

(def ^:private item-style
  #js {:display "grid"
       :gap "var(--sp-xxs)"
       :padding "var(--sp-xs)"
       :borderRadius "var(--sp-xs)"
       :background "none"
       :border "none"
       :textAlign "start"
       :cursor "pointer"
       :color "var(--color-foreground-secondary)"
       :fontSize "var(--font-size-s)"})

(def ^:private name-style
  #js {:color "var(--color-foreground-primary)"})

(mf/defc notes-panel*
  {::mf/private true}
  []
  (let [objects (mf/deref refs/workspace-page-objects)
        notes   (mf/with-memo [objects] (get-notes objects))]
    [:section {:style panel-style :data-testid "exp-notes-list"}
     [:span {:style title-style} (tr "exp.notes-list.title")]
     (if (empty? notes)
       [:span {:style item-style} (tr "exp.notes-list.empty")]
       (for [{:keys [id name note]} notes]
         [:button {:key (str id)
                   :style item-style
                   :on-click #(st/emit! (dws/select-shape id))}
          [:span {:style name-style} name]
          [:span note]]))]))

(mf/defc layers-toolbox*
  "Core's layers, and the notes of the page under them."
  []
  [:*
   [:> kitchen/next*]
   [:> notes-panel*]])
