;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.motion-styles.data-test
  (:require
   [app.common.schema :as sm]
   [app.common.time :as ct]
   [app.common.uuid :as uuid]
   [clojure.test :as t]
   [exp.motion-styles.data :as data]))

(def ^:private fade
  (data/make-entry :fade []))

(def ^:private style
  {:id (uuid/next)
   :name "Enter"
   :modified-at (ct/now)
   :entries [fade]})

(t/deftest a-style-is-valid
  (t/is (sm/validate data/schema:style style)))

(t/deftest entries-dispatch-on-their-type
  (let [keys-entry {:id (uuid/next) :type :keys :property :opacity :start 0 :duration 200
                    :keyframes [{:time 0 :value 0} {:time 200 :value 1 :easing :ease}]}]
    (t/is (sm/validate data/schema:entry keys-entry))
    (t/is (sm/validate data/schema:entry fade))
    (t/is (not (sm/validate data/schema:entry (assoc keys-entry :property :content))))))

(t/deftest a-new-entry-starts-after-the-others
  (let [move (data/make-entry :move [fade])]
    (t/is (= 300 (:start move)))
    (t/is (= 600 (data/get-duration [fade move])))))

(t/deftest set-and-delete
  (let [data (data/set-style {} {:style style})]
    (t/is (= style (data/get-style data (:id style))))
    (t/is (= {} (data/delete-style data {:id (:id style)})))))

(t/deftest a-layer-uses-a-style-and-detaches
  (let [file-id (uuid/next)
        shape   (data/use-style {:id (uuid/next)} style file-id)]
    (t/is (= [fade] (:exp.motion-styles/entries shape)))
    (t/is (= {:id (:id style) :file-id file-id} (data/get-ref shape)))
    (t/is (nil? (data/get-ref (data/detach shape))))
    (t/is (= [fade] (:exp.motion-styles/entries (data/detach shape))))))
