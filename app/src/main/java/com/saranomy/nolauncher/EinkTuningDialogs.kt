// molauncher contributors: added E-Ink tuning, wireless transfer, HA & mono/color prompt dialogs, 2026-12-19. SPDX-License-Identifier: AGPL-3.0-or-later
package com.saranomy.nolauncher

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale

@Composable
fun PanelTypePromptDialog(
    detectReason: String,
    onSelect: (PanelType) -> Unit,
    onDismiss: () -> Unit
) {
    EInkDialogFrame(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("確認裝置面板類型", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("自動偵測無法確認黑白或彩色面板", fontSize = 14.sp, color = Color(0xFF1A1A1A))
            }
        },
        actions = {
            TextButton(onClick = onDismiss) {
                Text("稍後設定", fontSize = 15.sp, color = Color.Black)
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "$detectReason。\n請選擇目前使用的閱讀器面板，讓待機圖（16 階灰階 vs Kaleido 3 R3 配方）與電子紙調校選項正確對應：",
                fontSize = 14.5.sp,
                color = Color(0xFF1A1A1A)
            )
            ChoiceTile(
                title = "黑白電子紙（momoBOOK 經典版 / 單色）",
                subtitle = "待機圖轉為 16 階高對比灰階，隱藏彩色 CFA 專屬選項",
                selected = false,
                onClick = { onSelect(PanelType.MONOCHROME) }
            )
            ChoiceTile(
                title = "彩色電子紙（momoBOOK 彩色版 / Kaleido 3）",
                subtitle = "待機圖套用 R3 亮度層銳化配方，開啟彩色參數與 RKCFA 對比調校",
                selected = false,
                onClick = { onSelect(PanelType.COLOR) }
            )
        }
    }
}

