;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.text-marks.workspace
  "Text marks: under a text's options, the parts of it that have a role
  or a note. While text is selected in the new text editor, a role menu
  and a note field apply to the selection. The old editor isn't
  supported."
  (:require
   [app.common.types.text :as txt]
   [app.kitchen.runtime :as kitchen]
   [app.main.data.workspace.texts :as dwt]
   [app.main.features :as features]
   [app.main.store :as st]
   [app.render-wasm.api :as wasm.api]
   [app.util.dom :as dom]
   [app.util.i18n :refer [tr]]
   [cuerdas.core :as str]
   [exp.text-marks.data :as data]
   [rumext.v2 :as mf]))

(def contribution
  {})

(defn set-attr
  "Returns a function that sets the span attribute `attr` to `value`, or
  removes it when `value` is blank."
  [attr value]
  (fn [span]
    (if (str/blank? value)
      (dissoc span attr)
      (assoc span attr value))))

(defn get-marks
  "Returns the spans of `content` that have a role or a note, as
  `{:text :role :note}` maps, joining neighbors with the same marks."
  [content]
  (->> (txt/node-seq txt/is-text-node? content)
       (map (fn [span]
              {:text (:text span)
               :role (:exp.text-marks/role span)
               :note (:exp.text-marks/note span)}))
       (partition-by (juxt :role :note))
       (keep (fn [[first-span :as spans]]
               (when (or (:role first-span) (:note first-span))
                 (assoc first-span :text (apply str (map :text spans))))))
       (into [])))

(defn- role-label
  [role]
  (case role
    "heading" (tr "exp.text-marks.role.heading")
    "quote"   (tr "exp.text-marks.role.quote")
    "code"    (tr "exp.text-marks.role.code")
    role))

(defn- apply-to-selection
  "Applies `update-span` to the spans selected in the new text editor
  and saves the text."
  [update-span]
  (when-let [{:keys [shape-id content]} (wasm.api/apply-styles-to-selection update-span)]
    (st/emit! (dwt/update-text-shape-content shape-id content))))

(def ^:private section-style
  #js {:display "grid"
       :gap "var(--sp-xs)"
       :padding "var(--sp-s) var(--sp-m)"
       :borderTop "1px solid var(--color-background-quaternary)"
       :color "var(--color-foreground-secondary)"
       :fontSize "var(--font-size-s)"})

(def ^:private title-style
  #js {:color "var(--color-foreground-primary)"
       :textTransform "uppercase"})

(def ^:private text-style
  #js {:color "var(--color-foreground-primary)"})

(def ^:private field-style
  #js {:padding "var(--sp-xxs) var(--sp-xs)"
       :borderRadius "var(--sp-xs)"
       :border "1px solid var(--color-background-quaternary)"
       :background "var(--color-background-tertiary)"
       :color "var(--color-foreground-primary)"
       :fontSize "var(--font-size-s)"})

(mf/defc selection-controls*
  {::mf/private true}
  []
  (let [on-role-change
        (mf/use-fn
         (fn [event]
           (apply-to-selection (set-attr :exp.text-marks/role (dom/get-target-val event)))))

        on-note-key-down
        (mf/use-fn
         (fn [event]
           (when (= "Enter" (.-key event))
             (dom/prevent-default event)
             (apply-to-selection (set-attr :exp.text-marks/note (str/trim (dom/get-target-val event))))
             (dom/set-value! (dom/get-target event) ""))))]
    [:*
     [:select {:style field-style
               :aria-label (tr "exp.text-marks.role")
               :default-value ""
               :on-change on-role-change}
      [:option {:value ""} (tr "exp.text-marks.role")]
      (for [role data/roles]
        [:option {:key role :value role} (role-label role)])]
     [:input {:style field-style
              :max-length data/max-note-length
              :placeholder (tr "exp.text-marks.note")
              :on-key-down on-note-key-down}]]))

(mf/defc marks-section*
  {::mf/private true}
  [{:keys [shape]}]
  (let [marks    (mf/with-memo [shape] (get-marks (:content shape)))
        editor?  (features/active-feature? @st/state "text-editor-wasm/v1")
        editing? (and editor? (= (:id shape) (wasm.api/text-editor-get-active-shape-id)))]
    [:section {:style section-style :data-testid "exp-text-marks"}
     [:span {:style title-style} (tr "exp.text-marks.title")]
     (if (empty? marks)
       [:span (tr "exp.text-marks.none")]
       (for [[index {:keys [text role note]}] (map-indexed vector marks)]
         [:div {:key index}
          [:span {:style text-style} text]
          (when role
            [:span " · " (role-label role)])
          (when note
            [:span " · " note])]))
     (cond
       (not editor?)
       [:span (tr "exp.text-marks.new-editor")]

       editing?
       [:> selection-controls*])]))

(mf/defc options*
  "Core's options of a text, and its marks."
  [{:keys [shape]}]
  [:*
   [:> kitchen/next*]
   [:> marks-section* {:shape shape}]])
