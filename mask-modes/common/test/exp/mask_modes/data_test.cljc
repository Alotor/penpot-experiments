;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.mask-modes.data-test
  (:require
   [clojure.test :as t]
   [exp.mask-modes.data :as data]))

(t/deftest alpha-takes-the-mode-away
  (t/is (= {:masked-group true}
           (data/set-mode {:masked-group true :exp.mask-modes/mode :luma} :alpha)))
  (t/is (= :alpha (data/get-mode {:masked-group true}))))

(t/deftest only-a-masked-group-is-inverted
  (t/is (data/inverted? (data/set-mode {:masked-group true} :alpha-inverted)))
  (t/is (not (data/inverted? (data/set-mode {:masked-group true} :luma))))
  (t/is (not (data/inverted? (data/set-mode {} :luma-inverted)))))
