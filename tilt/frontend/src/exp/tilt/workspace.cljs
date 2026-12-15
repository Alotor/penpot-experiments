;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.tilt.workspace
  "3D tilt: after the layer options of one shape, its tilt, and for a
  board, the perspective its layers show with."
  (:require
   [app.kitchen.runtime :as kitchen]
   [app.main.data.workspace.shapes :as dwsh]
   [app.main.refs :as refs]
   [app.main.store :as st]
   [app.util.i18n :refer [tr]]
   [exp.tilt.data :as data]
   [rumext.v2 :as mf]))

(def ^:private section-style
  #js {:display "grid"
       :gridTemplateColumns "repeat(3, minmax(0, 1fr))"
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
       :gap "var(--sp-xxs)"
       :minWidth 0})

(def ^:private input-style
  #js {:width "100%"
       :minWidth 0
       :boxSizing "border-box"
       :padding "var(--sp-xxs) var(--sp-xs)"
       :borderRadius "var(--sp-xs)"
       :border "1px solid var(--color-background-quaternary)"
       :background "var(--color-background-tertiary)"
       :color "var(--color-foreground-primary)"
       :fontSize "var(--font-size-s)"})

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

(mf/defc number-field*
  {::mf/private true}
  [{:keys [label value on-change test-id]}]
  (let [on-blur (mf/use-fn
                 (mf/deps value on-change)
                 (fn [event]
                   (let [number (js/parseFloat (.. event -target -value))]
                     (when (and (not (js/isNaN number)) (not= number value))
                       (on-change number)))))]
    [:label {:style field-style}
     label
     [:input {:style input-style
              :type "number"
              :key (str value)
              :default-value (str value)
              :data-testid test-id
              :on-blur on-blur
              :on-key-down (fn [event]
                             (when (= "Enter" (.-key event))
                               (.blur (.-target event))))}]]))

(mf/defc tilt-section*
  {::mf/private true}
  [{:keys [shape]}]
  (let [id     (:id shape)
        tilt   (:exp.tilt/tilt shape)
        on-key (fn [key] #(st/emit! (set-tilt [id] key %)))]
    [:div {:style section-style}
     [:div {:style title-style} (tr "exp.tilt.title")]
     [:> number-field* {:label (tr "exp.tilt.rotate-x")
                        :value (:rotate-x tilt 0)
                        :test-id "exp-tilt-rotate-x"
                        :on-change (on-key :rotate-x)}]
     [:> number-field* {:label (tr "exp.tilt.rotate-y")
                        :value (:rotate-y tilt 0)
                        :test-id "exp-tilt-rotate-y"
                        :on-change (on-key :rotate-y)}]
     [:> number-field* {:label (tr "exp.tilt.z")
                        :value (:z tilt 0)
                        :test-id "exp-tilt-z"
                        :on-change (on-key :z)}]
     (when (= :frame (:type shape))
       [:> number-field* {:label (tr "exp.tilt.perspective")
                          :value (:exp.tilt/perspective shape 0)
                          :test-id "exp-tilt-perspective"
                          :on-change #(st/emit! (set-perspective [id] %))}])]))

(mf/defc layer-menu*
  "Core's layer options, and the tilt of one shape."
  [{:keys [ids]}]
  (let [id        (when (= 1 (count ids)) (first ids))
        shape-ref (mf/with-memo [id]
                    (refs/object-by-id id))
        shape     (mf/deref shape-ref)]
    [:*
     [:> kitchen/next*]
     (when (some? shape)
       [:> tilt-section* {:shape shape}])]))
