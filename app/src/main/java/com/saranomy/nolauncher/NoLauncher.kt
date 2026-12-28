// molauncher contributors: added or modified for the reading dashboard, 2026-12-03. SPDX-License-Identifier: Apache-2.0
package com.saranomy.nolauncher

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.ceil

class NoLauncher : ComponentActivity() {
    companion object {
        var self: NoLauncher? = null
        val icons = mutableStateMapOf<String, ImageBitmap>()
    }

    private lateinit var prefs: LauncherPrefs
    private val themePrefs by lazy { HomeThemePrefs(this) }
    private lateinit var appChangeReceiver: AppChangeReceiver
    private var fontChoice by mutableStateOf(AppFontChoice.SYSTEM)
    private var customFontPath by mutableStateOf<String?>(null)

    private var allApps by mutableStateOf(listOf<AppItem>())
    private var visibleApps by mutableStateOf(listOf<AppItem>())

    private var searchOpen by mutableStateOf(false)
    private var query by mutableStateOf("")
    private var showAllAppsMode by mutableStateOf(false)
    private var currentPage by mutableIntStateOf(0)

    private var columns by mutableIntStateOf(3)
    private var rowsPerPage by mutableIntStateOf(4)
    private var showBorders by mutableStateOf(true)
    private var grayscaleIcons by mutableStateOf(false)
    private var sortByName by mutableStateOf(false)
    private var hiddenPackages by mutableStateOf(setOf<String>())
    private var customOrder by mutableStateOf(listOf<String>())

