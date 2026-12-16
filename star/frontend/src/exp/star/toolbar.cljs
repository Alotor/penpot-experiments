;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.star.toolbar
  "Stars in the toolbar: a tool in the shapes group, after the rectangle."
  (:require
   [app.kitchen.runtime :as kitchen]
   [app.main.data.workspace.drawing :as dwd]
   [app.main.data.workspace.edition :as dwe]
   [app.main.store :as st]
   [app.util.dom :as dom]
   [app.util.i18n :refer [tr]]
   [beicon.v2.core :as rx]
   [exp.star.tool :as tool]
   [rumext.v2 :as mf]))

(defn- select-tool
  []
  (st/emit! :interrupt
            (dwe/clear-edition-mode)
            (dwd/select-for-drawing tool/tool)))

(defn tool-label
  "Version of `app.main.ui.workspace.top-toolbar/tool-label`."
  [{:keys [next]} id]
  (if (= tool/tool id)
    (tr "exp.star.tool" tool/shortcut)
    (next id)))

(mf/defc group-tool*
  "Version of `app.main.ui.workspace.top-toolbar/group-tool*`: the star
  joins the shapes group, after the rectangle, which selects it on the
  star's shortcut. Core shows the toolbar only where the user can edit."
  [{:keys [group on-select-tool]}]
  (let [shapes? (contains? (:tools group) :rect)
        group   (mf/with-memo [group shapes?]
                  (cond-> group
                    shapes? (update :tools assoc tool/tool {:icon tool/icon})))
        on-select-tool
        (mf/use-fn
         (mf/deps on-select-tool)
         (fn [event]
           (if (= tool/tool-name (dom/get-data (dom/get-current-target event) "tool"))
             (select-tool)
             (on-select-tool event))))]

    (mf/with-effect [shapes?]
      (when shapes?
        (let [subs (->> st/stream
                        (rx/filter #(= tool/select-event %))
                        (rx/subs! (fn [_] (select-tool))))]
          #(rx/dispose! subs))))

    [:> kitchen/next* {:group group :on-select-tool on-select-tool}]))
