;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.avif-import.media
  "AVIF import: the types the import UI offers. Whether an upload is
  accepted stays with core, behind its `avif-uploads` flag; without the
  flag this experiment offers nothing more. Core's
  `app.main.data.media` loads this namespace, so it can't load that one
  back."
  (:require
   [app.common.media :as cm]
   [app.config :as cf]
   [cuerdas.core :as str]))

(defn avif-enabled?
  "Whether the instance accepts AVIF uploads."
  []
  (contains? cf/flags :avif-uploads))

(defn get-accept
  "Returns `accept`, a file input's list of types, with AVIF when the
  instance accepts it."
  [accept]
  (if (avif-enabled?)
    (str/join "," (cons accept cm/avif-image-types))
    accept))

(defn validate-file
  "Core's check of a file before its upload, letting AVIF through when
  the instance accepts it."
  [{:keys [next]} file]
  (if (and (avif-enabled?) (contains? cm/avif-image-types (.-type file)))
    file
    (next file)))
