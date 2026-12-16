;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.star.workspace-test
  (:require
   [app.common.types.shape.attrs :refer [editable-attrs]]
   [app.kitchen.runtime :as kitchen]
   [app.main.data.shortcuts :as dsc]
   [app.main.ui.workspace.sidebar.options.shapes.multiple :as multiple]
   [app.util.shape-icon :as usi]
   [cljs.test :as t]
   [exp.star.data :as data]
   [exp.star.layers :as layers]
   [exp.star.measures :as measures]
   [exp.star.shortcuts :as shortcuts]))

(def ^:private star
  {:id (random-uuid) :type :exp.star/star})

(t/deftest a-star-edits-and-rotates-without-corner-radius
  (let [attrs (get editable-attrs :exp.star/star)]
    (t/is (contains? attrs :rotation))
    (t/is (contains? attrs :fills))
    (t/is (not (contains? attrs :r1)))))

(t/deftest a-multiple-selection-reads-a-star-as-a-rect
  (t/is (= (:rect multiple/type->read-mode)
           (:exp.star/star multiple/type->read-mode))))

(t/deftest a-star-has-measures-without-radius
  (t/is (= #{:size :position :rotation}
           (measures/type->options {:next (constantly nil)} :exp.star/star)))
  (t/is (= :core (measures/type->options {:next (constantly :core)} :rect))))

(t/deftest a-star-has-an-icon-from-the-design-system
  (kitchen/use-experiments {:star :default})
  (try
    (t/is (= "crown" (usi/get-shape-icon star)))
    (finally
      (kitchen/use-experiments nil)))
  (t/is (= "rectangle" (layers/get-shape-icon {:next (constantly "rectangle")} {:type :rect})))
  ;; A star that heads a component shows core's component icon
  (t/is (= "component" (layers/get-shape-icon {:next (constantly "component")}
                                              (assoc star :component-root true :main-instance true :component-id (random-uuid))))))

(t/deftest the-workspace-shortcuts-gain-the-star-tool
  (let [given (atom nil)
        next  (fn [key shortcuts & _] (reset! given [key shortcuts]))]
    (shortcuts/push-shortcuts {:next next} :app.main.ui.workspace.viewport.hooks/workspace {} :workspace)
    (t/is (= "s" (get-in (second @given) [:exp.star/draw-star :command])))
    (shortcuts/push-shortcuts {:next next} ::other {} :workspace)
    (t/is (= {} (second @given)))))

(t/deftest the-star-shortcut-passes-core-checks
  ;; Core checks the shortcuts when it builds the event
  (let [shortcuts (shortcuts/push-shortcuts {:next (fn [_ shortcuts & _] shortcuts)}
                                            :app.main.ui.workspace.viewport.hooks/workspace {})]
    (t/is (some? (dsc/push-shortcuts ::test shortcuts :workspace)))))

(t/deftest star-attributes-stay-in-bounds
  (t/is (= 3 (:exp.star/points (data/set-attr {} :exp.star/points 1))))
  (t/is (= 7 (:exp.star/points (data/set-attr {} :exp.star/points 6.6))))
  (t/is (= 1 (:exp.star/ratio (data/set-attr {} :exp.star/ratio 4)))))
