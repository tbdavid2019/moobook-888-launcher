-- molauncher contributors: KOReader standby cover & title-card plugin for momoBOOK SystemUI, 2026-12-26. SPDX-License-Identifier: Apache-2.0
local _ = require("gettext")
return {
    name = "molauncher_standby",
    fullname = _("momoBOOK 休眠書封 (molauncher)"),
    description = _("閱讀或進入休眠時，免 Root 自動將目前書籍封面（無封面則自動排版書名頁）透過 SystemUI 廣播設為待機畫面。"),
}
