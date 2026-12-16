;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.notes-in-plugins.plugin
  "Notes in plugins: `penpot.experiments.notesInPlugins.list()` gives the
  notes on the layers of the current page, and
  `shape.experiments.notesInPlugins.note` reads and writes a layer's
  note. The notes are those of the shape notes experiment.

  This namespace is in the main module, with the plugin runtime, so it
  can't load `app.plugins.shape` or `app.plugins.api`: they load it."
  (:require
   [app.main.data.helpers :as dsh]
   [app.main.data.workspace.shapes :as dwsh]
   [app.main.store :as st]
   [app.plugins.register :as r]
   [app.plugins.utils :as u]
   [app.util.object :as obj]
   [cuerdas.core :as str]
   [exp.shape-notes.data :as notes]))

(defn get-notes
  "Returns the `{:shape-id :name :note}` of the shapes in `objects` with
  a note, sorted by name."
  [objects]
  (->> (vals objects)
       (keep (fn [{:keys [id name] :as shape}]
               (when-let [note (:exp.shape-notes/note shape)]
                 {:shape-id id :name name :note note})))
       (sort-by (juxt :name :shape-id))))

(defn set-note
  "Returns `shape` with the note `text`, or without a note when it is
  blank."
  [shape text]
  (if (str/blank? text)
    (dissoc shape :exp.shape-notes/note)
    (assoc shape :exp.shape-notes/note (str/trim text))))

(defn- create-context
  [plugin-id]
  (obj/reify {:name "NotesInPlugins"}
    :list
    (fn []
      (if (r/check-permission plugin-id "content:read")
        (->> (get-notes (dsh/lookup-page-objects @st/state))
             (map (fn [{:keys [shape-id name note]}]
                    #js {:shapeId (str shape-id) :name name :note note}))
             (into-array))
        (u/not-valid plugin-id :list "Plugin doesn't have 'content:read' permission")))))

(defn- create-shape
  [plugin-id file-id page-id id]
  (obj/reify {:name "ShapeNotes"}
    :note
    {:get (fn [] (:exp.shape-notes/note (u/locate-shape file-id page-id id)))
     :set (fn [value]
            (cond
              (not (r/check-permission plugin-id "content:write"))
              (u/not-valid plugin-id :note "Plugin doesn't have 'content:write' permission")

              (nil? (u/locate-shape file-id page-id id))
              (u/not-valid plugin-id :note "The shape doesn't exist")

              (not (u/page-active? page-id))
              (u/not-valid plugin-id :note "Cannot modify a page that is not currently active")

              (not (or (nil? value) (string? value)))
              (u/not-valid plugin-id :note value)

              (> (count (str/trim (or value ""))) notes/max-length)
              (u/not-valid plugin-id :note (str "Notes have at most " notes/max-length " characters"))

              :else
              (st/emit! (dwsh/update-shapes [id] #(set-note % value) {:page-id page-id}))))}))

(def contribution
  {:context create-context
   :shape create-shape})
