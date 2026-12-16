;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.motion-styles.workspace
  "Motion styles in the workspace: a section under the measures to give a
  layer a style or detach it, and a section in the assets sidebar that
  lists each file's styles, where the open file's can grow an entry or
  go."
  (:require-macros [app.main.style :as stl])
  (:require
   [app.common.uuid :as uuid]
   [app.kitchen.runtime :as kitchen]
   [app.main.refs :as refs]
   [app.main.store :as st]
   [app.main.ui.components.title-bar :refer [title-bar*]]
   [app.main.ui.ds.buttons.icon-button :refer [icon-button*]]
   [app.main.ui.ds.controls.select :refer [select*]]
   [app.main.ui.ds.foundations.assets.icon :as i]
   [app.main.ui.workspace.sidebar.assets.common :as cmm]
   [app.util.dom :as dom]
   [app.util.i18n :refer [tr]]
   [cuerdas.core :as str]
   [exp.motion-styles.data :as data]
   [exp.motion-styles.events :as events]
   [rumext.v2 :as mf]))

(def contribution
  {})

(def section-id
  "The assets filter's id for the styles section."
  "exp.motion-styles")

(def ^:private asset-type
  :exp.motion-styles/styles)

(defn get-summary
  "A style's entries, said short: their count and how long they play."
  [entries]
  (tr "exp.motion-styles.summary" (count entries) (data/get-duration entries)))

(defn get-options
  "Returns the select options for the styles of `libraries`: the open
  file's first, then each library's, by name. An option's id names the
  file and the style."
  [libraries file-id]
  (->> libraries
       (sort-by (fn [[id file]] [(not= id file-id) (:name file)]))
       (mapcat (fn [[id file]]
                 (->> (vals (data/get-styles (:data file)))
                      (sort-by :name)
                      (map (fn [style]
                             {:id (str id "/" (:id style))
                              :label (if (= id file-id)
                                       (:name style)
                                       (str (:name file) " / " (:name style)))})))))
       (vec)))

(defn find-style
  "Returns `[file-id style]` for the option `option-id`."
  [libraries option-id]
  (let [[file-id id] (map uuid/parse (str/split option-id "/"))]
    (when-let [style (data/get-style (get-in libraries [file-id :data]) id)]
      [file-id style])))

