;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.text-on-path.path-edit
  "Text on path: the path editor works on the curve of a text, and
  saving the curve keeps the text on it.

  Each version returns an event of core's type that handles a text on a
  curve and leaves any other shape to core's event."
  (:require
   [app.common.types.path :as path]
   [app.common.types.shape :as cts]
   [app.main.data.helpers :as dsh]
   [app.main.data.workspace.path.changes :as-alias changes]
   [app.main.data.workspace.path.edition :as-alias edition]
   [app.main.data.workspace.path.helpers :as helpers]
   [app.main.data.workspace.shapes :as dwsh]
   [app.main.data.workspace.undo :as dwu]
   [beicon.v2.core :as rx]
   [exp.text-on-path.fit :as fit]
   [exp.text-on-path.types :as types]
   [potok.v2.core :as ptk]))

(defn- normalize-content
  "Normalizes path content for persistence, as core's
  `finalize-path-content` does."
  [content]
  (-> (if (= (-> content last :command) :move-to)
        (take (dec (count content)) content)
        content)
      (path/close-loops)))

(defn- get-curve-changes
  "The events that save the edited curve of text `shape`. An empty curve
  keeps the old one."
  [state shape]
  (let [id           (:id shape)
        old-content  (get-in state [:workspace-local :edit-path id :old-content])
        edit-content (get-in state [:workspace-drawing :object :content])
        new-content  (some-> edit-content normalize-content)]
    (if (or (nil? old-content)
            (nil? edit-content)
            (= old-content edit-content)
            (= (path/close-loops old-content) new-content)
            (empty? new-content))
      (rx/empty)
      (let [undo-id (js/Symbol)]
        (rx/of (dwu/start-undo-transaction undo-id)
               (dwsh/update-shapes [id] #(types/set-content % new-content)
                                   {:reg-objects? true})
               (fit/fit-box id)
               (dwu/commit-undo-transaction undo-id))))))

(defn finalize-path-content
  "Version of core's `finalize-path-content`: the edited curve of a
  text replaces its curve, and the text stays a text."
  [{:keys [next]} id]
  (let [event (next id)]
    (ptk/reify ::changes/finalize-path-content
      ptk/WatchEvent
      (watch [_ state stream]
        (let [shape (get (dsh/lookup-page-objects state) id)]
          (if (types/has-text-path? shape)
            (get-curve-changes state shape)
            (ptk/watch event state stream)))))))

(defn- start-curve-edit
  "Opens the curve of text `shape` in the path editor, as core's
  `start-path-edit` opens a path."
  [state shape]
  (let [id    (:id shape)
        ;; A record, as core's editor stores: the viewport draws its
        ;; draw area, where the text follows the curve, only for one.
        ;; Not `cts/create-shape`, which would write it to the renderer.
        curve (cts/map->Shape (types/curve-shape shape))]
    (-> state
        (assoc-in [:workspace-drawing :object] curve)
        (update-in [:workspace-local :edit-path id]
                   (fn [state]
                     (let [state (if state
                                   (if (= :move (:edit-mode state))
                                     (assoc state :edit-mode :draw)
                                     state)
                                   {:edit-mode :move
                                    :selection helpers/empty-selection
                                    :hover helpers/empty-selection
                                    :handler-types {}
                                    :snap-toggled true})]
                       (assoc state :old-content (:content curve))))))))

(defn start-path-edit
  "Version of core's `start-path-edit`: the editor works on the curve
  of a text, not on the text turned into a path."
  [{:keys [next]} id]
  (let [event (next id)]
    (ptk/reify ::edition/start-path-edit
      ptk/UpdateEvent
      (update [_ state]
        (let [shape (get (dsh/lookup-page-objects state) id)]
          (if (types/has-text-path? shape)
            (start-curve-edit state shape)
            (ptk/update event state))))

      ptk/WatchEvent
      (watch [_ state stream]
        (ptk/watch event state stream)))))
