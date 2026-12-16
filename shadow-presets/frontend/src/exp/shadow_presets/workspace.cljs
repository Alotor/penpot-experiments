;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.shadow-presets.workspace
  "Shadow presets in the workspace: a row under the shadow menu to use
  a preset, stop using it or save the shadows as one, and a section in
  the assets sidebar that lists each file's presets."
  (:require
   [app.common.uuid :as uuid]
   [app.kitchen.runtime :as kitchen]
   [app.main.refs :as refs]
   [app.main.store :as st]
   [app.main.ui.ds.buttons.icon-button :refer [icon-button*]]
   [app.main.ui.ds.controls.select :refer [select*]]
   [app.main.ui.ds.foundations.assets.icon :as i]
   [app.main.ui.workspace.sidebar.assets.common :as cmm]
   [app.util.dom :as dom]
   [app.util.i18n :refer [tr]]
   [cuerdas.core :as str]
   [exp.shadow-presets.data :as data]
   [exp.shadow-presets.events :as events]
   [rumext.v2 :as mf]))

(def contribution
  {})

(def section-id
  "The assets filter's id for the presets section."
  "exp.shadow-presets")

(def ^:private asset-type
  :exp.shadow-presets/presets)

(def ^:private row-style
  #js {:display "flex"
       :alignItems "center"
       :gap "var(--sp-xs)"
       :padding "0 var(--sp-m) var(--sp-s)"
       :color "var(--color-foreground-secondary)"
       :fontSize "var(--font-size-s)"})

(def ^:private item-style
  #js {:display "flex"
       :alignItems "center"
       :justifyContent "space-between"
       :gap "var(--sp-xs)"
       :padding "0 var(--sp-s)"
       :minHeight "var(--sp-xxxl)"
       :cursor "pointer"
       :color "var(--color-foreground-primary)"})

;; ---- The presets each file offers

(defn get-options
  "Returns the select options for the presets of `libraries`, a map from
  file id to file: the open file's first, then each library's, by
  name. An option's id names the file and the preset."
  [libraries file-id]
  (->> libraries
       (sort-by (fn [[id file]] [(not= id file-id) (:name file)]))
       (mapcat (fn [[id file]]
                 (->> (vals (data/get-presets (:data file)))
                      (sort-by :name)
                      (map (fn [preset]
                             {:id (str id "/" (:id preset))
                              :label (if (= id file-id)
                                       (:name preset)
                                       (str (:name file) " / " (:name preset)))})))))
       (vec)))

(defn find-preset
  "Returns `[file-id preset]` for the option `option-id`."
  [libraries option-id]
  (let [[file-id id] (map uuid/parse (str/split option-id "/"))]
    (when-let [preset (data/get-preset (get-in libraries [file-id :data]) id)]
      [file-id preset])))

