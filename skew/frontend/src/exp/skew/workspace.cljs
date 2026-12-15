;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.skew.workspace
  "Skew: under the measures of one rectangle, ellipse, board or image,
  its angles along each axis."
  (:require
   [app.kitchen.runtime :as kitchen]
   [app.main.data.workspace.shapes :as dwsh]
   [app.main.store :as st]
   [app.util.i18n :refer [tr]]
   [exp.skew.data :as data]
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

(defn- set-angle
  [id axis angle]
  (st/emit! (dwsh/update-shapes [id]
                                (fn [shape]
                                  (if-let [skew (data/update-skew (:exp.skew/skew shape) axis angle)]
                                    (assoc shape :exp.skew/skew skew)
                                    (dissoc shape :exp.skew/skew))))))

(mf/defc angle-field*
  {::mf/private true}
  [{:keys [id axis label value]}]
  (let [on-blur (mf/use-fn
                 (mf/deps id axis value)
                 (fn [event]
                   (let [angle (js/parseFloat (.. event -target -value))]
                     (when (and (not (js/isNaN angle)) (not= angle value))
                       (set-angle id axis angle)))))]
    [:label {:style field-style}
     label
     [:input {:style input-style
              :type "number"
              :key (str value)
              :default-value (str value)
              :data-testid (str "exp-skew-" (name axis))
              :on-blur on-blur
              :on-key-down (fn [event]
                             (when (= "Enter" (.-key event))
                               (.blur (.-target event))))}]]))

(mf/defc skew-section*
  {::mf/private true}
  [{:keys [shape]}]
  (let [id   (:id shape)
        skew (:exp.skew/skew shape)]
    [:div {:style section-style}
     [:div {:style title-style} (tr "exp.skew.title")]
     [:> angle-field* {:id id :axis :x :label (tr "exp.skew.x") :value (:x skew 0)}]
     [:> angle-field* {:id id :axis :y :label (tr "exp.skew.y") :value (:y skew 0)}]]))

(mf/defc measures-menu*
  "Core's measures, and the angles of one shape skew applies to."
  [{:keys [shapes]}]
  (let [shape (when (= 1 (count shapes)) (first shapes))]
    [:*
     [:> kitchen/next*]
     (when (contains? data/skewable-types (:type shape))
       [:> skew-section* {:shape shape}])]))
