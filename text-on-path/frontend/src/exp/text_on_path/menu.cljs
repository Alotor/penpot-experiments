;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.text-on-path.menu
  "Text on path: the options of a text on a curve, and the context menu
  entries that lay a text on a curve or take it off.

  An experiment can't bring CSS modules yet: their class names come
  from the path under `app/`, and an experiment's files live under
  `exp/`. The options use inline styles, and the context menu entries
  use the class names of core's context menu."
  (:require
   [app.common.data :as d]
   [app.common.math :as mth]
   [app.kitchen.runtime :as kitchen]
   [app.main.data.workspace :as dw]
   [app.main.refs :as refs]
   [app.main.store :as st]
   [app.main.ui.components.dropdown :refer [dropdown]]
   [app.main.ui.components.title-bar :refer [title-bar*]]
   [app.main.ui.ds.buttons.icon-button :refer [icon-button*]]
   [app.main.ui.ds.controls.numeric-input :refer [numeric-input*]]
   [app.main.ui.ds.controls.radio-buttons :refer [radio-buttons*]]
   [app.main.ui.ds.foundations.assets.icon :as i]
   [app.util.i18n :refer [tr]]
   [cuerdas.core :as str]
   [exp.text-on-path.types :as types]
   [exp.text-on-path.workspace :as workspace]
   [okulary.core :as l]
   [rumext.v2 :as mf]))

(def ^:private guides-ref
  (l/derived :exp.text-on-path/guides refs/workspace-local))

(defn- css
  "The inline style `m`, as React takes it: rumext converts only literal
  style maps."
  [m]
  (clj->js (update-keys m (comp str/camel name))))

(def ^:private styles
  (update-vals
   {:content      {:display "flex"
                   :flex-direction "column"
                   :gap "var(--sp-s)"
                   :margin-block-end "var(--sp-s)"}
    :title        {:padding-inline-start "var(--sp-xxs)"
                   :margin 0}
    :actions      {:position "relative"
                   :display "flex"
                   :block-size "2rem"}
    :add-options  {:position "absolute"
                   :display "flex"
                   :flex-direction "column"
                   :gap "var(--sp-xs)"
                   :inset-block-start "2rem"
                   :inset-inline-end 0
                   :inline-size "fit-content"
                   :padding "var(--sp-xxs)"
                   :border "2px solid var(--color-background-quaternary)"
                   :border-radius "8px"
                   :box-shadow "0 0 12px 0 var(--color-shadow-dark)"
                   :z-index "var(--z-index-dropdown)"
                   :background-color "var(--color-background-tertiary)"
                   :color "var(--color-foreground-primary)"}
    :add-option   {:padding "var(--sp-s)"
                   :border "none"
                   :border-radius "6px"
                   :background "none"
                   :color "var(--color-foreground-primary)"
                   :white-space "nowrap"
                   :text-align "start"
                   :cursor "pointer"}
    :options      {:display "grid"
                   :grid-template-columns "repeat(8, 2rem)"
                   :column-gap "var(--sp-xs)"}
    :offset-input {:grid-column "span 3"}}
   css))

(defn- offset->percent
  [shape]
  (mth/precision (* 100 (or (:start-offset (types/get-path shape)) 0)) 1))

