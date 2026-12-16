;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.motion-styles.events
  "Motion styles in the workspace: add a style, add an entry to one,
  delete one, and make layers use one or stop."
  (:require
   [app.common.time :as ct]
   [app.common.uuid :as uuid]
   [app.main.data.changes :as dch]
   [app.main.data.helpers :as dsh]
   [app.main.data.workspace.libraries :as dwl]
   [app.main.data.workspace.shapes :as dwsh]
   [app.main.data.workspace.undo :as dwu]
   [beicon.v2.core :as rx]
   [exp.motion-styles.data :as data]
   [potok.v2.core :as ptk]))

(def ^:private asset-type
  :exp.motion-styles/styles)

(defn- set-change
  [style]
  {:type :exp.motion-styles/set-style :style style})

(defn- delete-change
  [id]
  {:type :exp.motion-styles/delete-style :id id})

(defn- commit-style
  "Commits `style` to the open file, where it was `old` (nil for a new
  one), and syncs the layers that use it."
  [origin old style]
  (ptk/reify ::commit-style
    ptk/WatchEvent
    (watch [_ state _]
      (let [file-id (:current-file-id state)
            undo-id (js/Symbol)]
        (rx/of (dwu/start-undo-transaction undo-id)
               (dch/commit-changes
                {:origin origin
                 :redo-changes [(set-change style)]
                 :undo-changes [(if old (set-change old) (delete-change (:id style)))]})
               (dwl/sync-file file-id file-id asset-type (:id style))
               (dwu/commit-undo-transaction undo-id))))))

(defn add-style
  "Adds a style named `name` to the open file, with a fade in. Its id is
  `id`."
  ([name]
   (add-style (uuid/next) name))
  ([id name]
   (commit-style ::add-style nil {:id id
                                  :name name
                                  :modified-at (ct/now)
                                  :entries [(data/make-entry :fade [])]})))

(defn update-style
  "Changes the style `id` of the open file with `f`. The layers that use
  it follow."
  [id f]
  (ptk/reify ::update-style
    ptk/WatchEvent
    (watch [_ state _]
      (when-let [old (data/get-style (dsh/lookup-file-data state) id)]
        (rx/of (commit-style ::update-style old (assoc (f old) :modified-at (ct/now))))))))

(defn add-entry
  "Adds to the style `id` a preset entry of `type`, after its others,
  while it holds fewer than the most."
  [id type]
  (update-style id (fn [style]
                     (cond-> style
                       (< (count (:entries style)) data/max-entries)
                       (update :entries conj (data/make-entry type (:entries style)))))))

(defn delete-style
  "Deletes the style `id` of the open file. Layers that use it keep
  their entries and the reference."
  [id]
  (ptk/reify ::delete-style
    ptk/WatchEvent
    (watch [_ state _]
      (when-let [old (data/get-style (dsh/lookup-file-data state) id)]
        (rx/of (dch/commit-changes
                {:origin ::delete-style
                 :redo-changes [(delete-change id)]
                 :undo-changes [(set-change old)]}))))))

(defn apply-style
  "Makes the layers `ids` use `style`, of the file `file-id`."
  [ids style file-id]
  (dwsh/update-shapes ids #(data/use-style % style file-id)
                      {:attrs [:exp.motion-styles/ref :exp.motion-styles/entries]}))

(defn detach-style
  [ids]
  (dwsh/update-shapes ids data/detach {:attrs [:exp.motion-styles/ref]}))
