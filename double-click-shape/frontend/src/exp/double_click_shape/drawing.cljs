;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.double-click-shape.drawing
  "Double click to create the last shape: remembers the type and size
  of the last box drawn (rectangle, ellipse or board). Core's drawing
  namespace requires this one, so it only names that namespace through
  `:as-alias`, which loads nothing."
  (:require
   [app.main.data.workspace.drawing.common :as-alias dwdc]
   [potok.v2.core :as ptk]))

(def ^:private box-types
  #{:rect :circle :frame})

(def ^:private default-size
  "Core's size for a shape made with a single click."
  100)

(defn get-last-shape
  "Returns `{:type :width :height}` of the last box drawn, or nil."
  [state]
  (get state ::last-shape))

(defn- remember-last-shape
  [state]
  (let [{:keys [object] :as drawing} (get state :workspace-drawing)]
    (if (and (:initialized? object) (contains? box-types (:type object)))
      (assoc state ::last-shape
             (if (:click-draw? object)
               {:type   (:type object)
                :width  (get drawing :width default-size)
                :height (get drawing :height default-size)}
               {:type   (:type object)
                :width  (:width object)
                :height (:height object)}))
      state)))

(defn handle-finish-drawing
  "Wraps core's event: first remembers the shape, then lets core add
  it. Keeps core's event type, which the drawing flow waits for."
  [{:keys [next]}]
  (let [event (next)]
    (ptk/reify ::dwdc/handle-finish-drawing
      ptk/UpdateEvent
      (update [_ state]
        (remember-last-shape state))

      ptk/WatchEvent
      (watch [_ state stream]
        (ptk/watch event state stream)))))
