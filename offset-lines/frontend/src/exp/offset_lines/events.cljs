;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.offset-lines.events
  "Offset lines (see `exp.offset-lines.geom`): a group of paths parallel
  to the outline of a shape, its source, which it holds hidden; made
  from a shape and made again as its settings change, but in a copy of
  a component, which takes them from its main. Ported from the fork's
  `app.main.data.workspace.offset-lines`."
  (:require
   [app.common.data :as d]
   [app.common.files.changes-builder :as pcb]
   [app.common.schema :as sm]
   [app.common.types.component :as ctk]
   [app.common.types.shape :as cts]
   [app.common.uuid :as uuid]
   [app.main.data.changes :as dch]
   [app.main.data.helpers :as dsh]
   [app.main.data.workspace.groups :as dwg]
   [app.main.data.workspace.selection :as dws]
   [app.main.data.workspace.undo :as dwu]
   [beicon.v2.core :as rx]
   [exp.offset-lines.data :as data]
   [exp.offset-lines.geom :as geom]
   [potok.v2.core :as ptk]))

(defn- line-shapes
  "The paths of the lines `spec` makes from `source`, in the group
  `group-id` of the board `frame-id`."
  [source spec group-id frame-id]
  (into []
        (map
         (fn [{:keys [number content color opacity width]}]
           (cts/setup-shape {:id (uuid/next)
                             :type :path
                             ;; by its number, which accents name
                             :name (str "Line " number)
                             :content content
                             :parent-id group-id
                             :frame-id frame-id
                             :exp.offset-lines/role :line
                             :fills []
                             :strokes [{:stroke-color color
                                        :stroke-opacity opacity
                                        :stroke-width width
                                        :stroke-style :solid
                                        :stroke-alignment :center}]})))
        (geom/lines source spec)))

(defn editable?
  "Whether the offset lines of `group` of `objects` can be made again: it
  holds their source (see `geom/layers-of`) and is no copy of a component,
  which takes them from its main."
  [objects group]
  (boolean (and (some? (geom/layers-of objects group))
                (not (ctk/in-component-copy? group)))))

(defn set-offset-lines
  "Make the lines of the group of offset lines `group-id` again, its
  settings with `changes` taken into them (see `geom/defaults`): the lines
  it made go, its source stays hidden, what else it holds stays. The
  first time, `source-id` is the layer they are made from. Nothing when
  the group cannot make them (see `editable?`)."
  ([group-id] (set-offset-lines group-id nil nil))
  ([group-id changes] (set-offset-lines group-id changes nil))
  ([group-id changes source-id]
   (ptk/reify ::set-offset-lines
     ptk/WatchEvent
     (watch [it state _]
       (let [page-id (:current-page-id state)
             objects (dsh/lookup-page-objects state page-id)
             group   (get objects group-id)
             layers  (if (some? source-id)
                       {:source source-id :lines []}
                       (geom/layers-of objects group))
             source  (get objects (:source layers))
             ;; a change to nil takes the setting away (no stripes)
             spec    (-> (merge geom/defaults (:exp.offset-lines/settings group) changes)
                         (dissoc :source)
                         (d/without-nils))]
         (if (and (some? group) (some? source)
                  (or (some? source-id) (editable? objects group)))
           (let [lines   (line-shapes source spec group-id (:frame-id group))
                 changes (-> (pcb/empty-changes it page-id)
                             (pcb/with-objects objects)
                             ;; named so the first time
                             (pcb/update-shapes [group-id] #(cond-> (assoc % :exp.offset-lines/settings spec)
                                                              (nil? (:exp.offset-lines/settings %)) (assoc :name "Offset lines")))
                             (pcb/update-shapes [(:id source)] #(assoc % :hidden true :exp.offset-lines/role :source))
                             (pcb/remove-objects (:lines layers))
                             (pcb/add-objects lines)
                             (pcb/resize-parents [group-id]))]
             (rx/of (dch/commit-changes changes)))
           (rx/empty)))))))

(defn make-offset-lines
  "Make offset lines of the shape `source-id` (see `geom/lines`): a group
  `group-id` (a new one without) holding it hidden and its lines, white
  outside, the colour of its first stroke inside, `spec` taken into
  them; in one undo step, the group selected when `select?`."
  ([source-id] (make-offset-lines source-id (uuid/next) nil true))
  ([source-id group-id spec select?]
   (ptk/reify ::make-offset-lines
     ptk/WatchEvent
     (watch [_ state _]
       (let [objects (dsh/lookup-page-objects state)
             source  (get objects source-id)
             stroke  (first (:strokes source))
             spec    (merge geom/defaults
                            (when-let [color (:stroke-color stroke)]
                              (when (sm/validate data/schema:six-digit-hex color)
                                {:inner-color color}))
                            spec)
             undo-id (js/Symbol)]
         (if (some? source)
           (rx/of (dwu/start-undo-transaction undo-id)
                  (dwg/group-shapes group-id [source-id])
                  (set-offset-lines group-id spec source-id)
                  (when select?
                    (dws/select-shapes (into (d/ordered-set) [group-id])))
                  (dwu/commit-undo-transaction undo-id))
           (rx/empty)))))))

(defn keeps-group?
  "Whether the group of offset lines `group` of `objects` stays once they
  are removed (see `remove-offset-lines`): it holds more than their
  source and lines, or has no source any more; else its source takes
  its place."
  [objects group]
  (let [{:keys [source lines]} (geom/layers-of objects group)
        others (remove (set (conj lines source)) (:shapes group))]
    (boolean (or (nil? source) (seq others)))))

(defn remove-offset-lines
  "The offset lines of the group `group-id` removed, in one undo step:
  its lines go and its source shows again, in place of the group unless
  the group stays (see `keeps-group?`). Nothing for a group without
  offset lines or in a copy of a component, which takes them from its
  main."
  [group-id]
  (ptk/reify ::remove-offset-lines
    ptk/WatchEvent
    (watch [it state _]
      (let [page-id (:current-page-id state)
            objects (dsh/lookup-page-objects state page-id)
            group   (get objects group-id)
            ;; without a source, the lines by their role
            {:keys [source lines]}
            (or (geom/layers-of objects group)
                {:lines (filterv #(= :line (get-in objects [% :exp.offset-lines/role])) (:shapes group))})
            keep?   (keeps-group? objects group)
            changes (-> (pcb/empty-changes it page-id)
                        (pcb/with-objects objects)
                        (pcb/remove-objects lines)
                        (cond-> (some? source)
                          (pcb/update-shapes [source] #(-> % (assoc :hidden false) (dissoc :exp.offset-lines/role))))
                        (pcb/update-shapes [group-id] #(dissoc % :exp.offset-lines/settings))
                        (pcb/resize-parents [group-id]))
            undo-id (js/Symbol)]
        (if (and (some? (:exp.offset-lines/settings group)) (not (ctk/in-component-copy? group)))
          (rx/of (dwu/start-undo-transaction undo-id)
                 (dch/commit-changes changes)
                 (when-not keep?
                   (dwg/ungroup-shapes [group-id] :change-selection? true))
                 (dwu/commit-undo-transaction undo-id))
          (rx/empty))))))
