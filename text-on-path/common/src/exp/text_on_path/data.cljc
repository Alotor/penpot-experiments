;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.text-on-path.data
  "Text on path: a text whose glyphs follow a curve, or fill the space
  between a curve's edges. The curve lives in `:exp.text-on-path/path`
  of the text shape, in the same coordinates as a path `:content`, so
  it moves with the shape.

  The schema of the curve, `:exp.text-on-path/content`, is core's path
  content: `exp.text-on-path.types` registers it, since a data
  namespace can't require the path types."
  (:require
   [app.common.schema :as sm]))

(def schema:path
  [:map {:title "TextPath"}
   [:content :exp.text-on-path/content]
   [:start-offset {:optional true} [::sm/number {:min 0 :max 1}]]
   [:flip {:optional true} :boolean]
   [:mode {:optional true} [:enum :follow :envelope]]])

(def contribution
  {:shape-attrs {:exp.text-on-path/path {:schema schema:path
                                         :sync-group :geometry-group
                                         :geometry true}}})
