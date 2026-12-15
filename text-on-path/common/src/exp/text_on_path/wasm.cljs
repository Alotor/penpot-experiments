;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.text-on-path.wasm
  "Text on path: sends the curve of a text to the renderer."
  (:require
   [app.common.math :as mth]
   [app.common.render-wasm.helpers :as h]
   [app.common.render-wasm.mem :as mem]
   [app.common.render-wasm.wasm :as wasm]
   [app.common.types.path :as path]
   [exp.text-on-path.types :as types]))

(def ^:private max-chunk-size
  "Bytes of a chunk of the upload, as core's path upload sends them."
  (* 256 1024))

(defn- upload-content
  "Uploads path `content` in chunks to the renderer's path buffer, as
  core's `set-shape-path-content` does, but leaves it there for the
  experiment's export to take."
  [content]
  (let [chunk-size  (quot max-chunk-size 4)
        buffer-size (path/get-byte-size content)
        padded-size (* 4 (mth/ceil (/ buffer-size 4)))
        buffer      (js/Uint8Array. padded-size)]
    (path/write-to content (.-buffer buffer) 0)
    (h/call wasm/internal-module "_start_shape_path_buffer")
    (loop [offset 0]
      (when (< offset padded-size)
        (let [end         (min padded-size (+ offset (* chunk-size 4)))
              chunk       (.subarray buffer offset end)
              chunk-u32   (js/Uint32Array. (.-buffer chunk) (.-byteOffset chunk) (quot (.-length chunk) 4))
              heap-offset (mem/alloc->offset-32 (* 4 (.-length chunk-u32)))]
          (.set (mem/get-heap-u32) chunk-u32 heap-offset)
          (h/call wasm/internal-module "_set_shape_path_chunk_buffer")
          (recur end))))))

(defn feed-path
  "Lays the renderer's current text on `text-path`, the curve of
  `shape`, or lays it flat again when `text-path` is nil."
  [text-path shape]
  (if (some? text-path)
    (do
      (upload-content (types/get-local-content shape))
      (h/call wasm/internal-module "_exp_text_on_path_set_path"
              (or (:start-offset text-path) 0)
              (boolean (:flip text-path))
              (= :envelope (:mode text-path))))
    (h/call wasm/internal-module "_exp_text_on_path_clear_path")))
