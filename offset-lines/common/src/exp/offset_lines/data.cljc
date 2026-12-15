;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.offset-lines.data
  "Offset lines: a group keeps how its lines are made from its source
  (`:exp.offset-lines/settings`), and each of its layers what it is
  (`:exp.offset-lines/role`, `:source` or `:line`). The lines are
  ordinary paths, so a file without the experiment still draws them;
  removing it leaves the lines and the source, hidden, as they are."
  (:require
   [app.common.schema :as sm]
   [app.common.schema.generators :as sg]))

(def schema:six-digit-hex
  "A colour as `#` and six hex digits, which the lines mix. Its
  generator doesn't need regex generation, which core lacks."
  [:re {:gen/gen (sg/elements ["#000000" "#ffffff" "#5a667e" "#ff7a7a" "#31efb8"])}
   #"^#[0-9a-fA-F]{6}$"])

(def schema:settings
  "How the lines of a group are made from its source (see
  `exp.offset-lines.geom`)."
  [:map {:title "OffsetLines"}
   [:count [::sm/int {:min 1 :max 200}]]
   [:spacing [::sm/number {:min 0.1 :max 1000}]]
   [:width [::sm/number {:min 0.1 :max 1000}]]
   [:inner-color schema:six-digit-hex]
   [:inner-opacity [::sm/number {:min 0 :max 1}]]
   [:outer-color schema:six-digit-hex]
   [:outer-opacity [::sm/number {:min 0 :max 1}]]
   ;; every nth line a share of the way back to the inner colour
   [:stripe-every {:optional true} [::sm/int {:min 2 :max 200}]]
   [:stripe-dim {:optional true} [::sm/number {:min 0 :max 1}]]
   ;; lines of their own colour, opacity or width, by number (1 the innermost)
   [:accents {:optional true}
    [:vector {:max 200}
     [:map {:title "OffsetLineAccent"}
      [:line [::sm/int {:min 1 :max 200}]]
      [:color schema:six-digit-hex]
      [:opacity {:optional true} [::sm/number {:min 0 :max 1}]]
      [:width {:optional true} [::sm/number {:min 0.1 :max 1000}]]]]]])

(def contribution
  {:shape-attrs {:exp.offset-lines/settings {:schema schema:settings
                                             :sync-group :exp.offset-lines/lines-group}
                 :exp.offset-lines/role     {:schema [:enum :source :line]
                                             :sync-group :exp.offset-lines/lines-group}}})
