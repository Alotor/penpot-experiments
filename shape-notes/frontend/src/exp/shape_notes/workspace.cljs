;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.shape-notes.workspace
  "Shape notes: a Note section under the options of a selected layer,
  in the design tab."
  (:require
   [app.kitchen.runtime :as kitchen]
   [app.main.data.workspace.shapes :as dwsh]
   [app.main.store :as st]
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

(def ^:private section-style
  #js {:display "grid"
       :gap "var(--sp-xs)"
       :padding "var(--sp-s) var(--sp-m)"
       :borderTop "1px solid var(--color-background-quaternary)"})

(def ^:private title-style
  #js {:color "var(--color-foreground-primary)"
       :fontSize "var(--font-size-s)"
       :textTransform "uppercase"})

(def ^:private textarea-style
  #js {:width "100%"
       :minHeight "64px"
       :resize "vertical"
       :padding "var(--sp-xs) var(--sp-s)"
       :borderRadius "var(--sp-xs)"
       :border "1px solid var(--color-background-quaternary)"
       :background "var(--color-background-tertiary)"
       :color "var(--color-foreground-primary)"
       :fontFamily "inherit"
       :fontSize "var(--font-size-s)"})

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

    [:section {:style section-style :data-testid "exp-shape-notes"}
     [:label {:style title-style :for "exp-shape-notes-text"}
      (tr "exp.shape-notes.title")]
     [:textarea {:id "exp-shape-notes-text"
                 ;; A new layer gets a fresh field
                 :key (str shape-id)
                 :style textarea-style
                 :default-value note
                 :max-length data/max-length
                 :placeholder (tr "exp.shape-notes.placeholder")
                 :on-blur on-blur}]]))

(mf/defc shape-options*
  "Core's options of the selection, and the note of a single layer."
  [{:keys [shapes selected]}]
  [:*
   [:> kitchen/next*]
   (when (= 1 (count selected))
     [:> note-section* {:shape (first shapes)}])])
