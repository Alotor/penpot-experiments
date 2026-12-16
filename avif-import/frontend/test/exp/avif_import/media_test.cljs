;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.avif-import.media-test
  (:require
   [app.config :as cf]
   [cljs.test :as t :include-macros true]
   [exp.avif-import.media :as media]))

(defn- with-flags
  [flags f]
  (let [original cf/flags]
    (set! cf/flags flags)
    (try
      (f)
      (finally
        (set! cf/flags original)))))

(def ^:private core
  {:next (fn [_file] :core-checked)})

(t/deftest avif-passes-with-the-flag
  (with-flags #{:avif-uploads}
    (fn []
      (let [file #js {:type "image/avif"}]
        (t/is (identical? file (media/validate-file core file))))
      (t/is (= :core-checked (media/validate-file core #js {:type "image/png"}))))))

(t/deftest avif-goes-to-core-without-the-flag
  (with-flags #{}
    (fn []
      (t/is (= :core-checked (media/validate-file core #js {:type "image/avif"}))))))

(t/deftest the-file-picker-offers-avif-with-the-flag
  (with-flags #{:avif-uploads}
    #(t/is (= "image/png,image/avif" (media/get-accept "image/png"))))
  (with-flags #{}
    #(t/is (= "image/png" (media/get-accept "image/png")))))
