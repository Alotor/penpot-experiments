;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.star.wasm-test
  (:require
   [app.common.render-wasm.serializers :as sr]
   [app.kitchen.runtime :as kitchen]
   [app.render-wasm.api.enums]
   [cljs.test :as t]))

(t/deftest a-star-goes-to-the-renderer-as-its-own-type
  (kitchen/use-experiments {:star :default})
  (try
    ;; Kitchen gives it the value after core's types
    (t/is (= 8 (sr/translate-shape-type :exp.star/star)))
    (t/is (= 3 (sr/translate-shape-type :rect)))
    (finally
      (kitchen/use-experiments nil))))

(t/deftest without-the-experiment-core-sends-a-rect
  (t/is (= 3 (sr/translate-shape-type :exp.star/star))))
