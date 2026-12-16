;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.sticky-layers.workspace
  "Sticky layers: under core's constraints of the selected layers, which
  edge they stick to in the viewer, if any, and how far from it."
  (:require-macros [app.main.style :as stl])
  (:require
   [app.common.math :as mth]
   [app.kitchen.runtime :as kitchen]
   [app.main.data.workspace.shapes :as dwsh]
   [app.main.refs :as refs]
   [app.main.store :as st]
   [app.main.ui.components.title-bar :refer [title-bar*]]
   [app.main.ui.ds.controls.numeric-input :refer [numeric-input*]]
   [app.main.ui.ds.controls.select :refer [select*]]
   [app.main.ui.ds.foundations.assets.icon :as i]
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

(mf/defc sticky-section*
  {::mf/private true}
  [{:keys [ids]}]
  (let [objects (mf/deref refs/workspace-page-objects)
        shapes  (keep #(get objects %) ids)
        edge    (get-common shapes :exp.sticky-layers/edge)
        offset  (get-common shapes :exp.sticky-layers/offset)

        options
        (mf/with-memo []
          [{:id "none" :label (tr "exp.sticky-layers.none")}
           {:id "top" :label (tr "exp.sticky-layers.top")}
           {:id "bottom" :label (tr "exp.sticky-layers.bottom")}])

        on-edge-change
        (mf/use-fn
         (mf/deps ids)
         (fn [value]
           (let [edge (when (contains? #{"top" "bottom"} value) (keyword value))]
             (st/emit! (dwsh/update-shapes ids #(set-edge % edge))))))

        on-offset-change
        (mf/use-fn
         (mf/deps ids)
         (fn [value]
           (when (number? value)
             (st/emit! (dwsh/update-shapes ids #(set-offset % (mth/clamp value 0 10000)))))))]

    [:section {:class (stl/css :element-set)
               :aria-label (tr "exp.sticky-layers.title")
               :data-testid "exp-sticky-layers"}
     [:div {:class (stl/css :element-title)}
      [:> title-bar* {:collapsable false
                      :title (tr "exp.sticky-layers.title")
                      :class (stl/css :title)}]]
     [:div {:class (stl/css :element-set-content)}
      [:div {:class (stl/css :control)}
       (if (= :mixed edge)
         [:> select* {:key (str ids edge)
                      :options options
                      :placeholder (tr "exp.sticky-layers.mixed")
                      :aria-label (tr "exp.sticky-layers.edge")
                      :on-change on-edge-change}]
         [:> select* {;; a new selection refreshes the field
                      :key (str ids edge)
                      :options options
                      :default-selected (if (keyword? edge) (name edge) "none")
                      :aria-label (tr "exp.sticky-layers.edge")
                      :on-change on-edge-change}])]
      (when (contains? #{:top :bottom} edge)
        [:div {:class (stl/css :control)}
         [:> numeric-input* {:icon (if (= :top edge) i/text-top i/text-bottom)
                             :property (tr "exp.sticky-layers.offset")
                             :placeholder (if (= :mixed offset) (tr "exp.sticky-layers.mixed") "--")
                             :min 0
                             :max 10000
                             :value (if (number? offset) offset (when (nil? offset) 0))
                             :on-change on-offset-change}]])]]))

(mf/defc constraints-menu*
  "Core's constraints, and whether the layers stick in the viewer."
  [{:keys [ids]}]
  [:*
   [:> kitchen/next*]
   [:> sticky-section* {:ids ids}]])
