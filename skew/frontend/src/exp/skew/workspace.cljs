;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.skew.workspace
  "Skew: under the measures of one rectangle, ellipse, board or image,
  its angles along each axis."
  (:require-macros [app.main.style :as stl])
  (:require
   [app.kitchen.runtime :as kitchen]
   [app.main.data.workspace.shapes :as dwsh]
   [app.main.store :as st]
   [app.main.ui.components.title-bar :refer [title-bar*]]
   [app.main.ui.ds.controls.numeric-input :refer [numeric-input*]]
   [app.main.ui.ds.foundations.assets.icon :as i]
   [app.util.i18n :refer [tr]]
   [exp.skew.data :as data]
   [rumext.v2 :as mf]))

(defn- set-angle
  [id axis angle]
  (st/emit! (dwsh/update-shapes [id]
                                (fn [shape]
                                  (if-let [skew (data/update-skew (:exp.skew/skew shape) axis angle)]
                                    (assoc shape :exp.skew/skew skew)
                                    (dissoc shape :exp.skew/skew))))))

(mf/defc angle-input*
  {::mf/private true}
  [{:keys [id axis icon label value]}]
  (let [on-change (mf/use-fn
                   (mf/deps id axis)
                   (fn [angle]
                     (when (number? angle)
                       (set-angle id axis angle))))]
    [:div {:class (stl/css :input)
           :data-testid (str "exp-skew-" (name axis))}
     [:> numeric-input* {:icon icon
                         :property label
                         :placeholder "--"
                         :min (- data/max-angle)
                         :max data/max-angle
                         :value value
                         :on-change on-change}]]))

(mf/defc skew-section*
  {::mf/private true}
  [{:keys [shape]}]
  (let [id     (:id shape)
        skew   (:exp.skew/skew shape)
        open*  (mf/use-state true)
        open?  (deref open*)
        toggle (mf/use-fn #(swap! open* not))]
    [:section {:class (stl/css :element-set)
               :aria-label (tr "exp.skew.title")}
     [:div {:class (stl/css :element-title)}
      [:> title-bar* {:collapsable true
                      :collapsed (not open?)
                      :on-collapsed toggle
                      :title (tr "exp.skew.title")}]]
     (when open?
       [:div {:class (stl/css :element-set-content)}
        [:> angle-input* {:id id :axis :x :icon i/character-x
                          :label (tr "exp.skew.x") :value (:x skew 0)}]
        [:> angle-input* {:id id :axis :y :icon i/character-y
                          :label (tr "exp.skew.y") :value (:y skew 0)}]])]))

(mf/defc measures-menu*
  "Core's measures, and the angles of one shape skew applies to."
  [{:keys [shapes]}]
  (let [shape (when (= 1 (count shapes)) (first shapes))]
    [:*
     [:> kitchen/next*]
     (when (contains? data/skewable-types (:type shape))
       [:> skew-section* {:shape shape}])]))
