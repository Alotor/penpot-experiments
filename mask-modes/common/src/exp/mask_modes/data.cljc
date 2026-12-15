;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.mask-modes.data
  "Mask modes: how the mask of a masked group keeps what the group
  holds, in `:exp.mask-modes/mode`. Without it the mask keeps by its
  opacity, core's way. An inverted mode keeps what is out of the mask,
  so the group spans all its children, not its mask only.")

(def modes
  "The modes a masked group takes besides core's."
  #{:alpha-inverted :luma :luma-inverted})

(def inverted-modes
  "The modes that keep what is out of the mask."
  #{:alpha-inverted :luma-inverted})

(def contribution
  {:shape-attrs {:exp.mask-modes/mode {:schema (into [:enum] (sort modes))
                                       :sync-group :mask-group}}})

(defn get-mode
  "The mode of `shape`, `:alpha` when it has none of `modes`."
  [shape]
  (get shape :exp.mask-modes/mode :alpha))

(defn inverted?
  "Whether `shape` is a masked group whose mask keeps what is out of
  it."
  [shape]
  (and (true? (:masked-group shape))
       (contains? inverted-modes (:exp.mask-modes/mode shape))))

(defn set-mode
  "Returns `shape` with `mode`; `:alpha` takes the mode away."
  [shape mode]
  (if (contains? modes mode)
    (assoc shape :exp.mask-modes/mode mode)
    (dissoc shape :exp.mask-modes/mode)))
