;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.offset-lines.workspace
  "Offset lines: under the options of a path, a button that makes offset
  lines of it; under the options of a group of them, how they are made,
  a button that makes them again from their source, and one that
  removes them. Read-only in a copy of a component, which takes them
  from its main. A plainer menu than the fork's, which used its motion
  sidebar components; accents are kept in the data but not edited."
  (:require-macros [app.main.style :as stl])
  (:require
   [app.common.math :as mth]
   [app.common.schema :as sm]
   [app.common.types.component :as ctk]
   [app.kitchen.runtime :as kitchen]
   [app.main.refs :as refs]
   [app.main.store :as st]
   [app.main.ui.components.title-bar :refer [title-bar*]]
   [app.main.ui.ds.buttons.icon-button :refer [icon-button*]]
   [app.main.ui.ds.controls.numeric-input :refer [numeric-input*]]
   [app.main.ui.ds.foundations.assets.icon :as i]
   [app.main.ui.ds.foundations.typography :as t]
   [app.main.ui.ds.foundations.typography.text :refer [text*]]
   [app.main.ui.workspace.sidebar.options.rows.color-row :refer [color-row*]]
   [app.util.i18n :refer [tr]]
   [cuerdas.core :as str]
   [exp.offset-lines.data :as data]
   [exp.offset-lines.events :as events]
   [exp.offset-lines.geom :as geom]
   [rumext.v2 :as mf]))

(def contribution
  {})

(defn parse-color
  "Returns `text` as a colour of six hex digits with its `#`, or nil."
  [text]
  (let [text (str/lower (str/trim text))
        text (if (str/starts-with? text "#") text (str "#" text))]
    (when (sm/validate data/schema:six-digit-hex text)
      text)))

(mf/defc number-input*
  {::mf/private true}
  [{:keys [icon label value min max step disabled on-change]}]
  (let [on-change (mf/use-fn
                   (mf/deps on-change)
                   (fn [value]
                     (when (number? value)
                       (on-change value))))]
    [:div {:class (stl/css :input)}
     [:> numeric-input* {:icon icon
                         :property label
                         :placeholder "--"
                         :min min
                         :max max
                         :step step
                         :disabled disabled
                         :value value
                         :on-change on-change}]]))

(mf/defc color-input*
  "A colour and its opacity, in core's colour row."
  {::mf/private true}
  [{:keys [label color opacity disabled on-change]}]
  (let [on-change (mf/use-fn
                   (mf/deps on-change)
                   (fn [value _]
                     (when-let [color (parse-color (:color value))]
                       (on-change color (:opacity value 1)))))]
    [:div {:class (stl/css :color)
           :aria-label label}
     [:> color-row* {:color {:color color :opacity opacity}
                     :disable-gradient true
                     :disable-image true
                     :select-only disabled
                     :origin :exp.offset-lines
                     :on-change on-change}]]))

(mf/defc settings*
  {::mf/private true}
  [{:keys [id spec disabled]}]
  (let [change (mf/use-fn (mf/deps id) (fn [attrs] (st/emit! (events/set-offset-lines id attrs))))]
    [:div {:class (stl/css :settings)}
     [:> number-input* {:icon i/character-l
                        :label (tr "exp.offset-lines.count")
                        :value (:count spec) :min 1 :max 200 :step 1
                        :disabled disabled
                        :on-change #(change {:count (mth/round %)})}]
     [:> number-input* {:icon i/gap-horizontal
                        :label (tr "exp.offset-lines.spacing")
                        :value (:spacing spec) :min 0.1 :max 1000
                        :disabled disabled
                        :on-change #(change {:spacing %})}]
     [:> number-input* {:icon i/stroke-size
                        :label (tr "exp.offset-lines.width")
                        :value (:width spec) :min 0.1 :max 1000
                        :disabled disabled
                        :on-change #(change {:width %})}]
     [:> color-input* {:label (tr "exp.offset-lines.inner-color")
                       :color (:inner-color spec)
                       :opacity (:inner-opacity spec)
                       :disabled disabled
                       :on-change #(change {:inner-color %1 :inner-opacity %2})}]
     [:> color-input* {:label (tr "exp.offset-lines.outer-color")
                       :color (:outer-color spec)
                       :opacity (:outer-opacity spec)
                       :disabled disabled
                       :on-change #(change {:outer-color %1 :outer-opacity %2})}]
     ;; every nth line dimmer; under 2, none
     [:> number-input* {:icon i/character-n
                        :label (tr "exp.offset-lines.stripes")
                        :value (or (:stripe-every spec) 0) :min 0 :max 200 :step 1
                        :disabled disabled
                        :on-change #(change {:stripe-every (when (>= % 2) (mth/round %))})}]
     [:> number-input* {:icon i/percentage
                        :label (tr "exp.offset-lines.stripe-dim")
                        :value (mth/round (* 100 (:stripe-dim spec 0))) :min 0 :max 100
                        :disabled disabled
                        :on-change #(change {:stripe-dim (/ % 100)})}]]))

(mf/defc note*
  {::mf/private true}
  [{:keys [children]}]
  [:> text* {:as "p"
             :typography t/body-small
             :class (stl/css :note)}
   children])

(mf/defc offset-lines-section*
  "Of the single selected `shape`: the button that makes offset lines of
  it or, of a group of them, their settings and the buttons that make
  them again and remove them."
  {::mf/private true}
  [{:keys [shape]}]
  (let [objects (mf/deref refs/workspace-page-objects)
        id      (:id shape)
        spec    (some->> (:exp.offset-lines/settings shape) (merge geom/defaults))
        copy?   (ctk/in-component-copy? shape)
        source? (some? (geom/layers-of objects shape))]
    [:section {:class (stl/css :element-set)
               :aria-label (tr "exp.offset-lines.title")
               :data-testid "exp-offset-lines"}
     [:div {:class (stl/css :element-title)}
      [:> title-bar* {:collapsable false
                      :title (tr "exp.offset-lines.title")
                      :class (stl/css :title)}
       (when-not copy?
         (if (nil? spec)
           [:> icon-button* {:variant "ghost"
                             :aria-label (tr "exp.offset-lines.add")
                             :on-click #(st/emit! (events/make-offset-lines id))
                             :icon i/add}]
           [:div {:class (stl/css :title-actions)}
            (when source?
              [:> icon-button* {:variant "ghost"
                                :aria-label (tr "exp.offset-lines.update-hint")
                                :on-click #(st/emit! (events/set-offset-lines id))
                                :icon i/reload}])
            [:> icon-button* {:variant "ghost"
                              :aria-label (tr "exp.offset-lines.remove")
                              :on-click #(st/emit! (events/remove-offset-lines id))
                              :icon i/remove}]]))]]
     (cond
       (nil? spec)
       nil

       (not source?)
       [:> note* {} (tr "exp.offset-lines.no-source")]

       :else
       [:div {:class (stl/css :element-set-content)}
        [:> settings* {:id id :spec spec :disabled copy?}]
        (when copy?
          [:> note* {} (tr "exp.offset-lines.copy")])])]))

(mf/defc path-options*
  "Core's options of a path, and the button that makes offset lines of
  it."
  [{:keys [shape]}]
  [:*
   [:> kitchen/next*]
   (when-not (:exp.offset-lines/role shape)
     [:> offset-lines-section* {:shape shape}])])

(mf/defc group-options*
  "Core's options of a group, and, of a group of offset lines, their
  settings."
  [{:keys [shape]}]
  [:*
   [:> kitchen/next*]
   (when (some? (:exp.offset-lines/settings shape))
     [:> offset-lines-section* {:shape shape}])])
