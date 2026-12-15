;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.sticky-layers.logic-test
  (:require
   [app.common.uuid :as uuid]
   [clojure.test :as t]
   [exp.sticky-layers.logic :as logic]))

(def ^:private objects
  {uuid/zero {:id uuid/zero :shapes [:board]}
   :board    {:id :board :parent-id uuid/zero :shapes [:header :group :fixed] :fills [{:fill-color "#fff"}]}
   :header   {:id :header :parent-id :board :exp.sticky-layers/edge :top :shapes [:title]}
   :title    {:id :title :parent-id :header :exp.sticky-layers/edge :top}
   :group    {:id :group :parent-id :board :shapes [:footer :rect]}
   :footer   {:id :footer :parent-id :group :exp.sticky-layers/edge :bottom}
   :rect     {:id :rect :parent-id :group}
   :fixed    {:id :fixed :parent-id :board :fixed-scroll true :exp.sticky-layers/edge :top}})

(t/deftest sticky-layers-of-a-board
  (t/is (= #{:header :footer} (set (logic/get-sticky-ids objects :board)))
        "a layer inside a sticky one moves with it, and fixed wins")
  (t/is (empty? (logic/get-sticky-ids (assoc-in objects [:header :hidden] true) :header))))

(t/deftest a-render-of-one-sticky-layer
  (let [result (logic/get-layer-objects objects :footer)]
    (t/is (not (:hidden (:footer result))))
    (t/is (= [] (:fills (:board result))) "the board around it isn't painted")
    (t/is (not (:hidden (:group result))))
    (t/is (every? #(:hidden (get result %)) [:header :title :rect :fixed]))))

(t/deftest hiding-the-sticky-layers
  (t/is (= #{:header :footer}
           (set (keep (fn [[id shape]] (when (:hidden shape) id))
                      (logic/hide-layers objects [:header :footer]))))))

(def ^:private place
  {:offset 10 :layer-top 300 :layer-bottom 340 :board-top 100 :board-bottom 1000})

(t/deftest a-top-layer-sticks-under-the-top-edge
  (let [shift #(logic/get-shift (assoc place :edge :top :view-top % :view-bottom (+ % 600)))]
    (t/is (= 0 (shift 0)) "above its place, it stays")
    (t/is (= 210 (shift 500)) "past it, it follows the edge")
    (t/is (= 660 (shift 2000)) "it never leaves its board")))

(t/deftest a-bottom-layer-sticks-over-the-bottom-edge
  (let [shift #(logic/get-shift (assoc place :edge :bottom :view-top (- % 600) :view-bottom %))]
    (t/is (= 0 (shift 2000)) "below its place, it stays")
    (t/is (= -50 (shift 300)) "past it, it follows the edge")
    (t/is (= -200 (shift 0)) "it never leaves its board")))
