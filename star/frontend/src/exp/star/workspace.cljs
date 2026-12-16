;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.star.workspace
  "The options of a star: its own fields, then a rectangle's."
  (:require
   [app.common.data.macros :as dm]
   [app.common.geom.shapes :as gsh]
   [app.kitchen.runtime :as kitchen]
   [app.main.data.workspace.shapes :as dwsh]
   [app.main.features :as features]
   [app.main.refs :as refs]
   [app.main.store :as st]
   [app.main.ui.workspace.sidebar.options.shapes.rect :as rect]
   [app.util.i18n :refer [tr]]
   [exp.star.data :as data]
   [rumext.v2 :as mf]))

(def ^:private section-style
  #js {:display "grid"
       :gridTemplateColumns "1fr 1fr"
       :gap "var(--sp-xs) var(--sp-s)"
       :padding "var(--sp-s) var(--sp-m)"
       :color "var(--color-foreground-secondary)"
       :fontSize "var(--font-size-s)"})

(def ^:private title-style
  #js {:gridColumn "1 / -1"
       :color "var(--color-foreground-primary)"
       :textTransform "uppercase"})

(def ^:private field-style
  #js {:display "grid"
       :gap "var(--sp-xxs)"})

(def ^:private input-style
  #js {:padding "var(--sp-xxs) var(--sp-xs)"
       :borderRadius "var(--sp-xs)"
       :border "1px solid var(--color-background-quaternary)"
       :background "var(--color-background-tertiary)"
       :color "var(--color-foreground-primary)"
       :fontSize "var(--font-size-s)"})

(defn set-attr
  "Sets the star attribute `attr` of the shape `id` to `value`, kept
  within its bounds."
  [id attr value]
  (dwsh/update-shapes [id] #(data/set-attr % attr value)))

(mf/defc field*
  {::mf/private true}
  [{:keys [id attr label value step]}]
  (let [on-blur (mf/use-fn
                 (mf/deps id attr value)
                 (fn [event]
                   (let [input (js/parseFloat (.. event -target -value))]
                     (when (and (not (js/isNaN input)) (not= input value))
                       (st/emit! (set-attr id attr input))))))]
    [:label {:style field-style}
     label
     [:input {:style input-style
              :type "number"
              :step step
              :key (str value)
              :default-value (str value)
              :data-testid (str "exp-star-" (name attr))
              :on-blur on-blur
              :on-key-down (fn [event]
                             (when (= "Enter" (.-key event))
                               (.blur (.-target event))))}]]))

(mf/defc star-section*
  {::mf/private true}
  [{:keys [shape]}]
  (let [id (:id shape)]
    [:div {:style section-style :data-testid "exp-star"}
     [:div {:style title-style} (tr "exp.star.title")]
     [:> field* {:id id :attr :exp.star/points :step 1
                 :label (tr "exp.star.points") :value (data/get-points shape)}]
     [:> field* {:id id :attr :exp.star/ratio :step 0.05
                 :label (tr "exp.star.ratio") :value (data/get-ratio shape)}]]))

(defn- get-live-shape
  "Returns `shape` with the transform in progress applied, as core's
  options do."
  [shape wasm-modifiers modifiers]
  (let [id (:id shape)]
    (if (features/active-feature? @st/state "render-wasm/v1")
      (gsh/apply-transform shape (get (into {} wasm-modifiers) id))
      (gsh/transform-shape shape (dm/get-in modifiers [id :modifiers])))))

(mf/defc star-options*
  {::mf/private true}
  [{:keys [shape file-id page-id]}]
  (let [wasm-modifiers (mf/deref refs/workspace-wasm-modifiers)
        modifiers      (mf/deref refs/workspace-modifiers)
        shape          (get-live-shape shape wasm-modifiers modifiers)]
    [:*
     [:> star-section* {:shape shape}]
     [:> rect/options* {:shape shape :file-id file-id :page-id page-id}]]))

(mf/defc single-shape-options*
  "Version of `app.main.ui.workspace.sidebar.options/single-shape-options*`,
  which shows nothing for a type it doesn't know: a star's own fields,
  then the options a rectangle has."
  [{:keys [shape file-id page-id]}]
  (if (data/star? shape)
    [:> star-options* {:shape shape :file-id file-id :page-id page-id}]
    [:> kitchen/next*]))

