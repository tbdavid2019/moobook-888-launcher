// molauncher contributors: added or modified for the reading dashboard, 2026-12-03. SPDX-License-Identifier: Apache-2.0
package com.saranomy.nolauncher

import android.app.Activity
import android.app.ActivityManager
import android.appwidget.AppWidgetProviderInfo
import android.content.*
import android.icu.util.ChineseCalendar
import android.icu.util.TimeZone as IcuTimeZone
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.*
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

data class DeskApp(val packageName: String, val label: String, val icon: android.graphics.Bitmap)

private object InkTheme {
    val Ink = Color.Black
    val SubInk = Color(0xFF1A1A1A)
    val CardBorder = Color.Black
    val Divider = Color(0xFF222222)
    val HeaderRule = Color.Black
    val Radius = 10.dp
}

private fun formatLunarDate(now: ZonedDateTime): String = runCatching {
    val cal = ChineseCalendar(IcuTimeZone.getTimeZone(now.zone.id)).apply {
        timeInMillis = now.toInstant().toEpochMilli()
    }
    val stems = arrayOf("甲", "乙", "丙", "丁", "戊", "己", "庚", "辛", "壬", "癸")
    val branches = arrayOf("子", "丑", "寅", "卯", "辰", "巳", "午", "未", "申", "酉", "戌", "亥")
    val months = arrayOf("正", "二", "三", "四", "五", "六", "七", "八", "九", "十", "十一", "十二")
    val digits = arrayOf("一", "二", "三", "四", "五", "六", "七", "八", "九", "十")
    val cycleYear = cal.get(ChineseCalendar.YEAR)
    val ganZhi = "${stems[(cycleYear - 1).mod(10)]}${branches[(cycleYear - 1).mod(12)]}年"
    val leap = if (cal.get(ChineseCalendar.IS_LEAP_MONTH) == 1) "閏" else ""
    val monthName = months[cal.get(ChineseCalendar.MONTH).coerceIn(0, 11)] + "月"
    val day = cal.get(ChineseCalendar.DAY_OF_MONTH)
    val dayName = when {
        day <= 10 -> "初${digits[day - 1]}"
        day < 20 -> "十${digits[day - 11]}"
        day == 20 -> "二十"
        day < 30 -> "廿${digits[day - 21]}"
        else -> "三十"
    }
    "農曆 $leap$monthName$dayName · ${ganZhi.removeSuffix("年")}"
}.getOrDefault("")

private fun formatTimezoneChip(now: ZonedDateTime): String {
    val totalSec = now.offset.totalSeconds
    val gmt = if (totalSec == 0) "UTC" else "GMT${now.offset.id.replace(":00", "").replace("+0", "+").replace("-0", "-")}"
    val place = when (now.zone.id) {
        "Asia/Taipei" -> "台北"
        "Asia/Tokyo" -> "東京"
        "Asia/Seoul" -> "首爾"
        "Asia/Hong_Kong" -> "香港"
        "Asia/Singapore" -> "新加坡"
        "Asia/Bangkok" -> "曼谷"
        "Europe/London" -> "倫敦"
        "Europe/Paris" -> "巴黎"
        "America/New_York" -> "紐約"
        "America/Los_Angeles" -> "洛杉磯"
        else -> now.zone.id.substringAfterLast('/').replace('_', ' ')
    }
    return "$place $gmt"
}

