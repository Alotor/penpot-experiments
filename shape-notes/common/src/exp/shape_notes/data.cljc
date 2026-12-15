;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.shape-notes.data
  "Shape notes: a note on a shape, kept with the shape and synced from a
  component's main to its copies, as its own sync group.")

(def max-length
  2000)

(def contribution
  {:shape-attrs {:exp.shape-notes/note {:schema [:string {:max max-length}]
                                        :sync-group :exp.shape-notes/note-group}}})
