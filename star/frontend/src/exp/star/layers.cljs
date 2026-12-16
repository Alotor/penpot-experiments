;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.star.layers
  "Stars in the layers and the history."
  (:require
   [app.common.types.component :as ctk]
   [app.util.i18n :refer [tr]]
   [exp.star.data :as data]
   [exp.star.tool :as tool]))

(defn get-shape-icon
  "Version of `app.util.shape-icon/get-shape-icon`, which gives the
  path icon to a type it doesn't know."
  [{:keys [next]} shape]
  (if (and (data/star? shape) (not (ctk/instance-head? shape)))
    tool/icon
    (next shape)))

(defn entry-type->message
  "Version of `app.main.ui.workspace.sidebar.history/entry-type->message`,
  which shows the translation key of a type it doesn't know."
  [{:keys [next]} type multiple?]
  (if (= tool/tool type)
    (if multiple?
      (tr "exp.star.history.multiple")
      (tr "exp.star.history.single"))
    (next type multiple?)))
