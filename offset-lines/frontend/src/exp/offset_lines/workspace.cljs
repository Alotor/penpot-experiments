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
  (:require
   [app.common.math :as mth]
   [app.common.schema :as sm]
   [app.common.types.component :as ctk]
   [app.kitchen.runtime :as kitchen]
   [app.main.refs :as refs]
   [app.main.store :as st]
   [app.util.dom :as dom]
   [app.util.i18n :refer [tr]]
   [cuerdas.core :as str]
   [exp.offset-lines.data :as data]
   [exp.offset-lines.events :as events]
   [exp.offset-lines.geom :as geom]
   [rumext.v2 :as mf]))

(def contribution
  {})

(def ^:private section-style
  #js {:display "grid"
       :gap "var(--sp-xs)"
       :padding "var(--sp-s) var(--sp-m)"
       :borderTop "1px solid var(--color-background-quaternary)"
       :color "var(--color-foreground-secondary)"
       :fontSize "var(--font-size-s)"})

(def ^:private header-style
  #js {:display "flex"
       :justifyContent "space-between"
       :alignItems "center"
       :color "var(--color-foreground-primary)"
       :textTransform "uppercase"})

(def ^:private fields-style
  #js {:display "grid"
       :gridTemplateColumns "1fr 1fr"
       :gap "var(--sp-xs) var(--sp-s)"})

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

(def ^:private button-style
  #js {:background "none"
       :border "none"
       :cursor "pointer"
       :color "var(--color-foreground-secondary)"
       :fontSize "var(--font-size-s)"})

(defn parse-number
  "Returns the number `text` holds, scaled down by `scale`, within `min`
  and `max`, or nil."
  [text {:keys [min max scale] :or {scale 1}}]
  (let [value (js/parseFloat text)]
    (when-not (js/isNaN value)
      (mth/clamp (/ value scale) min max))))

(defn parse-color
  "Returns `text` as a colour of six hex digits with its `#`, or nil."
  [text]
  (let [text (str/lower (str/trim text))
        text (if (str/starts-with? text "#") text (str "#" text))]
    (when (sm/validate data/schema:six-digit-hex text)
      text)))

(defn- blur-on-enter
  [event]
  (when (= "Enter" (.-key event))
    (dom/blur! (dom/get-target event))))

(mf/defc field*
  {::mf/private true}
  [{:keys [label value parse disabled on-change]}]
  (let [on-blur (mf/use-fn
                 (mf/deps value parse on-change)
                 (fn [event]
                   (let [parsed (parse (dom/get-target-val event))]
                     (when (and (some? parsed) (not= parsed value))
                       (on-change parsed)))))]
    [:label {:style field-style}
     [:span label]
     [:input {:style input-style
              ;; a new value from elsewhere refreshes the field
              :key (str value)
              :default-value (str value)
              :disabled disabled
              :on-blur on-blur
              :on-key-down blur-on-enter}]]))

(defn- number-parser
  [opts]
  #(parse-number % opts))

(mf/defc settings*
  {::mf/private true}
  [{:keys [id spec disabled]}]
  (let [change (mf/use-fn (mf/deps id) (fn [k v] (st/emit! (events/set-offset-lines id {k v}))))
        pct    #(mth/round (* 100 %))]
    [:div {:style fields-style}
     [:> field* {:label (tr "exp.offset-lines.count") :value (:count spec) :disabled disabled
                 :parse (comp #(some-> % mth/round) (number-parser {:min 1 :max 200}))
                 :on-change #(change :count %)}]
     [:> field* {:label (tr "exp.offset-lines.spacing") :value (:spacing spec) :disabled disabled
                 :parse (number-parser {:min 0.1 :max 1000})
                 :on-change #(change :spacing %)}]
     [:> field* {:label (tr "exp.offset-lines.width") :value (:width spec) :disabled disabled
                 :parse (number-parser {:min 0.1 :max 1000})
                 :on-change #(change :width %)}]
     [:span]
     [:> field* {:label (tr "exp.offset-lines.inner-color") :value (:inner-color spec) :disabled disabled
                 :parse parse-color
                 :on-change #(change :inner-color %)}]
     [:> field* {:label (tr "exp.offset-lines.inner-opacity") :value (pct (:inner-opacity spec)) :disabled disabled
                 :parse (number-parser {:min 0 :max 1 :scale 100})
                 :on-change #(change :inner-opacity %)}]
     [:> field* {:label (tr "exp.offset-lines.outer-color") :value (:outer-color spec) :disabled disabled
                 :parse parse-color
                 :on-change #(change :outer-color %)}]
     [:> field* {:label (tr "exp.offset-lines.outer-opacity") :value (pct (:outer-opacity spec)) :disabled disabled
                 :parse (number-parser {:min 0 :max 1 :scale 100})
                 :on-change #(change :outer-opacity %)}]
     ;; every nth line dimmer; under 2, none
     [:> field* {:label (tr "exp.offset-lines.stripes") :value (or (:stripe-every spec) 0) :disabled disabled
                 :parse (number-parser {:min 0 :max 200})
                 :on-change #(change :stripe-every (when (>= % 2) (mth/round %)))}]
     [:> field* {:label (tr "exp.offset-lines.stripe-dim") :value (pct (:stripe-dim spec 0)) :disabled disabled
                 :parse (number-parser {:min 0 :max 1 :scale 100})
                 :on-change #(change :stripe-dim %)}]]))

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
    [:section {:style section-style :data-testid "exp-offset-lines"}
     [:div {:style header-style}
      [:span (tr "exp.offset-lines.title")]
      (when-not copy?
        (if (nil? spec)
          [:button {:style button-style
                    :on-click #(st/emit! (events/make-offset-lines id))}
           (tr "exp.offset-lines.add")]
          [:button {:style button-style
                    :on-click #(st/emit! (events/remove-offset-lines id))}
           (tr "exp.offset-lines.remove")]))]
     (cond
       (nil? spec)
       nil

       (not source?)
       [:span (tr "exp.offset-lines.no-source")]

       :else
       [:*
        [:> settings* {:id id :spec spec :disabled copy?}]
        (if copy?
          [:span (tr "exp.offset-lines.copy")]
          [:button {:style button-style
                    :title (tr "exp.offset-lines.update-hint")
                    :on-click #(st/emit! (events/set-offset-lines id))}
           (tr "exp.offset-lines.update")])])]))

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