(defn get-common-ref
  "Returns the reference all the shapes `ids` of `objects` share, or nil."
  [objects ids]
  (let [refs (into #{} (map #(data/get-ref (get objects %))) ids)]
    (when (= 1 (count refs))
      (first refs))))

;; ---- Shadow menu

(mf/defc preset-row*
  {::mf/private true}
  [{:keys [ids values]}]
  (let [libraries (mf/deref refs/libraries)
        objects   (mf/deref refs/workspace-page-objects)
        file-id   (:id (mf/deref refs/file))
        ref       (get-common-ref objects ids)
        preset    (when ref
                    (data/get-preset (get-in libraries [(:file-id ref) :data]) (:id ref)))
        options   (mf/with-memo [libraries file-id]
                    (get-options libraries file-id))

        on-select
        (mf/use-fn
         (mf/deps ids libraries)
         (fn [option-id]
           (when-let [[file-id preset] (find-preset libraries option-id)]
             (st/emit! (events/apply-preset ids preset file-id)))))

        on-detach
        (mf/use-fn
         (mf/deps ids)
         #(st/emit! (events/detach-preset ids)))

        on-save
        (mf/use-fn
         (mf/deps values libraries file-id)
         (fn []
           (let [count (count (data/get-presets (get-in libraries [file-id :data])))]
             (st/emit! (events/add-preset (tr "exp.shadow-presets.default-name" (inc count))
                                          (into [] (map #(dissoc % :index)) values))))))]

    [:div {:style row-style :data-testid "exp-shadow-presets-row"}
     (cond
       (some? ref)
       [:*
        [:span (or (:name preset) (tr "exp.shadow-presets.missing"))]
        [:> icon-button* {:variant "ghost"
                          :aria-label (tr "exp.shadow-presets.detach")
                          :on-click on-detach
                          :icon i/detach}]]

       (seq options)
       [:> select* {:options options
                    :placeholder (tr "exp.shadow-presets.use")
                    :on-change on-select}]

       :else
       [:span (tr "exp.shadow-presets.none")])

     (when (and (nil? ref) (vector? values) (seq values))
       [:> icon-button* {:variant "ghost"
                         :aria-label (tr "exp.shadow-presets.save")
                         :on-click on-save
                         :icon i/add}])]))

(mf/defc shadow-menu*
  "Version of the shadow menu: core's, and the preset row under it."
  [{:keys [ids values]}]
  [:*
   [:> kitchen/next*]
   [:> preset-row* {:ids ids :values values}]])

;; ---- Assets sidebar

(defn get-section-options
  "Version of the assets filter entries: core's, and the presets."
  [{:keys [next]} on-change]
  (conj (next on-change)
        {:name (tr "exp.shadow-presets.section")
         :id section-id
         :handler on-change}))

(mf/defc preset-item*
  {::mf/private true}
  [{:keys [preset file-id is-local]}]
  (let [selected (mf/deref refs/selected-shapes)

        on-click
        (mf/use-fn
         (mf/deps selected preset file-id)
         (fn [event]
           (dom/stop-propagation event)
           (when (seq selected)
             (st/emit! (events/apply-preset selected preset file-id)))))

        on-delete
        (mf/use-fn
         (mf/deps preset)
         (fn [event]
           (dom/stop-propagation event)
           (st/emit! (events/delete-preset (:id preset)))))]

    [:div {:style item-style
           :title (str/join ", " (map #(name (:style %)) (:shadow preset)))
           :on-click on-click
           :data-testid "exp-shadow-preset"}
     [:span (:name preset)]
     (when is-local
       [:> icon-button* {:variant "ghost"
                         :aria-label (tr "exp.shadow-presets.delete")
                         :on-click on-delete
                         :icon i/remove}])]))

(mf/defc presets-section*
  {::mf/private true}
  [{:keys [file-id is-local presets is-open]}]
  [:> cmm/asset-section* {:file-id file-id
                          :title (tr "exp.shadow-presets.section")
                          :section asset-type
                          :assets-count (count presets)
                          :icon i/drop-shadow
                          :is-open is-open}
   [:> cmm/asset-section-block* {:role :content}
    (for [preset presets]
      [:> preset-item* {:key (str (:id preset))
                        :preset preset
                        :file-id file-id
                        :is-local is-local}])]])

(mf/defc file-library-content*
  "Version of a library's assets: core's sections, then its presets.
  With the presets filter, only them."
  [{:keys [file is-local filters open-status-ref]}]
  (let [section     (:section filters)
        only-ours?  (= section section-id)
        file-id     (:id file)
        files       (mf/deref refs/files)
        open-status (mf/deref open-status-ref)
        presets     (mf/with-memo [files file-id filters]
                      (-> (vals (data/get-presets (get-in files [file-id :data])))
                          (cmm/apply-filters filters)))
        searching?  (not (str/empty? (:term filters)))]
    [:*
     (when-not only-ours?
       [:> kitchen/next*])
     (when (and (or only-ours? (= section "all"))
                (or (seq presets) (not searching?)))
       [:> presets-section* {:file-id file-id
                             :is-local is-local
                             :presets presets
                             :is-open (or (and searching? (> 60 (count presets)))
                                          (get open-status asset-type false))}])]))
