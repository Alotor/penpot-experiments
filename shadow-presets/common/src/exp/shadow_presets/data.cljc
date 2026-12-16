;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.shadow-presets.data
  "Shadow presets: named lists of shadows a file keeps as assets, which
  other files use through a shared library.

  A shape that uses one keeps a reference, `{:id :file-id}`, and a copy
  of its shadows in core's `:shadow`, as a text keeps its typography's
  attributes. When the preset changes, library sync rewrites the copy.
  Detach drops the reference and keeps the copy; so does removing the
  experiment."
  (:require
   [app.common.schema :as sm]))

(def ^:private schema:shadow
  ;; A copy of `app.common.types.shape.shadow/schema:shadow`, without
  ;; references to library colors: a data namespace can't require it
  [:map
   [:id [:maybe ::sm/uuid]]
   [:style [:enum :drop-shadow :inner-shadow]]
   [:offset-x ::sm/safe-number]
   [:offset-y ::sm/safe-number]
   [:blur ::sm/non-negative-safe-number]
   [:spread ::sm/safe-number]
   [:hidden :boolean]
   [:color [:map
            [:color :app.common.types.color/hex-color]
            [:opacity [::sm/number {:min 0 :max 1}]]]]])

(def schema:preset
  [:map
   [:id ::sm/uuid]
   [:name :string]
   [:path {:optional true} :string]
   [:modified-at :app.common.time/inst]
   [:shadow [:vector {:min 1 :gen/max 3} schema:shadow]]])

(def schema:presets
  [:map-of {:gen/max 3} ::sm/uuid schema:preset])

(def schema:ref
  [:map
   [:id ::sm/uuid]
   [:file-id ::sm/uuid]])

;; ---- Presets in the file data

(defn get-presets
  "Returns the presets of the file data `data`, by id."
  [data]
  (get data :exp.shadow-presets/presets))

(defn get-preset
  [data id]
  (get-in data [:exp.shadow-presets/presets id]))

(defn set-preset
  "Change process: adds the preset of the change to the file data, or
  replaces the one with its id."
  [data {:keys [preset]}]
  (assoc-in data [:exp.shadow-presets/presets (:id preset)] preset))

(defn delete-preset
  "Change process: removes the preset `id` from the file data."
  [data {:keys [id]}]
  (let [presets (dissoc (get-presets data) id)]
    (if (empty? presets)
      (dissoc data :exp.shadow-presets/presets)
      (assoc data :exp.shadow-presets/presets presets))))

;; ---- Shapes that use them

(defn get-ref
  "Returns the reference of `shape` to the preset it uses, or nil."
  [shape]
  (get shape :exp.shadow-presets/ref))

(defn sync-shape
  "Returns `shape` with the shadows of `preset`."
  [shape preset]
  (assoc shape :shadow (:shadow preset)))

(defn use-preset
  "Returns `shape` using `preset`, of the file `file-id`."
  [shape preset file-id]
  (-> shape
      (assoc :exp.shadow-presets/ref {:id (:id preset) :file-id file-id})
      (sync-shape preset)))

(defn detach
  "Returns `shape` without its reference, keeping its shadows."
  [shape]
  (dissoc shape :exp.shadow-presets/ref))

(def contribution
  {:shape-attrs  {:exp.shadow-presets/ref {:schema schema:ref
                                           :sync-group :shadow-group}}
   :change-types {:exp.shadow-presets/set-preset
                  {:schema [:map
                            [:type [:= :exp.shadow-presets/set-preset]]
                            [:preset schema:preset]]
                   :process set-preset}

                  :exp.shadow-presets/delete-preset
                  {:schema [:map
                            [:type [:= :exp.shadow-presets/delete-preset]]
                            [:id ::sm/uuid]]
                   :process delete-preset}}
   :asset-types  {:exp.shadow-presets/presets
                  {:schema schema:presets
                   :ref :exp.shadow-presets/ref
                   :sync sync-shape
                   :change-types #{:exp.shadow-presets/set-preset
                                   :exp.shadow-presets/delete-preset}}}})
