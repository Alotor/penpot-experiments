;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.star.tool
  "What names the star tool.")

(def tool
  :exp.star/star)

(def tool-name
  ;; What the toolbar's button carries in `data-tool`: core writes the
  ;; tool's name alone and reads it back with `keyword`, which gives
  ;; `:star`
  "star")

(def icon
  ;; The design system only takes icons from its own list, which has no
  ;; star
  "crown")

(def shortcut
  "S")

(def select-event
  ;; What the star's shortcut emits; the toolbar selects the tool. The
  ;; shortcut can't build the drawing event itself: core's shortcuts
  ;; load before the drawing events, so requiring them is a cycle
  :exp.star/select-tool)
