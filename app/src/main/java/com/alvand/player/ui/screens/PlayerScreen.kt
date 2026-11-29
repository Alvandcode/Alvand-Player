package com.alvand.player.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alvand.player.AppViewModel
import com.alvand.player.R
import com.alvand.player.data.LibrarySort
import com.alvand.player.data.Song
import com.alvand.player.ui.components.*
import com.alvand.player.ui.theme.*
import kotlinx.coroutines.launch

/** شناسهٔ تب‌های شیت کتابخانه */
const val TAB_SONGS = 0
const val TAB_PLAYLISTS = 1
const val TAB_RECENT = 2
const val TAB_ALBUMS = 3
const val TAB_ARTISTS = 4

/** تب آلبوم‌ها: گروه‌بندی از متادیتای MediaStore؛ لمس گروه → باز شدن؛ لمس آهنگ → پخش آلبوم از همان‌جا */
@Composable
fun AlbumsTab(vm: AppViewModel, onRequestNotificationPermission: () -> Unit = {}) {
    val groups by vm.albumGroups.collectAsState()
    val pal = LocalAP.current
    var expanded by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
        if (groups.isEmpty()) {
            Text(stringResource(R.string.no_music), color = pal.sub, fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp))
        } else {
            // پرفورمنس: LazyColumn به‌جای Column+verticalScroll — فقط گروه‌های داخل دید
            // ساخته می‌شوند؛ با کتابخانه‌های بزرگ (۵۰۰+ آلبوم) پرش تب دیگر لگ نمی‌گیرد
            LazyColumn(Modifier.heightIn(max = 340.dp)) {
                itemsIndexed(groups, key = { _, g -> g.name }) { _, g ->
                    val open = expanded == g.name
                    Column(
                        Modifier.fillMaxWidth()
                            .clickable { expanded = if (open) null else g.name }
                            .padding(vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ArtImage(g.artworkSong, Modifier.size(44.dp), RoundedCornerShape(12.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(g.name, color = pal.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
                                Text(
                                    "${g.artist.takeIf { it.isNotBlank() } ?: "—"} • ${stringResource(R.string.songs_n, g.songs.size)}",
                                    color = pal.sub, fontSize = 12.sp, maxLines = 1
                                )
                            }
                            Icon(
                                if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                null, tint = pal.sub, modifier = Modifier.size(18.dp)
                            )
                        }
                        if (open) {
                            Column(Modifier.padding(start = 54.dp, top = 4.dp)) {
                                g.songs.forEachIndexed { i, s ->
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .clickable {
                                                onRequestNotificationPermission()
                                                vm.playList(g.songs, i)
                                            }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(s.title, color = pal.ink, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                        Text(fmtTime(s.durationMs), color = pal.sub, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = pal.track.copy(alpha = 0.5f))
                }
            }
        }
    }
}

/** تب خواننده‌ها: همان الگوی آلبوم‌ها */
@Composable
fun ArtistsTab(vm: AppViewModel, onRequestNotificationPermission: () -> Unit = {}) {
    val groups by vm.artistGroups.collectAsState()
    val pal = LocalAP.current
    var expanded by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
        if (groups.isEmpty()) {
            Text(stringResource(R.string.no_music), color = pal.sub, fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp))
        } else {
            // پرفورمنس: LazyColumn — فقط گروه‌های داخل دید کامپوز می‌شوند
            LazyColumn(Modifier.heightIn(max = 340.dp)) {
                itemsIndexed(groups, key = { _, g -> g.name }) { _, g ->
                    val open = expanded == g.name
                    Column(
                        Modifier.fillMaxWidth()
                            .clickable { expanded = if (open) null else g.name }
                            .padding(vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(44.dp).clip(CircleShape).background(pal.glass),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    g.name.take(1).uppercase(),
                                    color = pal.ink, fontWeight = FontWeight.Bold, fontSize = 16.sp
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(g.name, color = pal.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
                                Text(
                                    "${stringResource(R.string.tab_albums)}: ${g.albums} • ${stringResource(R.string.songs_n, g.songs.size)}",
                                    color = pal.sub, fontSize = 12.sp, maxLines = 1
                                )
                            }
                            Icon(
                                if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                null, tint = pal.sub, modifier = Modifier.size(18.dp)
                            )
                        }
                        if (open) {
                            Column(Modifier.padding(start = 54.dp, top = 4.dp)) {
                                g.songs.forEachIndexed { i, s ->
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .clickable {
                                                onRequestNotificationPermission()
                                                vm.playList(g.songs, i)
                                            }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(s.title, color = pal.ink, fontSize = 13.sp, maxLines = 1)
                                            Text(s.album.takeIf { it.isNotBlank() } ?: "—", color = pal.sub, fontSize = 11.sp, maxLines = 1)
                                        }
                                        Text(fmtTime(s.durationMs), color = pal.sub, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = pal.track.copy(alpha = 0.5f))
                }
            }
        }
    }
}

/**
 * نوار تب کتابخانه (آهنگ‌ها / پلی‌لیست‌ها / اخیر) با زیرخط accent،
 * هم‌خوان با ظاهر مینیمال اپ؛ مثل بقیهٔ UI از پالت استفاده می‌کند نه رنگ‌های M3.
 */
@Composable
fun LibraryTabs(current: Int, accent: androidx.compose.ui.graphics.Color, onSelect: (Int) -> Unit) {
    val pal = LocalAP.current
    val items = listOf(
        TAB_SONGS to stringResource(R.string.tab_songs),
        TAB_PLAYLISTS to stringResource(R.string.tab_playlists),
        TAB_RECENT to stringResource(R.string.tab_recent),
        TAB_ALBUMS to stringResource(R.string.tab_albums),
        TAB_ARTISTS to stringResource(R.string.tab_artists)
    )
    Row(
        Modifier.fillMaxWidth()
            // پنج تب ممکن است روی صفحهٔ کوچک جا نشود
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        items.forEach { (id, label) ->
            val active = current == id
            Column(
                Modifier.clickable { onSelect(id) }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    label,
                    color = if (active) pal.ink else pal.sub,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .height(2.dp)
                        .width(if (active) 22.dp else 0.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
            }
        }
    }
}

/** صفحه اصلی Mono+Aura: کاور سینمایی + بک‌گراند بلر + کنترل‌های تمیز */
/**
 * نوار پیشرفت + زمان‌ها — این تنها جایی است که موقعیت پخش خوانده می‌شود؛
 * تیک هر ۵۰۰ms فقط این زیر-درخت کوچک را ری‌کمپوز می‌کند نه کل صفحه را.
 */
@Composable
fun ProgressAndTime(
    vm: AppViewModel,
    durationMs: Long,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    val positionMs by vm.positionMs.collectAsState()
    val dur = durationMs.coerceAtLeast(1L)
    val shownPos = if (dur > 1L) minOf(positionMs, dur) else positionMs
    val pal = LocalAP.current
    androidx.compose.runtime.CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Ltr
    ) {
        androidx.compose.foundation.layout.Column(modifier) {
            ProgressArc(
                progress = if (dur > 0) shownPos.toFloat() / dur else 0f,
                durationMs = dur,
                onSeekMs = { vm.manager.seekTo(it) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                progColor = accent
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    fmtTime(shownPos), color = pal.ink,
                    fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                    letterSpacing = 0.3.sp, maxLines = 1
                )
                Text(
                    " / ${fmtTime(durationMs)}", color = pal.sub,
                    fontSize = 12.5.sp, letterSpacing = 0.2.sp, maxLines = 1
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun PlayerScreen(
    vm: AppViewModel,
    onPickFile: () -> Unit,
    onPickBackground: () -> Unit,
    onRequestAudioPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val state by vm.playerState.collectAsState()
    val songs by vm.songs.collectAsState()
    val playlists by vm.playlistList.collectAsState()
    val recent by vm.recentHistory.collectAsState()
    val audioPermissionGranted by vm.audioPermissionGranted.collectAsState()
    val isScanning by vm.isScanning.collectAsState()
    val bgUri by vm.backgroundUri.collectAsState()
    val liked by vm.liked.collectAsState()
    val pal = LocalAP.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val scaffoldState = rememberBottomSheetScaffoldState()
    var showMenu by remember { mutableStateOf(false) }
    var showLyricsFull by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    // تب کتابخانه: آهنگ‌ها / پلی‌لیست‌ها / اخیراً پخش‌شده
    var libraryTab by rememberSaveable { mutableStateOf(TAB_SONGS) }
    var songToAdd by remember { mutableStateOf<Song?>(null) }
    // ابزارهای کتابخانه: جستجو / فقط علاقه‌مندی‌ها / سورت — منطق از قبل تست‌شده بود، UI از قبل نبود
    var showSearch by rememberSaveable { mutableStateOf(false) }
    val searchQuery by vm.searchQuery.collectAsState()
    val favoritesOnly by vm.favoritesOnly.collectAsState()
    val sortMode by vm.sortMode.collectAsState()
    val filteredSongs by vm.filteredSongs.collectAsState()
    val isFiltering = searchQuery.isNotBlank() || favoritesOnly
    val shownSongs = filteredSongs
    val albumGroups by vm.albumGroups.collectAsState()
    val artistGroups by vm.artistGroups.collectAsState()
    // آهنگ انتخاب‌شده برای منوی طولانی‌فشار
    var menuSong by remember { mutableStateOf<Song?>(null) }
    val current = state.current
    // نکتهٔ پرفورمنس: موقعیت داخل [ProgressAndTime] خوانده می‌شود تا تیک ۵۰۰ms فقط
    // همان زیر-درخت را ری‌کمپوز کند، نه کل صفحه/شیت/لیست کتابخانه را
    // پالت داینامیک از کاور آهنگ فعلی (فالبک: سیاه‌سفید / یاسی در تیره)
    val dynRaw by rememberDynamicAccent(current, pal.isDark)
    val dyn = dynRaw.animated()

    LaunchedEffect(state.error) {
        state.error?.let {
            Toast.makeText(ctx, ctx.getString(R.string.play_error), Toast.LENGTH_LONG).show()
            vm.manager.clearError()
        }
    }

    // نتیجه اسکن دستی کتابخانه
    val scanAdded by vm.lastScanAdded.collectAsState()
    LaunchedEffect(scanAdded) {
        scanAdded?.let { added ->
            val msg = if (added > 0) ctx.getString(R.string.scan_new, added)
            else ctx.getString(R.string.scan_none, songs.size)
            Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
            vm.consumeScanMessage()
        }
    }

    // اگر دفعه قبل کرش کرده، دیالوگ گزارش را نشان بده (نامرئی در حالت عادی)
    val crash by vm.crashReport.collectAsState()
    LaunchedEffect(Unit) { vm.loadUnseenCrash() }
    if (crash != null) {
        CrashReportDialog(vm, crash!!, onDismiss = { vm.markCrashSeen() })
    }

    if (showMenu) MenuSheet(
        vm = vm,
        onPickFile = onPickFile,
        onPickBackground = onPickBackground,
        hasAudioPermission = audioPermissionGranted,
        onRequestAudioPermission = onRequestAudioPermission,
        onOpenAbout = onOpenAbout,
        onPlayLink = {},
        onDismiss = { showMenu = false }
    )
    if (showLyricsFull) LyricsSheet(vm, onDismiss = { showLyricsFull = false })
    if (showSleep) SleepTimerDialog(vm, onDismiss = { showSleep = false })
    songToAdd?.let { song ->
        AddToPlaylistDialog(vm, song, onDismiss = { songToAdd = null })
    }

    BottomSheetScaffold(
        scaffoldState = scaffoldState,
        // قوس پایینی اختصاصی خودمان را داریم؛ پیک پیش‌فرض صفر تا فقط با تپ باز شود
        sheetPeekHeight = 0.dp,
        sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        sheetContainerColor = pal.sheet,
        sheetDragHandle = null,
        sheetContent = {
            // دستگیره جمع‌کردن داخل شیت بازشده
            Row(
                Modifier.fillMaxWidth()
                    .clickable { scope.launch { scaffoldState.bottomSheetState.partialExpand() } }
                    .padding(top = 8.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.KeyboardDoubleArrowDown, null,
                    tint = dyn.accent, modifier = Modifier.size(28.dp)
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    // هر تب شمارندهٔ خودش را می‌گیرد تا ارتفاع شیت ثابت بماند؛
                    // هنگام جستجو/فیلتر، تعداد نمایش‌داده‌شده مهم‌تر است
                    when (libraryTab) {
                        TAB_PLAYLISTS -> "${stringResource(R.string.tab_playlists)} (${playlists.size})"
                        TAB_RECENT -> "${stringResource(R.string.tab_recent)} (${recent.size})"
                        TAB_ALBUMS -> "${stringResource(R.string.tab_albums)} (${albumGroups.size})"
                        TAB_ARTISTS -> "${stringResource(R.string.tab_artists)} (${artistGroups.size})"
                        else -> "${stringResource(R.string.playlist)} (${shownSongs.size})"
                    },
                    color = pal.ink, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                    modifier = Modifier.weight(1f)
                )
            }
            LibraryTabs(current = libraryTab, accent = dyn.accent, onSelect = { libraryTab = it })
            when (libraryTab) {
                TAB_PLAYLISTS -> PlaylistsTab(vm, onRequestNotificationPermission)
                TAB_RECENT -> RecentTab(vm, onRequestNotificationPermission)
                TAB_ALBUMS -> AlbumsTab(vm, onRequestNotificationPermission)
                TAB_ARTISTS -> ArtistsTab(vm, onRequestNotificationPermission)
                else -> {
            // نوار ابزار کتابخانه: جستجو / فقط علاقه‌مندی‌ها / مرتب‌سازی
            val sortOptions = listOf(
                LibrarySort.DEFAULT to stringResource(R.string.sort_default),
                LibrarySort.TITLE_AZ to stringResource(R.string.sort_title),
                LibrarySort.ARTIST_AZ to stringResource(R.string.sort_artist),
                LibrarySort.DURATION_DESC to stringResource(R.string.sort_longest),
                LibrarySort.DURATION_ASC to stringResource(R.string.sort_shortest)
            )
            var showSortMenu by remember { mutableStateOf(false) }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showSearch) {
                    OutlinedTextField(
                        searchQuery, { vm.setSearchQuery(it) },
                        placeholder = { Text(stringResource(R.string.search_hint), color = pal.sub, fontSize = 12.sp, maxLines = 1) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, color = pal.ink),
                        trailingIcon = {
                            IconButton(onClick = { vm.clearSearch(); showSearch = false }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Close, stringResource(R.string.close), tint = pal.sub, modifier = Modifier.size(17.dp))
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = dyn.accent,
                            unfocusedBorderColor = pal.line,
                            cursorColor = dyn.accent
                        )
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                IconButton(
                    onClick = { showSearch = !showSearch; if (!showSearch) vm.clearSearch() },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.Default.Search, stringResource(R.string.search_hint),
                        tint = if (showSearch || isFiltering) dyn.accent else pal.sub,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = { vm.toggleFavoritesOnly() }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        if (favoritesOnly) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        stringResource(R.string.favorites),
                        tint = if (favoritesOnly) dyn.accent else pal.sub,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Box {
                    IconButton(onClick = { showSortMenu = true }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Default.Sort, stringResource(R.string.sort),
                            tint = if (sortMode != LibrarySort.DEFAULT) dyn.accent else pal.sub,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                        sortOptions.forEach { (id, label) ->
                            DropdownMenuItem(
                                text = { Text(label, fontSize = 13.sp, color = if (sortMode == id) dyn.accent else pal.ink) },
                                onClick = { vm.setSortMode(id); showSortMenu = false }
                            )
                        }
                    }
                }
            }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                if (shownSongs.isEmpty()) {
                    item {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(stringResource(R.string.cover_fallback), color = pal.sub, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "${stringResource(R.string.playlist)} (0)",
                                color = pal.ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                // جستجو/فیلتر فعال و نتیجه‌ای نیست؟
                                when {
                                    isFiltering -> stringResource(R.string.no_results)
                                    audioPermissionGranted -> stringResource(R.string.scan_songs)
                                    else -> stringResource(R.string.allow_access)
                                },
                                color = pal.sub, fontSize = 13.sp
                            )
                        }
                    }
                }
                itemsIndexed(shownSongs, key = { _, s -> s.id }) { i, s ->
                    val active = state.current?.id == s.id
                    val d = if (active) state.durationMs else s.durationMs
                    Row(
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 3.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (active) pal.glass else androidx.compose.ui.graphics.Color.Transparent)
                            .combinedClickable(
                                onClick = {
                                    onRequestNotificationPermission()
                                    vm.playList(shownSongs, i)
                                },
                                onLongClick = { menuSong = s }
                            )
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ArtImage(
                            s, Modifier.size(44.dp),
                            RoundedCornerShape(12.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                s.title, color = pal.ink,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                fontSize = 14.5.sp, maxLines = 1
                            )
                            Text(
                                s.artist.takeIf { it.isNotBlank() && it != "Unknown Artist" && it != "Unknown" }
                                    ?: stringResource(R.string.unknown_artist),
                                color = pal.sub, fontSize = 12.sp, maxLines = 1
                            )
                        }
                        if (active && state.isPlaying) {
                            MiniBars(true, color = dyn.accent)
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(fmtTime(d), color = pal.sub, fontSize = 12.5.sp)
                        // نشانگر علاقه‌مندی: قلب کوچک کنار زمان برای آهنگ‌های لایک‌شده
                        if (s.id in liked) {
                            Icon(Icons.Default.Favorite, null, tint = dyn.accent, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(5.dp))
                        }
                        // منوی طولانی‌فشار: پخش بعدی / افزودن به صف / پلی‌لیست / لایک
                        DropdownMenu(expanded = menuSong == s, onDismissRequest = { menuSong = null }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.play_next), fontSize = 13.sp, color = pal.ink) },
                                leadingIcon = { Icon(Icons.Default.SkipNext, null, tint = pal.sub, modifier = Modifier.size(18.dp)) },
                                onClick = { vm.playNext(listOf(s)); menuSong = null }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.add_to_queue), fontSize = 13.sp, color = pal.ink) },
                                leadingIcon = { Icon(Icons.Default.Queue, null, tint = pal.sub, modifier = Modifier.size(18.dp)) },
                                onClick = { vm.addToQueue(listOf(s)); menuSong = null }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.add_to_playlist), fontSize = 13.sp, color = pal.ink) },
                                leadingIcon = { Icon(Icons.Default.PlaylistAdd, null, tint = pal.sub, modifier = Modifier.size(18.dp)) },
                                onClick = { songToAdd = s; menuSong = null }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(if (s.id in liked) R.string.unlike else R.string.like),
                                        fontSize = 13.sp, color = pal.ink
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        if (s.id in liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                        null, tint = pal.sub, modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = { vm.toggleLike(s.id); menuSong = null }
                            )
                        }
                        // افزودن همین آهنگ به پلی‌لیست، بدون رفتن به منو
                        IconButton(
                            onClick = { songToAdd = s },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                Icons.Default.PlaylistAdd,
                                contentDescription = stringResource(R.string.add_to_playlist),
                                tint = pal.sub,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
                item { LyricsPreviewCard(vm) { showLyricsFull = true } }
                item {
                    ControlsRow(
                        playing = state.isPlaying,
                        shuffle = state.shuffle,
                        repeatMode = state.repeatMode,
                        onShuffle = { vm.manager.toggleShuffle() },
                        onPrev = { vm.manager.prev() },
                        onToggle = { vm.manager.togglePlayPause() },
                        onNext = { vm.manager.next() },
                        onRepeat = { vm.manager.cycleRepeat() },
                        big = false,
                        accent = dyn.accent,
                        modifier = Modifier.padding(top = 6.dp, bottom = 28.dp)
                    )
                }
            }
                }
            }
        }
    ) {
        // بکگراند سینمایی همیشه زیر همه‌چیز است؛ کاور بلرشده + تک‌هاله
        Box(Modifier.fillMaxSize()) {
            PlayerBackground(accent = dyn, backgroundUri = bgUri, song = current)
            // ریسپانسیو: روی صفحه‌های پهن (تبلت) محتوا وسط‌چین با عرض محدود
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val wide = maxWidth > 600.dp
                // قطر دایره کاور: ۸۰٪ عرض صفحه (تبلت: ثابت ۳۶۰)
                val circleD = if (wide) 360.dp else (maxWidth * 0.80f).coerceIn(240.dp, 400.dp)
                Column(
                    Modifier
                        .then(if (wide) Modifier.width(560.dp).align(Alignment.TopCenter) else Modifier.fillMaxSize())
                        .verticalScroll(rememberScrollState())
                ) {
                    Spacer(Modifier.statusBarsPadding().height(8.dp))
                    // نوار بالا: منو + تایمر خواب
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = if (wide) 60.dp else 20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier
                                .size(44.dp)
                                .background(pal.card.copy(alpha = 0.92f), CircleShape)
                        ) { Icon(Icons.Default.Menu, null, tint = pal.ink) }
                        Spacer(Modifier.weight(1f))
                        // قلب علاقه‌مندی آهنگ فعلی (تا حالا فقط از ویجت ممکن بود)
                        IconButton(
                            onClick = { current?.let { vm.toggleLike(it.id) } },
                            enabled = current != null,
                            modifier = Modifier
                                .size(40.dp)
                                .background(pal.card.copy(alpha = 0.92f), CircleShape)
                        ) {
                            val likedNow = current != null && current.id in liked
                            Icon(
                                if (likedNow) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                stringResource(if (likedNow) R.string.unlike else R.string.like),
                                tint = if (likedNow) dyn.accent else pal.sub,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        SleepChip(vm, onClick = { showSleep = true })
                    }
                    Spacer(Modifier.height(16.dp))
                    // کاور دایره‌ای وسط‌چین با هاله نور نرم (نفس‌کشیدن موقع پخش)
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Box(contentAlignment = Alignment.Center) {
                            CoverHalo(
                                playing = state.isPlaying,
                                accent = dyn.accent,
                                diameter = circleD + 72.dp
                            )
                            ArtImage(
                                current,
                                Modifier.size(circleD).shadow(28.dp, CircleShape),
                                CircleShape
                            )
                        }
                    }
                    // عنوان و خواننده زیر دایره (وسط‌چین)
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            current?.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.app_name),
                            color = pal.ink, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp,
                            letterSpacing = 0.2.sp, maxLines = 1, textAlign = TextAlign.Center,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            current?.artist?.takeIf { it.isNotBlank() } ?: "—",
                            color = pal.sub, fontSize = 13.sp, letterSpacing = 0.4.sp,
                            maxLines = 1, textAlign = TextAlign.Center,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth()
                        )
                    }
                    // نوار پیشرفت لبخندی + زمان — موقعیت این‌جا ایزوله خوانده می‌شود
                    ProgressAndTime(
                        vm = vm,
                        durationMs = state.durationMs,
                        accent = dyn.accent,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                    Spacer(Modifier.height(6.dp))
                    // دکمه‌ها + هاله بسیار ملایم پشتشان
                    Box(
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        ControlsRow(
                            playing = state.isPlaying,
                            shuffle = state.shuffle,
                            repeatMode = state.repeatMode,
                            onShuffle = { vm.manager.toggleShuffle() },
                            onPrev = { vm.manager.prev() },
                            onToggle = { vm.manager.togglePlayPause() },
                            onNext = { vm.manager.next() },
                            onRepeat = { vm.manager.cycleRepeat() },
                            big = true,
                            accent = dyn.accent
                        )
                    }
                    if (songs.isEmpty()) {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                stringResource(
                                    if (audioPermissionGranted) R.string.no_music
                                    else R.string.allow_access
                                ),
                                color = pal.sub,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(10.dp))
                            if (audioPermissionGranted) {
                                Button(
                                    onClick = { vm.scanDeviceSongs() },
                                    enabled = !isScanning,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = pal.ink,
                                        contentColor = pal.bg
                                    )
                                ) {
                                    Text(stringResource(if (isScanning) R.string.scanning else R.string.scan_songs))
                                }
                            } else {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Button(
                                        onClick = onRequestAudioPermission,
                                        modifier = Modifier.weight(1f),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = pal.ink,
                                            contentColor = pal.bg
                                        )
                                    ) { Text(stringResource(R.string.allow)) }
                                    OutlinedButton(
                                        onClick = onOpenAppSettings,
                                        modifier = Modifier.weight(1f)
                                    ) { Text(stringResource(R.string.open_settings)) }
                                }
                            }
                        }
                    }
                    // فضای دسته پایینی (اینست نوار ناوبری هم رزرو می‌شود)
                    Spacer(Modifier.height(84.dp).navigationBarsPadding())
                }
                // دسته پایینی با لیبل قابل‌کشف — تپ لیست را بالا می‌آورد
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding(),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    BottomArcHandle(
                        onClick = { scope.launch { scaffoldState.bottomSheetState.expand() } },
                        container = pal.sheet,
                        contentColor = dyn.accent,
                        label = "${stringResource(R.string.playlist)} • ${songs.size}"
                    )
                }
            }
        }
    }
}
