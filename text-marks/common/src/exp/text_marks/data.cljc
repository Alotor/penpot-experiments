;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.text-marks.data
  "Text marks: two span attributes, neither drawn on the canvas.

  - `:exp.text-marks/role`, what the text is (heading, quote, code). A
    style attribute: copying styles carries it, and text typed after a
    span with a role gets it too.
  - `:exp.text-marks/note`, a note on some characters. A content
    attribute: it stays with its characters, and copying styles leaves
    it.")

(def roles
  ["heading" "quote" "code"])

(def max-note-length
  500)

(def contribution
  {:text-attrs {:exp.text-marks/role {:level :span
                                      :kind :style
                                      :schema (into [:enum] roles)}
                :exp.text-marks/note {:level :span
                                      :kind :content
                                      :schema [:string {:max max-note-length}]}}})
