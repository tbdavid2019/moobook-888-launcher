// molauncher contributors: added Theme 6 Minimalist Author Bookshelf (large-type E-Ink library, Zhuyin initial filter, continue reading & RSS digest), 2026-12-26. SPDX-License-Identifier: Apache-2.0
package com.saranomy.nolauncher

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ShelfInk = Color.Black
private val ShelfSubInk = Color(0xFF1A1A1A)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MinimalistBookshelfHome(
    now: ZonedDateTime,
    batteryPct: Int,
    batteryCharging: Boolean,
    wifiConnected: Boolean,
    hasStorageAccess: Boolean,
    books: List<LocalBookItem>,
    installedReaderApps: List<Pair<String, String>>,
    preferredReaderPkg: String,
    rssBusy: Boolean,
    onRequestStorageAccess: () -> Unit,
    onSelectPreferredReader: (String) -> Unit,
    onOpenBook: (LocalBookItem) -> Unit,
    onRefreshLibrary: () -> Unit,
    onFetchMorningRss: () -> Unit,
    onOpenTransferTools: () -> Unit,
    onOpenThemeSettings: () -> Unit,
    onFullRefresh: () -> Unit,
    onOpenAllApps: () -> Unit
) {
    var groupByAuthor by rememberSaveable { mutableStateOf(true) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedZhuyin by rememberSaveable { mutableStateOf<String?>(null) }
    var showSearchBar by rememberSaveable { mutableStateOf(false) }
    var showReaderBar by rememberSaveable { mutableStateOf(false) }
    var listSeed by remember { mutableIntStateOf(0) }

    val categories = remember(books) {
        books.mapNotNull { it.category.takeIf(String::isNotBlank) }.distinct().sorted()
    }
    val availableZhuyin = remember(books) {
        val initials = books.flatMap {
            listOf(
                LocalBookshelfRules.zhuyinInitialFor(it.authorGroup),
                LocalBookshelfRules.zhuyinInitialFor(it.title)
            )
        }.toSet()
        LocalBookshelfRules.ZHUYIN_ORDER.filter { it in initials }
    }
    val filteredBooks = remember(books, searchQuery, selectedCategory, selectedZhuyin) {
        LocalBookshelfRules.filterBooks(books, searchQuery, selectedCategory, selectedZhuyin)
    }
    val groupedByAuthor = remember(filteredBooks) {
        filteredBooks.groupBy { it.authorGroup }
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<String, List<LocalBookItem>>> { entry ->
                    entry.value.maxOfOrNull { it.lastOpenedMs } ?: 0L
                }.thenBy { it.key == "未分類作者" }.thenBy { it.key }
            )
    }
    val heroBook = remember(books) {
        books.firstOrNull { it.lastOpenedMs > 0L } ?: books.firstOrNull()
    }

    val listState = rememberLazyListState()
    val weekZh = when (now.dayOfWeek) {
        DayOfWeek.MONDAY -> "一"
        DayOfWeek.TUESDAY -> "二"
        DayOfWeek.WEDNESDAY -> "三"
        DayOfWeek.THURSDAY -> "四"
        DayOfWeek.FRIDAY -> "五"
        DayOfWeek.SATURDAY -> "六"
        DayOfWeek.SUNDAY -> "日"
        else -> ""
    }

    Surface(color = Color.White, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Clean Top Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${now.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT))} · ${now.monthValue}月${now.dayOfMonth}日 週$weekZh",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = ShelfInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val batStr = if (batteryPct >= 0) "${if (batteryCharging) "充電中" else "電量"} $batteryPct%" else ""
                    val netStr = if (wifiConnected) "Wi-Fi 已連線" else "離線閱讀"
                    val sub = listOf(batStr, netStr, "藏書 ${books.size} 冊").filter { it.isNotEmpty() }.joinToString(" · ")
                    Text(
                        text = sub,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = ShelfSubInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                ShelfHeaderBtn("主題", onOpenThemeSettings)
                Spacer(Modifier.width(6.dp))
                ShelfHeaderBtn("傳書", onOpenTransferTools)
                Spacer(Modifier.width(6.dp))
                ShelfHeaderBtn("全部", onOpenAllApps)
                Spacer(Modifier.width(6.dp))
                ShelfHeaderBtn("全刷", onFullRefresh)
            }

            HorizontalDivider(thickness = 2.dp, color = ShelfInk)

            if (!hasStorageAccess) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(2.dp, ShelfInk, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "需開啟「所有檔案存取權限」才能讀取 /sdcard/Books 書庫",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = ShelfInk,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    ShelfPill("前往授權", selected = true, onClick = onRequestStorageAccess)
                }
            }

            // 2. Hero "一鍵繼續閱讀" Big Card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(2.dp, ShelfInk, RoundedCornerShape(10.dp))
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            if (heroBook != null) onOpenBook(heroBook)
                            else if (!hasStorageAccess) onRequestStorageAccess()
                            else onOpenTransferTools()
                        }
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                if (heroBook != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .background(ShelfInk, RoundedCornerShape(5.dp))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        if (heroBook.lastOpenedMs > 0L) "繼續閱讀" else "推薦開啟",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                                if (heroBook.category.isNotBlank()) {
                                    Text(
                                        "[${heroBook.category}]",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ShelfSubInk
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = heroBook.title,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = ShelfInk,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            val meta = listOf(heroBook.authorGroup, heroBook.ext)
                                .filter { it.isNotBlank() }
                                .joinToString(" · ")
                            Text(
                                text = meta,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = ShelfSubInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Box(
                            modifier = Modifier
                                .border(2.dp, ShelfInk, RoundedCornerShape(8.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text("開啟 ▶", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = ShelfInk)
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "書架尚未掃描到電子書（/sdcard/Books）",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = ShelfInk
                        )
                        Text(
                            "點擊此處開啟「無線傳書」，或使用命名格式 [類別]-書名-作者.epub 放入 Books 資料夾。",
                            fontSize = 14.5.sp,
                            color = ShelfSubInk
                        )
                    }
                }
            }

            // 3. Action / Filter Controls Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShelfPill(if (groupByAuthor) "依作者分組" else "全部清單", selected = groupByAuthor) {
                    groupByAuthor = !groupByAuthor
                }
                ShelfPill(if (showSearchBar) "收合搜尋" else "搜尋書名/作者", selected = showSearchBar || searchQuery.isNotEmpty()) {
                    if (showSearchBar) {
                        searchQuery = ""
                        showSearchBar = false
                    } else {
                        showSearchBar = true
                    }
                }
                ShelfPill(if (rssBusy) "抓取晨報中…" else "抓今日晨報 EPUB", selected = false) {
                    if (!rssBusy) onFetchMorningRss()
                }
                ShelfPill("閱讀器設定", selected = showReaderBar) {
                    showReaderBar = !showReaderBar
                }
                ShelfPill("重整書庫", selected = false) {
                    listSeed++
                    onRefreshLibrary()
                }
            }

            if (showReaderBar) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.5.dp, ShelfInk, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("開書軟體：", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = ShelfInk)
                    ShelfPill("系統選擇", selected = preferredReaderPkg.isEmpty()) {
                        onSelectPreferredReader("")
                    }
                    installedReaderApps.forEach { (pkg, label) ->
                        ShelfPill(label, selected = preferredReaderPkg == pkg) {
                            onSelectPreferredReader(pkg)
                        }
                    }
                }
            }

            if (showSearchBar) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("輸入書名、作者或 [類別] 關鍵字", fontSize = 15.sp, color = ShelfSubInk) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ShelfInk,
                        unfocusedBorderColor = ShelfInk,
                        focusedTextColor = ShelfInk,
                        unfocusedTextColor = ShelfInk
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Category Pills + Offline Zhuyin Initials
            if (categories.isNotEmpty() || availableZhuyin.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ShelfPill("全部", selected = selectedCategory == null && selectedZhuyin == null) {
                        selectedCategory = null
                        selectedZhuyin = null
                    }
                    categories.forEach { cat ->
                        ShelfPill("[$cat]", selected = selectedCategory == cat) {
                            selectedCategory = if (selectedCategory == cat) null else cat
                        }
                    }
                    if (availableZhuyin.isNotEmpty()) {
                        Box(Modifier.width(1.dp).height(20.dp).background(ShelfInk))
                        availableZhuyin.forEach { zy ->
                            ShelfPill(zy, selected = selectedZhuyin == zy) {
                                selectedZhuyin = if (selectedZhuyin == zy) null else zy
                            }
                        }
                    }
                }
            }

            // 4. Scrollable Large-Print Book List
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .einkLazyListScrollbar(listState),
                contentPadding = PaddingValues(end = 10.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (filteredBooks.isEmpty()) {
                    item {
                        Text(
                            text = if (books.isEmpty()) "目前尚無本地書檔，可透過右上「傳書」或「抓今日晨報 EPUB」加入。" else "沒有符合目前篩選條件的書籍。",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = ShelfSubInk,
                            modifier = Modifier.padding(vertical = 20.dp)
                        )
                    }
                } else if (groupByAuthor) {
                    groupedByAuthor.forEach { (author, authorBooks) ->
                        item(key = "author_$author") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = author,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ShelfInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${authorBooks.size} 冊",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ShelfSubInk
                                )
                            }
                        }
                        items(authorBooks, key = { "${listSeed}_${it.path}" }) { book ->
                            BookShelfCard(book = book, showAuthor = false, onClick = { onOpenBook(book) })
                        }
                    }
                } else {
                    items(filteredBooks, key = { "${listSeed}_${it.path}" }) { book ->
                        BookShelfCard(book = book, showAuthor = true, onClick = { onOpenBook(book) })
                    }
                }
            }
        }
    }
}

@Composable
private fun BookShelfCard(
    book: LocalBookItem,
    showAuthor: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, ShelfInk, RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = book.title,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = ShelfInk,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val metaParts = buildList {
                if (book.category.isNotBlank()) add("[${book.category}]")
                if (showAuthor) add(book.authorGroup)
                add(book.ext)
                add(String.format(Locale.ROOT, "%.1f MB", book.sizeBytes / 1048576.0))
            }
            Text(
                text = metaParts.joinToString(" · "),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = ShelfSubInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        Text("閱讀", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = ShelfInk)
    }
}

@Composable
private fun ShelfHeaderBtn(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .border(1.5.dp, ShelfInk, RoundedCornerShape(6.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(label, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = ShelfInk, maxLines = 1)
    }
}

@Composable
private fun ShelfPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(if (selected) ShelfInk else Color.White, RoundedCornerShape(6.dp))
            .border(1.5.dp, ShelfInk, RoundedCornerShape(6.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) Color.White else ShelfInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
