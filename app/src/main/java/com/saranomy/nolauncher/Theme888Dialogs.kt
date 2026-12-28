// molauncher contributors: added for 888theme settings and Daily Prophet customization, 2026-12-17. SPDX-License-Identifier: Apache-2.0
package com.saranomy.nolauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

@Composable
fun Theme888SettingsDialog(
    activeTheme: HomeThemeSpec,
    fontChoice: AppFontChoice,
    customFontPath: String?,
    hasStorageAccess: Boolean,
    resolvedPanel: PanelType?,
    fullscreenEnabled: Boolean,
    grayscaleIcons: Boolean,
    prophetUseLineArt: Boolean,
    prophetSlotCount: Int,
    bookshelfWallpaperEnabled: Boolean,
    onSelectTheme: (HomeThemeSpec) -> Unit,
    onSelectFontChoice: (AppFontChoice) -> Unit,
    onSelectCustomFont: (String) -> Unit,
    onRequestStorageAccess: () -> Unit,
    onToggleFullscreen: (Boolean) -> Unit,
    onToggleGrayscaleIcons: (Boolean) -> Unit,
    onToggleProphetLineArt: (Boolean) -> Unit,
    onToggleBookshelfWallpaper: (Boolean) -> Unit,
    onOpenProphetPicker: () -> Unit,
    onOpenClassicFavorites: () -> Unit,
    onOpenWidgetPicker: () -> Unit,
    onRefreshRocCalendar: () -> Unit,
    onOpenStandbyGallery: () -> Unit,
    onOpenEinkTuning: () -> Unit,
    onOpenTransferTools: () -> Unit,
    onOpenAllApps: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val scrollState = rememberScrollState()
    val tabTitles = listOf("版面主題", "字體外觀", "系統工具")

    EInkDialogFrame(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("桌面設定", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    tabTitles.forEachIndexed { index, label ->
                        val active = selectedTab == index
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .background(
                                    color = if (active) Color.Black else Color.White,
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .border(
                                    width = if (active) 2.dp else 1.2.dp,
                                    color = Color.Black,
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { selectedTab = index }
                                )
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (active) Color.White else Color.Black,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        footerHint = if (scrollState.canScrollForward) {
            {
                Text(
                    "▼ 向下滑動還有更多設定",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black
                )
            }
        } else null,
        actions = {
            TextButton(onClick = onDismiss) {
                Text("完成", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.Black)
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .einkVerticalScrollbar(scrollState)
                .verticalScroll(scrollState)
                .padding(end = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (selectedTab) {
                0 -> {
                    Text("選擇首頁主題", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    HomeThemeRegistry.themes.forEach { spec ->
                        val isSelected = spec.id == activeTheme.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) Color.Black else Color(0xFF999999),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .selectable(
                                    selected = isSelected,
                                    role = Role.RadioButton,
                                    onClick = { onSelectTheme(spec) }
                                )
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = null,
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = Color.Black,
                                    unselectedColor = Color(0xFF555555)
                                )
                            )
                            Spacer(Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(spec.title, fontSize = 16.5.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                                Text(spec.subtitle, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = Color(0xFF1A1A1A))
                            }
                        }
                    }

                    HorizontalDivider(color = Color(0xFFCCCCCC))

                    SettingsSwitchRow(
                        title = "全螢幕隱藏系統時間列",
                        subtitle = "隱藏上方系統時間與導覽條（從頂端下滑可暫時叫出）",
                        checked = fullscreenEnabled,
                        onCheckedChange = onToggleFullscreen
                    )

                    if (activeTheme.id == HomeThemeRegistry.ID_DAILY_PROPHET) {
                        SettingsLinkRow(
                            title = "設定九宮格常用程式（$prophetSlotCount / 9）",
                            subtitle = "挑選 3×3 顯示的 App 或桌面捷徑（長按格子可改副標與圖示）"
                        ) {
                            onDismiss()
                            onOpenProphetPicker()
                        }
                    } else if (activeTheme.id == HomeThemeRegistry.ID_ROC_CALENDAR) {
                        SettingsLinkRow(
                            title = "設定底部快速啟動 App",
                            subtitle = "挑選常用 App（主題 1 最多 9 個，月曆底部顯示前 6 個）"
                        ) {
                            onDismiss()
                            onOpenClassicFavorites()
                        }
                        SettingsLinkRow(
                            title = "更新中華民國辦公日曆資料",
                            subtitle = "重新從 TaiwanCalendar / 政府開放資料同步假日表"
                        ) {
                            onDismiss()
                            onRefreshRocCalendar()
                        }
                    } else if (activeTheme.id == HomeThemeRegistry.ID_WORKSTATION) {
                        SettingsLinkRow(
                            title = "設定工作台常用應用（4×3 最多 12 個）",
                            subtitle = "挑選底部 4 欄顯示的常用應用程式"
                        ) {
                            onDismiss()
                            onOpenClassicFavorites()
                        }
                        SettingsLinkRow(
                            title = "設定左側日曆／小工具",
                            subtitle = "綁定或更換系統 AppWidget（未綁定時顯示內建月曆）"
                        ) {
                            onDismiss()
                            onOpenWidgetPicker()
                        }
                    } else if (activeTheme.id == HomeThemeRegistry.ID_BOOKSHELF) {
                        SettingsSwitchRow(
                            title = "顯示淡雅背景桌布",
                            subtitle = "以目前待機圖庫圖片作為柔白半透明背景（關閉為純白底）",
                            checked = bookshelfWallpaperEnabled,
                            onCheckedChange = onToggleBookshelfWallpaper
                        )
                        SettingsLinkRow(
                            title = "更換背景桌布（待機圖庫）",
                            subtitle = "套用待機圖庫內建／Bing／自訂圖片作為書櫃背景"
                        ) {
                            onDismiss()
                            onOpenStandbyGallery()
                        }
                    } else {
                        SettingsLinkRow(
                            title = "設定經典首頁常用應用",
                            subtitle = "挑選底部卡片顯示的常用 App（最多 9 個）"
                        ) {
                            onDismiss()
                            onOpenClassicFavorites()
                        }
                        SettingsLinkRow(
                            title = "設定繼續閱讀小工具",
                            subtitle = "綁定或更換桌面 AppWidget"
                        ) {
                            onDismiss()
                            onOpenWidgetPicker()
                        }
                    }
                }

                1 -> {
                    val customFonts = remember(hasStorageAccess, fontChoice, customFontPath) {
                        LocalCustomFontCatalog.listCustomFonts()
                    }
                    Text("介面字體（英數 JetBrains Mono）", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AppFontChoice.entries.chunked(2).forEach { rowChoices ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                rowChoices.forEach { choice ->
                                    val selectedFont = choice == fontChoice
                                    val shortLabel = when (choice) {
                                        AppFontChoice.SYSTEM -> "系統黑體"
                                        AppFontChoice.HUNINN -> "粉圓圓體"
                                        AppFontChoice.IANSUI -> "芫荽手寫"
                                        AppFontChoice.CUSTOM -> "自訂字型"
                                    }
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .border(
                                                width = if (selectedFont) 2.dp else 1.dp,
                                                color = if (selectedFont) Color.Black else Color(0xFF666666),
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                            .selectable(
                                                selected = selectedFont,
                                                role = Role.RadioButton,
                                                onClick = {
                                                    if (choice == AppFontChoice.CUSTOM &&
                                                        LocalCustomFontCatalog.resolveReadableFontFile(customFontPath) == null &&
                                                        customFonts.isNotEmpty()
                                                    ) {
                                                        onSelectCustomFont(customFonts.first().path)
                                                    } else {
                                                        onSelectFontChoice(choice)
                                                    }
                                                }
                                            )
                                            .padding(horizontal = 8.dp, vertical = 9.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (selectedFont) "● $shortLabel" else shortLabel,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.Black,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Text(fontChoice.subtitle, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = Color(0xFF1A1A1A))

                    if (fontChoice == AppFontChoice.CUSTOM || customFonts.isNotEmpty() || !hasStorageAccess) {
                        val activeCustomValid = LocalCustomFontCatalog.resolveReadableFontFile(customFontPath)
                        val activeLabel = if (activeCustomValid != null) {
                            LocalCustomFontCatalog.displayNameForPath(activeCustomValid.absolutePath)
                        } else {
                            "尚未選擇（請從下方點選）"
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, Color.Black, RoundedCornerShape(8.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "本地自訂字型（/sdcard/Fonts/ · 目前：$activeLabel）",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black
                            )
                            if (!hasStorageAccess) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.5.dp, Color.Black, RoundedCornerShape(6.dp))
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = onRequestStorageAccess
                                        )
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "授權「所有檔案存取」以讀取 /sdcard/Fonts/",
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.Black
                                    )
                                }
                            } else if (customFonts.isEmpty()) {
                                Text(
                                    text = "未偵測到字型檔，請將 .ttf 或 .otf 放入 /sdcard/Fonts/ 或 /sdcard/koreader/fonts/",
                                    fontSize = 14.sp,
                                    color = Color(0xFF1A1A1A)
                                )
                            } else {
                                customFonts.forEach { entry ->
                                    val isCurrent = fontChoice == AppFontChoice.CUSTOM &&
                                        activeCustomValid?.absolutePath?.equals(entry.path, ignoreCase = true) == true
                                    val mbText = String.format(Locale.US, "%.1f MB", entry.sizeBytes / (1024f * 1024f))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(
                                                width = if (isCurrent) 2.dp else 1.dp,
                                                color = if (isCurrent) Color.Black else Color(0xFF888888),
                                                shape = RoundedCornerShape(6.dp)
                                            )
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = { onSelectCustomFont(entry.path) }
                                            )
                                            .padding(horizontal = 10.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = (if (isCurrent) "● " else "") + "${entry.displayName}（$mbText）",
                                            fontSize = 14.5.sp,
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                            color = Color.Black,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = Color(0xFFCCCCCC))

                    SettingsSwitchRow(
                        title = "圖示黑白灰階（經典／日曆／全部 App）",
                        subtitle = "關閉可保留 App 原色圖示（推薦彩色機型關閉）",
                        checked = grayscaleIcons,
                        onCheckedChange = onToggleGrayscaleIcons
                    )

                    SettingsSwitchRow(
                        title = "預言家日報線條向量圖示",
                        subtitle = "開啟時顯示報紙線條插畫，關閉則顯示灰階原圖示",
                        checked = prophetUseLineArt,
                        onCheckedChange = onToggleProphetLineArt
                    )
                }

                else -> {
                    SettingsLinkRow(
                        title = "E-Ink 電子紙與系統調校（${resolvedPanel?.label ?: "待確認黑白/彩色"}）",
                        subtitle = "全域/單一 App 刷新模式、DPI、全刷間隔、自動調光、翻頁加速、音量鍵與手勢"
                    ) {
                        onDismiss()
                        onOpenEinkTuning()
                    }
                    SettingsLinkRow(
                        title = "無線傳書 · 閱讀統計 · 動態待機",
                        subtitle = "區網 Wi-Fi 傳書與文字轉 EPUB、每日閱讀目標、書封動態待機與 HA"
                    ) {
                        onDismiss()
                        onOpenTransferTools()
                    }
                    SettingsLinkRow(
                        title = "待機背景圖庫（內建 / Bing 每日圖 / 隨機圖）",
                        subtitle = "內建哆啦A夢／探險活寶夕陽圖，支援抓取 Bing 每日圖與隨機圖並套用"
                    ) {
                        onDismiss()
                        onOpenStandbyGallery()
                    }
                    SettingsLinkRow(title = "開啟全部應用程式", subtitle = "瀏覽、搜尋與管理所有已安裝 App") {
                        onDismiss()
                        onOpenAllApps()
                    }
                    SettingsLinkRow(title = "Android 系統設定", subtitle = "開啟裝置設定頁面") {
                        onDismiss()
                        onOpenSystemSettings()
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 16.5.sp, fontWeight = FontWeight.Bold, color = Color.Black)
            Text(subtitle, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = Color(0xFF1A1A1A))
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Color.Black,
                uncheckedThumbColor = Color.Black,
                uncheckedTrackColor = Color.White,
                uncheckedBorderColor = Color.Black
            )
        )
    }
}

@Composable
private fun SettingsLinkRow(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp)
    ) {
        Text(title, fontSize = 16.5.sp, fontWeight = FontWeight.Bold, color = Color.Black)
        Text(subtitle, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = Color(0xFF1A1A1A))
    }
}

private sealed interface ProphetPickerRow {
    val key: String
    data class Header(override val key: String, val text: String) : ProphetPickerRow
    data class Entry(override val key: String, val token: String, val label: String) : ProphetPickerRow
}

@Composable
fun ProphetSlotPickerDialog(
    apps: List<DeskApp>,
    appsLoaded: Boolean,
    currentSlots: List<String>,
    onLimitReached: () -> Unit,
    onSave: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    // Preserve initial snapshot so unchecking an unresolved package doesn't make it vanish mid-edit,
    // and sync seeded slots if discovery completes before the user has edited anything.
    val initialSlots = rememberSaveable { currentSlots.distinct().take(9) }
    var chosen by rememberSaveable { mutableStateOf(initialSlots) }
    var dirty by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(appsLoaded, currentSlots) {
        if (appsLoaded && !dirty && chosen.isEmpty() && currentSlots.isNotEmpty()) {
            chosen = currentSlots.distinct().take(9)
        }
    }
    val installedSet = remember(apps) { apps.map { it.packageName }.toSet() }
    val shortcutTokens = remember { ProphetActions.ALL.map { it.token }.toSet() }
    val unresolvedSaved = remember(initialSlots, chosen, installedSet, shortcutTokens, appsLoaded) {
        if (!appsLoaded) emptyList()
        else (initialSlots + chosen).distinct().filter { it !in installedSet && it !in shortcutTokens }
    }

    val rows = remember(apps, unresolvedSaved) {
        buildList<ProphetPickerRow> {
            add(ProphetPickerRow.Header("hdr_shortcuts", "內建捷徑"))
            ProphetActions.ALL.forEach { shortcut ->
                add(ProphetPickerRow.Entry("s_${shortcut.token}", shortcut.token, "${shortcut.label}（${shortcut.subtitle}）"))
            }
            if (unresolvedSaved.isNotEmpty()) {
                add(ProphetPickerRow.Header("hdr_unresolved", "已保留（目前未偵測到）"))
                unresolvedSaved.forEach { pkg ->
                    add(ProphetPickerRow.Entry("u_$pkg", pkg, pkg))
                }
            }
            add(ProphetPickerRow.Header("hdr_apps", "已安裝應用程式"))
            apps.forEach { app ->
                add(ProphetPickerRow.Entry("a_${app.packageName}", app.packageName, app.label))
            }
        }
    }

    val listState = rememberLazyListState()
    EInkDialogFrame(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("魔法程式目錄（${chosen.size} / 9）", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (!appsLoaded) {
                    Text("正在掃描已安裝應用程式…", fontSize = 14.sp, color = Color(0xFF1A1A1A))
                }
            }
        },
        footerHint = if (listState.canScrollForward) {
            { Text("▼ 向下滑動查看全部 App", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.Black) }
        } else null,
        actions = {
            TextButton(onClick = onDismiss) {
                Text("取消", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.Black)
            }
            TextButton(
                enabled = appsLoaded,
                onClick = { onSave(chosen) }
            ) {
                Text(
                    text = if (appsLoaded) "儲存" else "讀取中…",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (appsLoaded) Color.Black else Color(0xFF888888)
                )
            }
        }
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 540.dp)
                .einkLazyListScrollbar(listState)
                .padding(end = 10.dp)
        ) {
            items(rows, key = { it.key }) { row ->
                when (row) {
                    is ProphetPickerRow.Header -> {
                        Text(
                            text = row.text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1A1A1A),
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                        )
                    }
                    is ProphetPickerRow.Entry -> {
                        PickerCheckRow(
                            label = row.label,
                            checked = row.token in chosen,
                            onToggle = { yes ->
                                dirty = true
                                if (!yes) chosen = chosen - row.token
                                else if (chosen.size < 9) chosen = chosen + row.token
                                else onLimitReached()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerCheckRow(
    label: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Checkbox,
                onValueChange = onToggle
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            colors = CheckboxDefaults.colors(
                checkedColor = Color.Black,
                uncheckedColor = Color.Black,
                checkmarkColor = Color.White
            )
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = Color.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ProphetSlotEditDialog(
    slotIndex: Int,
    totalSlots: Int,
    slot: ProphetSlotUi,
    defaultTitle: String,
    defaultSubtitle: String,
    defaultIcon: ProphetIconKey,
    onMove: (Int) -> Unit,
    onSaveCustom: (title: String?, subtitle: String?, iconKey: ProphetIconKey?) -> Unit,
    onResetDefault: () -> Unit,
    onRemove: () -> Unit,
    onOpenPicker: () -> Unit,
    onDismiss: () -> Unit
) {
    var titleText by rememberSaveable(slot.token) { mutableStateOf(slot.title) }
    var subtitleText by rememberSaveable(slot.token) { mutableStateOf(slot.subtitle) }
    var selectedIconName by rememberSaveable(slot.token) { mutableStateOf(slot.iconKey.name) }
    val selectedIcon = ProphetIconKey.entries.firstOrNull { it.name == selectedIconName } ?: slot.iconKey

    val editScrollState = rememberScrollState()
    EInkDialogFrame(
        onDismissRequest = onDismiss,
        title = { Text("編輯格子 #${slotIndex + 1}", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        footerHint = if (editScrollState.canScrollForward) {
            { Text("▼ 向下滑動查看操作按鈕", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.Black) }
        } else null,
        actions = {
            TextButton(onClick = onDismiss) {
                Text("取消", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.Black)
            }
            TextButton(onClick = {
                val titleOverride = titleText.trim().takeIf { it.isNotEmpty() && it != defaultTitle }
                val subtitleOverride = subtitleText.trim().takeIf { it != defaultSubtitle }
                val iconOverride = selectedIcon.takeIf { it != defaultIcon }
                onSaveCustom(titleOverride, subtitleOverride, iconOverride)
                onDismiss()
            }) {
                Text("儲存", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.Black)
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .einkVerticalScrollbar(editScrollState)
                .verticalScroll(editScrollState)
                .padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionChip(
                        text = "往前一格",
                        enabled = slotIndex > 0,
                        modifier = Modifier.weight(1f)
                    ) { onMove(-1); onDismiss() }
                    ActionChip(
                        text = "往後一格",
                        enabled = slotIndex < totalSlots - 1,
                        modifier = Modifier.weight(1f)
                    ) { onMove(+1); onDismiss() }
                }

                OutlinedTextField(
                    value = titleText,
                    onValueChange = { titleText = it },
                    label = { Text("顯示名稱") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Black,
                        unfocusedBorderColor = Color(0xFF555555),
                        focusedLabelColor = Color.Black,
                        unfocusedLabelColor = Color(0xFF444444),
                        focusedTextColor = Color.Black,
                        unfocusedTextColor = Color.Black
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = subtitleText,
                    onValueChange = { subtitleText = it },
                    label = { Text("魔法副標題（留空可不顯示）") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Black,
                        unfocusedBorderColor = Color(0xFF555555),
                        focusedLabelColor = Color.Black,
                        unfocusedLabelColor = Color(0xFF444444),
                        focusedTextColor = Color.Black,
                        unfocusedTextColor = Color.Black
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Text("選擇魔法線條圖示", fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                val iconRows = ProphetIconKey.entries.chunked(4)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    iconRows.forEach { rowIcons ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (i in 0 until 4) {
                                val icon = rowIcons.getOrNull(i)
                                if (icon == null) {
                                    Spacer(Modifier.weight(1f))
                                } else {
                                    val active = selectedIcon == icon
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .border(
                                                width = if (active) 2.dp else 1.dp,
                                                color = if (active) Color.Black else Color(0xFFAAAAAA)
                                            )
                                            .selectable(
                                                selected = active,
                                                role = Role.RadioButton,
                                                onClick = { selectedIconName = icon.name }
                                            )
                                            .semantics {
                                                contentDescription = icon.label
                                                selected = active
                                            }
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        ProphetLineIcon(key = icon, modifier = Modifier.size(24.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionChip(text = "更換九宮格 App", enabled = true, modifier = Modifier.weight(1f)) {
                        onDismiss()
                        onOpenPicker()
                    }
                    ActionChip(text = "恢復預設外觀", enabled = true, modifier = Modifier.weight(1f)) {
                        onResetDefault()
                        onDismiss()
                    }
                }
                ActionChip(text = "從九宮格移除此格", enabled = true, modifier = Modifier.fillMaxWidth()) {
                    onRemove()
                    onDismiss()
                }
            }
        }
}

@Composable
private fun ActionChip(
    text: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .border(1.dp, if (enabled) Color.Black else Color(0xFFBBBBBB))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) Color.Black else Color(0xFF999999),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
