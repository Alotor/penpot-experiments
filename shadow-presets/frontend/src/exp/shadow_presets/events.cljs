;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.shadow-presets.events
  "Shadow presets in the workspace: save the shadows of a shape as a
  preset, rename and delete one, and make shapes use one or stop."
  (:require
   [app.common.time :as ct]
   [app.common.uuid :as uuid]
   [app.main.data.changes :as dch]
   [app.main.data.helpers :as dsh]
   [app.main.data.workspace.libraries :as dwl]
   [app.main.data.workspace.shapes :as dwsh]
   [app.main.data.workspace.undo :as dwu]
   [beicon.v2.core :as rx]
   [exp.shadow-presets.data :as data]
   [potok.v2.core :as ptk]))

(def ^:private asset-type
  :exp.shadow-presets/presets)

(defn- set-change
  [preset]
  {:type :exp.shadow-presets/set-preset :preset preset})

(defn- delete-change
  [id]
  {:type :exp.shadow-presets/delete-preset :id id})

(defn- commit-preset
  "Commits `preset` to the open file, where it was `old` (nil for a new
  one), and syncs the shapes that use it."
  [origin old preset]
  (ptk/reify ::commit-preset
    ptk/WatchEvent
    (watch [_ state _]
      (let [file-id (:current-file-id state)
            undo-id (js/Symbol)]
        (rx/of (dwu/start-undo-transaction undo-id)
               (dch/commit-changes
                {:origin origin
                 :redo-changes [(set-change preset)]
                 :undo-changes [(if old (set-change old) (delete-change (:id preset)))]})
               (dwl/sync-file file-id file-id asset-type (:id preset))
               (dwu/commit-undo-transaction undo-id))))))

(defn add-preset
  "Saves `shadow`, a shape's shadows, as a new preset named `name` in
  the open file. Returns the event; the preset gets `id`."
  ([name shadow]
   (add-preset (uuid/next) name shadow))
  ([id name shadow]
   (commit-preset ::add-preset nil {:id id :name name :modified-at (ct/now) :shadow shadow})))

(defn update-preset
  "Changes the preset `id` of the open file with `f`, a function of the
  preset. The shapes that use it follow."
  [id f]
  (ptk/reify ::update-preset
    ptk/WatchEvent
    (watch [_ state _]
      (when-let [old (data/get-preset (dsh/lookup-file-data state) id)]
        (rx/of (commit-preset ::update-preset old (assoc (f old) :modified-at (ct/now))))))))

(defn rename-preset
  [id name]
  (update-preset id #(assoc % :name name)))

(defn delete-preset
  "Deletes the preset `id` of the open file. Shapes that use it keep
  their shadows and the reference, as with core's colors."
  [id]
  (ptk/reify ::delete-preset
    ptk/WatchEvent
    (watch [_ state _]
      (when-let [old (data/get-preset (dsh/lookup-file-data state) id)]
        (rx/of (dch/commit-changes
                {:origin ::delete-preset
                 :redo-changes [(delete-change id)]
                 :undo-changes [(set-change old)]}))))))

(defn apply-preset
  "Makes the shapes `ids` use `preset`, of the file `file-id`."
  [ids preset file-id]
  (dwsh/update-shapes ids #(data/use-preset % preset file-id)
                      {:attrs [:shadow :exp.shadow-presets/ref]}))

(defn detach-preset
  "Makes the shapes `ids` stop using their preset. They keep their
  shadows."
  [ids]
  (dwsh/update-shapes ids data/detach {:attrs [:exp.shadow-presets/ref]}))
