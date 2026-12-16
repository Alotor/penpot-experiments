;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.avif-import.toolbar
  "AVIF import: the toolbar's image tool, whose file picker offers AVIF.
  Core's component keeps its list of types inside, so this is a copy
  with the list widened."
  (:require
   [app.common.geom.point :as gpt]
   [app.main.data.workspace :as dw]
   [app.main.data.workspace.media :as dwm]
   [app.main.data.workspace.shortcuts :as sc]
   [app.main.refs :as refs]
   [app.main.store :as st]
   [app.main.ui.components.file-uploader :as file-uploader]
   [app.main.ui.context :as ctx]
   [app.main.ui.ds.buttons.icon-button :refer [icon-button*]]
   [app.main.ui.ds.foundations.assets.icon :as i]
   [app.util.dom :as dom]
   [app.util.i18n :refer [tr]]
   [exp.avif-import.media :as media]
   [rumext.v2 :as mf]))

(mf/defc image-upload-tool*
  []
  (let [ref      (mf/use-ref nil)
        file-id  (mf/use-ctx ctx/current-file-id)

        on-display-uploader
        (mf/use-fn
         (fn []
           (st/emit! :interrupt (dw/clear-edition-mode))
           (dom/click (mf/ref-val ref))))

        on-selected
        (mf/use-fn
         (mf/deps file-id)
         (fn [blobs]
           (let [vbox   (deref refs/vbox)
                 x      (+ (:x vbox) (/ (:width vbox) 2))
                 y      (+ (:y vbox) (/ (:height vbox) 2))
                 params {:file-id file-id
                         :blobs (seq blobs)
                         :position (gpt/point x y)}]
             (st/emit! (dwm/upload-media-workspace params)))))]

    [:*
     [:> icon-button* {:variant "ghost"
                       :tooltip-placement "bottom"
                       :aria-label (tr "workspace.toolbar.image" (sc/get-tooltip :insert-image))
                       :icon i/img
                       :on-click on-display-uploader}]
     [:& file-uploader/file-uploader {:input-id "image-upload"
                                      :accept (media/get-accept dwm/accept-image-types)
                                      :multi true
                                      :ref ref
                                      :on-selected on-selected}]]))
