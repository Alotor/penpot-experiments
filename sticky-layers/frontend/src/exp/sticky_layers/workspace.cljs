;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.sticky-layers.workspace
  "Sticky layers: under core's constraints of the selected layers, which
  edge they stick to in the viewer, if any, and how far from it."
  (:require
   [app.common.math :as mth]
   [app.kitchen.runtime :as kitchen]
   [app.main.data.workspace.shapes :as dwsh]
   [app.main.refs :as refs]
   [app.main.store :as st]
   [app.util.dom :as dom]
   [app.util.i18n :refer [tr]]
   [rumext.v2 :as mf]))

(def contribution
  {})

(defn set-edge
  "Returns `shape` sticking to `edge` (`:top` or `:bottom`), or not
  sticking when it is nil. Sticking and being fixed when scrolling
  exclude each other."
  [shape edge]
  (if (some? edge)
    (-> shape
        (assoc :exp.sticky-layers/edge edge)
        (dissoc :fixed-scroll))
    (dissoc shape :exp.sticky-layers/edge :exp.sticky-layers/offset)))

(defn set-offset
  [shape offset]
  (if (and (some? offset) (pos? offset))
    (assoc shape :exp.sticky-layers/offset offset)
    (dissoc shape :exp.sticky-layers/offset)))

(defn get-common
  "Returns the value of `attr` the `shapes` share, or `:mixed`."
  [shapes attr]
  (let [values (into #{} (map attr) shapes)]
    (if (= 1 (count values)) (first values) :mixed)))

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

(def ^:private input-style
  #js {:padding "var(--sp-xxs) var(--sp-xs)"
       :borderRadius "var(--sp-xs)"
       :border "1px solid var(--color-background-quaternary)"
       :background "var(--color-background-tertiary)"
       :color "var(--color-foreground-primary)"
       :fontSize "var(--font-size-s)"})

(mf/defc sticky-section*
  {::mf/private true}
  [{:keys [ids]}]
  (let [objects (mf/deref refs/workspace-page-objects)
        shapes  (keep #(get objects %) ids)
        edge    (get-common shapes :exp.sticky-layers/edge)
        offset  (get-common shapes :exp.sticky-layers/offset)

        on-edge-change
        (mf/use-fn
         (mf/deps ids)
         (fn [event]
           (let [value (dom/get-target-val event)
                 edge  (when (contains? #{"top" "bottom"} value) (keyword value))]
             (st/emit! (dwsh/update-shapes ids #(set-edge % edge))))))

        on-offset-blur
        (mf/use-fn
         (mf/deps ids)
         (fn [event]
           (let [value (js/parseFloat (dom/get-target-val event))]
             (when-not (js/isNaN value)
               (st/emit! (dwsh/update-shapes ids #(set-offset % (mth/clamp value 0 10000))))))))]

    [:section {:style section-style :data-testid "exp-sticky-layers"}
     [:span {:style title-style} (tr "exp.sticky-layers.title")]
     [:select {:style input-style
               :aria-label (tr "exp.sticky-layers.edge")
               ;; a new selection refreshes the field
               :key (str ids edge)
               :default-value (if (keyword? edge) (if (= :mixed edge) "mixed" (name edge)) "none")
               :on-change on-edge-change}
      (when (= :mixed edge)
        [:option {:value "mixed" :disabled true} (tr "exp.sticky-layers.mixed")])
      [:option {:value "none"} (tr "exp.sticky-layers.none")]
      [:option {:value "top"} (tr "exp.sticky-layers.top")]
      [:option {:value "bottom"} (tr "exp.sticky-layers.bottom")]]
     (when (contains? #{:top :bottom} edge)
       [:input {:style input-style
                :key (str ids offset)
                :type "number"
                :min 0
                :aria-label (tr "exp.sticky-layers.offset")
                :title (tr "exp.sticky-layers.offset")
                :placeholder (when (= :mixed offset) (tr "exp.sticky-layers.mixed"))
                :default-value (if (number? offset) offset (when (nil? offset) 0))
                :on-blur on-offset-blur
                :on-key-down #(when (= "Enter" (.-key %)) (dom/blur! (dom/get-target %)))}])]))

(mf/defc constraints-menu*
  "Core's constraints, and whether the layers stick in the viewer."
  [{:keys [ids]}]
  [:*
   [:> kitchen/next*]
   [:> sticky-section* {:ids ids}]])
