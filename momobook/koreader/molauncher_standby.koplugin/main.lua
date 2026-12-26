-- molauncher contributors: KOReader standby cover & fallback title-page plugin via SystemUI broadcast, 2026-12-26. SPDX-License-Identifier: Apache-2.0
local WidgetContainer = require("ui/widget/container/widgetcontainer")
local BookInfo = require("apps/filemanager/filemanagerbookinfo")
local RenderImage = require("ui/renderimage")
local BB = require("ffi/blitbuffer")
local Font = require("ui/font")
local TextWidget = require("ui/widget/textwidget")
local Screen = require("device").screen
local util = require("util")
local lfs = require("libs/libkoreader-lfs")
local android = require("android")
local ffi = require("ffi")
local logger = require("logger")

local MoLauncherStandby = WidgetContainer:extend{
    name = "molauncher_standby",
}

local COVER_DIR = "/storage/emulated/0/openbookcover"
local PREFIX = "molauncher-ko-"

local function panelDimensions()
    local w = Screen and Screen:getWidth() or 1264
    local h = Screen and Screen:getHeight() or 1680
    if w < 480 or h < 640 then
        return 1264, 1680
    end
    return w, h
end

local function ensureDir(path)
    if lfs.attributes(path, "mode") == "directory" then
        return true
    end
    return lfs.mkdir(path)
end

