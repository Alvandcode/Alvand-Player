package com.alvand.player

import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alvand.player.audio.AudioSettings
import com.alvand.player.data.AccentThemeMode
import com.alvand.player.data.AlbumGroup
import com.alvand.player.data.ArtistGroup
import com.alvand.player.data.CrashInfo
import com.alvand.player.data.CrashLog
import com.alvand.player.data.LibraryFilter
import com.alvand.player.data.LibrarySort
import com.alvand.player.data.PlaylistRepository
import com.alvand.player.data.Song
import com.alvand.player.data.SongRepository
import com.alvand.player.data.SettingsRepo
import com.alvand.player.data.local.PlayHistoryEntity
import com.alvand.player.data.local.PlaylistEntity
import com.alvand.player.data.local.PlaylistSongEntity
import com.alvand.player.lyrics.LyricsManager
import com.alvand.player.lyrics.LyricsResult
import com.alvand.player.player.MusicPlayerManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** ویومدل اصلی اپ — وابستگی‌ها با Hilt تزریق می‌شوند */
@HiltViewModel
class AppViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    val manager: MusicPlayerManager,
    private val repo: SongRepository,
    private val settings: SettingsRepo,
    private val playlists: PlaylistRepository
) : ViewModel() {

    val playerState = manager.ui
    /** موقعیت پخش جدا از وضعیت درشت — فقط نوار پیشرفت/زمان/لیریک می‌خوانند (بدون ری‌کمپوز کل صفحه) */
    val positionMs: StateFlow<Long> = manager.positionMs
    val eqSettings = manager.eqManager.settings

    /** حالت تم (۰=سیستم، ۱=روشن، ۲=تیره) و بکگراند دلخواه */
    val themeMode: StateFlow<Int> =
        settings.themeMode.stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    /** تم رنگی (۰=مینیمال، ۱=سلطنتی، ۲=غروب، ۳=اقیانوس) */
    val accentTheme: StateFlow<Int> =
        settings.accentTheme.stateIn(viewModelScope, SharingStarted.Eagerly, AccentThemeMode.MONO)
    val backgroundUri: StateFlow<String?> =
        settings.backgroundUri.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    /** null = هنوز از DataStore لود نشده — تا تعیین شدن صفحه اول اشتباه ساخته نمی‌شود */
    val onboardingSeen: StateFlow<Boolean?> =
        settings.onboardingSeen.map { it as Boolean? }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val _onlineLyricsEnabled = MutableStateFlow(false)
    val onlineLyricsEnabled: StateFlow<Boolean> = _onlineLyricsEnabled
    private val onlineLyricsEdited = AtomicBoolean(false)
    private val onlineLyricsReady = CompletableDeferred<Boolean>()
    private val onlineLyricsSource: Flow<Boolean> = flow {
        onlineLyricsReady.await()
        emitAll(_onlineLyricsEnabled)
    }

    fun setThemeMode(mode: Int) {
        viewModelScope.launch { settings.setThemeMode(mode) }
    }

    fun setAccentTheme(id: Int) {
        viewModelScope.launch { settings.setAccentTheme(id) }
    }

    fun setOnboardingSeen() {
        viewModelScope.launch { settings.setOnboardingSeen(true) }
    }

    fun setOnlineLyricsEnabled(enabled: Boolean) {
        onlineLyricsEdited.set(true)
        _onlineLyricsEnabled.value = enabled
        viewModelScope.launch { settings.setOnlineLyricsEnabled(enabled) }
    }

    fun setBackground(uriString: String?) {
        viewModelScope.launch { settings.setBackground(uriString) }
    }

    // ایونت ناوبری lifecycle-aware (جایگزین navTarget استاتیک MainActivity که لیک می‌داد)
    private val _navEvents = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val navEvents: SharedFlow<String> = _navEvents.asSharedFlow()
    fun navigateTo(route: String) { _navEvents.tryEmit(route) }

    // دمو فقط وقتی نشان داده می‌شود که واقعاً هیچ آهنگی نیست (نه قاطی لوکال)
    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    val songs: StateFlow<List<Song>> = _songs
    private var hasScannedOnce = false

    private val _lyrics = MutableStateFlow(LyricsResult(emptyList(), "", "none"))
    val lyrics: StateFlow<LyricsResult> = _lyrics
    private val _lyricsLoading = MutableStateFlow(false)
    val lyricsLoading: StateFlow<Boolean> = _lyricsLoading
    private val lyricsGen = AtomicLong(0)

    /** علاقه‌مندی پایدار (DataStore) — بین اجراها می‌ماند */
    val liked: StateFlow<Set<Long>> =
        settings.likedIds.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    fun toggleLike(id: Long) {
        viewModelScope.launch { settings.toggleLike(id) }
    }

    fun isLiked(id: Long): Boolean = id in liked.value

    // ---- جستجو / سورت / فیلتر علاقه‌مندی‌ها ----
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    val sortMode: StateFlow<Int> =
        settings.librarySort.stateIn(viewModelScope, SharingStarted.Eagerly, LibrarySort.DEFAULT)

    private val _favoritesOnly = MutableStateFlow(false)
    val favoritesOnly: StateFlow<Boolean> = _favoritesOnly

    fun setSearchQuery(q: String) { _searchQuery.value = q }
    fun clearSearch() { _searchQuery.value = "" }
    fun setSortMode(mode: Int) {
        viewModelScope.launch { settings.setLibrarySort(mode) }
    }
    fun toggleFavoritesOnly() { _favoritesOnly.value = !_favoritesOnly.value }

    /** لیست نهایی برای UI: فیلتر + سرچ + سورت (خالص و تست‌پذیر) */
    val filteredSongs: StateFlow<List<Song>> = combine(
        _songs, _searchQuery, sortMode, liked, _favoritesOnly
    ) { songs, query, sort, likeSet, favOnly ->
        LibraryFilter.filterAndSort(songs, query, sort, likeSet, favOnly)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // ---- v1.5.0: پلی‌لیست‌ها + تاریخچه + گروه‌بندی ----
    val playlistList: StateFlow<List<PlaylistEntity>> =
        playlists.observePlaylists().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val recentHistory: StateFlow<List<PlayHistoryEntity>> =
        playlists.observeRecent(50).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _selectedPlaylistId = MutableStateFlow<Long?>(null)
    val selectedPlaylistId: StateFlow<Long?> = _selectedPlaylistId

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val selectedPlaylistSongs: StateFlow<List<PlaylistSongEntity>> =
        _selectedPlaylistId.flatMapLatest { pid ->
            if (pid == null) kotlinx.coroutines.flow.flowOf(emptyList())
            else playlists.observePlaylistSongs(pid)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun selectPlaylist(id: Long?) { _selectedPlaylistId.value = id }

    suspend fun createPlaylist(name: String): Long = playlists.createPlaylist(name)
    fun createPlaylistAsync(name: String, onDone: (Long?) -> Unit = {}) {
        viewModelScope.launch {
            onDone(runCatching { playlists.createPlaylist(name) }.getOrNull())
        }
    }
    fun deletePlaylist(id: Long) {
        viewModelScope.launch {
            runCatching { playlists.deletePlaylist(id) }
            if (_selectedPlaylistId.value == id) _selectedPlaylistId.value = null
        }
    }
    fun renamePlaylist(id: Long, name: String) {
        viewModelScope.launch { runCatching { playlists.renamePlaylist(id, name) } }
    }
    fun addToPlaylist(pid: Long, song: Song, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch { onDone(runCatching { playlists.addToPlaylist(pid, song) }.getOrDefault(false)) }
    }
    fun removeFromPlaylist(pid: Long, songId: Long) {
        viewModelScope.launch { runCatching { playlists.removeFromPlaylist(pid, songId) } }
    }
    fun playPlaylistSongs(pid: Long, startIndex: Int = 0, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val entities = runCatching {
                playlists.observePlaylistSongs(pid).first()
            }.getOrNull() ?: emptyList()
            val songsToPlay = entities.map { playlists.entityToSong(it) }
            val index = startIndex.coerceIn(0, (songsToPlay.size - 1).coerceAtLeast(0))
            if (songsToPlay.isNotEmpty() && startIndex in songsToPlay.indices) {
                manager.setQueue(songsToPlay, index, true)
                onDone(true)
            } else {
                onDone(false)
            }
        }
    }

    /** جابه‌جایی یک آهنگ در پلی‌لیست (بالا/پایین) */
    fun movePlaylistSong(pid: Long, fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            runCatching { playlists.movePlaylistSong(pid, fromIndex, toIndex) }
        }
    }

    /**
     * پخش یک آهنگ از تاریخچه. تاریخچه فقط شناسه/عنوان/خواننده نگه می‌دارد، پس
     * آهنگ باید در کتابخانهٔ فعلی پیدا شود؛ اگر فایلش پاک شده بی‌صدا رد می‌شود.
     */
    fun playHistorySong(songId: Long): Boolean {
        val song = _songs.value.firstOrNull { it.id == songId } ?: return false
        manager.setQueue(listOf(song), 0, true)
        return true
    }
    fun clearHistory() {
        viewModelScope.launch { runCatching { playlists.clearHistory() } }
    }

    /** گروه‌بندی زنده برای تب‌های آلبوم/خواننده */
    val albumGroups: StateFlow<List<AlbumGroup>> = _songs.map { LibraryFilter.groupByAlbum(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val artistGroups: StateFlow<List<ArtistGroup>> = _songs.map { LibraryFilter.groupByArtist(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** بارگذاری (مجدد) آهنگ‌های دستگاه — بعد از دادن دسترسی صدا زده می‌شود */
    fun reloadLocalSongs() = scanDeviceSongs(announce = false)

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning

    /** نتیجه آخرین اسکن دستی: تعداد آهنگ‌های جدید (null = اسکنی انجام نشده/مصرف شده) */
    private val _lastScanAdded = MutableStateFlow<Int?>(null)
    val lastScanAdded: StateFlow<Int?> = _lastScanAdded
    fun consumeScanMessage() { _lastScanAdded.value = null }

    private val _audioPermissionGranted = MutableStateFlow(hasAudioPermission())
    val audioPermissionGranted: StateFlow<Boolean> = _audioPermissionGranted

    fun hasAudioPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= 33) {
            ContextCompat.checkSelfPermission(appContext, android.Manifest.permission.READ_MEDIA_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(appContext, android.Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun syncAudioPermission() {
        val granted = hasAudioPermission()
        val changed = _audioPermissionGranted.value != granted
        _audioPermissionGranted.value = granted
        if (changed && granted) reloadLocalSongs()
    }

    fun onAudioPermissionResult(granted: Boolean) {
        _audioPermissionGranted.value = granted
        if (granted) reloadLocalSongs()
    }

    /**
     * اسکن آهنگ‌های گوشی از MediaStore و ادغام با پلی‌لیست.
     * آهنگ‌های قبلی (لینک/فایل دستی) حفظ می‌شوند؛ فقط لوکال‌ها به‌روز می‌شوند.
     */
    fun scanDeviceSongs(announce: Boolean = true) {
        if (!hasAudioPermission()) {
            _audioPermissionGranted.value = false
            return
        }
        if (_isScanning.value) return
        viewModelScope.launch {
            _isScanning.value = true
            try {
                val local = try {
                    repo.loadLocalSongs()
                } catch (e: SecurityException) {
                    _audioPermissionGranted.value = false
                    Log.w("VM", "scan: permission denied", e)
                    return@launch
                }
                _audioPermissionGranted.value = true
                val prev = _songs.value
                val remote = prev.filter { it.isRemote }
                val manualLocal = prev.filter { !it.isRemote && it.id < 0 }
                val knownLocalIds = prev.filter { !it.isRemote && it.id >= 0 }.map { it.id }.toSet()
                val added = local.count { it.id !in knownLocalIds }
                val merged = local + manualLocal + remote
                _songs.value = merged.ifEmpty {
                    // فقط وقتی واقعاً خالی است دمو بده (نه قاطی لوکال)
                    if (!hasScannedOnce) repo.demoPlaylist() else emptyList()
                }
                hasScannedOnce = true
                if (announce) _lastScanAdded.value = added
            } catch (e: Exception) {
                Log.w("VM", "scan failed", e)
            } finally {
                _isScanning.value = false
            }
        }
    }

    // دیده‌بان MediaStore: اگر وقتی اپ باز است آهنگ جدیدی به گوشی اضافه/حذف شود،
    // بعد از ۲٫۵ ثانیه سکون، پلی‌لیست خودکار به‌روز می‌شود (بدون پیام مزاحم).
    private var autoScanJob: Job? = null
    private val mediaObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = scheduleAutoScan()
        override fun onChange(selfChange: Boolean, uri: Uri?) = scheduleAutoScan()
    }

    private fun scheduleAutoScan() {
        autoScanJob?.cancel()
        autoScanJob = viewModelScope.launch {
            delay(2500)
            scanDeviceSongs(announce = false)
        }
    }

    // URI درست برای observer: همان کالکشنی که کوئری می‌زنیم (VOLUME_EXTERNAL در A29+)
    private fun observedUri(): Uri {
        return if (Build.VERSION.SDK_INT >= 29) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
    }

    init {
        scanDeviceSongs(announce = false)
        runCatching {
            appContext.contentResolver.registerContentObserver(
                observedUri(),
                true,
                mediaObserver
            )
        }
        viewModelScope.launch {
            val persisted = runCatching { settings.onlineLyricsEnabled.first() }.getOrDefault(false)
            if (!onlineLyricsEdited.get()) _onlineLyricsEnabled.value = persisted
            onlineLyricsReady.complete(_onlineLyricsEnabled.value)
        }
        var lastHistorySong: Song? = null
        viewModelScope.launch {
            combine(
                playerState.map { it.current }.distinctUntilChanged(),
                onlineLyricsSource
            ) { song, onlineEnabled -> song to onlineEnabled }
                .collectLatest { (song, onlineEnabled) ->
                    _onlineLyricsEnabled.value = onlineEnabled
                    if (song == null) {
                        lyricsGen.incrementAndGet()
                        lastHistorySong = null
                        _lyrics.value = LyricsResult(emptyList(), "", "none")
                        _lyricsLoading.value = false
                        return@collectLatest
                    }
                    if (song != lastHistorySong) {
                        lastHistorySong = song
                        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                            runCatching { playlists.recordPlay(song) }
                        }
                    }
                    val gen = lyricsGen.incrementAndGet()
                    _lyricsLoading.value = true
                    var res = LyricsManager.loadLocal(song, appContext)
                    if (LyricsManager.shouldFetchOnline(
                            hasLocalLyrics = res.lines.isNotEmpty(),
                            onlineEnabled = onlineEnabled
                        )
                    ) {
                        val durSec = (song.durationMs / 1000).takeIf { it > 0 } ?: 0L
                        res = LyricsManager.fetchOnline(song.artist, song.title, durSec)
                        if (lyricsGen.get() == gen && res.lines.isNotEmpty() && res.plainText.isNotBlank()) {
                            runCatching { LyricsManager.cacheOnline(song, appContext, res.plainText) }
                        }
                    }
                    if (lyricsGen.get() == gen) {
                        _lyrics.value = res
                        _lyricsLoading.value = false
                    }
                }
        }
    }

    fun playList(list: List<Song>, index: Int) = manager.setQueue(list.ifEmpty { _songs.value }, index)

    /** پخش بلافاصله بعد از آهنگ فعلی */
    fun playNext(songs: List<Song>) = manager.addSongsToQueue(songs, playNext = true)

    /** افزودن به انتهای صف */
    fun addToQueue(songs: List<Song>) = manager.addSongsToQueue(songs, playNext = false)

    fun playDirectLink(url: String): Boolean {
        val ok = manager.playDirectLink(url)
        if (ok != null) {
            // تکراری اضافه نکن
            if (_songs.value.none { it.id == ok.id }) {
                _songs.value = listOf(ok) + _songs.value
            }
            return true
        }
        return false
    }

    fun playUri(uri: Uri, name: String) {
        val s = Song(Song.localFileId(uri), name, "Local file", uri = uri)
        if (_songs.value.none { it.id == s.id }) {
            _songs.value = listOf(s) + _songs.value
        }
        manager.setQueue(listOf(s))
    }

    fun refreshLyricsOnline() {
        val c = playerState.value.current ?: return
        viewModelScope.launch {
            val gen = lyricsGen.incrementAndGet()
            _lyricsLoading.value = true
            val durSec = (c.durationMs / 1000).takeIf { it > 0 } ?: 0L
            val res = LyricsManager.fetchOnline(c.artist, c.title, durSec)
            if (res.lines.isNotEmpty() && res.plainText.isNotBlank()) {
                runCatching { LyricsManager.cacheOnline(c, appContext, res.plainText) }
            }
            if (lyricsGen.get() == gen) {
                if (res.lines.isNotEmpty()) _lyrics.value = res
                _lyricsLoading.value = false
            }
        }
    }

    fun saveLyricsManual(raw: String) {
        val c = playerState.value.current ?: return
        viewModelScope.launch {
            LyricsManager.saveManual(c, appContext, raw)
            val lines = LyricsManager.parseLrc(
                if (raw.contains("[")) raw else raw.lineSequence().filter { it.isNotBlank() }
                    .mapIndexed { i, t ->
                        val totalSec = i * 4L
                        "[%02d:%02d.00]$t".format(totalSec / 60, totalSec % 60)
                    }
                    .joinToString("\n")
            )
            _lyrics.value = LyricsResult(lines, raw, "manual")
        }
    }

    fun updateAudio(s: AudioSettings) = manager.applyAudio(s)

    // ---- v1.6.3: گزارش کرش داخل اپ ----
    private val _crash = MutableStateFlow<CrashInfo?>(null)
    val crashReport: StateFlow<CrashInfo?> = _crash

    /** فقط کرشِ دیده‌نشده (برای دیالوگ شروع) */
    fun loadUnseenCrash() {
        _crash.value = runCatching { CrashLog.unseenCrash(appContext) }.getOrNull()
    }

    fun loadLastCrash() {
        _crash.value = runCatching { CrashLog.lastCrash(appContext) }.getOrNull()
    }

    fun markCrashSeen() {
        runCatching { CrashLog.markSeen(appContext) }
        _crash.value = null
    }

    fun clearCrashReport() {
        runCatching { CrashLog.clear(appContext) }
        _crash.value = null
    }

    override fun onCleared() {
        runCatching { appContext.contentResolver.unregisterContentObserver(mediaObserver) }
        autoScanJob?.cancel()
        // NOTE: manager.release() اینجا صدا زده نمی‌شود چون @Singleton تا آخر عمر اپ زنده است؛
        // بستن آن در onCleared ویومدل (که با چرخش هم می‌میرد) صف/سرویس را می‌پراند.
        super.onCleared()
    }
}
