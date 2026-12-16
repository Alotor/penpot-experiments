;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.tilt.workspace
  "3D tilt: under the measures of one shape, its tilt, and for a
  board, the perspective its layers show with."
  (:require-macros [app.main.style :as stl])
  (:require
   [app.kitchen.runtime :as kitchen]
   [app.main.data.workspace.shapes :as dwsh]
   [app.main.store :as st]
   [app.main.ui.components.title-bar :refer [title-bar*]]
   [app.main.ui.ds.controls.numeric-input :refer [numeric-input*]]
   [app.main.ui.ds.foundations.assets.icon :as i]
   [app.util.i18n :refer [tr]]
   [exp.tilt.data :as data]
   [rumext.v2 :as mf]))

(defn set-tilt
  "Sets the `key` of the tilt of the shapes `ids` to `value`."
  [ids key value]
  (dwsh/update-shapes ids
                      (fn [shape]
                        (if-let [tilt (data/update-tilt (:exp.tilt/tilt shape) key value)]
                          (assoc shape :exp.tilt/tilt tilt)
                          (dissoc shape :exp.tilt/tilt)))))

(defn set-perspective
  "Sets the perspective of the boards `ids`; 0 takes it away."
  [ids perspective]
  (dwsh/update-shapes ids
                      (fn [shape]
                        (if-let [perspective (data/clamp-perspective perspective)]
                          (assoc shape :exp.tilt/perspective perspective)
                          (dissoc shape :exp.tilt/perspective)))))

(mf/defc number-input*
  {::mf/private true}
  [{:keys [icon label value min max on-change test-id]}]
  (let [on-change (mf/use-fn
                   (mf/deps on-change)
                   (fn [number]
                     (when (number? number)
                       (on-change number))))]
    [:div {:class (stl/css :input)
           :data-testid test-id}
     [:> numeric-input* {:icon icon
                         :property label
                         :placeholder "--"
                         :min min
                         :max max
                         :value value
                         :on-change on-change}]]))

(mf/defc tilt-section*
  {::mf/private true}
  [{:keys [shape]}]
  (let [id     (:id shape)
        tilt   (:exp.tilt/tilt shape)
        on-key (fn [key] #(st/emit! (set-tilt [id] key %)))
        open*  (mf/use-state true)
        open?  (deref open*)
        toggle (mf/use-fn #(swap! open* not))]
    [:section {:class (stl/css :element-set)
               :aria-label (tr "exp.tilt.title")}
     [:div {:class (stl/css :element-title)}
      [:> title-bar* {:collapsable true
                      :collapsed (not open?)
                      :on-collapsed toggle
                      :title (tr "exp.tilt.title")}]]
     (when open?
       [:div {:class (stl/css :element-set-content)}
        [:> number-input* {:icon i/character-x
                           :label (tr "exp.tilt.rotate-x")
                           :value (:rotate-x tilt 0)
                           :min (- data/max-angle)
                           :max data/max-angle
                           :test-id "exp-tilt-rotate-x"
                           :on-change (on-key :rotate-x)}]
        [:> number-input* {:icon i/character-y
                           :label (tr "exp.tilt.rotate-y")
                           :value (:rotate-y tilt 0)
                           :min (- data/max-angle)
                           :max data/max-angle
                           :test-id "exp-tilt-rotate-y"
                           :on-change (on-key :rotate-y)}]
        [:> number-input* {:icon i/character-z
                           :label (tr "exp.tilt.z")
                           :value (:z tilt 0)
                           :min (- data/max-depth)
                           :max data/max-depth
                           :test-id "exp-tilt-z"
                           :on-change (on-key :z)}]
        (when (= :frame (:type shape))
          [:> number-input* {:icon i/character-p
                             :label (tr "exp.tilt.perspective")
                             :value (:exp.tilt/perspective shape 0)
                             :min 0
                             :test-id "exp-tilt-perspective"
                             :on-change #(st/emit! (set-perspective [id] %))}])])]))

(mf/defc measures-menu*
  "Core's measures, and the tilt of one shape."
  [{:keys [shapes]}]
  (let [shape (when (= 1 (count shapes)) (first shapes))]
    [:*
     [:> kitchen/next*]
     (when (some? shape)
       [:> tilt-section* {:shape shape}])]))