@Composable
fun EinkTuningDialog(
    apps: List<DeskApp>,
    panelOverride: PanelOverride,
    resolvedPanel: PanelType?,
    autoDetectResult: PanelDetectionResult,
    onSelectPanelOverride: (PanelOverride) -> Unit,
    onRequestManualPanelPrompt: () -> Unit,
    onMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { EinkOriginalStore(context) }
    var tick by remember { mutableIntStateOf(0) }
    var editingApp by remember { mutableStateOf<DeskApp?>(null) }
    var rootBusy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val synced = withContext(Dispatchers.IO) { RootTweaks.probeDeviceState(context) }
        if (synced) tick++
    }

    val globalMode = remember(tick) { EinkController.getGlobalMode(context) }
    val autoLight = remember(tick) { EinkController.isAutoLightEnabled(context) }
    val colorState = remember(tick) { EinkController.readColorSettings() }
    val fastOn = remember(tick) { RootTweaks.isFastOn(context) }
    val contrast = remember(tick) { RootTweaks.getColorContrast(context) }
    val hyreadFix = remember(tick) { RootTweaks.isHyreadDanglingFixOn(context) }
    val keysOn = remember(tick) { RootTweaks.isFeatureEnabled(context, "keys") }
    val gestureOn = remember(tick) { RootTweaks.isFeatureEnabled(context, "gesture") }
    val bloatDisabled = remember(tick) { RootTweaks.isBloatDisabled(context) }
    val isColor = resolvedPanel == PanelType.COLOR
    val tableAvailable = remember(tick) { EinkController.isEinkTableAvailable(context) }

    val activeEdit = editingApp
    if (activeEdit != null) {
        AppEinkRuleDialog(
            app = activeEdit,
            panelType = resolvedPanel,
            store = store,
            onApplied = { msg ->
                onMessage(msg)
                tick++
                editingApp = null
            },
            onDismiss = { editingApp = null }
        )
        return
    }

    val scrollState = rememberScrollState()
    EInkDialogFrame(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("E-Ink 電子紙與系統調校", fontSize = 18.5.sp, fontWeight = FontWeight.Bold)
                Text(
                    "目前機型：${resolvedPanel?.label ?: "未確認（請選擇黑白或彩色）"}",
                    fontSize = 14.sp,
                    color = Color(0xFF1A1A1A)
                )
            }
        },
        footerHint = if (scrollState.canScrollForward) {
            { Text("▼ 向下滑動調整各 App 與進階 Root 選項", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.Black) }
        } else null,
        actions = {
            TextButton(onClick = {
                scope.launch {
                    val count = withContext(Dispatchers.IO) {
                        val n = EinkController.resetAll(context, store, isColor)
                        if (RootTweaks.isFastOn(context)) RootTweaks.setFast(context, false)
                        if (isColor) RootTweaks.resetColorContrast(context)
                        if (RootTweaks.isBloatDisabled(context)) RootTweaks.setBloatDisabled(context, false)
                        n
                    }
                    onMessage("已還原全域設定與 $count 個 App 原始設定")
                    tick++
                }
            }) {
                Text("全部還原", fontSize = 14.5.sp, color = Color.Black)
            }
            TextButton(onClick = onDismiss) {
                Text("完成", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.Black)
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .einkVerticalScrollbar(scrollState)
                .verticalScroll(scrollState)
                .padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Monochrome vs Color switch
            SectionTitle("機型模式（黑白 vs 彩色）")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PanelOverride.entries.forEach { mode ->
                    ChipButton(
                        text = mode.label,
                        selected = panelOverride == mode,
                        modifier = Modifier.weight(1f)
                    ) {
                        onSelectPanelOverride(mode)
                        if (mode == PanelOverride.AUTO && autoDetectResult.detected == null) {
                            onRequestManualPanelPrompt()
                        }
                        tick++
                    }
                }
            }
            Text(
                if (panelOverride == PanelOverride.AUTO) autoDetectResult.reason else "已手動指定：${resolvedPanel?.label ?: ""}",
                fontSize = 13.5.sp,
                color = Color(0xFF1A1A1A)
            )

            HorizontalDivider(color = Color(0xFFCCCCCC))

            // 2. Global refresh & full refresh
            SectionTitle("螢幕刷新（免 Root）")
            ChipButton(text = "立即全螢幕刷新一次（清殘影）", selected = false, modifier = Modifier.fillMaxWidth()) {
                val ok = EinkController.fullRefresh()
                onMessage(if (ok) "已要求全螢幕刷新" else "無法呼叫墨案 eink 服務（非原廠墨案系統環境）")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ChipButton("清楚 (GC16)", globalMode == 0 || globalMode == 1 || globalMode == -1, Modifier.weight(1f)) {
                    if (!EinkController.setGlobalMode(context, 0)) {
                        onMessage("請先授權：adb shell pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS")
                    }
                    tick++
                }
                ChipButton("快速 (DU)", globalMode == 2, Modifier.weight(1f)) {
                    if (!EinkController.setGlobalMode(context, 2)) {
                        onMessage("請先授權：adb shell pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS")
                    }
                    tick++
                }
                ChipButton("原廠", false, Modifier.weight(1f)) {
                    if (!EinkController.setGlobalMode(context, null)) {
                        onMessage("請先授權：adb shell pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS")
                    }
                    tick++
                }
            }
            Text(
                "清楚＝GC16（閱讀最清晰）；快速＝DU（捲動瀏覽，灰階較少）。切換 App 後生效。",
                fontSize = 13.5.sp,
                color = Color(0xFF1A1A1A)
            )

            HorizontalDivider(color = Color(0xFFCCCCCC))

            // 3. Auto frontlight & warm temperature
            SectionTitle("前光自動調光＋色溫（免 Root，重開機生效）")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ChipButton("自動調光 開", autoLight, Modifier.weight(1f)) {
                    if (EinkController.setAutoLight(context, true)) {
                        onMessage("已開啟自動調光與色溫，重開機後生效")
                    } else {
                        onMessage("需先執行 adb pm grant WRITE_SECURE_SETTINGS")
                    }
                    tick++
                }
                ChipButton("關（手動滑桿）", !autoLight, Modifier.weight(1f)) {
                    if (EinkController.setAutoLight(context, false)) {
                        onMessage("已關閉自動調光，重開機後生效")
                    } else {
                        onMessage("需先執行 adb pm grant WRITE_SECURE_SETTINGS")
                    }
                    tick++
                }
            }

            // 4. Color-only controls
            if (isColor) {
                HorizontalDivider(color = Color(0xFFCCCCCC))
                SectionTitle("彩色電子紙調校（Kaleido 3 專屬）")
                Text(
                    "目前彩色（免 Root）：飽和度 ${colorState.saturation} · 亮度 ${colorState.luminance} · 深度 ${colorState.depth}",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.Black
                )
                val factoryPreset = EinkController.COLOR_PRESETS[0]
                val balancedPreset = EinkController.COLOR_PRESETS[1]
                val vividPreset = EinkController.COLOR_PRESETS[2]
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(factoryPreset, vividPreset).forEach { preset ->
                        ChipButton(preset.label, colorState.matches(preset), Modifier.weight(1f)) {
                            val ok = EinkController.applyColorPreset(preset, triggerFullRefresh = true)
                            onMessage(if (ok) "已套用「${preset.label}」並全刷" else "僅於墨案系統環境生效")
                            tick++
                        }
                    }
                }
                ChoiceTile(
                    title = balancedPreset.label,
                    subtitle = balancedPreset.subtitle,
                    selected = colorState.matches(balancedPreset)
                ) {
                    val ok = EinkController.applyColorPreset(balancedPreset, triggerFullRefresh = true)
                    onMessage(if (ok) "已套用「${balancedPreset.label}」並全刷" else "僅於墨案系統環境生效")
                    tick++
                }
                ColorFineTunePanel(
                    colorState = colorState,
                    onAdjust = { key, label, nextVal ->
                        val ok = EinkController.setColorParam(key, nextVal)
                        if (!ok) {
                            onMessage("設定 $label 失敗（僅於墨案系統環境生效）")
                        }
                        tick++
                    },
                    onFullRefresh = {
                        if (!EinkController.fullRefresh()) {
                            onMessage("無法觸發全螢幕刷新（非墨案 eink 服務環境）")
                        }
                    }
                )
                Text(
                    "💡 快捷列「彩色模式」另含系統對比度（原廠 9）：無背光平衡推薦 10（字更黑粗 11、暗部清透 9）。",
                    fontSize = 13.5.sp,
                    color = Color(0xFF1A1A1A)
                )
                Text("RKCFA 彩色對比（需 Root，盲測建議 80，原廠 64）：", fontSize = 13.5.sp, color = Color(0xFF1A1A1A))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(64 to "原廠 64", 80 to "80 (推薦)", 96 to "96 (銳利)").forEach { (valInt, label) ->
                        ChipButton(label, contrast == valInt, Modifier.weight(1f), enabled = !rootBusy) {
                            rootBusy = true
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) { RootTweaks.setColorContrast(context, valInt) }
                                onMessage(if (ok) "彩色對比已設為 $valInt" else "需要 Root 權限（先打開 Magisk 授權）")
                                rootBusy = false
                                tick++
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = Color(0xFFCCCCCC))

            // 5. Root hardware tweaks (All features exposed in UI as requested)
            SectionTitle("進階系統調校（需 Root / Magisk）")
            RootToggleRow(
                title = "翻頁加速（CPU ≥ 1104MHz / GPU ≥ 600MHz）",
                subtitle = "維持最低 825mV 電壓不升壓，實測翻頁刷新快約 30%，開機延遲 15 秒自動套用",
                checked = fastOn,
                enabled = !rootBusy
            ) { target ->
                rootBusy = true
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { RootTweaks.setFast(context, target) }
                    onMessage(if (ok) (if (target) "已開啟翻頁加速" else "已關閉翻頁加速") else "需要 Root 權限")
                    rootBusy = false
                    tick++
                }
            }

            RootToggleRow(
                title = "HyRead 繪本閃退修復（Cromite WebView）",
                subtitle = "僅對 HyRead 停用 PartitionAllocDanglingPtr 懸空指標檢查，解決 SIGTRAP 閃退",
                checked = hyreadFix,
                enabled = !rootBusy
            ) { target ->
                rootBusy = true
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { RootTweaks.setHyreadDanglingFix(context, target) }
                    onMessage(if (ok) (if (target) "已套用 HyRead WebView 閃退修復" else "已清除 HyRead WebView 命令列設定") else "需要 Root 權限")
                    rootBusy = false
                    tick++
                }
            }

            RootToggleRow(
                title = "實體音量鍵翻頁（gpio-keys 熱重映）",
                subtitle = "在 HyRead / 雲端書庫 / iLib / 讀墨 / Readest / KOReader 中音量鍵改為翻頁，其餘照常調音量",
                checked = keysOn,
                enabled = !rootBusy
            ) { target ->
                rootBusy = true
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { RootTweaks.setFeature(context, "keys", target) }
                    onMessage(if (ok) (if (target) "已開啟音量鍵翻頁" else "已關閉音量鍵翻頁") else "需要 Root 權限")
                    rootBusy = false
                    tick++
                }
            }

            RootToggleRow(
                title = "關螢幕觸控手勢喚醒（實驗性：實測辨識率低）",
                subtitle = "開啟 fts_gesture_mode：休眠畫 O 開 HyRead、畫 M 開 momoBOOK、上滑回桌面（預設關閉）",
                checked = gestureOn,
                enabled = !rootBusy
            ) { target ->
                rootBusy = true
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { RootTweaks.setFeature(context, "gesture", target) }
                    onMessage(if (ok) (if (target) "已開啟關螢幕手勢（實驗性）" else "已關閉關螢幕手勢") else "需要 Root 權限")
                    rootBusy = false
                    tick++
                }
            }

            RootToggleRow(
                title = "停用 7 個無用預載背景服務（省約 45 MB RAM）",
                subtitle = "停用列印、系統追蹤、DSU、行事曆儲存、安全元件等預載，可隨時恢復啟用",
                checked = bloatDisabled,
                enabled = !rootBusy
            ) { target ->
                rootBusy = true
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { RootTweaks.setBloatDisabled(context, target) }
                    onMessage(if (ok) (if (target) "已停用無用預載服務" else "已恢復預載服務") else "需要 Root 權限")
                    rootBusy = false
                    tick++
                }
            }

            HorizontalDivider(color = Color(0xFFCCCCCC))

            // 6. Per-app E-Ink settings
            SectionTitle("單一 App 刷新模式 / DPI / 全刷間隔（免 Root）")
            if (!tableAvailable) {
                Text(
                    "目前裝置未偵測到墨案 SystemUI einksettings 設定表（可能為非墨案系統）。",
                    fontSize = 13.5.sp,
                    color = Color(0xFF1A1A1A)
                )
            } else {
                Text(
                    "點選 App 可獨立調整刷新、字體大小（DPI）與每 N 頁全刷一次；首次修改前會自動備份原廠預設值。",
                    fontSize = 13.5.sp,
                    color = Color(0xFF1A1A1A)
                )
                apps.forEach { app ->
                    val row = EinkController.readAppRow(context, app.packageName)
                    val desc = when {
                        row == null -> "尚未開過（請先開啟一次）"
                        store.isModified(app.packageName) -> row.describe(resolvedPanel).ifEmpty { "原廠" }
                        else -> "原廠${row.describe(resolvedPanel).let { if (it.isEmpty()) "" else " ($it)" }}"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color.Black, RoundedCornerShape(6.dp))
                            .clickable { editingApp = app }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            app.label,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(desc, fontSize = 13.5.sp, color = Color(0xFF1A1A1A), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun AppEinkRuleDialog(
    app: DeskApp,
    panelType: PanelType?,
    store: EinkOriginalStore,
    onApplied: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val cur = remember(app.packageName) { EinkController.readAppRow(context, app.packageName) }
    val scroll = rememberScrollState()

    EInkDialogFrame(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(app.label, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(app.packageName, fontSize = 13.5.sp, color = Color(0xFF1A1A1A))
            }
        },
        actions = {
            TextButton(onClick = onDismiss) {
                Text("取消", fontSize = 15.sp, color = Color.Black)
            }
        }
    ) {
        if (cur == null) {
            Text("設定表尚未建立這個 App 的紀錄，請先打開「${app.label}」一次再回來調整。", fontSize = 15.sp, color = Color.Black)
        } else {
            val actions = listOf(
                "刷新：清楚（GC16 閱讀用）" to { r: EinkAppRow -> r.copy(refresh = 0, refreshOn = 1) to false },
                "刷新：快速（DU 捲動瀏覽）" to { r: EinkAppRow -> r.copy(refresh = 2, refreshOn = 1) to false },
                "刷新：恢復原廠" to { r: EinkAppRow ->
                    val o = store.original(app.packageName) ?: cur
                    r.copy(refresh = o.refresh, freq = o.freq, refreshOn = o.refreshOn) to false
                },
                "介面字小一點（DPI 270）" to { r: EinkAppRow -> r.copy(dpi = 270, dpiOn = 1) to true },
                "介面字再小一點（DPI 240）" to { r: EinkAppRow -> r.copy(dpi = 240, dpiOn = 1) to true },
                "介面字大一點（DPI 330）" to { r: EinkAppRow -> r.copy(dpi = 330, dpiOn = 1) to true },
                "字體 DPI：恢復原廠" to { r: EinkAppRow ->
                    val o = store.original(app.packageName) ?: cur
                    r.copy(dpi = o.dpi, dpiOn = o.dpiOn) to true
                },
                "清殘影：每 5 頁自動全刷" to { r: EinkAppRow -> r.copy(freq = 5, refreshOn = 1) to false },
                "清殘影：每 10 頁自動全刷" to { r: EinkAppRow -> r.copy(freq = 10, refreshOn = 1) to false },
                "清殘影：每 20 頁自動全刷" to { r: EinkAppRow -> r.copy(freq = 20, refreshOn = 1) to false },
                "清殘影：恢復原廠" to { r: EinkAppRow ->
                    val o = store.original(app.packageName) ?: cur
                    r.copy(freq = o.freq) to false
                },
                "全數還原為此 App 出廠設定" to { _: EinkAppRow ->
                    val o = store.original(app.packageName) ?: cur
                    o to true
                }
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp)
                    .einkVerticalScrollbar(scroll)
                    .verticalScroll(scroll)
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (panelType == PanelType.MONOCHROME) {
                    Text("提示：目前為黑白模式，清楚/快速將寫入系統 e-ink 設定表。", fontSize = 13.5.sp, color = Color(0xFF1A1A1A))
                }
                actions.forEachIndexed { idx, (label, transform) ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.2.dp, Color.Black, RoundedCornerShape(6.dp))
                            .clickable {
                                if (idx != actions.lastIndex) store.remember(cur)
                                val fresh = EinkController.readAppRow(context, app.packageName) ?: cur
                                val (next, restart) = transform(fresh)
                                val ok = EinkController.writeAppRow(context, next)
                                if (ok && idx == actions.lastIndex) store.forget(app.packageName)
                                if (ok && restart) EinkController.restartBackgroundApp(context, app.packageName)
                                onApplied(if (ok) "已套用「$label」" else "寫入失敗")
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.Black)
                    }
                }
            }
        }
    }
}

