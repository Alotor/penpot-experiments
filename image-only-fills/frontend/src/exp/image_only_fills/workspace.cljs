;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.image-only-fills.workspace
  "Fill only the image: under each colour or gradient fill of a layer
  with an image fill, a checkbox that makes the fill paint only the
  image. The fill menu hands the layer's fills to its rows through a
  context, since a row knows only its own colour."
  (:require-macros [app.main.style :as stl])
  (:require
   [app.common.files.helpers :as cfh]
   [app.kitchen.runtime :as kitchen]
   [app.main.data.helpers :as dsh]
   [app.main.data.workspace.shapes :as dwsh]
   [app.main.store :as st]
   [app.main.ui.ds.controls.checkbox :refer [checkbox*]]
   [app.util.i18n :refer [tr]]
   [beicon.v2.core :as rx]
   [exp.image-only-fills.data :as data]
   [exp.image-only-fills.fills :as fills]
   [potok.v2.core :as ptk]
   [rumext.v2 :as mf]))

(def contribution
  {})

(defn set-image-only
  "Makes the fill at `index` of the layers `ids` paint only their
  image, or the whole layer. Text layers keep their fills: the
  renderer draws theirs another way."
  [ids index image-only?]
  (ptk/reify ::set-image-only
    ptk/WatchEvent
    (watch [_ state _]
      (let [objects (dsh/lookup-page-objects state)
            ids     (into [] (remove #(cfh/text-shape? (get objects %))) ids)]
        (rx/of (dwsh/update-shapes ids #(fills/set-image-only % index image-only?)))))))

(def ^:private fills-context
  "The fills and ids of the layers whose fill menu holds the row: nil
  outside a fill menu, or when the fills hold no image."
  (mf/create-context nil))

(mf/defc fill-menu*
  "Core's fill menu, with the layers' fills for its rows."
  [{:keys [ids type values]}]
  (let [fills (get values :fills)
        value (mf/with-memo [ids type fills]
                (when (and (not= type :text)
                           (data/has-image-fill? fills))
                  {:ids ids :fills fills}))]
    [:> (mf/provider fills-context) {:value value}
     [:> kitchen/next*]]))

(mf/defc image-only-checkbox*
  {::mf/private true}
  [{:keys [ids index fill]}]
  (let [checked   (data/image-only? fill)
        on-change (mf/use-fn
                   (mf/deps ids index checked)
                   (fn [_]
                     (st/emit! (set-image-only ids index (not checked)))))]
    [:> checkbox* {:id (str "exp-image-only-fills-" index)
                   :class (stl/css :image-only)
                   :label (tr "exp.image-only-fills.image-only")
                   :checked checked
                   :on-change on-change
                   :data-testid "exp-image-only-fills"}]))

(mf/defc color-row*
  "Core's colour row; under a colour or gradient fill of a layer with
  an image fill, the checkbox that makes it paint only the image."
  [{:keys [index origin]}]
  (let [{:keys [ids fills]} (mf/use-ctx fills-context)
        fill (when (and (= origin :fill) (some? fills))
               (nth fills index nil))]
    [:*
     [:> kitchen/next*]
     (when (data/paint-fill? fill)
       [:> image-only-checkbox* {:ids ids :index index :fill fill}])]))
