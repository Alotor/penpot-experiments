;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.file-sort.dashboard
  "Sort files: a menu above the files of a project, or of Drafts, to
  sort them by last change, name or creation date, ascending or
  descending. Core always lists them by last change, newest first. The
  `remember` variant keeps the chosen order in local storage;
  `per-visit` starts each visit with core's order."
  (:require
   [app.common.data :as d]
   [app.kitchen.runtime :as kitchen]
   [app.main.ui.ds.buttons.button :refer [button*]]
   [app.main.ui.ds.controls.select :refer [select*]]
   [app.main.ui.ds.tooltip :refer [tooltip*]]
   [app.util.i18n :refer [tr]]
   [app.util.storage :as storage]
   [cuerdas.core :as str]
   [rumext.v2 :as mf]))

(def contribution
  {})

(def ^:private default-directions
  "The direction each order starts with: names from A to Z, dates from
  the newest."
  {:modified :desc
   :name     :asc
   :created  :desc})

(def ^:private core-sort
  {:order :modified :direction :desc})

(defn sort-files
  "Returns `files` sorted by `order` (`:modified`, `:name` or
  `:created`) in `direction` (`:asc` or `:desc`). Names sort ignoring
  case and comparing the numbers in them by value."
  [files order direction]
  (let [sorted (case order
                 :name     (d/natural-sort-by (comp str/lower :name) files)
                 :created  (sort-by :created-at files)
                 :modified (sort-by :modified-at files))]
    (if (= direction :desc)
      (reverse sorted)
      sorted)))

(defn- get-saved-sort
  []
  (let [order     (get storage/global ::order)
        direction (get storage/global ::direction)]
    (if (and (contains? default-directions order)
             (contains? #{:asc :desc} direction))
      {:order order :direction direction}
      core-sort)))

;; The Design System has no A to Z and Z to A icons, and an experiment
;; can't add icons to core's sprite, so it draws its own in the style
;; of core's sort icons: an arrow down, and the letters in the order the
;; list follows.

(def ^:private icon-paths
  {:asc  (str "M1 11.5l2.5 3l2.5-3M3.5 14.5v-13"
              "M9 6.5L11.5 1.5L14 6.5M9.899 4.702h3.202"
              "M9.5 9.5h4L9 14.5h5")
   :desc (str "M1 11.5l2.5 3l2.5-3M3.5 14.5v-13"
              "M9.5 1.5h4L9 6.5h5"
              "M9 14.5L11.5 9.5L14 14.5M9.899 12.702h3.202")})

(mf/defc direction-icon*
  {::mf/private true}
  [{:keys [direction]}]
  [:svg {:view-box "0 0 16 16"
         :width "16"
         :height "16"
         :fill "none"
         :stroke "currentColor"
         :stroke-linecap "round"
         :stroke-linejoin "round"
         :aria-hidden true}
   [:path {:d (get icon-paths direction)}]])

(mf/defc direction-button*
  {::mf/private true}
  [{:keys [direction on-click]}]
  (let [tooltip-id (mf/use-id)
        label      (if (= direction :asc)
                     (tr "exp.file-sort.ascending")
                     (tr "exp.file-sort.descending"))]
    [:> tooltip* {:content label :id tooltip-id}
     [:> button* {:variant "ghost"
                  :aria-labelledby tooltip-id
                  :style {:display "grid"
                          :place-content "center"
                          :padding "0"
                          :inline-size "32px"
                          :block-size "32px"}
                  :data-testid "file-sort-direction"
                  :on-click on-click}
      [:> direction-icon* {:direction direction}]]]))

(mf/defc sort-menu*
  {::mf/private true}
  [{:keys [order direction on-order-change on-direction-change]}]
  (let [options [{:id "modified" :label (tr "exp.file-sort.modified")}
                 {:id "name" :label (tr "exp.file-sort.name")}
                 {:id "created" :label (tr "exp.file-sort.created")}]]
    [:div {:style {:display "flex"
                   :align-items "center"
                   :justify-content "flex-end"
                   :gap "var(--sp-s)"
                   :padding "var(--sp-m) var(--sp-l) 0"
                   :color "var(--color-foreground-secondary)"}
           :data-testid "file-sort-menu"}
     [:span {:id "file-sort-label"} (tr "exp.file-sort.sort-by")]
     [:div {:style {:inline-size "160px"}}
      [:> select* {:options options
                   :aria-labelledby "file-sort-label"
                   :default-selected (name order)
                   :on-change on-order-change}]]
     [:> direction-button* {:direction direction
                            :on-click on-direction-change}]]))

;; Takes core's place on the files page of a project or of Drafts: the
;; sort menu, then core's grid with the files in the chosen order.
;; Elsewhere (search, libraries, deleted files) it renders core's grid
;; unchanged.
(mf/defc grid*
  [{:keys [files origin]}]
  (let [remember? (= :remember (kitchen/use-variant))
        sort*     (mf/use-state #(if remember? (get-saved-sort) core-sort))
        current   (deref sort*)
        order     (:order current)
        direction (:direction current)

        sorted    (mf/with-memo [files order direction]
                    (some-> files (sort-files order direction)))

        update-sort
        (mf/use-fn
         (mf/deps remember? current)
         (fn [f]
           (let [value (f current)]
             (reset! sort* value)
             (when remember?
               (swap! storage/global assoc
                      ::order (:order value)
                      ::direction (:direction value))))))

        on-order-change
        (mf/use-fn
         (mf/deps update-sort)
         (fn [id]
           (let [order (keyword id)]
             (update-sort (constantly {:order order
                                       :direction (get default-directions order)})))))

        on-direction-change
        (mf/use-fn
         (mf/deps update-sort)
         (fn []
           (update-sort #(update % :direction {:asc :desc :desc :asc}))))]

    (if (and (= origin :files) (> (count files) 1))
      [:div {:style {:display "flex"
                     :flex-direction "column"
                     :block-size "100%"}}
       [:> sort-menu* {:order order
                       :direction direction
                       :on-order-change on-order-change
                       :on-direction-change on-direction-change}]
       [:div {:style {:flex "1" :min-block-size "0"}}
        [:> kitchen/next* {:files sorted}]]]
      [:> kitchen/next*])))
