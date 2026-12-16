;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.shape-notes.workspace
  "Shape notes: a Note section under the options of a selected layer,
  in the design tab."
  (:require-macros [app.main.style :as stl])
  (:require
   [app.kitchen.runtime :as kitchen]
   [app.main.data.workspace.shapes :as dwsh]
   [app.main.store :as st]
   [app.main.ui.components.title-bar :refer [title-bar*]]
   [app.util.dom :as dom]
   [app.util.i18n :refer [tr]]
   [cuerdas.core :as str]
   [exp.shape-notes.data :as data]
   [rumext.v2 :as mf]))

(def contribution
  {})

(defn set-note
  "Returns `shape` with the note `text`, or without a note when it is
  blank."
  [shape text]
  (if (str/blank? text)
    (dissoc shape :exp.shape-notes/note)
    (assoc shape :exp.shape-notes/note (str/trim text))))

(mf/defc note-section*
  {::mf/private true}
  [{:keys [shape]}]
  (let [shape-id (:id shape)
        note     (get shape :exp.shape-notes/note "")

        on-blur
        (mf/use-fn
         (mf/deps shape-id note)
         (fn [event]
           (let [text (dom/get-target-val event)]
             (when (not= (str/trim text) note)
               (st/emit! (dwsh/update-shapes [shape-id] #(set-note % text)))))))]

    [:section {:class (stl/css :element-set)
               :aria-label (tr "exp.shape-notes.title")
               :data-testid "exp-shape-notes"}
     [:div {:class (stl/css :element-title)}
      [:> title-bar* {:collapsable false
                      :title (tr "exp.shape-notes.title")
                      :class (stl/css :title)}]]
     [:div {:class (stl/css :element-set-content)}
      [:textarea {:id "exp-shape-notes-text"
                  ;; A new layer gets a fresh field
                  :key (str shape-id)
                  :class (stl/css :textarea)
                  :aria-label (tr "exp.shape-notes.title")
                  :default-value note
                  :max-length data/max-length
                  :placeholder (tr "exp.shape-notes.placeholder")
                  :on-blur on-blur}]]]))

(mf/defc shape-options*
  "Core's options of the selection, and the note of a single layer."
  [{:keys [shapes selected]}]
  [:*
   [:> kitchen/next*]
   (when (= 1 (count selected))
     [:> note-section* {:shape (first shapes)}])])
