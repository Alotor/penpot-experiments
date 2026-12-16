;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.notes-in-plugins.plugin-test
  (:require
   [app.common.test-helpers.files :as cthf]
   [app.common.test-helpers.ids-map :as thi]
   [app.common.test-helpers.shapes :as cths]
   [app.main.store :as st]
   [app.util.object :as obj]
   [cljs.test :as t :include-macros true]
   [exp.notes-in-plugins.plugin :as plugin]
   [frontend-tests.helpers.state :as ths]
   [potok.v2.core :as ptk]))

(def ^:private plugin-id
  "00000000-0000-0000-0000-000000000000")

(defn- setup
  []
  (let [file  (-> (cthf/sample-file :file1 :page-label :page1)
                  (cths/add-sample-shape :b-shape :name "B" :exp.shape-notes/note "Second")
                  (cths/add-sample-shape :a-shape :name "A" :exp.shape-notes/note "First")
                  (cths/add-sample-shape :plain :name "Plain"))
        store (ths/setup-store file)]
    (set! st/state store)
    (set! st/stream (ptk/input-stream store))
    (ptk/emit! store #(assoc-in % [:plugins :flags plugin-id :throw-validation-errors] true))
    file))

(defn- shape-api
  [file label]
  ((:shape plugin/contribution) plugin-id (:id file) (cthf/current-page-id file) (thi/id label)))

(t/deftest list-gives-the-notes-of-the-page-by-name
  (setup)
  (let [notes ((obj/get ((:context plugin/contribution) plugin-id) "list"))]
    (t/is (= [{:shapeId (str (thi/id :a-shape)) :name "A" :note "First"}
              {:shapeId (str (thi/id :b-shape)) :name "B" :note "Second"}]
             (js->clj notes :keywordize-keys true)))))

(t/deftest a-shape-reads-its-note
  (let [file (setup)]
    (t/is (= "First" (obj/get (shape-api file :a-shape) "note")))
    (t/is (nil? (obj/get (shape-api file :plain) "note")))))

(t/deftest a-shape-writes-its-note
  (let [file    (setup)
        emitted (atom [])]
    (with-redefs [st/emit! (fn
                             ([event] (swap! emitted conj event))
                             ([event & events] (swap! emitted into (cons event events))))]
      (obj/set! (shape-api file :plain) "note" "  Third  "))
    (t/is (= [:app.main.data.workspace.shapes/update-shapes] (map ptk/type @emitted)))))

(t/deftest a-note-too-long-is-rejected
  (let [file (setup)]
    (t/is (thrown? js/Error
                   (obj/set! (shape-api file :plain) "note" (apply str (repeat 2001 "x")))))))

(t/deftest set-note-trims-and-removes
  (t/is (= "Note" (:exp.shape-notes/note (plugin/set-note {} "  Note "))))
  (t/is (not (contains? (plugin/set-note {:exp.shape-notes/note "x"} "  ") :exp.shape-notes/note))))
