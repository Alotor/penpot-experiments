;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.mask-modes.workspace
  "Mask modes: over the measures of one masked group, how its mask
  keeps what the group holds."
  (:require
   [app.common.files.changes-builder :as pcb]
   [app.kitchen.runtime :as kitchen]
   [app.main.data.changes :as dch]
   [app.main.data.helpers :as dsh]
   [app.main.store :as st]
   [app.main.ui.components.select :refer [select]]
   [app.util.i18n :refer [tr]]
   [beicon.v2.core :as rx]
   [exp.mask-modes.data :as data]
   [potok.v2.core :as ptk]
   [rumext.v2 :as mf]))

(def ^:private section-style
  #js {:display "grid"
       :gap "var(--sp-xs)"
       :padding "var(--sp-s) var(--sp-m)"
       :color "var(--color-foreground-secondary)"
       :fontSize "var(--font-size-s)"})

(def ^:private title-style
  #js {:color "var(--color-foreground-primary)"
       :textTransform "uppercase"})

(defn set-mode
  "Sets the mode of the masked group `id` and sizes it again: an
  inverted mask spans all the group's children."
  [id mode]
  (ptk/reify ::set-mode
    ptk/WatchEvent
    (watch [it state _]
      (let [page-id (:current-page-id state)
            objects (dsh/lookup-page-objects state page-id)
            changes (-> (pcb/empty-changes it page-id)
                        (pcb/with-objects objects)
                        (pcb/update-shapes [id] #(data/set-mode % mode))
                        (pcb/resize-parents [id]))]
        (rx/of (dch/commit-changes changes)
               (ptk/data-event :layout/update {:ids [id]}))))))

(mf/defc mode-section*
  {::mf/private true}
  [{:keys [shape]}]
  (let [id      (:id shape)
        options (mf/with-memo []
                  [{:value :alpha :label (tr "exp.mask-modes.alpha")}
                   {:value :alpha-inverted :label (tr "exp.mask-modes.alpha-inverted")}
                   {:value :luma :label (tr "exp.mask-modes.luma")}
                   {:value :luma-inverted :label (tr "exp.mask-modes.luma-inverted")}])
        on-change (mf/use-fn
                   (mf/deps id)
                   (fn [mode]
                     (st/emit! (set-mode id mode))))]
    [:div {:style section-style :data-testid "exp-mask-modes"}
     [:div {:style title-style} (tr "exp.mask-modes.title")]
     [:& select {:default-value (data/get-mode shape)
                 :options options
                 :on-change on-change}]]))

(mf/defc measures-menu*
  "The mask mode of one masked group, and core's measures."
  [{:keys [shapes]}]
  (let [shape (when (= 1 (count shapes)) (first shapes))]
    [:*
     (when (true? (:masked-group shape))
       [:> mode-section* {:shape shape}])
     [:> kitchen/next*]]))
