;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.comment-labels.comments
  "Comment labels: a label picker in the new thread form, and the label
  on each thread and in the comments sidebar. Core's
  `app.main.ui.comments` loads this namespace, so it can't load that
  one back."
  (:require-macros [app.main.style :as stl])
  (:require
   [app.kitchen.runtime :as kitchen]
   [app.main.store :as st]
   [app.util.dom :as dom]
   [app.util.i18n :refer [tr]]
   [exp.comment-labels.data :as data]
   [exp.comment-labels.events :as events]
   [okulary.core :as l]
   [rumext.v2 :as mf]))

(def ^:private ref:draft-label
  (l/derived #(get-in % [:comments-local :draft :exp.comment-labels/label]) st/state))

(def ^:private ref:draft?
  (l/derived #(some? (get-in % [:comments-local :draft])) st/state))

(def ^:private ref:labels
  (l/derived :exp.comment-labels/labels st/state))

(defn- get-label-text
  [label]
  (case label
    :question (tr "exp.comment-labels.question")
    :to-do    (tr "exp.comment-labels.to-do")))

(mf/defc label-chip*
  [{:keys [label]}]
  [:span {:class (stl/css-case :chip true
                               :question (= label :question)
                               :to-do (= label :to-do))
          :data-testid "comment-label"}
   (get-label-text label)])

(mf/defc label-picker*
  []
  (let [selected (mf/deref ref:draft-label)

        on-click
        (mf/use-fn
         (mf/deps selected)
         (fn [event]
           (dom/stop-propagation event)
           (let [label (keyword (dom/get-data (dom/get-current-target event) "label"))]
             (st/emit! (events/set-draft-label (when (not= label selected) label))))))]

    [:div {:class (stl/css :picker)
           :role "group"
           :aria-label (tr "exp.comment-labels.picker")}
     (for [label data/labels]
       [:button {:key (name label)
                 :type "button"
                 :class (stl/css-case :option true
                                      :selected (= label selected))
                 :aria-pressed (= label selected)
                 :data-label (name label)
                 :on-click on-click}
        (get-label-text label)])]))

(mf/defc comment-form-buttons*
  "Core's buttons of a comment form, with the label picker above them
  in the new thread form: the only form shown while there is a draft."
  []
  (let [draft? (mf/deref ref:draft?)]
    [:*
     (when draft?
       [:> label-picker*])
     [:> kitchen/next*]]))

(mf/defc comment-floating-thread-header*
  "Core's header of an open thread, with the thread's label."
  [{:keys [thread]}]
  (let [label (get (mf/deref ref:labels) (:id thread))]
    [:*
     [:> kitchen/next*]
     (when (some? label)
       [:div {:class (stl/css :header-label)}
        [:> label-chip* {:label label}]])]))

(mf/defc comment-sidebar-thread-item*
  "Core's item of a thread in the comments sidebar, with its label at the
  top right, next to the thread's number. The item draws its divider as
  its own bottom border, so the label goes over it, not after it."
  [{:keys [item]}]
  (let [label (get (mf/deref ref:labels) (:id item))]
    (if (some? label)
      [:div {:class (stl/css :sidebar-item)}
       [:> kitchen/next*]
       [:div {:class (stl/css :sidebar-label)}
        [:> label-chip* {:label label}]]]
      [:> kitchen/next*])))
