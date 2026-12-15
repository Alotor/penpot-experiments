;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.sticky-layers.viewer
  "Sticky layers in the SVG viewer: core's board draws without its
  sticky layers, and each sticky layer draws alone in a layer above it,
  which moves as the view scrolls so the layer stays at its edge while
  its board shows. The WASM viewer isn't covered: there sticky layers
  scroll as any other."
  (:require
   [app.kitchen.runtime :as kitchen]
   [app.util.dom :as dom]
   [exp.sticky-layers.logic :as logic]
   [rumext.v2 :as mf]))

(def contribution
  {})

(def ^:private layer-class
  "exp-sticky-layers-layer")

;; The layer above the board lets the pointer through but on the
;; shapes it draws, so the board's hotspots under it still work.
(def ^:private layer-css
  (str "." layer-class ", ." layer-class " svg {pointer-events: none}"
       " ." layer-class " svg g {pointer-events: auto}"))

(def ^:private layer-style
  #js {:position "absolute"
       :inset "0"
       :zIndex "2"
       :willChange "transform"})

(defn- get-view
  "The element of the viewer that scrolls."
  []
  (dom/get-element "viewer-section"))

(mf/defc sticky-layer*
  {::mf/private true}
  [{:keys [page frame layer size]}]
  (let [layer-ref (mf/use-ref nil)
        ;; `size` has the board's bounds (with room for shadows, blur and
        ;; strokes) in px of the design, `:base-width` and `:y`, and on
        ;; screen, `:width`: the zoom
        scale     (/ (:width size) (:base-width size))
        origin-y  (:y size)
        objects   (mf/with-memo [page layer]
                    (logic/get-layer-objects (:objects page) (:id layer)))
        page      (mf/with-memo [page objects] (assoc page :objects objects))
        frame     (get objects (:id frame))
        board     (:selrect frame)
        rect      (:selrect layer)
        edge      (:exp.sticky-layers/edge layer)
        offset    (* scale (or (:exp.sticky-layers/offset layer) 0))]

    (mf/with-effect [edge offset scale origin-y board rect]
      (let [node     (mf/ref-val layer-ref)
            frame-id (volatile! nil)
            update   (fn []
                       (vreset! frame-id nil)
                       (when-let [view (get-view)]
                         (let [board-rect (dom/get-bounding-rect (.-parentNode node))
                               view-rect  (dom/get-bounding-rect view)
                               ;; The parent holds the bounds, not the board
                               to-screen  #(+ (:top board-rect) (* scale (- % origin-y)))
                               layer-top  (to-screen (:y rect))
                               shift      (logic/get-shift
                                           {:edge         edge
                                            :offset       offset
                                            :layer-top    layer-top
                                            :layer-bottom (+ layer-top (* scale (:height rect)))
                                            :board-top    (to-screen (:y board))
                                            :board-bottom (to-screen (+ (:y board) (:height board)))
                                            :view-top     (:top view-rect)
                                            :view-bottom  (+ (:top view-rect) (:height view-rect))})]
                           (set! (.. node -style -transform) (str "translateY(" shift "px)")))))
            schedule (fn [_]
                       (when (nil? @frame-id)
                         (vreset! frame-id (js/requestAnimationFrame update))))
            options  #js {:capture true :passive true}]
        (update)
        (.addEventListener js/document "scroll" schedule options)
        (.addEventListener js/window "resize" schedule options)
        (fn []
          (some-> @frame-id js/cancelAnimationFrame)
          (.removeEventListener js/document "scroll" schedule options)
          (.removeEventListener js/window "resize" schedule options))))

    [:div {:ref layer-ref :class layer-class :style layer-style}
     [:> kitchen/next* {:page page :frame frame}]]))

(mf/defc viewport-svg*
  "Core's board without its sticky layers, and above it each of them,
  following the scroll."
  [{:keys [page frame size is-fixed]}]
  (let [sticky-ids (mf/with-memo [page frame]
                     (when-not (true? is-fixed)
                       (logic/get-sticky-ids (:objects page) (:id frame))))]
    (if (empty? sticky-ids)
      [:> kitchen/next*]
      (let [objects (logic/hide-layers (:objects page) sticky-ids)]
        [:*
         [:style layer-css]
         [:> kitchen/next* {:page (assoc page :objects objects)}]
         (for [id sticky-ids
               :let [layer (get (:objects page) id)]]
           [:> sticky-layer* {:key (str id)
                              :page page
                              :frame frame
                              :layer layer
                              :size size}])]))))
