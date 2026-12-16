;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.comment-reactions.comments
  "Comment reactions: the reactions under each comment of an open
  thread, with a picker to add one. Core's `app.main.ui.comments` loads
  this namespace, so it can't load that one back."
  (:require-macros [app.main.style :as stl])
  (:require
   [app.kitchen.runtime :as kitchen]
   [app.main.store :as st]
   [app.util.dom :as dom]
   [app.util.i18n :refer [tr]]
   [exp.comment-reactions.emoji :as emoji]
   [exp.comment-reactions.events :as events]
   [okulary.core :as l]
   [rumext.v2 :as mf]))

(defn- make-reactions-ref
  [comment-id]
  (l/derived #(get-in % [:exp.comment-reactions/reactions comment-id]) st/state))

(def ^:private ref:profile-id
  (l/derived :profile-id st/state))

(mf/defc reactions-bar*
  [{:keys [comment-id]}]
  (let [reactions-ref (mf/with-memo [comment-id] (make-reactions-ref comment-id))
        reactions     (mf/deref reactions-ref)
        profile-id    (mf/deref ref:profile-id)
        picker?       (mf/use-state false)

        on-toggle
        (mf/use-fn
         (mf/deps comment-id)
         (fn [event]
           (dom/stop-propagation event)
           (let [value (dom/get-data (dom/get-current-target event) "emoji")]
             (reset! picker? false)
             (st/emit! (events/toggle-reaction comment-id value)))))

        on-open-picker
        (mf/use-fn
         (fn [event]
           (dom/stop-propagation event)
           (swap! picker? not)))]

    [:div {:class (stl/css :reactions)
           :data-testid "comment-reactions"}
     (for [value emoji/emoji
           :let [people (get reactions value)]
           :when (seq people)]
       [:button {:key value
                 :type "button"
                 :class (stl/css-case :reaction true
                                      :mine (contains? people profile-id))
                 :aria-pressed (contains? people profile-id)
                 :data-emoji value
                 :on-click on-toggle}
        [:span value] [:span {:class (stl/css :count)} (count people)]])

     [:button {:type "button"
               :class (stl/css :add)
               :aria-label (tr "exp.comment-reactions.add")
               :aria-expanded @picker?
               :on-click on-open-picker}
      "+"]

     (when @picker?
       [:div {:class (stl/css :picker)
              :role "menu"}
        (for [value emoji/emoji]
          [:button {:key value
                    :type "button"
                    :role "menuitem"
                    :class (stl/css :picker-option)
                    :data-emoji value
                    :on-click on-toggle}
           value])])]))

(mf/defc comment-floating-thread-item*
  "Core's comment in an open thread, with its reactions under it."
  [{:keys [comment]}]
  [:*
   [:> kitchen/next*]
   [:> reactions-bar* {:comment-id (:id comment)}]])