class DashboardActivity : ComponentActivity() {
    private val scopeExceptionHandler = CoroutineExceptionHandler { _, _ -> }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + scopeExceptionHandler)
    private val deskWidget by lazy { DeskWidget(this) }
    private val prefs by lazy { getSharedPreferences("dashboard", MODE_PRIVATE) }
    private val themePrefs by lazy { HomeThemePrefs(this) }
    private val bookshelfPrefs by lazy { BookshelfPrefs(this) }
    private val authorBookshelfPrefs by lazy { AuthorBookshelfPrefs(this) }
    private val panelPrefs by lazy { DevicePanelPrefs(this) }
    private val rocCalendarRepo by lazy { RocCalendarRepository(this) }
    private val standbyGalleryRepo by lazy {
        StandbyGalleryRepository(this, panelTypeProvider = { panelPrefs.resolveActivePanel() })
    }
    private val weatherRepository by lazy { WeatherRepository(this) }
    private val weatherCoordinator by lazy { WeatherCoordinator(weatherRepository, scope) }
    private var now by mutableStateOf(ZonedDateTime.now())
    private var apps by mutableStateOf(emptyList<DeskApp>())
    private var appsLoaded by mutableStateOf(false)
    private var widgetId by mutableIntStateOf(-1)
    private var pendingProvider by mutableStateOf<ComponentName?>(null)
    private var chooseApps by mutableStateOf(false)
    private var chooseWidget by mutableStateOf(false)
    private var showThemeSettings by mutableStateOf(false)
    private var showStandbyGallery by mutableStateOf(false)
    private var showEinkTuning by mutableStateOf(false)
    private var showTransferTools by mutableStateOf(false)
    private var showPanelPrompt by mutableStateOf(false)
    private var panelOverride by mutableStateOf(PanelOverride.AUTO)
    private var autoDetectResult by mutableStateOf(PanelDetectionResult(null, ""))
    private var resolvedPanel by mutableStateOf<PanelType?>(null)
    private var chooseProphetSlots by mutableStateOf(false)
    private var editingProphetToken by mutableStateOf<String?>(null)
    private var favorites by mutableStateOf(emptyList<String>())
    private var wsFavorites by mutableStateOf(emptyList<String>())
    private var wsMemos by mutableStateOf(emptyList<MemoItem>())
    private var wsRecentBooks by mutableStateOf(emptyList<RecentBookUi>())
    private var bsWallpaperEnabled by mutableStateOf(true)
    private var bsWallpaperBitmap by mutableStateOf<ImageBitmap?>(null)
    private var bsRecentPkgs by mutableStateOf(emptyList<String>())
    private var authorBooks by mutableStateOf(emptyList<LocalBookItem>())
    private var hasStorageAccess by mutableStateOf(true)
    private var preferredReaderPkg by mutableStateOf("")
    private var rssBusy by mutableStateOf(false)
    private var activeThemeId by mutableStateOf(HomeThemeRegistry.ID_CLASSIC)
    private var fontChoice by mutableStateOf(AppFontChoice.SYSTEM)
    private var customFontPath by mutableStateOf<String?>(null)
    private var fullscreenEnabled by mutableStateOf(false)
    private var prophetSlots by mutableStateOf(emptyList<String>())
    private var prophetUseLineArt by mutableStateOf(true)
    private var prophetQuoteOffset by mutableIntStateOf(0)
    private var prophetCustomVersion by mutableIntStateOf(0)
    private var rocSchedules by mutableStateOf<Map<Int, RocYearSchedule>>(emptyMap())
    private var rocStates by mutableStateOf<Map<Int, RocYearLoadState>>(emptyMap())
    private var widgetRefresh by mutableIntStateOf(0)
    private var batteryPct by mutableIntStateOf(-1)
    private var batteryCharging by mutableStateOf(false)
    private var wifiConnected by mutableStateOf(false)
    private var grayscaleIcons by mutableStateOf(false)
    private var clockJob: Job? = null
    private var appDiscoveryJob: Job? = null
    private var workspaceRefreshJob: Job? = null

    private data class WorkspaceSnapshot(
        val recentBooks: List<RecentBookUi>,
        val wallpaper: ImageBitmap?,
        val recentPackages: List<String>,
        val localBooks: List<LocalBookItem>
    )
    private val rocInFlight = mutableMapOf<Int, Job>()
    private val rocGeneration = mutableMapOf<Int, Long>()
    private val rocLastAttempt = mutableMapOf<Int, Long>()
    private val maxClassicFavorites = 9
    private val maxWorkstationFavorites = 12
    private val defaultFavorites = listOf("org.koreader.launcher", "com.bilingify.readest", "com.moan.momoeinkreader", "com.android.settings")

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_BATTERY_CHANGED -> updateBattery(intent)
                else -> now = ZonedDateTime.now()
            }
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshAppsInventory()
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = runOnUiThread {
            val prev = wifiConnected
            updateWifi()
            if (!prev && wifiConnected) {
                rocStates.filterValues { it == RocYearLoadState.FAILED }.keys.forEach { yr ->
                    ensureRocYearLoaded(yr, force = true)
                }
            }
        }
        override fun onLost(network: Network) = runOnUiThread { updateWifi() }
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = runOnUiThread { updateWifi() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferredReaderPkg = authorBookshelfPrefs.preferredReaderPkg
        if (savedInstanceState == null) {
            deskWidget.cancel()
            deskWidget.ensureDefault()
        }
        widgetId = if (deskWidget.valid()) deskWidget.id else -1
        val launcherPrefs = LauncherPrefs(this)
        grayscaleIcons = if (launcherPrefs.hasGrayscaleSetting()) {
            launcherPrefs.grayscaleIcons
        } else {
            (DevicePanelPrefs(this).resolveActivePanel() == PanelType.MONOCHROME).also {
                launcherPrefs.grayscaleIcons = it
            }
        }
        favorites = prefs.getString("favorites", null)?.split("|")?.filter { it.isNotBlank() } ?: defaultFavorites
        wsFavorites = prefs.getString("ws_favorites", null)?.split("|")?.filter { it.isNotBlank() } ?: favorites
        wsMemos = WorkstationStore.loadMemos(this)
        bsWallpaperEnabled = bookshelfPrefs.wallpaperEnabled
        bsRecentPkgs = bookshelfPrefs.queryRecentPackages(this, packageName)
        activeThemeId = themePrefs.activeThemeId
        fontChoice = themePrefs.fontChoice
        customFontPath = themePrefs.customFontPath
        fullscreenEnabled = themePrefs.isFullscreen(HomeThemeRegistry.resolve(activeThemeId))
        prophetSlots = themePrefs.loadProphetSlots()
        prophetUseLineArt = themePrefs.prophetUseLineArt
        prophetQuoteOffset = themePrefs.prophetQuoteOffset
        panelOverride = panelPrefs.overrideMode
        autoDetectResult = panelPrefs.detectHardware()
        resolvedPanel = panelPrefs.resolveActivePanel(autoDetectResult)
        if (savedInstanceState != null) {
            chooseApps = savedInstanceState.getBoolean("dlg_apps", false)
            chooseWidget = savedInstanceState.getBoolean("dlg_widget", false)
            showThemeSettings = savedInstanceState.getBoolean("dlg_theme", false)
            showStandbyGallery = savedInstanceState.getBoolean("dlg_standby", false)
            showEinkTuning = savedInstanceState.getBoolean("dlg_eink", false)
            showTransferTools = savedInstanceState.getBoolean("dlg_transfer", false)
            showPanelPrompt = savedInstanceState.getBoolean("dlg_panel_prompt", false)
            chooseProphetSlots = savedInstanceState.getBoolean("dlg_prophet_slots", false)
            editingProphetToken = savedInstanceState.getString("dlg_edit_token", null)
            pendingProvider = savedInstanceState.getString("pending_provider", null)
                ?.let { ComponentName.unflattenFromString(it) }
        } else if (resolvedPanel == null) {
            showPanelPrompt = true
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                chooseApps = false
                chooseWidget = false
                showThemeSettings = false
                showStandbyGallery = false
                showEinkTuning = false
                showTransferTools = false
                showPanelPrompt = false
                chooseProphetSlots = false
                editingProphetToken = null
            }
        })
        setContent {
            NoLauncherTheme(
                fullscreen = fullscreenEnabled,
                fontChoice = fontChoice,
                customFontPath = customFontPath
            ) { Desk() }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("dlg_apps", chooseApps)
        outState.putBoolean("dlg_widget", chooseWidget)
        outState.putBoolean("dlg_theme", showThemeSettings)
        outState.putBoolean("dlg_standby", showStandbyGallery)
        outState.putBoolean("dlg_eink", showEinkTuning)
        outState.putBoolean("dlg_transfer", showTransferTools)
        outState.putBoolean("dlg_panel_prompt", showPanelPrompt)
        outState.putBoolean("dlg_prophet_slots", chooseProphetSlots)
        outState.putString("dlg_edit_token", editingProphetToken)
        outState.putString("pending_provider", pendingProvider?.flattenToString())
    }

    override fun onStart() {
        super.onStart()
        runCatching { deskWidget.host.startListening() }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        val sticky = ContextCompat.registerReceiver(this, systemReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        updateBattery(sticky)
        updateWifi()
        val pkgFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(this, packageReceiver, pkgFilter, ContextCompat.RECEIVER_NOT_EXPORTED)
        runCatching {
            getSystemService(ConnectivityManager::class.java)?.registerDefaultNetworkCallback(networkCallback)
        }
        clockJob = scope.launch {
            while (isActive) {
                now = ZonedDateTime.now()
                delay(60_000 - System.currentTimeMillis() % 60_000)
            }
        }
    }

    private var lastStandbySyncMs = 0L
    private var standbySyncJob: Job? = null

    private fun syncReadingAndStandbyInBackground() {
        val nowMs = System.currentTimeMillis()
        if (standbySyncJob?.isActive == true || nowMs - lastStandbySyncMs < 120_000L) return
        val appCtx = applicationContext
        val activePanel = resolvedPanel
        standbySyncJob = scope.launch(Dispatchers.IO) {
            if (LocalReadingStats.hasUsageAccess(appCtx)) {
                LocalReadingStats.syncToHaPrefs(appCtx)
            }
            val dashMode = RootTweaks.getDashMode(appCtx)
            if (dashMode >= 0) {
                RootTweaks.updateNextRefreshLabel(appCtx, dashMode)
                val style = appCtx.getSharedPreferences("hacard", MODE_PRIVATE).getString("style", "").orEmpty()
                if (style == "cover") {
                    RootTweaks.syncLatestBookCover(appCtx)
                }
                RootTweaks.applyRenderedStandbyToSystem(appCtx, activePanel, requireDashActive = true)
            }
            lastStandbySyncMs = System.currentTimeMillis()
        }
    }

    override fun onResume() {
        super.onResume()
        isForegroundWindowFocused = true
        hasStorageAccess = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else true
        fontChoice = themePrefs.fontChoice
        customFontPath = themePrefs.customFontPath
        now = ZonedDateTime.now()
        refreshDeviceStatus()
        val launcherPrefs = LauncherPrefs(this)
        grayscaleIcons = if (launcherPrefs.hasGrayscaleSetting()) {
            launcherPrefs.grayscaleIcons
        } else {
            (DevicePanelPrefs(this).resolveActivePanel() == PanelType.MONOCHROME).also {
                launcherPrefs.grayscaleIcons = it
            }
        }
        applySystemBarsMode(window, window.decorView, fullscreenEnabled)
        ensureRocYearLoaded(now.year, force = false)
        if (now.monthValue >= 10) ensureRocYearLoaded(now.year + 1, force = false)
        if (!deskWidget.valid() && deskWidget.pending == -1 && pendingProvider == null) {
            deskWidget.ensureDefault()
        }
        widgetId = if (deskWidget.valid()) deskWidget.id else -1
        refreshAppsInventory()
        syncReadingAndStandbyInBackground()
    }

    override fun onPause() {
        isForegroundWindowFocused = false
        super.onPause()
    }

    private fun refreshWorkspaceAndBookshelfData() {
        val appCtx = applicationContext
        val installedPkgs = apps.mapTo(HashSet()) { it.packageName }
        workspaceRefreshJob?.cancel()
        workspaceRefreshJob = scope.launch {
            val snap = withContext(Dispatchers.IO) {
                val loadedBooks = WorkstationStore.loadRecentBooks(appCtx, installedPkgs)
                val wallItem = standbyGalleryRepo.findItemById(standbyGalleryRepo.activeId)
                    ?: standbyGalleryRepo.listItems().firstOrNull()
                val wall = if (bsWallpaperEnabled && wallItem != null) {
                    standbyGalleryRepo.loadThumbnail(wallItem, maxWidth = 900)?.asImageBitmap()
                } else null
                val recents = bookshelfPrefs.queryRecentPackages(appCtx, packageName)
                val localBooks = LocalBookshelfScanner.scanBooks(appCtx, authorBookshelfPrefs)
                WorkspaceSnapshot(
                    recentBooks = loadedBooks,
                    wallpaper = wall,
                    recentPackages = recents,
                    localBooks = localBooks
                )
            }
            wsRecentBooks = snap.recentBooks
            bsWallpaperBitmap = snap.wallpaper
            bsRecentPkgs = snap.recentPackages
            authorBooks = snap.localBooks
        }
    }

    private fun refreshAppsInventory() {
        appDiscoveryJob?.cancel()
        appDiscoveryJob = scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                    .mapNotNull { ri ->
                        runCatching {
                            val act = ri.activityInfo ?: return@runCatching null
                            val pkg = act.packageName
                            if (pkg in setOf(packageName, "com.saranomy.nolauncher", "com.saranomy.nolauncher.wave")) {
                                return@runCatching null
                            }
                            DeskApp(
                                pkg,
                                ri.loadLabel(packageManager).toString(),
                                ri.loadIcon(packageManager).toBitmap(160, 160)
                            )
                        }.getOrNull()
                    }
                    .distinctBy { it.packageName }
                    .sortedBy { it.label }
            }
            apps = loaded
            appsLoaded = true
            if (!themePrefs.hasProphetSlots() && loaded.isNotEmpty()) {
                val seeded = DailyProphetRules.initialSlots(loaded.map { it.packageName }.toSet(), favorites)
                themePrefs.saveProphetSlots(seeded)
                prophetSlots = seeded
            }
            refreshWorkspaceAndBookshelfData()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        isForegroundWindowFocused = hasFocus
        if (hasFocus) {
            applySystemBarsMode(window, window.decorView, fullscreenEnabled)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        chooseApps = false
        chooseWidget = false
        showThemeSettings = false
        showStandbyGallery = false
        showEinkTuning = false
        showTransferTools = false
        showPanelPrompt = false
        chooseProphetSlots = false
        editingProphetToken = null
    }
    override fun onStop() {
        clockJob?.cancel()
        runCatching { unregisterReceiver(systemReceiver) }
        runCatching { unregisterReceiver(packageReceiver) }
        runCatching { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(networkCallback) }
        runCatching { deskWidget.host.stopListening() }
        super.onStop()
    }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    private fun refreshDeviceStatus() {
        updateBattery(registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)))
        updateWifi()
    }

    private fun updateBattery(intent: Intent?) {
        if (intent == null) return
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level >= 0 && scale > 0) batteryPct = (level * 100) / scale
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        batteryCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    }

    private fun updateWifi() {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        wifiConnected = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }

    private fun message(text: String) { Toast.makeText(this, text, Toast.LENGTH_LONG).show() }
    private fun openApp(pkg: String) {
        val intent = packageManager.getLaunchIntentForPackage(pkg)
        if (intent == null) { message("尚未安裝這個應用程式。"); return }
        bookshelfPrefs.recordLaunch(pkg)
        bsRecentPkgs = bookshelfPrefs.queryRecentPackages(this, packageName)
        try { startActivity(intent) } catch (_: Exception) { message("暫時無法開啟應用程式。") }
    }

    private fun openDateSettings() {
        try { startActivity(Intent(Settings.ACTION_DATE_SETTINGS)) }
        catch (_: Exception) { openApp("com.android.settings") }
    }

    private fun dispatchMediaKey(keyCode: Int) {
        val am = getSystemService(AudioManager::class.java) ?: return
        val nowMs = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(nowMs, nowMs, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(nowMs, nowMs, KeyEvent.ACTION_UP, keyCode, 0))
    }

    private fun openVolumePanel() {
        val am = getSystemService(AudioManager::class.java)
        if (am != null) {
            runCatching {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
                return
            }
        }
        runCatching { startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) }
    }

    private fun openWifiQuick() {
        val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS
        runCatching { startActivity(Intent(action)) }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
        }
    }

    private fun openBluetoothQuick() {
        runCatching { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }.onFailure {
            openApp("com.android.settings")
        }
    }

    private fun openDisplayQuick() {
        runCatching { startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS)) }.onFailure {
            openApp("com.android.settings")
        }
    }

    private fun trimMemoryAndNotify() {
        Runtime.getRuntime().gc()
        val am = getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo()
        if (am != null) {
            am.getMemoryInfo(info)
            val availMb = info.availMem / (1024L * 1024L)
            val totalMb = info.totalMem / (1024L * 1024L)
            message("已整理記憶體（可用 $availMb / $totalMb MB）")
        } else {
            message("已整理暫存記憶體")
        }
    }

    private fun toggleBookshelfDisplayMode() {
        if (resolvedPanel == PanelType.COLOR) {
            val cur = EinkController.readColorSettings()
            val boost = cur.saturation < 88
            val ok = if (boost) {
                EinkController.setColorParam("persist.sys.mogu.color_saturation", 90) &&
                    EinkController.setColorParam("persist.sys.mogu.color_luminance", 62) &&
                    EinkController.setColorParam("persist.sys.mogu.color_depth", 75)
            } else {
                EinkController.resetColorDefaults()
            }
            message(
                if (ok) (if (boost) "已切換彩色閱讀增豔模式" else "已切回彩色原廠模式")
                else "彩色切換失敗（非墨案系統環境）"
            )
        } else {
            if (!EinkController.fullRefresh()) {
                message("無法觸發全螢幕刷新（非墨案 eink 服務環境）")
            }
        }
    }

    private fun sleepDeviceOrOpenGallery() {
        scope.launch {
            val slept = withContext(Dispatchers.IO) { RootTweaks.sleepScreen() }
            if (!slept) {
                message("未取得 Root 休眠權限，改開啟待機預覽圖庫")
                showStandbyGallery = true
            }
        }
    }

    private fun bindWidget(info: AppWidgetProviderInfo) {
        chooseWidget = false
        pendingProvider = info.provider
        try {
            deskWidget.allocate()
            if (deskWidget.bindAllowed(info.provider)) configureWidget(info.provider)
            else startActivityForResult(deskWidget.bindIntent(info.provider), 701)
        } catch (_: Exception) {
            deskWidget.cancel()
            pendingProvider = null
            message("無法加入桌面小工具，請稍後重試。")
        }
    }

    private fun configureWidget(expectedProvider: ComponentName?) {
        val info = deskWidget.manager.getAppWidgetInfo(deskWidget.pending)
        if (info == null || (expectedProvider != null && info.provider != expectedProvider)) {
            deskWidget.cancel()
            pendingProvider = null
            return
        }
        if (info.configure == null) finishWidget()
        else try { deskWidget.host.startAppWidgetConfigureActivityForResult(this, deskWidget.pending, 0, 702, null) }
        catch (_: Exception) {
            deskWidget.cancel()
            pendingProvider = null
            message("無法開啟這個小工具的設定頁面。")
        }
    }

    private fun finishWidget() {
        deskWidget.accept()
        pendingProvider = null
        widgetId = deskWidget.id
        widgetRefresh++
    }

    @Deprecated("Activity result bridge for provider-owned widget configuration")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode !in setOf(701, 702)) return
        if (resultCode != Activity.RESULT_OK) {
            deskWidget.cancel()
            pendingProvider = null
            return
        }
        try { if (requestCode == 701) configureWidget(pendingProvider) else finishWidget() }
        catch (_: Exception) {
            deskWidget.cancel()
            pendingProvider = null
            message("小工具尚未完成設定，可重新選擇。")
        }
    }

    private fun selectTheme(spec: HomeThemeSpec) {
        activeThemeId = spec.id
        themePrefs.activeThemeId = spec.id
        fullscreenEnabled = themePrefs.isFullscreen(spec)
    }

    private fun editionDeviceName(): String {
        val model = Build.MODEL.orEmpty()
        val lower = model.lowercase(Locale.ROOT)
        return if ("momo" in lower || "epd108" in lower || "rk3566" in lower) "momoBOOK"
        else model.ifBlank { "momoBOOK" }
    }

    private fun buildProphetSlotsUi(): List<ProphetSlotUi> {
        val appMap = apps.associateBy { it.packageName }
        return prophetSlots.mapNotNull { token ->
            val shortcut = ProphetActions.find(token)
            if (shortcut != null) {
                ProphetSlotUi(
                    token = token,
                    title = themePrefs.customTitle(token) ?: shortcut.label,
                    subtitle = themePrefs.customSubtitle(token) ?: shortcut.subtitle,
                    iconKey = themePrefs.customIconKey(token) ?: shortcut.icon,
                    appIcon = null
                )
            } else {
                val app = appMap[token] ?: return@mapNotNull null
                ProphetSlotUi(
                    token = token,
                    title = themePrefs.customTitle(token) ?: app.label,
                    subtitle = themePrefs.customSubtitle(token) ?: DailyProphetRules.defaultSubtitle(token, app.label),
                    iconKey = themePrefs.customIconKey(token) ?: DailyProphetRules.defaultIconKey(token, app.label),
                    appIcon = app.icon.asImageBitmap()
                )
            }
        }.take(9)
    }

    private fun ensureRocYearLoaded(year: Int, force: Boolean) {
        val nowMs = System.currentTimeMillis()
        val existingInMemory = rocSchedules[year]
        val existingState = rocStates[year]
        if (!force && existingInMemory != null && !rocCalendarRepo.shouldFetch(existingInMemory, nowMs, false)) {
            return
        }
        if (!force && existingState == RocYearLoadState.LOADING && rocInFlight[year]?.isActive == true) {
            return
        }
        val lastTry = rocLastAttempt[year] ?: 0L
        if (!force && existingInMemory == null && lastTry != 0L && nowMs - lastTry in 0 until WeatherRules.AUTO_COOLDOWN_MS) {
            return
        }

        if (force) {
            rocInFlight[year]?.cancel()
        } else if (rocInFlight[year]?.isActive == true) {
            return
        }

        val gen = (rocGeneration[year] ?: 0L) + 1L
        rocGeneration[year] = gen
        rocLastAttempt[year] = nowMs
        if (existingInMemory == null) {
            rocStates = rocStates + (year to RocYearLoadState.LOADING)
        }

        rocInFlight[year] = scope.launch {
            val cached = withContext(Dispatchers.IO) {
                if (existingInMemory != null) existingInMemory else rocCalendarRepo.cached(year)
            }
            if (gen != rocGeneration[year]) return@launch
            if (cached != null) {
                rocSchedules = rocSchedules + (year to cached)
                rocStates = rocStates + (year to RocYearLoadState.LOADED)
            }
            val fetchCheckMs = System.currentTimeMillis()
            if (rocCalendarRepo.shouldFetch(cached, fetchCheckMs, force)) {
                val fetched = try {
                    rocCalendarRepo.fetchYear(year, persist = false)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (gen != rocGeneration[year]) return@launch
                if (fetched != null) {
                    withContext(Dispatchers.IO) { rocCalendarRepo.save(fetched) }
                    rocSchedules = rocSchedules + (year to fetched)
                    rocStates = rocStates + (year to RocYearLoadState.LOADED)
                } else if (cached == null && rocSchedules[year] == null) {
                    rocStates = rocStates + (year to RocYearLoadState.FAILED)
                }
            }
        }
    }

    private fun launchProphetSlot(slot: ProphetSlotUi) {
        when (slot.token) {
            ProphetActions.ALL_APPS -> startActivity(Intent(this, NoLauncher::class.java))
            ProphetActions.THEME_SETTINGS -> showThemeSettings = true
            ProphetActions.DATE_SETTINGS -> openDateSettings()
            else -> openApp(slot.token)
        }
    }

    private fun resolveProphetDefaults(token: String): Triple<String, String, ProphetIconKey> {
        ProphetActions.find(token)?.let { return Triple(it.label, it.subtitle, it.icon) }
        val appLabel = apps.firstOrNull { it.packageName == token }?.label ?: token
        return Triple(
            appLabel,
            DailyProphetRules.defaultSubtitle(token, appLabel),
            DailyProphetRules.defaultIconKey(token, appLabel)
        )
    }

    private fun moveProphetSlotByToken(movingToken: String, adjacentVisibleToken: String) {
        val list = prophetSlots.toMutableList()
        val fromIdx = list.indexOf(movingToken)
        val toIdx = list.indexOf(adjacentVisibleToken)
        if (fromIdx < 0 || toIdx < 0 || fromIdx == toIdx) return
        list[fromIdx] = list[toIdx]
        list[toIdx] = movingToken
        prophetSlots = list
        themePrefs.saveProphetSlots(list)
    }

    @Composable private fun Desk() {
        val activeTheme = HomeThemeRegistry.resolve(activeThemeId)
        val slotUiList = remember(prophetSlots, apps, prophetCustomVersion) { buildProphetSlotsUi() }
        val today = now.toLocalDate()
        val todayRocStatus = remember(rocSchedules, today) {
            RocCalendarRules.formatCompactStatus(rocSchedules, today)
        }

        LaunchedEffect(today) {
            ensureRocYearLoaded(today.year, force = false)
            if (today.monthValue >= 10) ensureRocYearLoaded(today.year + 1, force = false)
        }

        LaunchedEffect(fullscreenEnabled, showThemeSettings, showStandbyGallery, showEinkTuning, showTransferTools, showPanelPrompt, chooseApps, chooseWidget, chooseProphetSlots, editingProphetToken) {
            applySystemBarsMode(window, window.decorView, fullscreenEnabled)
        }

        when (activeTheme.id) {
            HomeThemeRegistry.ID_DAILY_PROPHET -> {
                DailyProphetHome(
                    now = now,
                    batteryPct = batteryPct,
                    batteryCharging = batteryCharging,
                    wifiConnected = wifiConnected,
                    quoteOffset = prophetQuoteOffset,
                    rocStatus = todayRocStatus,
                    slots = slotUiList,
                    useLineArt = prophetUseLineArt,
                    onOpenDateSettings = ::openDateSettings,
                    onCycleQuote = {
                        prophetQuoteOffset = (prophetQuoteOffset + 1).mod(DailyProphetRules.QUOTES.size)
                        themePrefs.prophetQuoteOffset = prophetQuoteOffset
                        now = ZonedDateTime.now()
                        refreshDeviceStatus()
                    },
                    onSlotClick = ::launchProphetSlot,
                    onSlotLongClick = { slot -> editingProphetToken = slot.token },
                    onEmptySlotClick = { chooseProphetSlots = true },
                    onOpenThemeSettings = { showThemeSettings = true },
                    onOpenAllApps = { startActivity(Intent(this@DashboardActivity, NoLauncher::class.java)) },
                    onFullRefresh = {
                        if (!EinkController.fullRefresh()) {
                            message("無法觸發全螢幕刷新（非墨案 eink 服務環境）")
                        }
                    }
                )
            }
            HomeThemeRegistry.ID_ROC_CALENDAR -> {
                val lunar = remember(today, now.zone) { formatLunarDate(now) }
                val chosenFavorites = remember(favorites, apps) {
                    favorites.mapNotNull { pkg -> apps.find { it.packageName == pkg } }.take(6)
                }
                RocCalendarHome(
                    now = now,
                    lunarText = lunar,
                    weatherCoordinator = weatherCoordinator,
                    weatherRepository = weatherRepository,
                    batteryPct = batteryPct,
                    batteryCharging = batteryCharging,
                    wifiConnected = wifiConnected,
                    rocSchedules = rocSchedules,
                    rocStates = rocStates,
                    favoriteApps = chosenFavorites,
                    grayscaleIcons = grayscaleIcons,
                    onEnsureYear = { yr -> ensureRocYearLoaded(yr, force = false) },
                    onRefreshYear = { yr ->
                        now = ZonedDateTime.now()
                        refreshDeviceStatus()
                        weatherCoordinator.refreshIfNeeded(force = true)
                        ensureRocYearLoaded(yr, force = true)
                        if (yr != now.year) ensureRocYearLoaded(now.year, force = true)
                    },
                    onOpenDateSettings = ::openDateSettings,
                    onOpenThemeSettings = { showThemeSettings = true },
                    onFullRefresh = {
                        if (!EinkController.fullRefresh()) {
                            message("無法觸發全螢幕刷新（非墨案 eink 服務環境）")
                        }
                    },
                    onOpenAllApps = { startActivity(Intent(this@DashboardActivity, NoLauncher::class.java)) },
                    onLaunchApp = ::openApp,
                    onEditFavorites = { chooseApps = true }
                )
            }
            HomeThemeRegistry.ID_WORKSTATION -> {
                val lunar = remember(today, now.zone) { formatLunarDate(now) }
                val tzChip = remember(now.zone, now.offset) { formatTimezoneChip(now) }
                val chosenWs = remember(wsFavorites, apps) {
                    wsFavorites.mapNotNull { pkg -> apps.find { it.packageName == pkg } }.take(maxWorkstationFavorites)
                }
                val info = remember(widgetId, widgetRefresh) { deskWidget.info() }
                val hostView = remember(widgetId, widgetRefresh, info) {
                    if (widgetId >= 0 && info != null) deskWidget.view(info) else null
                }
                val widgetLabel = info?.let { "${deskWidget.appLabel(it)} · ${deskWidget.widgetLabel(it)}" }
                val widgetContent: (@Composable () -> Unit)? = if (widgetId >= 0 && info != null && hostView != null) {
                    {
                        key(widgetId, widgetRefresh) {
                            AndroidView(
                                factory = {
                                    hostView.apply {
                                        setPadding(0, 0, 0, 0)
                                        addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                                            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                                                val density = resources.displayMetrics.density
                                                val w = ((right - left) / density).toInt().coerceAtLeast(1)
                                                val h = ((bottom - top) / density).toInt().coerceAtLeast(1)
                                                updateAppWidgetSize(null, w, h, w, h)
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                } else null
                WorkstationHome(
                    now = now,
                    lunarText = lunar,
                    tzChip = tzChip,
                    rocStatus = todayRocStatus,
                    batteryPct = batteryPct,
                    batteryCharging = batteryCharging,
                    wifiConnected = wifiConnected,
                    weatherCoordinator = weatherCoordinator,
                    weatherRepository = weatherRepository,
                    widgetContent = widgetContent,
                    widgetLabel = widgetLabel,
                    memos = wsMemos,
                    recentBooks = wsRecentBooks,
                    favoriteApps = chosenWs,
                    grayscaleIcons = grayscaleIcons,
                    onOpenDateSettings = ::openDateSettings,
                    onOpenThemeSettings = { showThemeSettings = true },
                    onFullRefresh = {
                        if (!EinkController.fullRefresh()) {
                            message("無法觸發全螢幕刷新（非墨案 eink 服務環境）")
                        }
                    },
                    onRefreshAll = {
                        now = ZonedDateTime.now()
                        refreshDeviceStatus()
                        weatherCoordinator.refreshIfNeeded(force = true)
                        widgetRefresh++
                        ensureRocYearLoaded(now.year, force = true)
                        refreshWorkspaceAndBookshelfData()
                    },
                    onOpenAllApps = { startActivity(Intent(this@DashboardActivity, NoLauncher::class.java)) },
                    onPickWidget = { chooseWidget = true },
                    onRemoveWidget = { deskWidget.remove(userInitiated = true); widgetId = -1 },
                    onAddMemo = { text ->
                        val next = listOf(MemoItem("m_${System.currentTimeMillis()}", text, false, System.currentTimeMillis())) + wsMemos
                        wsMemos = next
                        WorkstationStore.saveMemos(this@DashboardActivity, next)
                    },
                    onToggleMemo = { id ->
                        val next = wsMemos.map { if (it.id == id) it.copy(done = !it.done) else it }
                        wsMemos = next
                        WorkstationStore.saveMemos(this@DashboardActivity, next)
                    },
                    onDeleteMemo = { id ->
                        val next = wsMemos.filterNot { it.id == id }
                        wsMemos = next
                        WorkstationStore.saveMemos(this@DashboardActivity, next)
                    },
                    onRefreshBooks = {
                        scope.launch {
                            withContext(Dispatchers.IO) { RootTweaks.syncLatestBookCover(this@DashboardActivity) }
                            refreshWorkspaceAndBookshelfData()
                        }
                    },
                    onOpenBookApp = ::openApp,
                    onMediaPrev = { dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) },
                    onMediaPlayPause = { dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) },
                    onMediaNext = { dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) },
                    onQuickVolume = ::openVolumePanel,
                    onQuickFrontlight = ::openDisplayQuick,
                    onQuickWifi = ::openWifiQuick,
                    onQuickBluetooth = ::openBluetoothQuick,
                    onQuickSettings = { openApp("com.android.settings") },
                    onLaunchApp = ::openApp,
                    onEditFavorites = { chooseApps = true }
                )
            }
            HomeThemeRegistry.ID_BOOKSHELF -> {
                val classified = remember(apps, bsRecentPkgs) {
                    BookshelfRules.classify(
                        allApps = apps,
                        recentPackages = bsRecentPkgs,
                        pkgOf = { it.packageName },
                        labelOf = { it.label }
                    )
                }
                BookshelfWallpaperHome(
                    now = now,
                    rocStatus = todayRocStatus,
                    batteryPct = batteryPct,
                    batteryCharging = batteryCharging,
                    weatherCoordinator = weatherCoordinator,
                    weatherRepository = weatherRepository,
                    readingApps = classified.reading,
                    toolApps = classified.tools,
                    recentApps = classified.recent,
                    wallpaperBitmap = bsWallpaperBitmap,
                    wallpaperEnabled = bsWallpaperEnabled,
                    isColorPanel = resolvedPanel == PanelType.COLOR,
                    grayscaleIcons = grayscaleIcons,
                    onOpenDateSettings = ::openDateSettings,
                    onToggleDisplayMode = ::toggleBookshelfDisplayMode,
                    onOpenThemeSettings = { showThemeSettings = true },
                    onOpenAllApps = { startActivity(Intent(this@DashboardActivity, NoLauncher::class.java)) },
                    onCleanMemory = ::trimMemoryAndNotify,
                    onPowerSleep = ::sleepDeviceOrOpenGallery,
                    onLaunchApp = ::openApp
                )
            }
            HomeThemeRegistry.ID_AUTHOR_SHELF -> {
                val installedReaders = remember(apps) {
                    apps.filter { it.packageName in BookshelfRules.READING_PACKAGES }
                        .map { it.packageName to it.label }
                }
                MinimalistBookshelfHome(
                    now = now,
                    batteryPct = batteryPct,
                    batteryCharging = batteryCharging,
                    wifiConnected = wifiConnected,
                    hasStorageAccess = hasStorageAccess,
                    books = authorBooks,
                    installedReaderApps = installedReaders,
                    preferredReaderPkg = preferredReaderPkg,
                    rssBusy = rssBusy,
                    onRequestStorageAccess = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            runCatching {
                                startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                        android.net.Uri.parse("package:$packageName")
                                    )
                                )
                            }.onFailure {
                                runCatching { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
                            }
                        }
                    },
                    onSelectPreferredReader = { pkg ->
                        preferredReaderPkg = pkg
                        authorBookshelfPrefs.preferredReaderPkg = pkg
                    },
                    onOpenBook = { book ->
                        authorBookshelfPrefs.recordOpened(book.path)
                        if (!LocalBookshelfScanner.openBookFile(this@DashboardActivity, book, preferredReaderPkg)) {
                            message("找不到可開啟此格式（${book.ext}）的閱讀器 App。")
                        }
                        refreshWorkspaceAndBookshelfData()
                    },
                    onRefreshLibrary = ::refreshWorkspaceAndBookshelfData,
                    onFetchMorningRss = {
                        if (!rssBusy) {
                            rssBusy = true
                            scope.launch {
                                val msg = withContext(Dispatchers.IO) {
                                    val dir = WirelessTransferService.resolveBooksDir(applicationContext)
                                    val feed = MorningRssEpubBuilder.PRESET_FEEDS.first()
                                    val articles = runCatching {
                                        MorningRssEpubBuilder.fetchFeedArticles(feed.url)
                                    }.getOrDefault(emptyList())
                                    if (articles.isEmpty()) {
                                        "無法抓取今日晨報（請確認 Wi-Fi 連線）"
                                    } else {
                                        val rssDate = java.time.LocalDate.now()
                                        dir.mkdirs()
                                        val dst = java.io.File(dir, "[晨報]-${feed.title}-$rssDate.epub")
                                        val tmp = java.io.File(dir, ".rss-digest.tmp")
                                        val epubBytes = MorningRssEpubBuilder.buildEpub(feed.title, articles, rssDate)
                                        tmp.writeBytes(epubBytes)
                                        if (!tmp.renameTo(dst)) {
                                            tmp.copyTo(dst, overwrite = true)
                                            tmp.delete()
                                        }
                                        "已更新今日晨報（${articles.size} 篇）：${dst.name}"
                                    }
                                }
                                rssBusy = false
                                message(msg)
                                refreshWorkspaceAndBookshelfData()
                            }
                        }
                    },
                    onOpenTransferTools = { showTransferTools = true },
                    onOpenThemeSettings = { showThemeSettings = true },
                    onFullRefresh = {
                        if (!EinkController.fullRefresh()) {
                            message("無法觸發全螢幕刷新（非墨案 eink 服務環境）")
                        }
                    },
                    onOpenAllApps = { startActivity(Intent(this@DashboardActivity, NoLauncher::class.java)) }
                )
            }
            else -> {
                Surface(color = Color.White, modifier = Modifier.fillMaxSize()) {
                    val classicModifier = if (fullscreenEnabled) {
                        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout).padding(horizontal = 20.dp)
                    } else {
                        Modifier.fillMaxSize().padding(horizontal = 20.dp)
                    }
                    Column(classicModifier) {
                        TopHeader()
                        HorizontalDivider(thickness = 2.dp, color = InkTheme.HeaderRule)
                        val classicCompact = favorites.count { pkg -> apps.any { it.packageName == pkg } } > 6
                        Column(
                            Modifier.weight(1f).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(if (classicCompact) 12.dp else 16.dp)
                        ) {
                            Spacer(Modifier.height(0.dp))
                            Hero()
                            WidgetCard()
                            HorizontalDivider(thickness = 2.dp, color = InkTheme.HeaderRule)
                            FavoritesDock()
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                }
            }
        }
        if (chooseApps) AppPicker()
        if (chooseWidget) WidgetPicker()
        if (showThemeSettings) {
            Theme888SettingsDialog(
                activeTheme = activeTheme,
                fontChoice = fontChoice,
                customFontPath = customFontPath,
                hasStorageAccess = hasStorageAccess,
                resolvedPanel = resolvedPanel,
                fullscreenEnabled = fullscreenEnabled,
                grayscaleIcons = grayscaleIcons,
                prophetUseLineArt = prophetUseLineArt,
                prophetSlotCount = slotUiList.size,
                bookshelfWallpaperEnabled = bsWallpaperEnabled,
                onSelectTheme = ::selectTheme,
                onSelectFontChoice = { choice ->
                    fontChoice = choice
                    themePrefs.fontChoice = choice
                },
                onSelectCustomFont = { path ->
                    customFontPath = path
                    themePrefs.customFontPath = path
                    fontChoice = AppFontChoice.CUSTOM
                    themePrefs.fontChoice = AppFontChoice.CUSTOM
                },
                onRequestStorageAccess = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        runCatching {
                            startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    android.net.Uri.parse("package:$packageName")
                                )
                            )
                        }.onFailure {
                            runCatching { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
                        }
                    }
                },
                onToggleFullscreen = { enabled ->
                    fullscreenEnabled = enabled
                    themePrefs.setFullscreen(activeTheme.id, enabled)
                },
                onToggleGrayscaleIcons = { enabled ->
                    grayscaleIcons = enabled
                    LauncherPrefs(this@DashboardActivity).grayscaleIcons = enabled
                },
                onToggleProphetLineArt = { enabled ->
                    prophetUseLineArt = enabled
                    themePrefs.prophetUseLineArt = enabled
                },
                onToggleBookshelfWallpaper = { enabled ->
                    bsWallpaperEnabled = enabled
                    bookshelfPrefs.wallpaperEnabled = enabled
                    refreshWorkspaceAndBookshelfData()
                },
                onOpenProphetPicker = { chooseProphetSlots = true },
                onOpenClassicFavorites = { chooseApps = true },
                onOpenWidgetPicker = { chooseWidget = true },
                onRefreshRocCalendar = {
                    val yearsToRefresh = (rocSchedules.keys + now.year).toSet()
                    yearsToRefresh.forEach { yr -> ensureRocYearLoaded(yr, force = true) }
                    if (now.monthValue >= 10) ensureRocYearLoaded(now.year + 1, force = true)
                },
                onOpenStandbyGallery = { showStandbyGallery = true },
                onOpenEinkTuning = { showEinkTuning = true },
                onOpenTransferTools = { showTransferTools = true },
                onOpenAllApps = { startActivity(Intent(this@DashboardActivity, NoLauncher::class.java)) },
                onOpenSystemSettings = { openApp("com.android.settings") },
                onDismiss = { showThemeSettings = false }
            )
        }
        if (showStandbyGallery) {
            StandbyGalleryDialog(
                repository = standbyGalleryRepo,
                panelType = resolvedPanel,
                onMessage = ::message,
                onDismiss = {
                    showStandbyGallery = false
                    refreshWorkspaceAndBookshelfData()
                }
            )
        }
        if (showEinkTuning) {
            EinkTuningDialog(
                apps = apps,
                panelOverride = panelOverride,
                resolvedPanel = resolvedPanel,
                autoDetectResult = autoDetectResult,
                onSelectPanelOverride = { mode ->
                    panelOverride = mode
                    panelPrefs.overrideMode = mode
                    resolvedPanel = panelPrefs.resolveActivePanel(autoDetectResult)
                },
                onRequestManualPanelPrompt = { showPanelPrompt = true },
                onMessage = ::message,
                onDismiss = { showEinkTuning = false }
            )
        }
        if (showTransferTools) {
            WirelessAndHaToolsDialog(
                panelType = resolvedPanel,
                onMessage = ::message,
                onDismiss = { showTransferTools = false }
            )
        }
        if (showPanelPrompt) {
            PanelTypePromptDialog(
                detectReason = autoDetectResult.reason,
                onSelect = { selected ->
                    panelPrefs.userConfirmedType = selected
                    panelOverride = PanelOverride.AUTO
                    panelPrefs.overrideMode = PanelOverride.AUTO
                    resolvedPanel = selected
                    showPanelPrompt = false
                },
                onDismiss = { showPanelPrompt = false }
            )
        }
        if (chooseProphetSlots) {
            ProphetSlotPickerDialog(
                apps = apps,
                appsLoaded = appsLoaded,
                currentSlots = prophetSlots,
                onLimitReached = { message("最多只能選擇九個魔法程式。") },
                onSave = { chosen ->
                    prophetSlots = chosen
                    themePrefs.saveProphetSlots(chosen)
                    chooseProphetSlots = false
                },
                onDismiss = { chooseProphetSlots = false }
            )
        }
        val editToken = editingProphetToken
        if (editToken != null) {
            val idx = slotUiList.indexOfFirst { it.token == editToken }
            val slot = slotUiList.getOrNull(idx)
            LaunchedEffect(editToken, slot, appsLoaded) {
                if (appsLoaded && slot == null) {
                    editingProphetToken = null
                }
            }
            if (slot != null) {
                val (defTitle, defSubtitle, defIcon) = remember(editToken, apps) {
                    resolveProphetDefaults(editToken)
                }
                ProphetSlotEditDialog(
                    slotIndex = idx,
                    totalSlots = slotUiList.size,
                    slot = slot,
                    defaultTitle = defTitle,
                    defaultSubtitle = defSubtitle,
                    defaultIcon = defIcon,
                    onMove = { delta ->
                        val targetSlot = slotUiList.getOrNull(idx + delta)
                        if (targetSlot != null) {
                            moveProphetSlotByToken(slot.token, targetSlot.token)
                        }
                    },
                    onSaveCustom = { title, subtitle, iconKey ->
                        themePrefs.setSlotCustomization(slot.token, title, subtitle, iconKey)
                        prophetCustomVersion++
                    },
                    onResetDefault = {
                        themePrefs.setSlotCustomization(slot.token, null, null, null)
                        prophetCustomVersion++
                    },
                    onRemove = {
                        val updated = prophetSlots.filterNot { it == slot.token }
                        prophetSlots = updated
                        themePrefs.saveProphetSlots(updated)
                    },
                    onOpenPicker = { chooseProphetSlots = true },
                    onDismiss = { editingProphetToken = null }
                )
            }
        }
    }

    @Composable private fun TopHeader() {
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val bat = if (batteryPct >= 0) "${if (batteryCharging) "充電中 " else "電量 "}$batteryPct%" else ""
            val net = if (wifiConnected) "" else "無 Wi-Fi"
            val statusLine = listOf(bat, net).filter { it.isNotEmpty() }.joinToString(" · ")
            Text(
                statusLine,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                color = InkTheme.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            HeaderAction("主題") { showThemeSettings = true }
            Box(Modifier.padding(horizontal = 2.dp).width(1.5.dp).height(14.dp).background(InkTheme.Divider))
            HeaderAction("全刷") {
                if (!EinkController.fullRefresh()) {
                    message("無法觸發全螢幕刷新（非墨案 eink 服務環境）")
                }
            }
            Box(Modifier.padding(horizontal = 2.dp).width(1.5.dp).height(14.dp).background(InkTheme.Divider))
            HeaderAction("重整") {
                now = ZonedDateTime.now()
                refreshDeviceStatus()
                weatherCoordinator.refreshIfNeeded(force = true)
                widgetRefresh++
                ensureRocYearLoaded(now.year, force = true)
            }
            Box(Modifier.padding(horizontal = 2.dp).width(1.5.dp).height(14.dp).background(InkTheme.Divider))
            HeaderAction("全部") { startActivity(Intent(this@DashboardActivity, NoLauncher::class.java)) }
        }
    }

    @Composable private fun Hero() {
        val lunar = remember(now.toLocalDate(), now.zone) { formatLunarDate(now) }
        val tzChip = remember(now.zone, now.offset) { formatTimezoneChip(now) }
        val rocBadge = remember(rocSchedules, now.toLocalDate()) {
            RocCalendarRules.formatCompactStatus(rocSchedules, now.toLocalDate())
        }
        Row(
            Modifier
                .fillMaxWidth()
                .border(1.5.dp, InkTheme.CardBorder, RoundedCornerShape(InkTheme.Radius))
                .clip(RoundedCornerShape(InkTheme.Radius))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                Modifier.weight(1f).clickable { openDateSettings() },
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "$tzChip ▾",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkTheme.Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (rocBadge.isNotEmpty()) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            Modifier
                                .widthIn(max = 152.dp)
                                .border(1.2.dp, InkTheme.CardBorder, RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                rocBadge,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = InkTheme.Ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Text(
                    now.format(DateTimeFormatter.ofPattern("M月d日 E", Locale.TAIWAN)),
                    fontSize = 27.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 34.sp,
                    color = InkTheme.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(vertical = 3.dp)
                )
                val clockText = now.format(DateTimeFormatter.ofPattern("HH:mm"))
                val bottomLine = if (lunar.isNotEmpty()) "$clockText · $lunar" else clockText
                Text(
                    bottomLine,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = InkTheme.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(Modifier.padding(horizontal = 14.dp).width(1.5.dp).height(76.dp).background(InkTheme.Divider))
            WeatherPanel(now, weatherCoordinator, weatherRepository, Modifier.weight(1f))
        }
    }

    @Composable private fun WidgetCard() {
        val info = remember(widgetId, widgetRefresh) { deskWidget.info() }
        val hostView = remember(widgetId, widgetRefresh, info) {
            if (widgetId >= 0 && info != null) deskWidget.view(info) else null
        }
        val subtitle = info?.let { "${deskWidget.appLabel(it)} · ${deskWidget.widgetLabel(it)}" } ?: "未選擇小工具"
        SectionCard("繼續閱讀", subtitle, {
            if (widgetId < 0 || info == null || hostView == null) {
                SectionAction("選擇小工具") { chooseWidget = true }
            } else {
                SectionAction("更換") { chooseWidget = true }
                Box(Modifier.padding(horizontal = 2.dp).width(1.5.dp).height(12.dp).background(InkTheme.Divider))
                SectionAction("移除") { deskWidget.remove(userInitiated = true); widgetId = -1 }
            }
        }) {
            if (widgetId < 0 || info == null || hostView == null) {
                Column(Modifier.padding(vertical = 8.dp)) {
                    Text("可將 Readest 閱讀進度或任意系統小工具固定於此。", fontSize = 16.5.sp, fontWeight = FontWeight.Bold, color = InkTheme.Ink)
                    Spacer(Modifier.height(4.dp))
                    Text("點擊右上「選擇小工具」即可綁定。", fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = InkTheme.Ink)
                }
            } else key(widgetId, widgetRefresh) {
                AndroidView(factory = {
                    hostView.apply {
                        setPadding(0, 0, 0, 0)
                        addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                                val density = resources.displayMetrics.density
                                val w = ((right - left) / density).toInt().coerceAtLeast(1)
                                val h = ((bottom - top) / density).toInt().coerceAtLeast(1)
                                updateAppWidgetSize(null, w, h, w, h)
                            }
                        }
                    }
                }, modifier = Modifier.fillMaxWidth().height(176.dp))
            }
        }
    }

    @Composable private fun SectionCard(
        title: String,
        subtitle: String,
        actions: @Composable RowScope.() -> Unit,
        modifier: Modifier = Modifier,
        content: @Composable ColumnScope.() -> Unit
    ) {
        Column(
            modifier
                .fillMaxWidth()
                .border(1.5.dp, InkTheme.CardBorder, RoundedCornerShape(InkTheme.Radius))
                .clip(RoundedCornerShape(InkTheme.Radius))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
            ) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, fontSize = 18.5.sp, fontWeight = FontWeight.Bold, color = InkTheme.Ink)
                    if (subtitle.isNotEmpty()) {
                        Text(
                            " · $subtitle",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = InkTheme.Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }
                actions()
            }
            HorizontalDivider(thickness = 1.dp, color = InkTheme.Divider)
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), content = content)
        }
    }

    @Composable private fun FavoritesDock() {
        val chosen = favorites.mapNotNull { pkg -> apps.find { it.packageName == pkg } }.take(maxClassicFavorites)
        val compactDock = chosen.size > 6
        val cardHeight = if (compactDock) 98.dp else 128.dp
        val rowSpacing = if (compactDock) 8.dp else 12.dp
        Column(Modifier.fillMaxWidth()) {
            if (chosen.isEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("尚未選擇常用應用", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkTheme.Ink, modifier = Modifier.weight(1f))
                    SectionAction("選擇應用") { chooseApps = true }
                }
            } else {
                val rows = chosen.chunked(3)
                Column(verticalArrangement = Arrangement.spacedBy(rowSpacing)) {
                    rows.forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            for (colIdx in 0 until 3) {
                                Box(Modifier.weight(1f)) {
                                    val app = row.getOrNull(colIdx)
                                    if (app != null) {
                                        AppCard(
                                            item = AppItem(app.label, app.packageName, "", false),
                                            icon = remember(app.packageName, app.icon) { app.icon.asImageBitmap() },
                                            cardHeight = cardHeight,
                                            columns = 3,
                                            showBorder = true,
                                            grayscale = grayscaleIcons,
                                            onClick = { openApp(app.packageName) },
                                            onLongClick = { chooseApps = true }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.End) {
                    Text(
                        "編輯（長按圖示亦可）",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkTheme.Ink,
                        modifier = Modifier.clickable { chooseApps = true }.padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }

    @Composable private fun HeaderAction(label: String, action: () -> Unit) {
        TextButton(onClick = action, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
            Text(label, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = InkTheme.Ink)
        }
    }

    @Composable private fun SectionAction(label: String, action: () -> Unit) {
        TextButton(onClick = action, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
            Text(label, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkTheme.Ink)
        }
    }

    @Composable private fun AppPicker() {
        val isWorkstation = activeThemeId == HomeThemeRegistry.ID_WORKSTATION
        val maxPick = if (isWorkstation) maxWorkstationFavorites else maxClassicFavorites
        val initialFavorites = rememberSaveable(isWorkstation) {
            (if (isWorkstation) wsFavorites else favorites).distinct().take(maxPick)
        }
        var chosen by rememberSaveable(isWorkstation) { mutableStateOf(initialFavorites) }
        val installedPkgs = remember(apps) { apps.map { it.packageName }.toSet() }
        val unresolvedSaved = remember(initialFavorites, chosen, installedPkgs, appsLoaded) {
            if (!appsLoaded) emptyList() else (initialFavorites + chosen).distinct().filter { it !in installedPkgs }
        }
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        EInkDialogFrame(
            onDismissRequest = { chooseApps = false },
            title = {
                Column {
                    Text(if (isWorkstation) "工作台常用應用（最多十二個）" else "常用應用（最多九個）", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    if (!appsLoaded) {
                        Text("正在掃描已安裝應用程式…", fontSize = 14.sp, color = InkTheme.SubInk)
                    }
                }
            },
            footerHint = if (listState.canScrollForward) {
                { Text("▼ 向下滑動查看更多 App", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.Black) }
            } else null,
            actions = {
                SectionAction("取消") { chooseApps = false }
                TextButton(
                    enabled = appsLoaded,
                    onClick = {
                        if (isWorkstation) {
                            wsFavorites = chosen
                            prefs.edit().putString("ws_favorites", chosen.joinToString("|")).apply()
                        } else {
                            favorites = chosen
                            prefs.edit().putString("favorites", chosen.joinToString("|")).apply()
                        }
                        chooseApps = false
                    }
                ) {
                    Text(
                        text = if (appsLoaded) "儲存" else "讀取中…",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (appsLoaded) InkTheme.Ink else Color(0xFF888888)
                    )
                }
            }
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .einkLazyListScrollbar(listState)
                    .padding(end = 10.dp)
            ) {
                if (unresolvedSaved.isNotEmpty()) {
                    item(key = "hdr_unresolved") {
                        Text("已保留（目前未偵測到）", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = InkTheme.SubInk)
                    }
                    items(unresolvedSaved, key = { "u_$it" }) { pkg ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .toggleable(
                                    value = pkg in chosen,
                                    role = Role.Checkbox,
                                    onValueChange = { yes -> if (!yes) chosen = chosen - pkg }
                                )
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = pkg in chosen,
                                onCheckedChange = null,
                                colors = CheckboxDefaults.colors(checkedColor = InkTheme.Ink, uncheckedColor = InkTheme.Ink, checkmarkColor = Color.White)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(pkg, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = InkTheme.Ink)
                        }
                    }
                }
                items(apps, key = { it.packageName }) { app ->
                    val isChecked = app.packageName in chosen
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = isChecked,
                                role = Role.Checkbox,
                                onValueChange = { yes ->
                                    if (!yes) chosen = chosen - app.packageName
                                    else if (chosen.size < maxPick) chosen = chosen + app.packageName
                                    else message("請先取消一個 App，再加入新的。")
                                }
                            )
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = isChecked,
                            onCheckedChange = null,
                            colors = CheckboxDefaults.colors(checkedColor = InkTheme.Ink, uncheckedColor = InkTheme.Ink, checkmarkColor = Color.White)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(app.label, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = InkTheme.Ink)
                    }
                }
            }
        }
    }

    @Composable private fun WidgetPicker() {
        val providers = remember { deskWidget.providers() }
        val scrollState = rememberScrollState()
        EInkDialogFrame(
            onDismissRequest = { chooseWidget = false },
            title = { Text("選擇桌面小工具", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
            footerHint = if (scrollState.canScrollForward) {
                { Text("▼ 向下滑動查看更多小工具", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.Black) }
            } else null,
            actions = { SectionAction("關閉") { chooseWidget = false } }
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .einkVerticalScrollbar(scrollState)
                    .verticalScroll(scrollState)
                    .padding(end = 10.dp)
            ) {
                if (providers.isEmpty()) Text("目前沒有可用的桌面小工具。", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = InkTheme.SubInk)
                providers.forEachIndexed { idx, info ->
                    if (idx > 0) HorizontalDivider(thickness = 1.dp, color = InkTheme.Divider)
                    Column(Modifier.fillMaxWidth().clickable { bindWidget(info) }.padding(vertical = 12.dp)) {
                        Text(deskWidget.appLabel(info), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = InkTheme.Ink)
                        Text(deskWidget.widgetLabel(info), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = InkTheme.SubInk)
                    }
                }
            }
        }
    }

    companion object {
        @Volatile
        var isForegroundWindowFocused: Boolean = false
    }
}
