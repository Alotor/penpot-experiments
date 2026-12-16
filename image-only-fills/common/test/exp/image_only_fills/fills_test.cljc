;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.image-only-fills.fills-test
  (:require
   [app.common.uuid :as uuid]
   [clojure.test :as t]
   [exp.image-only-fills.data :as data]
   [exp.image-only-fills.fills :as fills]))

(def ^:private image
  {:fill-opacity 1
   :fill-image {:id (uuid/next) :width 10 :height 10 :mtype "image/png"}})

(def ^:private shape
  {:fills [{:fill-color "#ff0000" :fill-opacity 0.5}
           {:fill-color-gradient {:type :linear :start-x 0 :start-y 0 :end-x 1 :end-y 1
                                  :width 1 :stops []}
            :fill-opacity 1}
           image]})

;; Scenario: a layer with a colour, a gradient and an image fill.
;; Proves: colour and gradient fills take the flag and lose it again;
;; an image fill or a missing index leaves the layer as it was.
(t/deftest only-colours-and-gradients-paint-only-the-image
  (let [shape' (-> shape
                   (fills/set-image-only 0 true)
                   (fills/set-image-only 1 true))]
    (t/is (data/image-only? (nth (:fills shape') 0)))
    (t/is (data/image-only? (nth (:fills shape') 1)))
    (t/is (= {:fill-color "#ff0000" :fill-opacity 0.5}
             (-> shape' (fills/set-image-only 0 false) :fills (nth 0)))))
  (t/is (= shape (fills/set-image-only shape 2 true)))
  (t/is (= shape (fills/set-image-only shape 5 true))))

;; Scenario: fills with and without an image fill, and a mixed selection.
;; Proves: only fills with an image fill can mask another.
(t/deftest only-an-image-fill-masks
  (t/is (data/has-image-fill? (:fills shape)))
  (t/is (not (data/has-image-fill? (pop (:fills shape)))))
  (t/is (not (data/has-image-fill? :multiple))))
