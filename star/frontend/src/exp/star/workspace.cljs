;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.star.workspace
  "The options of a star: its own fields, then a rectangle's."
  (:require-macros [app.main.style :as stl])
  (:require
   [app.common.data.macros :as dm]
   [app.common.geom.shapes :as gsh]
   [app.kitchen.runtime :as kitchen]
   [app.main.data.workspace.shapes :as dwsh]
   [app.main.features :as features]
   [app.main.refs :as refs]
   [app.main.store :as st]
   [app.main.ui.components.title-bar :refer [title-bar*]]
   [app.main.ui.ds.controls.numeric-input :refer [numeric-input*]]
   [app.main.ui.ds.foundations.assets.icon :as i]
   [app.main.ui.workspace.sidebar.options.shapes.rect :as rect]
   [app.util.i18n :refer [tr]]
   [exp.star.data :as data]
   [rumext.v2 :as mf]))

(defn set-attr
  "Sets the star attribute `attr` of the shape `id` to `value`, kept
  within its bounds."
  [id attr value]
  (dwsh/update-shapes [id] #(data/set-attr % attr value)))

(mf/defc star-input*
  {::mf/private true}
  [{:keys [id attr icon label value min max step]}]
  (let [on-change (mf/use-fn
                   (mf/deps id attr)
                   (fn [value]
                     (when (number? value)
                       (st/emit! (set-attr id attr value)))))]
    [:div {:class (stl/css :input)
           :data-testid (str "exp-star-" (name attr))}
     [:> numeric-input* {:icon icon
                         :property label
                         :placeholder "--"
                         :min min
                         :max max
                         :step step
                         :value value
                         :on-change on-change}]]))

(mf/defc star-section*
  {::mf/private true}
  [{:keys [shape]}]
  (let [id     (:id shape)
        open*  (mf/use-state true)
        open?  (deref open*)
        toggle (mf/use-fn #(swap! open* not))]
    [:section {:class (stl/css :element-set)
               :aria-label (tr "exp.star.title")
               :data-testid "exp-star"}
     [:div {:class (stl/css :element-title)}
      [:> title-bar* {:collapsable true
                      :collapsed (not open?)
                      :on-collapsed toggle
                      :title (tr "exp.star.title")}]]
     (when open?
       [:div {:class (stl/css :element-set-content)}
        [:> star-input* {:id id :attr :exp.star/points
                         :icon i/character-n
                         :label (tr "exp.star.points")
                         :value (data/get-points shape)
                         :min data/min-points :max data/max-points :step 1}]
        [:> star-input* {:id id :attr :exp.star/ratio
                         :icon i/character-r
                         :label (tr "exp.star.ratio")
                         :value (data/get-ratio shape)
                         :min data/min-ratio :max data/max-ratio :step 0.05}]])]))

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

