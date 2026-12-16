;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.motion-styles.data
  "Motion styles, a probe of the timeline fork's animation styles: a
  file's list of styles, each a list of preset and keyframe entries, as
  the fork holds them, and a layer that uses one by reference with a
  copy of its entries. No timelines and no playback.

  The fork keeps its styles under `:animation-styles` and lets only
  timeline tracks use them (`:style-ref-id`, `:style-ref-file`). Here a
  layer stands in for a track: it is what Kitchen's asset types reach."
  (:require
   [app.common.schema :as sm]
   [app.common.uuid :as uuid]))

;; ---- Entries: the fork's `app.common.types.animation`, cut down

(def ^:private easing-types
  ;; `app.common.types.shape.interactions/easing-types`
  #{:linear :ease :ease-in :ease-out :ease-in-out})

(def ^:private schema:easing
  [:multi {:dispatch (fn [v] (if (map? v) (some-> (:type v) keyword) :preset))}
   [:preset [::sm/one-of easing-types]]
   [:bezier [:map
             [:type [:= :bezier]]
             [:curve [:tuple ::sm/safe-number ::sm/safe-number ::sm/safe-number ::sm/safe-number]]]]
   [:spring [:map
             [:type [:= :spring]]
             [:stiffness ::sm/safe-number]
             [:damping ::sm/safe-number]
             [:mass ::sm/safe-number]]]])

(def properties
  "What keyframe entries animate: the fork's style properties without
  those of its 3D, camera, light, layout, text and stroke work."
  #{:x :y :width :height :opacity :rotation :scale-x :scale-y
    :r1 :r2 :r3 :r4 :fill-color :fill-opacity :blur})

(def animation-types
  #{:fade :move :scale :rotate :blur})

(def ^:private schema:keys-entry
  [:map
   [:id ::sm/uuid]
   [:type [:= :keys]]
   [:property [::sm/one-of properties]]
   [:start ::sm/safe-int]
   [:duration ::sm/safe-int]
   [:keyframes [:vector {:min 1 :gen/max 4}
                [:map
                 [:time ::sm/safe-int]
                 [:value [:or ::sm/safe-number :app.common.types.color/hex-color]]
                 [:easing {:optional true} schema:easing]]]]])

(def ^:private schema:preset-entry
  [:map
   [:id ::sm/uuid]
   [:type [::sm/one-of animation-types]]
   [:direction [::sm/one-of #{:in :out}]]
   [:start ::sm/safe-int]
   [:duration ::sm/safe-int]
   [:easing {:optional true} schema:easing]
   [:amount {:optional true} ::sm/safe-number]
   [:offset-x {:optional true} ::sm/safe-number]
   [:offset-y {:optional true} ::sm/safe-number]])

(def schema:entry
  [:multi {:dispatch (fn [v]
                       (if (and (map? v) (= :keys (some-> (:type v) keyword)))
                         :keys
                         :preset))}
   [:keys schema:keys-entry]
   [:preset schema:preset-entry]])

(def max-entries
  32)

(def schema:entries
  [:vector {:min 1 :max max-entries :gen/max 4} schema:entry])

;; ---- Styles

(def schema:style
  [:map
   [:id ::sm/uuid]
   [:name :string]
   [:path {:optional true} [:maybe :string]]
   [:description {:optional true} [:maybe :string]]
   [:modified-at :app.common.time/inst]
   [:entries schema:entries]])

(def schema:ref
  [:map
   [:id ::sm/uuid]
   [:file-id ::sm/uuid]])

(defn get-styles
  [data]
  (get data :exp.motion-styles/styles))

(defn get-style
  [data id]
  (get-in data [:exp.motion-styles/styles id]))

(defn set-style
  "Change process: adds the style of the change, or replaces the one of
  its id."
  [data {:keys [style]}]
  (assoc-in data [:exp.motion-styles/styles (:id style)] style))

(defn delete-style
  "Change process: removes the style `id`."
  [data {:keys [id]}]
  (let [styles (dissoc (get-styles data) id)]
    (if (empty? styles)
      (dissoc data :exp.motion-styles/styles)
      (assoc data :exp.motion-styles/styles styles))))

(defn make-entry
  "Returns a preset entry of `type` that starts after `entries`."
  [type entries]
  {:id (uuid/next)
   :type type
   :direction :in
   :start (reduce max 0 (map #(+ (:start %) (:duration %)) entries))
   :duration 300
   :easing :ease-out})

(defn get-duration
  "How long the entries of a style play, in ms."
  [entries]
  (reduce max 0 (map #(+ (:start %) (:duration %)) entries)))

;; ---- Layers that use them

(defn get-ref
  [shape]
  (get shape :exp.motion-styles/ref))

(defn sync-shape
  "Returns `shape` with the entries of `style`."
  [shape style]
  (assoc shape :exp.motion-styles/entries (:entries style)))

(defn use-style
  "Returns `shape` using `style`, of the file `file-id`."
  [shape style file-id]
  (-> shape
      (assoc :exp.motion-styles/ref {:id (:id style) :file-id file-id})
      (sync-shape style)))

(defn detach
  "Returns `shape` without its reference. It keeps the entries, as a
  track of the fork keeps its own after a detach."
  [shape]
  (dissoc shape :exp.motion-styles/ref))

(def contribution
  {:shape-attrs  {:exp.motion-styles/ref     {:schema schema:ref
                                              :sync-group :exp.motion-styles/motion-group}
                  :exp.motion-styles/entries {:schema schema:entries
                                              :sync-group :exp.motion-styles/motion-group}}
   :change-types {:exp.motion-styles/set-style
                  {:schema [:map
                            [:type [:= :exp.motion-styles/set-style]]
                            [:style schema:style]]
                   :process set-style}

                  :exp.motion-styles/delete-style
                  {:schema [:map
                            [:type [:= :exp.motion-styles/delete-style]]
                            [:id ::sm/uuid]]
                   :process delete-style}}
   :asset-types  {:exp.motion-styles/styles
                  {:schema [:map-of {:gen/max 3} ::sm/uuid schema:style]
                   :ref :exp.motion-styles/ref
                   :sync sync-shape
                   :change-types #{:exp.motion-styles/set-style
                                   :exp.motion-styles/delete-style}}}})