(mf/defc text-path-menu*
  "Options of a text laid on a curve, or the button to lay it on one."
  [{:keys [shape]}]
  (let [id             (:id shape)
        has-path?      (types/has-text-path? shape)
        flip           (boolean (:flip (types/get-path shape)))
        shown          (contains? (mf/deref guides-ref) id)
        envelope?      (types/envelope? shape)
        open*          (mf/use-state true)
        open?          (deref open*)
        show-dropdown* (mf/use-state false)
        show-dropdown? (deref show-dropdown*)

        toggle-open
        (mf/use-fn
         #(swap! open* not))

        toggle-dropdown
        (mf/use-fn
         #(swap! show-dropdown* not))

        hide-dropdown
        (mf/use-fn
         #(reset! show-dropdown* false))

        on-put
        (mf/use-fn
         (mf/deps id)
         (fn [_]
           (reset! show-dropdown* false)
           (st/emit! (workspace/put-text-on-line id))))

        on-distort
        (mf/use-fn
         (mf/deps id)
         (fn [_]
           (reset! show-dropdown* false)
           (st/emit! (workspace/distort-text id))))

        on-offset-change
        (mf/use-fn
         (mf/deps id)
         (fn [value]
           (when (number? value)
             (st/emit! (workspace/update-text-path [id] {:start-offset (/ value 100)})))))

        on-flip-change
        (mf/use-fn
         (mf/deps id)
         (fn [value]
           (st/emit! (workspace/update-text-path [id] {:flip (some? value)}))))

        on-show-change
        (mf/use-fn
         (mf/deps id)
         (fn [_]
           (st/emit! (workspace/toggle-guide id))))

        on-edit
        (mf/use-fn
         (mf/deps id)
         #(st/emit! (workspace/edit-text-path id)))

        on-detach
        (mf/use-fn
         (mf/deps id)
         #(st/emit! (workspace/detach-text-from-path id)))]

    [:section {:style {:max-width "var(--options-width)"}
               :aria-label (tr "exp.text-on-path.title")}
     [:> title-bar* {:collapsable has-path?
                     :collapsed (not open?)
                     :on-collapsed toggle-open
                     :title (tr "exp.text-on-path.title")}
      (when-not has-path?
        [:div {:style (:actions styles)}
         [:> icon-button* {:variant "ghost"
                           :aria-label (tr "exp.text-on-path.title")
                           :on-click toggle-dropdown
                           :icon i/add}]
         [:& dropdown {:show show-dropdown?
                       :on-close hide-dropdown}
          [:div {:style (:add-options styles)}
           [:button {:style (:add-option styles)
                     :on-click on-put}
            (tr "exp.text-on-path.put")]
           [:button {:style (:add-option styles)
                     :on-click on-distort}
            (tr "exp.text-on-path.distort")]]]])]
     (when (and has-path? open?)
       [:div {:style (:content styles)}
        [:div {:style (:options styles)}
         [:> radio-buttons* {:name (str "text-path-show-" id)
                             :selected (when shown "show")
                             :allow-empty true
                             :on-change on-show-change
                             :options [{:id (str "text-path-show-" id)
                                        :value "show"
                                        :label (tr "exp.text-on-path.show")
                                        :icon i/shown}]}]
         [:> icon-button* {:variant "secondary"
                           :aria-label (tr "exp.text-on-path.edit")
                           :icon i/path
                           :on-click on-edit}]
         [:> icon-button* {:variant "secondary"
                           :aria-label (tr "exp.text-on-path.detach")
                           :icon i/detach
                           :on-click on-detach}]
         (when-not envelope?
           [:*
            [:> radio-buttons* {:name (str "text-path-flip-" id)
                                :selected (when flip "flip")
                                :allow-empty true
                                :on-change on-flip-change
                                :options [{:id (str "text-path-flip-" id)
                                           :value "flip"
                                           :label (tr "exp.text-on-path.flip")
                                           :icon i/flip-vertical}]}]
            [:div {:style (:offset-input styles)}
             [:> numeric-input* {:property (tr "exp.text-on-path.start-offset")
                                 :icon i/percentage
                                 :placeholder "--"
                                 :min 0
                                 :max 100
                                 :step 0.1
                                 :value (offset->percent shape)
                                 :on-change on-offset-change}]]])]])]))

(mf/defc text-menu*
  "Version of core's text options: the options of a text on a curve
  follow them, for a single text."
  [{:keys [ids type]}]
  (let [id        (when (and (= type :text) (= 1 (count ids)))
                    (first ids))
        shape-ref (mf/with-memo [id]
                    (refs/object-by-id id))
        shape     (mf/deref shape-ref)]
    [:*
     [:> kitchen/next*]
     (when (some? shape)
       [:> text-path-menu* {:shape shape}])]))

(mf/defc menu-entry*
  "An entry of core's context menu, with its class names."
  {::mf/private true}
  [{:keys [title on-click]}]
  (let [on-click (mf/use-fn
                  (mf/deps on-click)
                  (fn [event]
                    (st/emit! dw/hide-context-menu)
                    (on-click event)))]
    [:li {:class "main_ui_workspace_context_menu__menu-item"
          :on-click on-click}
     [:span {:class "main_ui_workspace_context_menu__menu-item-title"} title]]))

(mf/defc context-menu-path*
  "Version of core's path entries of the context menu: lay the selected
  text on the other selected shape's curve, fill that shape with it, or
  take a text off its curve."
  [{:keys [shapes objects]}]
  (let [single?        (= (count shapes) 1)
        attach-pair    (when (some? objects)
                         (workspace/get-attach-pair objects shapes))
        can-attach?    (some? attach-pair)
        can-fill?      (and can-attach?
                            (workspace/can-fill-with-text? (second attach-pair)))
        text-on-curve  (when single?
                         (d/seek types/has-text-path? shapes))

        on-attach
        (mf/use-fn #(st/emit! (workspace/attach-text-to-path)))

        on-fill
        (mf/use-fn #(st/emit! (workspace/attach-text-to-path :envelope)))

        on-detach
        (mf/use-fn
         (mf/deps text-on-curve)
         #(st/emit! (workspace/detach-text-from-path (:id text-on-curve))))]
    [:*
     [:> kitchen/next*]

     (when can-attach?
       [:> menu-entry* {:title (tr "exp.text-on-path.attach")
                        :on-click on-attach}])

     (when can-fill?
       [:> menu-entry* {:title (tr "exp.text-on-path.fill-shape")
                        :on-click on-fill}])

     (when (some? text-on-curve)
       [:> menu-entry* {:title (tr "exp.text-on-path.detach-text")
                        :on-click on-detach}])]))
