;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS SUBSIDIARY SL

(ns exp.viewer-board-link.viewer
  "Viewer board link: a button in the viewer header that copies a link
  to the board on screen. Core's share dialog always links to the first
  board."
  (:require
   [app.kitchen.runtime :as kitchen]
   [app.main.data.clipboard :as dclp]
   [app.main.data.notifications :as ntf]
   [app.main.refs :as refs]
   [app.main.router :as rt]
   [app.main.store :as st]
   [app.main.ui.ds.buttons.icon-button :refer [icon-button*]]
   [app.main.ui.ds.foundations.assets.icon :as i]
   [app.util.i18n :refer [tr]]
   [rumext.v2 :as mf]))

(def contribution
  {})

(defn get-board-url
  "Returns the viewer URL of the board at `index`, keeping the rest of
  the current viewer's parameters (page, section, share link)."
  [router route index]
  (rt/resolve-uri router :viewer (assoc (:query-params route) :index (str index))))

(defn- show-copied
  []
  (st/emit! (ntf/show {:level :info
                       :type :toast
                       :content (tr "exp.viewer-board-link.copied")
                       :timeout 1000})))

;; Takes core's place in the header's last grid cell: the copy button,
;; then core's options, unchanged.
(mf/defc header-options
  [{:keys [index]}]
  (let [router (mf/deref refs/router)
        route  (mf/deref refs/route)

        copy-link
        (mf/use-fn
         (mf/deps router route index)
         (fn []
           (dclp/copy-text (get-board-url router route index) show-copied)))]

    [:div {:style {:display "flex"
                   :align-items "center"
                   :justify-content "flex-end"
                   :gap "var(--sp-s)"}}
     (when (some? index)
       [:> icon-button* {:variant "ghost"
                         :aria-label (tr "exp.viewer-board-link.copy-link")
                         :data-testid "viewer-board-link-copy"
                         :icon i/clipboard
                         :on-click copy-link}])
     [:> kitchen/next*]]))