@Composable
fun WirelessAndHaToolsDialog(
    panelType: PanelType?,
    onMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    var transferRunning by remember { mutableStateOf(WirelessTransferService.running) }
    var showStandbyPreview by remember { mutableStateOf(false) }
    var previewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    val haPrefs = remember { context.getSharedPreferences("hacard", Context.MODE_PRIVATE) }

    DisposableEffect(Unit) {
        onDispose {
            // Clear reference so Compose finishes any in-flight draw before GC reclaims the bitmap
            previewBitmap = null
        }
    }

    LaunchedEffect(Unit) {
        val synced = withContext(Dispatchers.IO) {
            val probed = RootTweaks.probeDeviceState(context)
            val stats = LocalReadingStats.syncToHaPrefs(context)
            probed || stats != null
        }
        if (synced) tick++
    }

    LaunchedEffect(transferRunning, tick) {
        if (transferRunning) {
            delay(600L)
            transferRunning = WirelessTransferService.running
        }
    }

    if (showStandbyPreview) {
        EInkDialogFrame(
            onDismissRequest = {
                showStandbyPreview = false
                previewBitmap = null
            },
            title = {
                Column {
                    Text("動態待機畫面預覽", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "${ReadingStandbyRenderer.W}×${ReadingStandbyRenderer.H}（${panelType?.label ?: "自動"}）",
                        fontSize = 14.sp,
                        color = Color(0xFF1A1A1A)
                    )
                }
            },
            actions = {
                TextButton(onClick = {
                    showStandbyPreview = false
                    previewBitmap = null
                }) {
                    Text("返回", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                }
            }
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.78f)
                        .aspectRatio(ReadingStandbyRenderer.W.toFloat() / ReadingStandbyRenderer.H.toFloat())
                        .border(2.dp, Color.Black, RoundedCornerShape(6.dp))
                        .clip(RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = previewBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = "動態待機畫面預覽",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text("產生預覽中…", fontSize = 15.sp, color = Color(0xFF1A1A1A))
                    }
                }
            }
        }
        return
    }

    val scroll = rememberScrollState()
    val dashMode = remember(tick) { RootTweaks.getDashMode(context) }
    val dashAlways = remember(tick) { RootTweaks.isDashAlwaysOn(context) }
    val hasUsageAccess = remember(tick) { LocalReadingStats.hasUsageAccess(context) }
    val style = remember(tick) { haPrefs.getString("style", "").orEmpty() }
    val goal = remember(tick) { haPrefs.getInt("goal", 30) }
    val r30 = remember(tick) { haPrefs.getString("r30", "").orEmpty() }
    val haTitle = remember(tick) { haPrefs.getString("title", "").orEmpty() }
    val haBody = remember(tick) { haPrefs.getString("body", "").orEmpty() }
    val haTime = remember(tick) { haPrefs.getString("time", "").orEmpty() }
    val haMsg = remember(tick) { haPrefs.getString("message", "").orEmpty() }
    val needsStoragePerm = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()

    EInkDialogFrame(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("無線傳書 · 閱讀統計 · HA 動態待機", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("區網傳書免接線，並整合閱讀紀錄與 Home Assistant", fontSize = 14.sp, color = Color(0xFF1A1A1A))
            }
        },
        footerHint = if (scroll.canScrollForward) {
            { Text("▼ 向下滑動查看閱讀統計與待機樣式", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.Black) }
        } else null,
        actions = {
            TextButton(onClick = onDismiss) {
                Text("關閉", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.Black)
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .einkVerticalScrollbar(scroll)
                .verticalScroll(scroll)
                .padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Wireless Book Transfer
            SectionTitle("無線傳書 & 純文字轉 EPUB")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipButton("關閉傳書", !transferRunning, Modifier.weight(1f)) {
                    WirelessTransferService.stop(context)
                    transferRunning = false
                    tick++
                }
                ChipButton("開啟區網傳書", transferRunning, Modifier.weight(1f)) {
                    WirelessTransferService.start(context)
                    transferRunning = true
                    tick++
                }
            }
            if (transferRunning && WirelessTransferService.url.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(2.dp, Color.Black, RoundedCornerShape(8.dp))
                        .padding(10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("瀏覽器開啟：${WirelessTransferService.url}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                        Text("驗證碼（PIN）：${WirelessTransferService.pin}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                        Text("儲存目錄：${WirelessTransferService.activeDir.absolutePath}（閒置 30 分鐘自動關閉）", fontSize = 13.5.sp, color = Color(0xFF1A1A1A))
                    }
                }
            } else {
                Text(
                    "開啟後可在同一個 Wi-Fi 的手機/電腦瀏覽器上傳 EPUB/PDF，或貼上文字自動打包成 EPUB 電子書。",
                    fontSize = 13.5.sp,
                    color = Color(0xFF1A1A1A)
                )
            }
            if (needsStoragePerm) {
                ChipButton("授權「所有檔案存取」以直存 /sdcard/Books", false, Modifier.fillMaxWidth()) {
                    runCatching {
                        val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        context.startActivity(intent)
                    }.onFailure {
                        onMessage("請至系統設定授權「所有檔案存取權限」，或用 adb appops 授權")
                    }
                }
            }

            HorizontalDivider(color = Color(0xFFCCCCCC))

            // 2. Dynamic Standby Dashboard / Cover Mode
            SectionTitle("動態待機畫面（需 Root，免 HA 也可用）")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ChipButton("關（圖庫）", dashMode < 0, Modifier.weight(1f)) {
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { RootTweaks.setDashMode(context, -1, panelType) }
                        onMessage(if (ok) "已切回靜態待機圖庫" else "切換失敗：${RootTweaks.lastError.ifBlank { "需要 Root 權限" }}")
                        tick++
                    }
                }
                ChipButton("使用中更新", dashMode == 0, Modifier.weight(1f)) {
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { RootTweaks.setDashMode(context, 0, panelType) }
                        onMessage(if (ok) "已開啟動態待機（回桌面時自動更新）" else "開啟失敗：${RootTweaks.lastError.ifBlank { "需要 Root 權限" }}")
                        tick++
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(15 to "立架 15 分", 30 to "立架 30 分", 60 to "立架 60 分").forEach { (mins, label) ->
                    ChipButton(label, dashMode == mins, Modifier.weight(1f)) {
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { RootTweaks.setDashMode(context, mins, panelType) }
                            onMessage(if (ok) "已開啟立架定時更新（每 $mins 分重畫）" else "開啟失敗：${RootTweaks.lastError.ifBlank { "需要 Root 權限" }}")
                            tick++
                        }
                    }
                }
            }
            if (dashMode > 0) {
                RootToggleRow(
                    title = "未插電也依立架排程重畫（dash_always）",
                    subtitle = "預設僅充電時定時喚醒重刷以省電；開啟後使用電池也會每 $dashMode 分鐘重畫待機圖",
                    checked = dashAlways,
                    enabled = true
                ) { target ->
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { RootTweaks.setDashAlways(context, target) }
                        onMessage(
                            if (ok) {
                                if (target) "已開啟未插電定時重畫" else "已改回僅充電時立架重畫"
                            } else {
                                "設定失敗：${RootTweaks.lastError.ifBlank { "需要 Root 權限" }}"
                            }
                        )
                        tick++
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ChipButton("樣式：儀表板", style.isEmpty() || style == "dashboard", Modifier.weight(1f)) {
                    haPrefs.edit().putString("style", "").commit()
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            LocalReadingStats.syncToHaPrefs(context)
                            RootTweaks.applyRenderedStandbyToSystem(context, panelType)
                        }
                        onMessage(if (ok) "已更新動態待機儀表板" else "更新失敗：${RootTweaks.lastError.ifBlank { "需要 Root 權限" }}")
                    }
                    tick++
                }
                ChipButton("樣式：書封", style == "cover", Modifier.weight(1f)) {
                    haPrefs.edit().putString("style", "cover").commit()
                    scope.launch {
                        val (hasCover, ok) = withContext(Dispatchers.IO) {
                            LocalReadingStats.syncToHaPrefs(context)
                            val coverOk = RootTweaks.syncLatestBookCover(context)
                            val applied = RootTweaks.applyRenderedStandbyToSystem(context, panelType)
                            coverOk to applied
                        }
                        onMessage(
                            when {
                                !ok -> "更新失敗：${RootTweaks.lastError.ifBlank { "需要 Root 權限" }}"
                                !hasCover -> "已切換書封樣式（尚未找到 HyRead/momoBOOK 封面，暫以儀表板顯示）"
                                else -> "已更新書封待機圖（${panelType?.label ?: "自動"}）"
                            }
                        )
                    }
                    tick++
                }
            }
            listOf("excerpt" to "活版書摘", "focus" to "專注任務", "audio" to "聆聽中", "deck" to "圖庫輪播", "calibration" to "校準測試")
                .chunked(3)
                .forEach { rowItems ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowItems.forEach { (id, label) ->
                            ChipButton(label, style == id, Modifier.weight(1f)) {
                                haPrefs.edit().putString("style", id).commit()
                                scope.launch {
                                    val ok = withContext(Dispatchers.IO) {
                                        LocalReadingStats.syncToHaPrefs(context)
                                        if (id == "excerpt") RootTweaks.syncLatestBookCover(context)
                                        RootTweaks.applyRenderedStandbyToSystem(context, panelType)
                                    }
                                    onMessage(if (ok) "已切換並套用「$label」待機卡" else "已切換樣式（預覽可檢視；套用需 Root 或 SystemUI 權限）")
                                }
                                tick++
                            }
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            if (style == "excerpt") {
                val frameStyle = haPrefs.getString("excerpt_frame", "corners").orEmpty()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("corners" to "四角裁切", "notched" to "古典切角", "double" to "雙細框").forEach { (fid, flabel) ->
                        ChipButton(flabel, frameStyle == fid, Modifier.weight(1f)) {
                            haPrefs.edit().putString("excerpt_frame", fid).commit()
                            tick++
                        }
                    }
                }
            }
            StandbyBarcodeEditor(
                haPrefs = haPrefs,
                onChanged = {
                    if (dashMode >= 0) {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                RootTweaks.applyRenderedStandbyToSystem(context, panelType)
                            }
                        }
                    }
                    tick++
                }
            )
            ChipButton("立即重畫並預覽動態待機圖", false, Modifier.fillMaxWidth()) {
                scope.launch {
                    val bmp = withContext(Dispatchers.IO) {
                        LocalReadingStats.syncToHaPrefs(context)
                        if (style == "cover" || style == "excerpt") RootTweaks.syncLatestBookCover(context)
                        if (dashMode >= 0) RootTweaks.updateNextRefreshLabel(context, dashMode)
                        val file = synchronized(RootTweaks.standbyLock) {
                            runCatching { ReadingStandbyRenderer.render(context, panelType) }.getOrNull()
                        }
                        if (file != null && dashMode >= 0) {
                            RootTweaks.publishStandbyFile(file, requireDashActive = true, context = context)
                        }
                        file?.takeIf { it.isFile }?.let {
                            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                            BitmapFactory.decodeFile(it.absolutePath, opts)?.asImageBitmap()
                        }
                    }
                    previewBitmap = bmp
                    if (bmp != null) {
                        showStandbyPreview = true
                    } else {
                        onMessage("無法產生待機預覽圖")
                    }
                    tick++
                }
            }

            HorizontalDivider(color = Color(0xFFCCCCCC))

            // 3. Reading Goal & 30-day Reading Log
            SectionTitle("每日閱讀目標與近 30 天紀錄")
            if (!hasUsageAccess) {
                ChipButton("授權本機閱讀統計（免 HA 即可畫 7 日長條圖）", false, Modifier.fillMaxWidth()) {
                    scope.launch {
                        val granted = withContext(Dispatchers.IO) {
                            val ok = LocalReadingStats.grantUsageAccessViaRoot(context)
                            if (ok) LocalReadingStats.syncToHaPrefs(context)
                            ok
                        }
                        if (granted) {
                            onMessage("已授權並同步近 30 天本機閱讀紀錄！")
                            tick++
                        } else {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                            }.onFailure {
                                onMessage("請執行：adb shell appops set ${context.packageName} GET_USAGE_STATS allow")
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0 to "不設", 15 to "15 分", 30 to "30 分", 60 to "60 分").forEach { (gv, label) ->
                    ChipButton(label, goal == gv, Modifier.weight(1f)) {
                        haPrefs.edit().putInt("goal", gv).commit()
                        HaCardWidget.notifyAllWidgets(context)
                        if (dashMode >= 0) {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    RootTweaks.applyRenderedStandbyToSystem(context, panelType)
                                }
                            }
                        }
                        tick++
                    }
                }
            }
            ReadingLogSummary(r30)

            HorizontalDivider(color = Color(0xFFCCCCCC))

            // 4. HA Card preview
            SectionTitle("Home Assistant 狀態卡最新資料")
            if (haTitle.isEmpty() && haBody.isEmpty()) {
                Text(
                    "尚未收到 HA 資料。部署 momobook/ha/ 回報腳本後，每 5 分鐘會同步到這裡，也可在主題 1 小工具欄選「HA 狀態卡」。",
                    fontSize = 13.5.sp,
                    color = Color(0xFF1A1A1A)
                )
            } else {
                Text("$haTitle（更新 $haTime）", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                if (haMsg.isNotEmpty()) Text("📌 留言：$haMsg", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                Text(haBody.replace("|", "\n"), fontSize = 14.sp, color = Color(0xFF1A1A1A))
            }
        }
    }
}

