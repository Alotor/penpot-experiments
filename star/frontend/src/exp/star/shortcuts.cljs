;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.star.shortcuts
  "The star tool's shortcut, among the workspace's."
  (:require
   [app.main.store :as st]
   [app.util.i18n :refer [tr]]
   [exp.star.tool :as tool]))

(def ^:private workspace-shortcuts
  ;; The key the workspace viewport pushes its shortcuts with
  :app.main.ui.workspace.viewport.hooks/workspace)

(def ^:private draw-star
  {:tooltip tool/shortcut
   :label (fn [] (tr "exp.star.shortcut"))
   :command "s"
   :section [:workspace]
   :subsections [:tools]
   :fn #(st/emit! tool/select-event)})

(defn push-shortcuts
  "Version of `app.main.data.shortcuts/push-shortcuts`: the workspace's
  shortcuts gain the star tool."
  [{:keys [next]} key shortcuts & args]
  (apply next key
         (cond-> shortcuts
           (= workspace-shortcuts key) (assoc :exp.star/draw-star draw-star))
         args))
