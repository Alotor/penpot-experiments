;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.mask-modes.geom-test
  (:require
   [app.common.geom.rect :as grc]
   [app.common.math :as mth]
   [app.common.uuid :as uuid]
   [clojure.test :as t]
   [exp.mask-modes.data :as data]
   [exp.mask-modes.geom :as geom]))

(defn- rect-shape
  [id x y]
  (let [selrect (grc/make-rect x y 10 10)]
    {:id id :type :rect :selrect selrect :points (grc/rect->points selrect)}))

(defn- group
  [mode]
  (data/set-mode {:id (uuid/next) :type :group :masked-group true} mode))

(defn- get-mask-given
  "The children `update-mask-selrect` gives core's function."
  [group children]
  (geom/update-mask-selrect {:next (fn [_ children] children)} group children))

(t/deftest an-inverted-group-spans-all-its-children
  (let [children [(rect-shape (uuid/next) 0 0) (rect-shape (uuid/next) 30 40)]
        [mask & more] (get-mask-given (group :alpha-inverted) children)]
    (t/is (nil? more))
    (t/is (every? true? (map mth/close? [0 0 40 50] ((juxt :x :y :width :height) (:selrect mask)))))))

(t/deftest a-group-that-keeps-what-its-mask-covers-spans-its-mask
  (let [children [(rect-shape (uuid/next) 0 0) (rect-shape (uuid/next) 30 40)]]
    (t/is (= children (get-mask-given (group :luma) children)))
    (t/is (= children (get-mask-given (group :alpha) children)))))

(defn- get-clips
  [mode]
  (let [group-id (uuid/next)
        mask     (assoc (rect-shape (uuid/next) 0 0) :parent-id group-id)
        content  (assoc (rect-shape (uuid/next) 5 5) :parent-id group-id)
        objects  {uuid/zero    {:id uuid/zero :type :frame :shapes [group-id]}
                  group-id     (assoc (group mode)
                                      :id group-id
                                      :parent-id uuid/zero
                                      :shapes [(:id mask) (:id content)])
                  (:id mask)    mask
                  (:id content) content}]
    [(map :id (geom/get-clip-parents nil objects (:id content))) (:id mask)]))

(t/deftest the-mask-of-an-inverted-group-clips-nothing
  (let [[clips _] (get-clips :luma-inverted)]
    (t/is (empty? clips))))

(t/deftest the-mask-of-other-groups-clips-their-content
  (let [[clips mask-id] (get-clips :luma)]
    (t/is (= [mask-id] clips))))