@Composable
private fun ReadingLogSummary(r30: String) {
    if (r30.isEmpty()) {
        Text("尚無統計紀錄（授權本機閱讀統計或搭配 momobook/ha/ha-report.sh 即可自動累計）。", fontSize = 13.5.sp, color = Color(0xFF1A1A1A))
        return
    }
    val mins = r30.split(",").map { it.trim().toIntOrNull() ?: 0 }
    val month = mins.sum()
    val week = mins.takeLast(7).sum()
    var best = 0
    var run = 0
    for (m in mins) {
        if (m >= 5) {
            run++
            if (run > best) best = run
        } else {
            run = 0
        }
    }
    val maxVal = (mins.maxOrNull() ?: 1).coerceAtLeast(1)
    Text(
        "本週 $week 分 · 近 30 天 $month 分（約 ${month / 60} 小時）· 最長連續 $best 天",
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = Color.Black
    )
    val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, -(mins.size - 1)) }
    val sb = StringBuilder()
    for (i in mins.indices) {
        if (mins[i] > 0 || i >= mins.size - 7) {
            val bars = ((16.0 * mins[i]) / maxVal).toInt().coerceIn(0, 16)
            sb.append(
                String.format(
                    Locale.ROOT,
                    "%2d/%02d %s%s\n",
                    cal.get(Calendar.MONTH) + 1,
                    cal.get(Calendar.DAY_OF_MONTH),
                    "█".repeat(bars),
                    if (mins[i] > 0) " ${mins[i]} 分" else " —"
                )
            )
        }
        cal.add(Calendar.DAY_OF_MONTH, 1)
    }
    Text(sb.toString().trim(), fontSize = 13.5.sp, color = Color.Black)
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, fontSize = 16.5.sp, fontWeight = FontWeight.Bold, color = Color.Black)
}

