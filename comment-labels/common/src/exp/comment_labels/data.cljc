;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.comment-labels.data
  "Comment labels: the label a new comment thread can carry, sent with
  core's create-comment-thread.")

(def labels
  "The labels a thread can carry, in the order the picker shows them."
  [:question :to-do])

(def contribution
  {:rpc-params {:create-comment-thread {:exp.comment-labels/label (into [:enum] labels)}}})
