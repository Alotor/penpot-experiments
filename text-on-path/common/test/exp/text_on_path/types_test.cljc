;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.text-on-path.types-test
  (:require
   [app.common.geom.point :as gpt]
   [app.common.geom.rect :as grc]
   [app.common.geom.shapes :as gsh]
   [app.common.kitchen.runtime :as runtime]
   [app.common.math :as mth]
   [app.common.schema :as sm]
   [app.common.types.component :as ctk]
   [app.common.types.modifiers :as ctm]
   [app.common.types.path :as path]
   [app.common.types.path.shape-to-path :as stp]
   [app.common.types.shape :as cts]
   [clojure.test :as t]
   [exp.text-on-path.data :as data]
   [exp.text-on-path.types :as types]))

(def ^:private arc-content
  [{:command :move-to :params {:x 10.0 :y 100.0}}
   {:command :curve-to :params {:c1x 40.0 :c1y 20.0 :c2x 160.0 :c2y 20.0 :x 190.0 :y 100.0}}])

(def ^:private line-content
  [{:command :move-to :params {:x 0.0 :y 0.0}}
   {:command :line-to :params {:x 40.0 :y 30.0}}])

(defn- text-shape
  []
  (cts/setup-shape {:type :text :x 0 :y 0 :width 50 :height 20}))

(defn- path-shape
  []
  (cts/setup-shape {:type :path :content (path/content arc-content)}))

(defn- text-on-arc
  []
  (types/attach (text-shape) arc-content))

(defn- valid-path?
  [shape]
  (sm/validate data/schema:path (types/get-path shape)))

(defn- close-rects?
  [a b]
  (and (mth/close? (:x a) (:x b) 0.01)
       (mth/close? (:y a) (:y b) 0.01)
       (mth/close? (:width a) (:width b) 0.01)
       (mth/close? (:height a) (:height b) 0.01)))