    private var selectedAppForMenu by mutableStateOf<AppItem?>(null)
    private var showSettingsDialog by mutableStateOf(false)
    private var showManageAppsDialog by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = LauncherPrefs(this)
        syncPrefsToState()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    selectedAppForMenu != null -> selectedAppForMenu = null
                    showManageAppsDialog -> showManageAppsDialog = false
                    showSettingsDialog -> showSettingsDialog = false
                    searchOpen -> {
                        searchOpen = false
                        query = ""
                        recomputeVisibleApps()
                    }
                    showAllAppsMode -> {
                        showAllAppsMode = false
                        currentPage = 0
                        recomputeVisibleApps()
                    }
                    currentPage > 0 -> {
                        currentPage = 0
                    }
                    else -> finish()
                }
            }
        })

        appChangeReceiver = AppChangeReceiver()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(appChangeReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(appChangeReceiver, filter)
        }

        setContent {
            NoLauncherTheme(fontChoice = fontChoice, customFontPath = customFontPath) {
                LauncherScreen()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        self = this
        fontChoice = themePrefs.fontChoice
        customFontPath = themePrefs.customFontPath
        load(forceRefresh = false)
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(appChangeReceiver)
        } catch (_: Exception) {
        }
        if (self === this) self = null
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val totalPages = computeTotalPages()
        if (totalPages > 1 && !searchOpen && !showSettingsDialog && !showManageAppsDialog && selectedAppForMenu == null) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_DOWN,
                KeyEvent.KEYCODE_PAGE_DOWN,
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (currentPage < totalPages - 1) currentPage++
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_UP,
                KeyEvent.KEYCODE_PAGE_UP,
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (currentPage > 0) currentPage--
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun syncPrefsToState() {
        fontChoice = themePrefs.fontChoice
        customFontPath = themePrefs.customFontPath
        columns = prefs.columns
        rowsPerPage = prefs.rowsPerPage
        showBorders = prefs.showBorders
        grayscaleIcons = prefs.grayscaleIcons
        sortByName = prefs.sortByName
        hiddenPackages = prefs.hiddenPackages
        customOrder = prefs.customOrder
    }

    private fun computeTotalPages(): Int {
        val pageSize = (columns * rowsPerPage).coerceAtLeast(1)
        return ceil(visibleApps.size.toDouble() / pageSize).toInt().coerceAtLeast(1)
    }

    fun load(forceRefresh: Boolean = false) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    packageManager.queryIntentActivities(
                        mainIntent,
                        PackageManager.ResolveInfoFlags.of(0)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    packageManager.queryIntentActivities(mainIntent, 0)
                }

                val seenPackages = HashSet<String>()
                val loaded = ArrayList<AppItem>(resolveInfos.size)
                val newIcons = HashMap<String, ImageBitmap>()

                for (ri in resolveInfos) {
                    val actInfo = ri.activityInfo ?: continue
                    val pkg = actInfo.packageName
                    if (!seenPackages.add(pkg)) continue

                    val label = ri.loadLabel(packageManager)?.toString()?.trim()
                        ?.ifEmpty { pkg } ?: pkg
                    val isSystem = (actInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0

                    loaded.add(
                        AppItem(
                            name = label,
                            packageName = pkg,
                            activityName = actInfo.name,
                            isSystemApp = isSystem
                        )
                    )

                    if (forceRefresh || !icons.containsKey(pkg)) {
                        try {
                            val drawable = ri.loadIcon(packageManager)
                            newIcons[pkg] = drawableToImageBitmap(drawable)
                        } catch (_: Exception) {
                        }
                    }
                }

                loaded.sort()
                withContext(Dispatchers.Main) {
                    if (newIcons.isNotEmpty()) {
                        icons.putAll(newIcons)
                    }
                    allApps = loaded
                    recomputeVisibleApps()
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun recomputeVisibleApps() {
        val q = query.trim()
        val base = when {
            q.isNotEmpty() -> allApps.filter {
                it.name.contains(q, ignoreCase = true) ||
                    it.packageName.contains(q, ignoreCase = true)
            }
            showAllAppsMode -> allApps.filter { it.packageName != packageName }
            else -> allApps.filter { !hiddenPackages.contains(it.packageName) }
        }

        val ordered = if (sortByName || q.isNotEmpty()) {
            base.sorted()
        } else {
            val orderIndex = customOrder.withIndex().associate { (i, pkg) -> pkg to i }
            base.sortedWith(
                compareBy<AppItem> { orderIndex[it.packageName] ?: Int.MAX_VALUE }
                    .thenBy { it.name.lowercase() }
            )
        }

        visibleApps = ordered
        val maxPage = (computeTotalPages() - 1).coerceAtLeast(0)
        if (currentPage > maxPage) {
            currentPage = maxPage
        }
    }

    private fun launchApp(item: AppItem) {
        try {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                component = ComponentName(item.packageName, item.activityName)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            }
            startActivity(intent)
        } catch (_: Exception) {
            try {
                packageManager.getLaunchIntentForPackage(item.packageName)?.let {
                    startActivity(it)
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun openAppInfo(pkg: String) {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$pkg")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            startActivity(intent)
        } catch (_: Exception) {
        }
    }

    private fun uninstallApp(pkg: String) {
        try {
            startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))
        } catch (_: Exception) {
        }
    }

    private fun drawableToImageBitmap(drawable: Drawable): ImageBitmap {
        val size = 256
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        return bitmap.asImageBitmap()
    }

    @Composable
    private fun LauncherScreen() {
        val pageSize = (columns * rowsPerPage).coerceAtLeast(1)
        val totalPages = computeTotalPages()
        val safePage = currentPage.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
        val startIndex = safePage * pageSize
        val pageItems = visibleApps.subList(
            startIndex.coerceAtMost(visibleApps.size),
            (startIndex + pageSize).coerceAtMost(visibleApps.size)
        )

        var dragAccum by remember { mutableStateOf(0f) }

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.White
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White)
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                TopActionBar()

                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .pointerInput(totalPages, safePage) {
                            detectHorizontalDragGestures(
                                onDragStart = { dragAccum = 0f },
                                onHorizontalDrag = { _, dragAmount -> dragAccum += dragAmount },
                                onDragEnd = {
                                    if (dragAccum < -80f && safePage < totalPages - 1) {
                                        currentPage = safePage + 1
                                    } else if (dragAccum > 80f && safePage > 0) {
                                        currentPage = safePage - 1
                                    }
                                    dragAccum = 0f
                                }
                            )
                        }
                ) {
                    if (pageItems.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.no_apps_found),
                                color = Color(0xFF555555),
                                fontSize = 18.sp
                            )
                        }
                    } else {
                        val verticalGap = 12.dp
                        val horizontalGap = 12.dp
                        val topPadding = 6.dp
                        val bottomPadding = if (totalPages > 1) 6.dp else 10.dp
                        val availableHeight =
                            (maxHeight - topPadding - bottomPadding - verticalGap * (rowsPerPage - 1))
                                .coerceAtLeast(240.dp)
                        val cardHeight = availableHeight / rowsPerPage

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = topPadding, bottom = bottomPadding),
                            verticalArrangement = Arrangement.spacedBy(verticalGap)
                        ) {
                            for (row in 0 until rowsPerPage) {
                                val rowStart = row * columns
                                if (rowStart >= pageItems.size) {
                                    Spacer(modifier = Modifier.height(cardHeight))
                                    continue
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(horizontalGap)
                                ) {
                                    for (col in 0 until columns) {
                                        val idx = rowStart + col
                                        Box(modifier = Modifier.weight(1f)) {
                                            if (idx < pageItems.size) {
                                                val app = pageItems[idx]
                                                AppCard(
                                                    item = app,
                                                    icon = icons[app.packageName],
                                                    cardHeight = cardHeight,
                                                    columns = columns,
                                                    showBorder = showBorders,
                                                    grayscale = grayscaleIcons,
                                                    onClick = { launchApp(app) },
                                                    onLongClick = { selectedAppForMenu = app }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (totalPages > 1) {
                    PageBar(
                        currentPage = safePage,
                        totalPages = totalPages,
                        onPrev = { if (safePage > 0) currentPage = safePage - 1 },
                        onNext = { if (safePage < totalPages - 1) currentPage = safePage + 1 }
                    )
                }
            }
        }

        selectedAppForMenu?.let { app ->
            AppContextDialog(
                app = app,
                isHidden = hiddenPackages.contains(app.packageName),
                onDismiss = { selectedAppForMenu = null }
            )
        }

        if (showSettingsDialog) {
            SettingsDialog(onDismiss = { showSettingsDialog = false })
        }

        if (showManageAppsDialog) {
            ManageAppsDialog(onDismiss = { showManageAppsDialog = false })
        }
    }

    @Composable
    private fun TopActionBar() {
        val focusRequester = remember { FocusRequester() }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            if (searchOpen) {
                LaunchedEffect(Unit) {
                    try {
                        focusRequester.requestFocus()
                    } catch (_: Exception) {
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFF5F5F5))
                        .border(1.2.dp, Color.Black, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = stringResource(R.string.search_by_name),
                            color = Color(0xFF666666),
                            fontSize = 15.sp
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = {
                            query = it.replace("\n", "")
                            currentPage = 0
                            recomputeVisibleApps()
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = Color.Black,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(Color.Black),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                visibleApps.firstOrNull()?.let { launchApp(it) }
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                TopBarIcon(
                    icon = Icons.Default.Clear,
                    contentDescription = stringResource(R.string.close),
                    onClick = {
                        query = ""
                        searchOpen = false
                        recomputeVisibleApps()
                    }
                )
            } else {
                if (showAllAppsMode) {
                    Text(
                        text = stringResource(R.string.all_apps),
                        color = Color.Black,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 4.dp)
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }

                // 1. Search
                TopBarIcon(
                    icon = Icons.Default.Search,
                    contentDescription = stringResource(R.string.search_by_name),
                    onClick = { searchOpen = true }
                )
                // 2. Toggle Home / All Apps
                TopBarIcon(
                    icon = Icons.Default.Apps,
                    contentDescription = stringResource(R.string.all_apps),
                    active = showAllAppsMode,
                    onClick = {
                        showAllAppsMode = !showAllAppsMode
                        currentPage = 0
                        recomputeVisibleApps()
                    }
                )
                // 3. Quick Layout Cycle (3x4 -> 3x5 -> 4x5 -> 3x4)
                TopBarIcon(
                    icon = Icons.Default.GridView,
                    contentDescription = stringResource(R.string.layout),
                    onClick = {
                        when {
                            columns == 3 && rowsPerPage == 4 -> {
                                columns = 3; rowsPerPage = 5
                            }
                            columns == 3 && rowsPerPage == 5 -> {
                                columns = 4; rowsPerPage = 5
                            }
                            else -> {
                                columns = 3; rowsPerPage = 4
                            }
                        }
                        prefs.columns = columns
                        prefs.rowsPerPage = rowsPerPage
                        currentPage = 0
                    }
                )
                // 4. Refresh Apps & Icons
                TopBarIcon(
                    icon = Icons.Default.Refresh,
                    contentDescription = stringResource(R.string.refresh),
                    onClick = { load(forceRefresh = true) }
                )
                // 5. Settings
                TopBarIcon(
                    icon = Icons.Default.Settings,
                    contentDescription = stringResource(R.string.settings),
                    onClick = { showSettingsDialog = true }
                )
            }
        }
    }

    @Composable
    private fun TopBarIcon(
        icon: ImageVector,
        contentDescription: String,
        active: Boolean = false,
        onClick: () -> Unit
    ) {
        val shape = RoundedCornerShape(8.dp)
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(shape)
                .background(if (active) Color(0xFFE0E0E0) else Color.Transparent)
                .then(
                    if (active) Modifier.border(1.dp, Color.Black, shape) else Modifier
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.Black,
                modifier = Modifier.size(26.dp)
            )
        }
    }

    @Composable
    private fun PageBar(
        currentPage: Int,
        totalPages: Int,
        onPrev: () -> Unit,
        onNext: () -> Unit
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = currentPage > 0,
                        onClick = onPrev
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = null,
                    tint = if (currentPage > 0) Color.Black else Color(0xFFBBBBBB),
                    modifier = Modifier.size(28.dp)
                )
            }
            Text(
                text = "${currentPage + 1} / $totalPages",
                color = Color.Black,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = currentPage < totalPages - 1,
                        onClick = onNext
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = if (currentPage < totalPages - 1) Color.Black else Color(0xFFBBBBBB),
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }

    @Composable
    private fun AppContextDialog(
        app: AppItem,
        isHidden: Boolean,
        onDismiss: () -> Unit
    ) {
        val currentOrderList = visibleApps.map { it.packageName }
        EInkDialog(title = app.name, onDismiss = onDismiss) {
            DialogActionRow(stringResource(R.string.pin_to_top)) {
                prefs.moveToTop(app.packageName, currentOrderList)
                syncPrefsToState()
                currentPage = 0
                recomputeVisibleApps()
                onDismiss()
            }
            DialogActionRow(stringResource(R.string.move_up)) {
                prefs.moveBy(app.packageName, -1, currentOrderList)
                syncPrefsToState()
                recomputeVisibleApps()
                onDismiss()
            }
            DialogActionRow(stringResource(R.string.move_down)) {
                prefs.moveBy(app.packageName, +1, currentOrderList)
                syncPrefsToState()
                recomputeVisibleApps()
                onDismiss()
            }
            HorizontalDivider(color = Color(0xFFDDDDDD))
            DialogActionRow(
                if (isHidden) stringResource(R.string.show_app)
                else stringResource(R.string.hide_app)
            ) {
                prefs.setHidden(app.packageName, !isHidden)
                syncPrefsToState()
                recomputeVisibleApps()
                onDismiss()
            }
            DialogActionRow(stringResource(R.string.app_info)) {
                openAppInfo(app.packageName)
                onDismiss()
            }
            if (!app.isSystemApp) {
                DialogActionRow(stringResource(R.string.uninstall)) {
                    uninstallApp(app.packageName)
                    onDismiss()
                }
            }
        }
    }

    @Composable
    private fun SettingsDialog(onDismiss: () -> Unit) {
        EInkDialog(title = stringResource(R.string.settings), onDismiss = onDismiss) {
            // Columns
            SettingOptionChips(
                label = stringResource(R.string.columns),
                options = listOf(3, 4, 5),
                selected = columns,
                onSelect = {
                    columns = it
                    prefs.columns = it
                    currentPage = 0
                }
            )
            // Rows
            SettingOptionChips(
                label = stringResource(R.string.rows_per_page),
                options = listOf(4, 5, 6),
                selected = rowsPerPage,
                onSelect = {
                    rowsPerPage = it
                    prefs.rowsPerPage = it
                    currentPage = 0
                }
            )
            HorizontalDivider(color = Color(0xFFDDDDDD))
            SettingToggleRow(
                label = stringResource(R.string.show_borders),
                checked = showBorders,
                onCheckedChange = {
                    showBorders = it
                    prefs.showBorders = it
                }
            )
            SettingToggleRow(
                label = stringResource(R.string.grayscale_icons),
                checked = grayscaleIcons,
                onCheckedChange = {
                    grayscaleIcons = it
                    prefs.grayscaleIcons = it
                }
            )
            SettingToggleRow(
                label = stringResource(R.string.sort_name),
                checked = sortByName,
                onCheckedChange = {
                    sortByName = it
                    prefs.sortByName = it
                    recomputeVisibleApps()
                }
            )
            HorizontalDivider(color = Color(0xFFDDDDDD))
            DialogActionRow(stringResource(R.string.manage_apps)) {
                onDismiss()
                showManageAppsDialog = true
            }
            DialogActionRow(stringResource(R.string.default_launcher)) {
                try {
                    startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
                } catch (_: Exception) {
                }
                onDismiss()
            }
            DialogActionRow(stringResource(R.string.system_settings)) {
                try {
                    startActivity(Intent(Settings.ACTION_SETTINGS))
                } catch (_: Exception) {
                }
                onDismiss()
            }
            DialogActionRow(stringResource(R.string.reset_defaults)) {
                prefs.resetDefaults()
                syncPrefsToState()
                showAllAppsMode = false
                currentPage = 0
                recomputeVisibleApps()
                onDismiss()
            }
        }
    }

    @Composable
    private fun ManageAppsDialog(onDismiss: () -> Unit) {
        val sortedAll = remember(allApps) {
            allApps.filter { it.packageName != packageName }.sorted()
        }
        EInkDialog(title = stringResource(R.string.manage_apps), onDismiss = onDismiss) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
            ) {
                items(sortedAll, key = { it.packageName }) { app ->
                    val isVisible = !hiddenPackages.contains(app.packageName)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                prefs.setHidden(app.packageName, isVisible)
                                syncPrefsToState()
                                recomputeVisibleApps()
                            }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = isVisible,
                            onCheckedChange = { checked ->
                                prefs.setHidden(app.packageName, !checked)
                                syncPrefsToState()
                                recomputeVisibleApps()
                            },
                            colors = CheckboxDefaults.colors(
                                checkedColor = Color.Black,
                                uncheckedColor = Color(0xFF555555),
                                checkmarkColor = Color.White
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = app.name,
                            color = Color.Black,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    HorizontalDivider(color = Color(0xFFEEEEEE))
                }
            }
        }
    }

    @Composable
    private fun EInkDialog(
        title: String,
        onDismiss: () -> Unit,
        content: @Composable () -> Unit
    ) {
        Dialog(onDismissRequest = onDismiss) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color.White,
                border = BorderStroke(1.5.dp, Color.Black),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = title,
                        color = Color.Black,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                    HorizontalDivider(color = Color.Black, thickness = 1.dp)
                    Spacer(modifier = Modifier.height(6.dp))
                    content()
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.2.dp, Color.Black, RoundedCornerShape(8.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = onDismiss
                                )
                                .padding(horizontal = 18.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.close),
                                color = Color.Black,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun DialogActionRow(label: String, onClick: () -> Unit) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick
                )
                .padding(vertical = 12.dp, horizontal = 4.dp)
        ) {
            Text(
                text = label,
                color = Color.Black,
                fontSize = 16.sp
            )
        }
    }

    @Composable
    private fun SettingToggleRow(
        label: String,
        checked: Boolean,
        onCheckedChange: (Boolean) -> Unit
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onCheckedChange(!checked) }
                .padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, color = Color.Black, fontSize = 16.sp)
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = Color.Black,
                    uncheckedThumbColor = Color.Black,
                    uncheckedTrackColor = Color(0xFFEEEEEE),
                    uncheckedBorderColor = Color.Black
                )
            )
        }
    }

    @Composable
    private fun SettingOptionChips(
        label: String,
        options: List<Int>,
        selected: Int,
        onSelect: (Int) -> Unit
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, color = Color.Black, fontSize = 16.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { opt ->
                    val isSelected = opt == selected
                    val shape = RoundedCornerShape(8.dp)
                    Box(
                        modifier = Modifier
                            .clip(shape)
                            .background(if (isSelected) Color.Black else Color.White)
                            .border(1.2.dp, Color.Black, shape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onSelect(opt) }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = opt.toString(),
                            color = if (isSelected) Color.White else Color.Black,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}
