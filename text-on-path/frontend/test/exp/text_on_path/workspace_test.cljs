;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.text-on-path.workspace-test
  (:require
   [app.common.data :as d]
   [app.common.files.changes-builder :as pcb]
   [app.common.geom.point :as gpt]
   [app.common.test-helpers.files :as cthf]
   [app.common.test-helpers.shapes :as cths]
   [app.common.types.path :as path]
   [app.common.types.shape :as cts]
   [app.common.uuid :as uuid]
   [app.kitchen.runtime :as kitchen]
   [app.main.data.workspace.selection :as dws]
   [cljs.test :as t :include-macros true]
   [exp.text-on-path.types :as types]
   [exp.text-on-path.workspace :as workspace]
   [frontend-tests.helpers.state :as ths]
   [frontend-tests.logic.path-test-helpers :as pth]
   [potok.v2.core :as ptk]))

(t/use-fixtures :each
  {:before #(kitchen/use-experiments {:text-on-path :default})
   :after  #(kitchen/use-experiments nil)})

(def ^:private arc
  [{:command :move-to :params {:x 10.0 :y 100.0}}
   {:command :curve-to :params {:c1x 40.0 :c1y 20.0 :c2x 160.0 :c2y 20.0 :x 190.0 :y 100.0}}])

(def ^:private closed-arc
  (conj arc {:command :close-path :params {}}))

(defn- shape
  [attrs]
  (cts/setup-shape (merge {:parent-id uuid/zero :frame-id uuid/zero} attrs)))

(defn- text [] (shape {:type :text :x 0 :y 0 :width 50 :height 20}))
(defn- curve [] (shape {:type :path :content (path/content arc)}))

(defn- objects-of
  [& shapes]
  (into {uuid/zero {:id uuid/zero :type :frame :shapes (mapv :id shapes)}}
        (map (juxt :id identity))
        shapes))

(defn- get-text
  [state]
  (cths/get-shape (ths/get-file-from-state state) :text1))

(t/deftest attach-pair-is-the-text-and-the-path
  (let [text  (text)
        curve (curve)]
    (t/is (= [text curve]
             (workspace/get-attach-pair (objects-of text curve) [curve text])))))

(t/deftest attach-pair-accepts-a-rect
  (let [text (text)
        rect (shape {:type :rect :x 0 :y 0 :width 10 :height 10})]
    (t/is (some? (workspace/get-attach-pair (objects-of text rect) [text rect])))))

(t/deftest attach-pair-rejects-a-board
  (let [text  (text)
        board (shape {:type :frame :x 0 :y 0 :width 10 :height 10})]
    (t/is (nil? (workspace/get-attach-pair (objects-of text board) [text board])))))

(t/deftest attach-pair-rejects-two-texts
  (let [a (text)
        b (text)]
    (t/is (nil? (workspace/get-attach-pair (objects-of a b) [a b])))))

(t/deftest attach-pair-rejects-three-shapes
  (let [text (text)
        a    (curve)
        b    (curve)]
    (t/is (nil? (workspace/get-attach-pair (objects-of text a b) [text a b])))))

(t/deftest attach-pair-rejects-a-text-already-on-a-curve
  (let [text  (types/attach (text) arc)
        curve (curve)]
    (t/is (nil? (workspace/get-attach-pair (objects-of text curve) [text curve])))))

(t/deftest detach-adds-the-curve-as-a-path-above-the-text
  (let [text    (types/attach (text) arc)
        objects (objects-of text)
        changes (workspace/generate-detach-changes (pcb/empty-changes nil uuid/zero) objects (:id text))
        added   (->> (:redo-changes changes) (filter #(= :add-obj (:type %))) first)
        updated (->> (:redo-changes changes) (filter #(= :mod-obj (:type %))) first)]
    (t/is (= :path (get-in added [:obj :type])))
    (t/is (= (path/content arc) (get-in added [:obj :content])))
    (t/is (= 1 (:index added)))
    (t/is (= (:id text) (:id updated)))))

(defn- text-on-path-file
  []
  (let [attrs (-> (text) (types/attach arc) (dissoc :id :parent-id :frame-id))]
    (cths/add-sample-shape (cthf/sample-file :file1) :text1 attrs)))

(t/deftest edit-curve-opens-a-path-copy-of-the-curve
  (t/async
    done
    (let [file  (text-on-path-file)
          text  (cths/get-shape file :text1)
          store (ths/setup-store file)]
      (ths/run-store
       store done (pth/start-path-edition-events (:id text))
       (fn [state]
         (let [copy (get-in state [:workspace-drawing :object])]
           ;; The viewport draws the draw area, where the text follows
           ;; the curve, only for a shape record.
           (t/is (cts/shape? copy))
           (t/is (= :path (:type copy)))
           (t/is (= (:id text) (:id copy)))
           (t/is (= (types/get-content text) (:content copy)))
           (t/is (empty? (:fills copy)))))))))

(t/deftest edited-curve-is-saved-in-the-text
  (t/async
    done
    (let [file  (text-on-path-file)
          text  (cths/get-shape file :text1)
          delta (gpt/point 10 5)
          store (ths/setup-store file)]
      (ths/run-store
       store done (into (pth/start-path-edition-events (:id text))
                        [(pth/move-drawing-content delta) :interrupt])
       (fn [state]
         (let [text' (get-text state)]
           (t/is (= :text (:type text')))
           (t/is (= (path/move-content (types/get-content text) delta)
                    (types/get-content text')))
           (t/is (= (+ (:x text) 10) (:x text')))
           (t/is (= (+ (:y text) 5) (:y text')))
           (t/is (= (dissoc (types/get-path text) :content)
                    (dissoc (types/get-path text') :content)))
           (t/is (nil? (get-in state [:workspace-drawing :object])))))))))

(t/deftest unchanged-curve-leaves-the-text-alone
  (t/async
    done
    (let [file  (text-on-path-file)
          text  (cths/get-shape file :text1)
          store (ths/setup-store file)]
      (ths/run-store
       store done (conj (pth/start-path-edition-events (:id text)) :interrupt)
       (fn [state]
         (t/is (= text (get-text state))))))))

(t/deftest put-text-on-line-lays-it-on-an-arc-and-edits-it
  (t/async
    done
    (let [file  (cths/add-sample-shape (cthf/sample-file :file1) :text1
                                       :type :text :x 10 :y 20 :width 80 :height 30)
          text  (cths/get-shape file :text1)
          store (ths/setup-store file)]
      (ths/run-store
       store done [(workspace/put-text-on-line (:id text))]
       (fn [state]
         (let [content (vec (types/get-content (get-text state)))]
           (t/is (= [:move-to :curve-to] (mapv :command content)))
           (t/is (= {:x 10 :y 50} (select-keys (:params (first content)) [:x :y])))
           (t/is (= {:x 90 :y 50} (select-keys (get-in content [1 :params]) [:x :y])))
           (t/is (< (get-in content [1 :params :c1y]) 50) "the arc rises")
           (t/is (= (:id text) (get-in state [:workspace-local :edition])))
           (t/is (= :path (get-in state [:workspace-drawing :object :type])))))))))

(t/deftest toggle-guide-shows-and-hides-the-curve
  (let [id     (uuid/next)
        toggle #(ptk/update (workspace/toggle-guide id) %)
        shown  (toggle {})
        hidden (toggle shown)]
    (t/is (= #{id} (get-in shown [:workspace-local :exp.text-on-path/guides])))
    (t/is (empty? (get-in hidden [:workspace-local :exp.text-on-path/guides])))))

(t/deftest fill-shape-with-text-makes-an-envelope-of-the-shape
  (t/async
    done
    (let [file   (-> (cthf/sample-file :file1)
                     (cths/add-sample-shape :text1 :type :text :x 10 :y 20 :width 80 :height 30)
                     (cths/add-sample-shape :shape1 :type :path :content (path/content closed-arc)))
          text   (cths/get-shape file :text1)
          target (cths/get-shape file :shape1)
          store  (ths/setup-store file)]
      (ths/run-store
       store done [(dws/select-shapes (d/ordered-set (:id text) (:id target)))
                   (workspace/attach-text-to-path :envelope)]
       (fn [state]
         (let [file' (ths/get-file-from-state state)
               text' (cths/get-shape file' :text1)]
           (t/is (types/envelope? text'))
           (t/is (= (:content target) (types/get-content text')))
           (t/is (nil? (cths/get-shape file' :shape1)))))))))

(t/deftest fill-shape-with-text-keeps-an-open-path
  (t/async
    done
    (let [file   (-> (cthf/sample-file :file1)
                     (cths/add-sample-shape :text1 :type :text :x 10 :y 20 :width 80 :height 30)
                     (cths/add-sample-shape :shape1 :type :path :content (path/content arc)))
          text   (cths/get-shape file :text1)
          target (cths/get-shape file :shape1)
          store  (ths/setup-store file)]
      (ths/run-store
       store done [(dws/select-shapes (d/ordered-set (:id text) (:id target)))
                   (workspace/attach-text-to-path :envelope)]
       (fn [state]
         (let [file' (ths/get-file-from-state state)]
           (t/is (not (types/has-text-path? (cths/get-shape file' :text1))))
           (t/is (some? (cths/get-shape file' :shape1)))))))))

(t/deftest distort-stretches-the-text-between-its-box-edges
  (t/async
    done
    (let [file  (cths/add-sample-shape (cthf/sample-file :file1) :text1
                                       :type :text :x 10 :y 20 :width 80 :height 30)
          text  (cths/get-shape file :text1)
          store (ths/setup-store file)]
      (ths/run-store
       store done [(workspace/distort-text (:id text))]
       (fn [state]
         (let [text'   (get-text state)
               content (vec (types/get-content text'))]
           (t/is (types/envelope? text'))
           (t/is (= [:move-to :line-to :move-to :line-to] (mapv :command content)))
           (t/is (= [[10 20] [90 20] [10 50] [90 50]]
                    (mapv (fn [{:keys [params]}] [(:x params) (:y params)]) content)))
           (t/is (= (:id text) (get-in state [:workspace-local :edition])))))))))

(t/deftest set-text-path-lays-text-on-a-curve-with-offset-and-flip
  (t/async
    done
    (let [file  (cths/add-sample-shape (cthf/sample-file :file1) :text1
                                       :type :text :x 10 :y 20 :width 80 :height 30)
          text  (cths/get-shape file :text1)
          store (ths/setup-store file)]
      (ths/run-store
       store done [(workspace/set-text-path (:id text) {:content arc :start-offset 0.5 :flip true})]
       (fn [state]
         (t/is (= {:content (path/content arc) :start-offset 0.5 :flip true}
                  (types/get-path (get-text state)))))))))

(t/deftest set-text-path-to-nil-lays-text-flat-without-a-path-layer
  (t/async
    done
    (let [file  (text-on-path-file)
          text  (cths/get-shape file :text1)
          store (ths/setup-store file)]
      (ths/run-store
       store done [(workspace/set-text-path (:id text) nil)]
       (fn [state]
         (let [file' (ths/get-file-from-state state)]
           (t/is (not (types/has-text-path? (cths/get-shape file' :text1))))
           (t/is (not-any? #(= :path (:type %))
                           (vals (:objects (cthf/current-page file')))))))))))

(t/deftest update-text-path-sets-offset-and-flip
  (t/async
    done
    (let [file  (text-on-path-file)
          text  (cths/get-shape file :text1)
          store (ths/setup-store file)]
      (ths/run-store
       store done [(workspace/update-text-path [(:id text)] {:start-offset 0.25 :flip true})]
       (fn [state]
         (let [path (types/get-path (get-text state))]
           (t/is (= 0.25 (:start-offset path)))
           (t/is (true? (:flip path)))
           (t/is (= (types/get-content text) (:content path)))))))))
