;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.star.measures
  "The measures a star has."
  (:require
   [exp.star.tool :as tool]))

(defn type->options
  "Version of `app.main.ui.workspace.sidebar.options.menus.measures/type->options`,
  which throws on a type it doesn't know: a star has the measures of a
  shape without radius."
  [{:keys [next]} type]
  (if (= tool/tool type)
    #{:size :position :rotation}
    (next type)))
