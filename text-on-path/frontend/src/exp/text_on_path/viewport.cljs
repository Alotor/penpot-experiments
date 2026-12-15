;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.text-on-path.viewport
  "Text on path: the viewport while a curve is edited, the guides that
  show the curves, and the outline of a text on a curve."
  (:require
   [app.common.data :as d]
   [app.common.data.macros :as dm]
   [app.common.types.path :as path]
   [app.kitchen.runtime :as kitchen]
   [app.main.data.helpers :as dsh]
   [app.main.refs :as refs]
   [app.main.store :as st]
   [app.util.timers :as ts]
   [exp.text-on-path.renderer :as renderer]
   [exp.text-on-path.types :as types]
   [okulary.core :as l]
   [rumext.v2 :as mf]))

(def ^:private guides-ref
  (l/derived :exp.text-on-path/guides refs/workspace-local))

(defn path-edit-shape
  "Version of core's `path-edit-shape`: the curve of a text is drawn as
  a bare curve, without the text's fills."
  [{:keys [next]} drawing-obj stored]
  (if (types/has-text-path? stored)
    drawing-obj
    (next drawing-obj stored)))

(defn- restore
  "Shows text `id` on its saved curve again, once the editor closes."
  [id]
  (ts/schedule
   #(when-let [shape (get (dsh/lookup-page-objects @st/state) id)]
      (when (types/has-text-path? shape)
        (renderer/show shape)))))

(mf/defc curve-preview*
  "Keeps the text on the curve the path editor is changing: core hides
  the edited shape, and this shows it again, on the edited curve."
  {::mf/private true}
  [{:keys [text curve]}]
  (let [id            (:id text)
        modifiers-ref (mf/with-memo [id]
                        (l/derived #(dm/get-in % [:edit-path id :content-modifiers])
                                   refs/workspace-local))
        modifiers     (mf/deref modifiers-ref)
        content       (:content curve)]

    (mf/with-effect [id]
      #(restore id))

    ;; Scheduled after the viewport's own effect, which hides the shape.
    (mf/with-effect [text content modifiers]
      (when (seq content)
        (let [content (cond-> content
                        (some? modifiers) (path/apply-content-modifiers modifiers))
              timer   (ts/schedule
                       #(renderer/show (assoc-in text [:exp.text-on-path/path :content] content)))]
          #(d/close! timer))))

    nil))

(mf/defc draw-area*
  "Version of core's draw area: while the curve of a text is edited,
  the text follows it."
  [{:keys [shape]}]
  (let [id        (:id shape)
        text-ref  (mf/with-memo [id]
                    (refs/object-by-id id))
        text      (mf/deref text-ref)]
    [:*
     [:> kitchen/next*]
     (when (types/has-text-path? text)
       [:> curve-preview* {:text text :curve shape}])]))

(mf/defc guides*
  "The curves of the texts `ids`, dashed."
  {::mf/private true}
  [{:keys [ids objects zoom]}]
  [:g {:pointer-events "none"}
   (for [id ids
         :let [content (types/get-content (get objects id))]
         :when (some? content)]
     [:path {:key (dm/str id)
             :d (str (path/content content))
             :style {:fill "none"
                     :stroke "var(--color-accent-tertiary)"
                     :stroke-width (/ 1 zoom)
                     :stroke-dasharray (dm/str (/ 4 zoom) " " (/ 4 zoom))}}])])

(mf/defc shape-outlines*
  "Version of core's shape outlines: the curves the user shows follow
  them. Core hides the outlines while shapes move or are edited, and so
  hides the curves."
  [{:keys [objects zoom]}]
  (let [ids (mf/deref guides-ref)]
    [:*
     [:> kitchen/next*]
     (when (seq ids)
       [:> guides* {:ids ids :objects objects :zoom zoom}])]))

(mf/defc text-edition-outline*
  "Version of core's outline of an edited text: a text on a curve keeps
  its box, which holds the curve and the bent glyphs; its flat layout
  isn't what the user sees."
  [{:keys [shape zoom]}]
  (if (types/has-text-path? shape)
    (let [selrect-transform   (mf/deref refs/workspace-selrect)
          [selrect transform] (dsh/get-selrect selrect-transform shape)]
      [:rect.main.viewport-selrect
       {:x (:x selrect)
        :y (:y selrect)
        :width (:width selrect)
        :height (:height selrect)
        :transform transform
        :style {:stroke "var(--color-accent-tertiary)"
                :stroke-width (/ 1 zoom)
                :fill "none"}}])
    [:> kitchen/next*]))