(defn get-common-ref
  "Returns the reference all the layers `ids` of `objects` share, or nil."
  [objects ids]
  (let [refs (into #{} (map #(data/get-ref (get objects %))) ids)]
    (when (= 1 (count refs))
      (first refs))))

;; ---- Layer menu

(mf/defc style-row*
  {::mf/private true}
  [{:keys [ids]}]
  (let [libraries (mf/deref refs/libraries)
        objects   (mf/deref refs/workspace-page-objects)
        file-id   (:id (mf/deref refs/file))
        ref       (get-common-ref objects ids)
        style     (when ref
                    (data/get-style (get-in libraries [(:file-id ref) :data]) (:id ref)))
        entries   (when ref
                    (:exp.motion-styles/entries (get objects (first ids))))
        options   (mf/with-memo [libraries file-id]
                    (get-options libraries file-id))

        on-select
        (mf/use-fn
         (mf/deps ids libraries)
         (fn [option-id]
           (when-let [[file-id style] (find-style libraries option-id)]
             (st/emit! (events/apply-style ids style file-id)))))

        on-detach
        (mf/use-fn
         (mf/deps ids)
         #(st/emit! (events/detach-style ids)))]

    [:div {:class (stl/css :row) :data-testid "exp-motion-styles-row"}
     [:div {:class (stl/css :main)}
      (cond
        (some? ref)
        [:div {:class (stl/css :linked)}
         [:span {:class (stl/css :ellipsis)}
          (or (:name style) (tr "exp.motion-styles.missing"))]
         [:span {:class (stl/css :summary)} (get-summary entries)]]

        (seq options)
        [:> select* {:options options
                     :placeholder (tr "exp.motion-styles.use")
                     :on-change on-select}]

        :else
        [:div {:class (stl/css :linked :empty)}
         (tr "exp.motion-styles.none")])]

     (when (some? ref)
       [:div {:class (stl/css :action)}
        [:> icon-button* {:variant "ghost"
                          :aria-label (tr "exp.motion-styles.detach")
                          :on-click on-detach
                          :icon i/detach}]])]))

(mf/defc style-section*
  {::mf/private true}
  [{:keys [ids]}]
  (let [open*  (mf/use-state true)
        open?  (deref open*)
        toggle (mf/use-fn #(swap! open* not))]
    [:section {:class (stl/css :element-set)
               :aria-label (tr "exp.motion-styles.section")}
     [:div {:class (stl/css :element-title)}
      [:> title-bar* {:collapsable true
                      :collapsed (not open?)
                      :on-collapsed toggle
                      :title (tr "exp.motion-styles.section")}]]
     (when open?
       [:> style-row* {:ids ids}])]))

(mf/defc measures-menu*
  "Version of the measures menu: core's, and the style section under it."
  [{:keys [ids]}]
  [:*
   [:> kitchen/next*]
   [:> style-section* {:ids ids}]])

;; ---- Assets sidebar

(defn get-section-options
  "Version of the assets filter entries: the others, and the styles."
  [{:keys [next]} on-change]
  (conj (next on-change)
        {:name (tr "exp.motion-styles.section")
         :id section-id
         :handler on-change}))

(mf/defc style-item*
  {::mf/private true}
  [{:keys [style file-id is-local]}]
  (let [selected (mf/deref refs/selected-shapes)

        on-click
        (mf/use-fn
         (mf/deps selected style file-id)
         (fn [event]
           (dom/stop-propagation event)
           (when (seq selected)
             (st/emit! (events/apply-style selected style file-id)))))

        on-add-entry
        (mf/use-fn
         (mf/deps style)
         (fn [event]
           (dom/stop-propagation event)
           (let [types (vec (sort data/animation-types))]
             (st/emit! (events/add-entry (:id style)
                                         (nth types (mod (count (:entries style)) (count types))))))))

        on-delete
        (mf/use-fn
         (mf/deps style)
         (fn [event]
           (dom/stop-propagation event)
           (st/emit! (events/delete-style (:id style)))))]

    [:div {:class (stl/css :asset-list-item)
           :title (get-summary (:entries style))
           :on-click on-click
           :data-testid "exp-motion-style"}
     [:span {:class (stl/css :item-name)} (:name style)]
     (when is-local
       [:div {:class (stl/css :actions)}
        [:> icon-button* {:variant "ghost"
                          :aria-label (tr "exp.motion-styles.add-entry")
                          :on-click on-add-entry
                          :icon i/add}]
        [:> icon-button* {:variant "ghost"
                          :aria-label (tr "exp.motion-styles.delete")
                          :on-click on-delete
                          :icon i/remove}]])]))

(mf/defc styles-section*
  {::mf/private true}
  [{:keys [file-id is-local styles is-open]}]
  (let [on-add
        (mf/use-fn
         (mf/deps styles)
         (fn [event]
           (dom/stop-propagation event)
           (st/emit! (events/add-style (tr "exp.motion-styles.default-name" (inc (count styles)))))))]
    [:> cmm/asset-section* {:file-id file-id
                            :title (tr "exp.motion-styles.section")
                            :section asset-type
                            :assets-count (count styles)
                            :icon i/play
                            :is-open is-open}
     (when is-local
       [:> cmm/asset-section-block* {:role :title-button}
        [:> icon-button* {:variant "ghost"
                          :aria-label (tr "exp.motion-styles.add")
                          :on-click on-add
                          :icon i/add}]])
     [:> cmm/asset-section-block* {:role :content}
      (for [style styles]
        [:> style-item* {:key (str (:id style))
                         :style style
                         :file-id file-id
                         :is-local is-local}])]]))

(mf/defc file-library-content*
  "Version of a library's assets: the other sections, then its styles.
  With the styles filter, only them."
  [{:keys [file is-local filters open-status-ref]}]
  (let [section     (:section filters)
        only-ours?  (= section section-id)
        file-id     (:id file)
        files       (mf/deref refs/files)
        open-status (mf/deref open-status-ref)
        styles      (mf/with-memo [files file-id filters]
                      (-> (vals (data/get-styles (get-in files [file-id :data])))
                          (cmm/apply-filters filters)))
        searching?  (not (str/empty? (:term filters)))]
    [:*
     (when-not only-ours?
       [:> kitchen/next*])
     (when (and (or only-ours? (= section "all"))
                (or (seq styles) is-local (not searching?)))
       [:> styles-section* {:file-id file-id
                            :is-local is-local
                            :styles styles
                            :is-open (or (and searching? (> 60 (count styles)))
                                         (get open-status asset-type false))}])]))