@Composable
private fun ChipButton(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .border(
                width = if (selected) 2.dp else 1.2.dp,
                color = if (enabled) Color.Black else Color(0xFF999999),
                shape = RoundedCornerShape(6.dp)
            )
            .let { mod ->
                if (selected) mod else mod
            }
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 8.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (selected) "● $text" else text,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = if (enabled) Color.Black else Color(0xFF888888),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ChoiceTile(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(if (selected) 2.dp else 1.5.dp, Color.Black, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        Text(title, fontSize = 16.5.sp, fontWeight = FontWeight.Bold, color = Color.Black)
        Spacer(Modifier.height(3.dp))
        Text(subtitle, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = Color(0xFF1A1A1A))
    }
}

@Composable
private fun RootToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color.Black, RoundedCornerShape(8.dp))
            .clickable(enabled = enabled) { onToggle(!checked) }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.Black)
            Text(subtitle, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = Color(0xFF1A1A1A))
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .border(if (checked) 2.dp else 1.dp, Color.Black, RoundedCornerShape(6.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text(if (checked) "已開啟" else "關閉", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.Black)
        }
    }
}

@Composable
private fun StandbyBarcodeEditor(
    haPrefs: SharedPreferences,
    onChanged: () -> Unit
) {
    val curType = StandbyBarcodeType.resolve(haPrefs.getString("barcode_type", null))
    var expanded by remember { mutableStateOf(false) }
    var draft by remember(curType) { mutableStateOf(haPrefs.getString("barcode_value", "").orEmpty()) }
    val summary = if (curType == StandbyBarcodeType.NONE) {
        "待機頁尾條碼／QR（未設定）"
    } else {
        "待機條碼：${curType.label}（${draft.ifBlank { "未填" }}）"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color.Black, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                summary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                color = Color.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(if (expanded) "收合" else "設定", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.Black)
        }
        if (expanded) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    StandbyBarcodeType.NONE to "無",
                    StandbyBarcodeType.TW_CARRIER to "手機載具",
                    StandbyBarcodeType.CODE128 to "Code128",
                    StandbyBarcodeType.QR_CODE to "QR"
                ).forEach { (type, lbl) ->
                    ChipButton(lbl, curType == type, Modifier.weight(1f)) {
                        haPrefs.edit().putString("barcode_type", type.id).commit()
                        onChanged()
                    }
                }
            }
            if (curType != StandbyBarcodeType.NONE) {
                val hint = when (curType) {
                    StandbyBarcodeType.TW_CARRIER -> "輸入 8 碼載具（例如 /ABC123+）"
                    StandbyBarcodeType.CODE128 -> "輸入英數條碼（如借書證／會員編號）"
                    StandbyBarcodeType.QR_CODE -> "輸入網址或名片文字"
                    StandbyBarcodeType.NONE -> ""
                }
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    placeholder = { Text(hint, fontSize = 13.5.sp) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Black,
                        unfocusedBorderColor = Color.Black,
                        focusedTextColor = Color.Black,
                        unfocusedTextColor = Color.Black
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = {
                        val normalized = if (curType == StandbyBarcodeType.TW_CARRIER) {
                            EinkBarcodeEngine.normalizeTwCarrier(draft)
                        } else {
                            draft.trim()
                        }
                        draft = normalized
                        haPrefs.edit().putString("barcode_value", normalized).commit()
                        onChanged()
                    }) {
                        Text("儲存條碼", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                    }
                }
            }
        }
    }
}

