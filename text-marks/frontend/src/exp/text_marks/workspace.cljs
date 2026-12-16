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
  (:require-macros [app.main.style :as stl])
  (:require
   [app.common.types.text :as txt]
   [app.kitchen.runtime :as kitchen]
   [app.main.data.workspace.texts :as dwt]
   [app.main.features :as features]
   [app.main.store :as st]
   [app.main.ui.components.title-bar :refer [title-bar*]]
   [app.main.ui.ds.controls.input :refer [input*]]
   [app.main.ui.ds.controls.select :refer [select*]]
   [app.main.ui.ds.foundations.typography :as t]
   [app.main.ui.ds.foundations.typography.text :refer [text*]]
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

(mf/defc selection-controls*
  {::mf/private true}
  []
  (let [options
        (mf/with-memo []
          (into [{:id "none" :label (tr "exp.text-marks.role")}]
                (map (fn [role] {:id role :label (role-label role)}))
                data/roles))

        on-role-change
        (mf/use-fn
         (fn [role]
           (apply-to-selection (set-attr :exp.text-marks/role (when (not= role "none") role)))))

        on-note-key-down
        (mf/use-fn
         (fn [event]
           (when (= "Enter" (.-key event))
             (dom/prevent-default event)
             (apply-to-selection (set-attr :exp.text-marks/note (str/trim (dom/get-target-val event))))
             (dom/set-value! (dom/get-target event) ""))))]
    [:div {:class (stl/css :controls)}
     [:div {:class (stl/css :control)}
      [:> select* {:options options
                   :default-selected "none"
                   :aria-label (tr "exp.text-marks.role")
                   :on-change on-role-change}]]
     [:div {:class (stl/css :control)}
      [:> input* {:max-length data/max-note-length
                  :placeholder (tr "exp.text-marks.note")
                  :aria-label (tr "exp.text-marks.note")
                  :on-key-down on-note-key-down}]]]))

(mf/defc note*
  {::mf/private true}
  [{:keys [children]}]
  [:> text* {:as "p"
             :typography t/body-small
             :class (stl/css :note)}
   children])

(mf/defc marks-section*
  {::mf/private true}
  [{:keys [shape]}]
  (let [marks    (mf/with-memo [shape] (get-marks (:content shape)))
        editor?  (features/active-feature? @st/state "text-editor-wasm/v1")
        editing? (and editor? (= (:id shape) (wasm.api/text-editor-get-active-shape-id)))
        open*    (mf/use-state true)
        open?    (deref open*)
        toggle   (mf/use-fn #(swap! open* not))]
    [:section {:class (stl/css :element-set)
               :aria-label (tr "exp.text-marks.title")
               :data-testid "exp-text-marks"}
     [:div {:class (stl/css :element-title)}
      [:> title-bar* {:collapsable true
                      :collapsed (not open?)
                      :on-collapsed toggle
                      :title (tr "exp.text-marks.title")}]]
     (when open?
       [:div {:class (stl/css :element-set-content)}
        (if (empty? marks)
          [:> note* {} (tr "exp.text-marks.none")]
          [:ul {:class (stl/css :marks)}
           (for [[index {:keys [text role note]}] (map-indexed vector marks)]
             [:li {:key index :class (stl/css :mark)}
              [:span {:class (stl/css :mark-text)} text]
              [:span {:class (stl/css :mark-info)}
               (str/join " · " (remove nil? [(some-> role role-label) note]))]])])
        (cond
          (not editor?)
          [:> note* {} (tr "exp.text-marks.new-editor")]

          editing?
          [:> selection-controls*])])]))

(mf/defc options*
  "Core's options of a text, and its marks."
  [{:keys [shape]}]
  [:*
   [:> kitchen/next*]
   [:> marks-section* {:shape shape}]])