local function cleanupPrevious(keepName)
    for entry in lfs.dir(COVER_DIR) do
        if entry ~= keepName and entry:sub(1, #PREFIX) == PREFIX and entry:sub(-4) == ".png" then
            os.remove(COVER_DIR .. "/" .. entry)
        end
    end
end

local function isNonNullJni(obj)
    return obj ~= nil and obj ~= ffi.NULL
end

local function sendSystemUiWallpaperBroadcast(pngPath)
    local ok, err = android.jni:context(android.app.activity.vm, function(jni)
        local env = jni.env
        local api = env[0]
        local function checkObj(obj)
            if api.ExceptionCheck(env) ~= 0 then
                api.ExceptionClear(env)
                error("JNI exception while creating SystemUI broadcast intent")
            end
            assert(isNonNullJni(obj), "null JNI object")
            return obj
        end
        local function jstr(s)
            return checkObj(api.NewStringUTF(env, s))
        end
        if api.PushLocalFrame(env, 16) ~= 0 then
            error("JNI PushLocalFrame failed")
        end
        local callOk, callErr = pcall(function()
            local intentCls = checkObj(api.FindClass(env, "android/content/Intent"))
            local ctor = checkObj(api.GetMethodID(env, intentCls, "<init>", "(Ljava/lang/String;)V"))
            local intent = checkObj(api.NewObject(env, intentCls, ctor, jstr("com.moan.set_cover_wallpaper")))
            checkObj(jni:callObjectMethod(
                intent, "setPackage", "(Ljava/lang/String;)Landroid/content/Intent;", jstr("com.android.systemui")
            ))
            checkObj(jni:callObjectMethod(
                intent, "putExtra", "(Ljava/lang/String;Ljava/lang/String;)Landroid/content/Intent;",
                jstr("path"), jstr(pngPath)
            ))
            jni:callVoidMethod(android.app.activity.clazz, "sendBroadcast", "(Landroid/content/Intent;)V", intent)
            if api.ExceptionCheck(env) ~= 0 then
                api.ExceptionClear(env)
                error("sendBroadcast threw Android exception")
            end
        end)
        api.PopLocalFrame(env, nil)
        if not callOk then
            error(callErr)
        end
        return true
    end)
    if not ok then
        logger.warn("molauncher_standby: broadcast failed:", err)
    end
    return ok
end

local function parseBookMeta(doc, props)
    local filePath = doc and doc.file or ""
    local stem = (filePath:match("([^/]+)$") or ""):gsub("%.[^.]+$", "")
    local category, rest = stem:match("^%[([^%]]+)%]%s*%-?%s*(.*)$")
    local title, author
    local body = (rest and rest ~= "") and rest or stem
    local spacedTitle, spacedAuthor = body:match("^(.+)%s+%-%s+(.+)$")
    if spacedTitle and spacedAuthor and not spacedAuthor:match("^%d+$") then
        title, author = spacedTitle, spacedAuthor
    elseif rest and rest ~= "" and not rest:match("%-%d%d%d%d%-%d%d%-%d%d$") then
        local t, a = rest:match("^(.+)%-(.+)$")
        if t and a and not a:match("^%d+$") then
            title, author = t, a
        else
            title = rest
        end
    else
        title = body
    end
    if (not title or title == "") and props and props.title and props.title ~= "" then
        title = props.title
    end
    if not title or title == "" then
        title = (stem ~= "" and stem) or "未命名書籍"
    end
    if (not author or author == "") and props and props.authors and props.authors ~= "" then
        author = props.authors
    end
    title = title:gsub("[\r\n]+", " "):match("^%s*(.-)%s*$")
    if title == "" then title = "未命名書籍" end
    author = (author or ""):gsub("[\r\n]+", " · "):match("^%s*(.-)%s*$")
    return category, title, author
end

local function paintCenteredText(canvas, w, text, yCenter, size, bold, maxW)
    local widget = TextWidget:new{
        text = text,
        face = Font:getFace("cfont", size),
        bold = bold,
        max_width = maxW,
    }
    local box = widget:getSize()
    widget:paintTo(canvas, math.floor((w - box.w) / 2), math.floor(yCenter - box.h / 2))
    widget:free()
end

local function paintFallbackTitleCard(canvas, w, h, doc, props)
    local category, title, author = parseBookMeta(doc, props)
    local function hRule(yRatio, widthRatio, thickness)
        local rw = math.floor(w * widthRatio)
        canvas:paintRect(math.floor((w - rw) / 2), math.floor(h * yRatio), rw, thickness, BB.COLOR_BLACK)
    end

    hRule(0.065, 0.84, 4)
    hRule(0.072, 0.84, 2)
    paintCenteredText(canvas, w, category or "閱讀書頁", math.floor(h * 0.135), 26, false, w - 160)

    local chars = util.splitToChars(title)
    local size = (#chars <= 8 and 66) or (#chars <= 18 and 52) or 40
    local perLine = (#chars <= 8 and 8) or (#chars <= 18 and 10) or 12
    local rows = math.min(4, math.max(1, math.ceil(#chars / perLine)))
    local rowChars = math.min(perLine, math.ceil(#chars / rows))
    local lineStep = math.floor(Font:getFace("cfont", size).size * 1.4)
    local midY = (author ~= "" and math.floor(h * 0.44)) or math.floor(h * 0.48)

    for r = 1, rows do
        local sIdx = (r - 1) * rowChars + 1
        local eIdx = math.min(#chars, r * rowChars)
        local lineText = table.concat(chars, "", sIdx, eIdx)
        if r == rows and #chars > rowChars * rows then
            lineText = lineText .. "…"
        end
        local y = midY + math.floor((r - (rows + 1) / 2) * lineStep)
        paintCenteredText(canvas, w, lineText, y, size, true, w - 140)
    end

    if author ~= "" then
        hRule(0.63, 0.12, 3)
        paintCenteredText(canvas, w, author, math.floor(h * 0.69), 34, false, w - 180)
    end

    paintCenteredText(canvas, w, "閱 讀 中 · molauncher", math.floor(h * 0.87), 24, false, w - 160)
    hRule(0.928, 0.84, 2)
    hRule(0.935, 0.84, 4)
end

local function paintCoverIfAvailable(canvas, w, h, doc)
    local cover = BookInfo:getCoverImage(doc)
    if not cover then
        return false
    end
    local scaled = nil
    local ok, err = pcall(function()
        local cw, ch = cover:getWidth(), cover:getHeight()
        assert(cw > 0 and ch > 0, "invalid cover dimensions")
        local scale = math.min(w / cw, h / ch)
        local tw = math.max(1, math.floor(cw * scale))
        local th = math.max(1, math.floor(ch * scale))
        scaled = assert(RenderImage:scaleBlitBuffer(cover, tw, th))
        cover:free()
        cover = nil
        canvas:blitFrom(scaled, math.floor((w - tw) / 2), math.floor((h - th) / 2), 0, 0, tw, th)
    end)
    if cover then cover:free() end
    if scaled then scaled:free() end
    if not ok then
        logger.warn("molauncher_standby: cover render failed:", err)
        return false
    end
    return true
end

function MoLauncherStandby:syncStandby()
    if not self.ui or not self.ui.document or not self.ui.document.file then
        return
    end
    if not ensureDir(COVER_DIR) then
        return
    end
    self._seq = (self._seq or 0) + 1
    local w, h = panelDimensions()
    local filename = string.format("%s%d-%d.png", PREFIX, os.time(), self._seq)
    local tmpPath = string.format("%s/.%s.tmp", COVER_DIR, PREFIX)
    local outPath = string.format("%s/%s", COVER_DIR, filename)

    local canvas = BB.new(w, h, BB.TYPE_BB8)
    canvas:fill(BB.COLOR_WHITE)
    local ok, err = pcall(function()
        local doc = self.ui.document
        local props = (self.ui.doc_props) or (doc.getProps and doc:getProps()) or {}
        if not paintCoverIfAvailable(canvas, w, h, doc) then
            paintFallbackTitleCard(canvas, w, h, doc, props)
        end
        canvas:writePNG(tmpPath)
    end)
    canvas:free()
    if not ok then
        os.remove(tmpPath)
        logger.warn("molauncher_standby: render/write failed:", err)
        return
    end
    if os.rename(tmpPath, outPath) then
        cleanupPrevious(filename)
        sendSystemUiWallpaperBroadcast(outPath)
    else
        os.remove(tmpPath)
    end
end

function MoLauncherStandby:onReaderReady()
    self:syncStandby()
end

function MoLauncherStandby:onSuspend()
    self:syncStandby()
end

return MoLauncherStandby