@Composable
private fun ColorFineTunePanel(
    colorState: ColorSettingsState,
    onAdjust: (key: String, label: String, nextVal: Int) -> Unit,
    onFullRefresh: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val params = listOf(
        Triple("persist.sys.mogu.color_saturation", "色彩飽和度" to "無背光建議 85（鮮豔 90–92）", colorState.saturation),
        Triple("persist.sys.mogu.color_luminance", "色彩亮度" to "無背光建議 64（偏暗 68–72）", colorState.luminance),
        Triple("persist.sys.mogu.color_depth", "色彩深度" to "無背光建議 68（防暗部發悶）", colorState.depth)
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color.Black, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "細調飽和度／亮度／深度（-5 / -1 / +1 / +5）",
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                color = Color.Black,
                modifier = Modifier.weight(1f)
            )
            Text(
                if (expanded) "收合" else "展開微調",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = Color.Black
            )
        }
        if (expanded) {
            params.forEach { (key, titles, current) ->
                val (label, hint) = titles
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("$label：$current", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                        Text(hint, fontSize = 13.5.sp, color = Color(0xFF1A1A1A))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(-5 to "-5", -1 to "-1", 1 to "+1", 5 to "+5").forEach { (delta, btnLabel) ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .border(1.2.dp, Color.Black, RoundedCornerShape(6.dp))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) {
                                        onAdjust(key, label, EinkController.stepColorValue(current, delta))
                                    }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(btnLabel, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                            }
                        }
                    }
                }
            }
            ChipButton("微調完成 · 立即全刷檢視效果", false, Modifier.fillMaxWidth()) {
                onFullRefresh()
            }
        }
    }
}


