;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.text-on-path.text-resize
  "Text on path: a text on a curve doesn't grow with its flat layout;
  its box grows to hold its bent glyphs instead.

  Each version returns an event of core's type that fits the texts on a
  curve and leaves the others to core's event."
  (:require
   [app.main.data.helpers :as dsh]
   [app.main.data.workspace.reflow :as wrf]
   [app.main.data.workspace.wasm-text :as-alias wasm-text]
   [beicon.v2.core :as rx]
   [exp.text-on-path.fit :as fit]
   [exp.text-on-path.types :as types]
   [potok.v2.core :as ptk]))

(defn resize-wasm-text
  "Version of core's `resize-wasm-text`: a text on a curve fits its box
  to its bent glyphs."
  ([kitchen id]
   (resize-wasm-text kitchen id nil))
  ([{:keys [next]} id opts]
   (let [event (next id opts)]
     (ptk/reify ::wasm-text/resize-wasm-text
       ptk/WatchEvent
       (watch [_ state stream]
         (let [shape (get (dsh/lookup-page-objects state) id)]
           (if (types/has-text-path? shape)
             (wrf/with-pending :text-resize [id]
               (rx/of (fit/fit-box id (select-keys opts [:undo-group]))))
             (ptk/watch event state stream))))))))

(defn resize-wasm-text-debounce-commit
  "Version of core's `resize-wasm-text-debounce-commit`: the texts on a
  curve in the batch fit their boxes before core resizes the others
  and closes the batch's undo transaction."
  [{:keys [next]}]
  (let [event (next)]
    (ptk/reify ::wasm-text/resize-wasm-text-debounce-commit
      ptk/WatchEvent
      (watch [_ state stream]
        (let [ids     (get state ::wasm-text/resize-wasm-text-debounce-ids)
              {:keys [undo-group save-undo?]}
              (get state ::wasm-text/resize-wasm-text-debounce-opts)
              objects (dsh/lookup-page-objects state)
              opts    (cond-> {:ignore-touched true}
                        (some? undo-group) (assoc :undo-group undo-group)
                        (false? save-undo?) (assoc :save-undo? false))
              fits    (into []
                            (comp (distinct)
                                  (filter #(types/has-text-path? (get objects %)))
                                  (map #(fit/fit-box % opts)))
                            ids)]
          (rx/concat
           (rx/from fits)
           (or (ptk/watch event state stream) (rx/empty))))))))
