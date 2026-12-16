;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.comment-labels.rpc-test
  (:require
   [app.common.geom.point :as gpt]
   [app.common.uuid :as uuid]
   [app.db :as db]
   [app.rpc :as-alias rpc]
   [backend-tests.helpers :as th]
   [clojure.test :as t]))

(t/use-fixtures :once th/state-init)
(t/use-fixtures :each th/database-reset)

(def ^:private active
  {"x-penpot-experiments" "comment-labels:default"})

(defn- with-request
  "Returns `data` sent with the request `headers` and the body params
  `params`; the helper would take qualified keys for server ones."
  [data headers params]
  (with-meta data {:app.http/request (assoc (th/make-dummy-request {:headers headers})
                                            :params params)}))

(defn- setup
  []
  (let [profile (th/create-profile* 1 {:is-active true})
        file    (th/create-file* 1 {:profile-id (:id profile)
                                    :project-id (:default-project-id profile)})]
    {:profile profile
     :file    file
     :page-id (get-in file [:data :pages 0])}))

(defn- create-thread
  [{:keys [profile file page-id]} headers params]
  (th/command! (with-request {::th/type :create-comment-thread
                              ::rpc/profile-id (:id profile)
                              :file-id (:id file)
                              :page-id page-id
                              :position (gpt/point 0)
                              :content "hello"
                              :frame-id uuid/zero}
                 headers
                 params)))

(defn- get-labels
  [{:keys [profile file]} headers]
  (th/command! (with-request {::th/type :comment-labels-get
                              ::rpc/profile-id (:id profile)
                              :file-id (:id file)}
                 headers
                 {})))

(t/deftest a-thread-keeps-its-label
  (let [ctx    (setup)
        out    (create-thread ctx active {:exp.comment-labels/label "question"})
        thread (:result out)]
    (t/is (th/success? out))
    (t/is (= :question (:exp.comment-labels/label thread)))
    (t/is (= {(:id thread) :question} (:result (get-labels ctx active))))))

(t/deftest a-thread-without-a-label-has-none
  (let [ctx (setup)
        out (create-thread ctx active {})]
    (t/is (th/success? out))
    (t/is (= {} (:result (get-labels ctx active))))))

(t/deftest the-label-is-dropped-while-the-experiment-is-off
  (let [ctx (setup)
        out (create-thread ctx {} {:exp.comment-labels/label "question"})]
    (t/is (th/success? out))
    (t/is (nil? (:exp.comment-labels/label (:result out))))
    (t/is (= {} (:result (get-labels ctx active))))))

(t/deftest an-unknown-label-fails-the-request
  (let [out (create-thread (setup) active {:exp.comment-labels/label "shout"})]
    (t/is (not (th/success? out)))
    (t/is (= :validation (th/ex-type (:error out))))))

(t/deftest reading-labels-needs-the-experiment
  (let [out (get-labels (setup) {})]
    (t/is (not (th/success? out)))
    (t/is (= :experiment-not-active (th/ex-code (:error out))))))

(t/deftest reading-labels-needs-access-to-the-file
  (let [ctx      (setup)
        outsider (th/create-profile* 2 {:is-active true})
        out      (get-labels (assoc ctx :profile outsider) active)]
    (t/is (not (th/success? out)))
    (t/is (= :not-found (th/ex-type (:error out))))))

(t/deftest deleting-a-thread-deletes-its-label
  (let [ctx    (setup)
        thread (:result (create-thread ctx active {:exp.comment-labels/label "to-do"}))]
    (db/delete! th/*pool* :comment-thread {:id (:id thread)})
    (t/is (= [] (db/exec! th/*pool* ["SELECT * FROM exp_comment_labels.thread_label"])))))