(defn- with-experiment
  "Calls `f` with the experiment on."
  [f]
  (binding [runtime/*active* {:text-on-path :default}]
    (f)))

;; ---- The curve of a text

(t/deftest attach-sets-text-path-and-curve-box
  (let [shape   (text-on-arc)
        selrect (path/calc-selrect arc-content)]
    (t/is (types/has-text-path? shape))
    (t/is (= 0 (:start-offset (types/get-path shape))))
    (t/is (false? (:flip (types/get-path shape))))
    (t/is (= :fixed (:grow-type shape)))
    (t/is (= (:x selrect) (:x shape)))
    (t/is (= (:y selrect) (:y shape)))
    (t/is (= (:width selrect) (:width shape)))
    (t/is (= (:height selrect) (:height shape)))))

(t/deftest attach-to-straight-line-keeps-a-non-empty-box
  (let [shape (types/attach (text-shape) [{:command :move-to :params {:x 0.0 :y 10.0}}
                                          {:command :line-to :params {:x 100.0 :y 10.0}}])]
    (t/is (pos? (:height shape)))))

(t/deftest detach-removes-text-path
  (let [shape (types/detach (text-on-arc))]
    (t/is (not (types/has-text-path? shape)))
    (t/is (= :fixed (:grow-type shape)))))

(t/deftest schema-accepts-text-path
  (t/is (valid-path? (text-on-arc))))

(t/deftest schema-rejects-start-offset-out-of-range
  (t/is (not (valid-path? (assoc-in (text-on-arc) [:exp.text-on-path/path :start-offset] 2)))))

(t/deftest schema-accepts-envelope-mode
  (t/is (valid-path? (assoc-in (text-on-arc) [:exp.text-on-path/path :mode] :envelope)))
  (t/is (not (valid-path? (assoc-in (text-on-arc) [:exp.text-on-path/path :mode] :bulge)))))

(t/deftest local-content-of-unrotated-text-is-the-curve
  (let [shape (text-on-arc)]
    (t/is (= (types/get-content shape) (types/get-local-content shape)))))

(t/deftest set-content-keeps-offset-and-flip
  (let [shape (-> (text-on-arc)
                  (types/update-path {:start-offset 0.25 :flip true})
                  (types/set-content line-content))]
    (t/is (= (path/content line-content) (types/get-content shape)))
    (t/is (= 0.25 (:start-offset (types/get-path shape))))
    (t/is (true? (:flip (types/get-path shape))))
    (t/is (mth/close? 40 (:width shape)))
    (t/is (mth/close? 30 (:height shape)))
    (t/is (valid-path? shape))))

(t/deftest update-path-leaves-flat-text-flat
  (t/is (not (types/has-text-path? (types/update-path (text-shape) {:flip true})))))

(t/deftest curve-shape-is-a-path-with-the-text-id
  (let [text  (text-on-arc)
        curve (types/curve-shape text)]
    (t/is (= :path (:type curve)))
    (t/is (= (:id text) (:id curve)))
    (t/is (= (types/get-content text) (:content curve)))
    (t/is (empty? (:fills curve)))
    (t/is (close-rects? (:selrect text) (:selrect curve)))))

(t/deftest fit-box-holds-the-curve-and-the-text
  (let [shape (types/fit-box (text-on-arc) (grc/make-rect 0 30 250 20))]
    (t/is (close-rects? (grc/make-rect 0 30 250 70) (:selrect shape)))
    (t/is (= (types/get-content (text-on-arc)) (types/get-content shape)))))

(t/deftest fit-box-without-text-bounds-is-the-curve-box
  (t/is (close-rects? (path/calc-selrect arc-content)
                      (:selrect (types/fit-box (text-on-arc) nil)))))

(t/deftest attach-as-envelope-keeps-only-the-curve-and-mode
  (let [shape (types/attach (text-shape) arc-content :envelope)]
    (t/is (types/envelope? shape))
    (t/is (= {:content (path/content arc-content) :mode :envelope}
             (types/get-path shape)))
    (t/is (valid-path? shape))
    (t/is (not (types/envelope? (text-on-arc))))))

(t/deftest set-curve-sets-offset-and-flip
  (let [shape (types/set-curve (text-shape) {:content arc-content :start-offset 0.5 :flip true})]
    (t/is (= {:content (path/content arc-content) :start-offset 0.5 :flip true}
             (types/get-path shape)))
    (t/is (valid-path? shape))))

(t/deftest set-curve-replaces-the-curve-and-mode
  (let [shape (types/set-curve (text-on-arc) {:content line-content :mode :envelope :flip true})]
    (t/is (= {:content (path/content line-content) :mode :envelope}
             (types/get-path shape)))
    (t/is (mth/close? 40 (:width shape)))))

(t/deftest envelope-curve-rejects-one-open-subpath
  (t/is (false? (types/envelope-curve? (path/content arc-content)))))

(t/deftest envelope-curve-accepts-two-open-subpaths
  (t/is (true? (types/envelope-curve?
                (path/content
                 [{:command :move-to :params {:x 0.0 :y 0.0}}
                  {:command :line-to :params {:x 100.0 :y 0.0}}
                  {:command :move-to :params {:x 0.0 :y 50.0}}
                  {:command :line-to :params {:x 100.0 :y 50.0}}])))))

(t/deftest envelope-curve-accepts-a-closed-subpath
  (t/is (true? (types/envelope-curve?
                (path/content (conj arc-content {:command :close-path :params {}}))))))

;; ---- In the woven tree

(t/deftest text-path-syncs-in-geometry-group
  (t/is (= :geometry-group (ctk/resolve-sync-group :text :exp.text-on-path/path))))

(t/deftest a-shape-turned-into-a-path-drops-the-curve
  (t/is (not (types/has-text-path? (stp/without-position-attrs (text-on-arc))))))

(t/deftest move-moves-the-curve
  (with-experiment
    (fn []
      (let [delta (gpt/point 15 -5)
            moved (gsh/move (text-on-arc) delta)]
        (t/is (= (path/move-content (path/content arc-content) delta)
                 (types/get-content moved)))))))

(t/deftest resize-transforms-the-curve-like-a-path
  (with-experiment
    (fn []
      (let [text   (text-on-arc)
            origin (gpt/point (:x text) (:y text))
            resize #(gsh/transform-shape % (ctm/resize nil (gpt/point 2 0.5) origin))]
        (t/is (= (:content (resize (path-shape)))
                 (types/get-content (resize text))))))))

(t/deftest rotate-transforms-the-curve-like-a-path
  (with-experiment
    (fn []
      (let [text   (text-on-arc)
            center (gsh/shape->center text)
            rotate #(gsh/transform-shape % (ctm/rotation-modifiers % center 90))]
        (t/is (= (:content (rotate (path-shape)))
                 (types/get-content (rotate text))))))))

(t/deftest local-content-of-rotated-text-undoes-the-rotation
  (with-experiment
    (fn []
      (let [shape   (text-on-arc)
            rotated (gsh/transform-shape shape (ctm/rotation-modifiers shape (gsh/shape->center shape) 90))]
        (t/is (close-rects? (path/calc-selrect arc-content)
                            (path/calc-selrect (types/get-local-content rotated))))))))

(t/deftest without-the-experiment-the-curve-stays
  (let [moved (gsh/move (text-on-arc) (gpt/point 15 -5))]
    (t/is (= (types/get-content (text-on-arc)) (types/get-content moved)))))
