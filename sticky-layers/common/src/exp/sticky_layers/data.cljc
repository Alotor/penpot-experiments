;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.sticky-layers.data
  "Sticky layers: a layer inside a board with `:exp.sticky-layers/edge`
  (`:top` or `:bottom`) scrolls with the board in the viewer until it
  reaches that edge of the screen, `:exp.sticky-layers/offset` px from
  it, then stays there while its board shows, as CSS `position: sticky`
  does. Without the experiment the layer scrolls as any other."
  (:require
   [app.common.schema :as sm]))

(def contribution
  {:shape-attrs {:exp.sticky-layers/edge   {:schema [:enum :top :bottom]
                                            :sync-group :exp.sticky-layers/sticky-group}
                 :exp.sticky-layers/offset {:schema [::sm/number {:min 0 :max 10000}]
                                            :sync-group :exp.sticky-layers/sticky-group}}})
