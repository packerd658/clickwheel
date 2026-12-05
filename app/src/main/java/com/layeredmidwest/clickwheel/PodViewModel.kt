package com.layeredmidwest.clickwheel

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.os.BatteryManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Source { LOCAL, YT }

data class MenuItem(val label: String, val chevron: Boolean = true, val onSelect: () -> Unit = {})

sealed interface Page { val title: String }
class MenuPage(override val title: String, val items: () -> List<MenuItem>) : Page
object NowPlayingPage : Page { override val title = "Now Playing" }

data class NowPlaying(
    val source: Source,
    val title: String,
    val artist: String,
    val album: String,
    val artUri: Uri? = null,
    val artBytes: ByteArray? = null,
    val artBitmap: Bitmap? = null,
    val durationMs: Long,
    val positionMs: Long,
    val playing: Boolean,
    val index: Int,
    val count: Int,
)

class PodViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("clickwheel", 0)
    private val audio = app.getSystemService(AudioManager::class.java)
    val yt = YtRemote(app)

    var darkTheme by mutableStateOf(prefs.getBoolean("dark", false))
        private set
    var library by mutableStateOf(Library.EMPTY)
        private set
    var libraryLoaded by mutableStateOf(false)
        private set
    var ytAccess by mutableStateOf(false)
        private set
    var nowPlaying by mutableStateOf<NowPlaying?>(null)
        private set
    var ytQueue by mutableStateOf<List<YtQueueItem>>(emptyList())
        private set
    var ytActiveId by mutableStateOf(-1L)
        private set
    var volume by mutableStateOf(0f)
        private set
    var volumeVisibleUntil by mutableStateOf(0L)
        private set
    var battery by mutableStateOf(100)
        private set
    var charging by mutableStateOf(false)
        private set
    private val batteryManager = app.getSystemService(BatteryManager::class.java)

    /** Navigation stack: each entry is a page and its selected row. */
    val stack = mutableStateListOf<Pair<Page, Int>>()

    private var activeSource = Source.LOCAL
    private var local: MediaController? = null
    private val controllerFuture: ListenableFuture<MediaController>

    init {
        stack.add(mainMenu() to 0)
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(app, token).buildAsync()
        controllerFuture.addListener({
            local = try { controllerFuture.get() } catch (e: Exception) { null }
        }, ContextCompat.getMainExecutor(app))
        refreshYtAccess()
        viewModelScope.launch {
            while (true) { tick(); delay(500) }
        }
    }

    // ---------------- Menus ----------------

    private fun mainMenu() = MenuPage("ClickWheel") {
        listOf(
            MenuItem("Music") { push(musicMenu()) },
            MenuItem("YouTube Music") { push(ytMenu()) },
            MenuItem("Shuffle Songs", chevron = false) { shuffleAll() },
            MenuItem("Now Playing") { push(NowPlayingPage) },
            MenuItem("Apps") { push(appsMenu()) },
            MenuItem("Settings") { push(settingsMenu()) },
        )
    }

    private fun musicMenu() = MenuPage("Music") {
        if (library.songs.isEmpty()) listOf(
            MenuItem(if (libraryLoaded) "No music found" else "Loading…", chevron = false),
            MenuItem("Rescan Library", chevron = false) { reloadLibrary() },
        ) else listOf(
            MenuItem("Artists") { push(artistsMenu()) },
            MenuItem("Albums") { push(albumsMenu("Albums", library.albums)) },
            MenuItem("Songs") { push(songsMenu("Songs", library.songs)) },
        )
    }

    private fun artistsMenu() = MenuPage("Artists") {
        library.artists.map { artist ->
            MenuItem(artist) {
                val albums = library.albumsBy(artist)
                push(MenuPage(artist) {
                    listOf(MenuItem("All Songs") { push(songsMenu(artist, library.songsBy(artist))) }) +
                        albums.map { a -> MenuItem(a.title) { push(songsMenu(a.title, a.songs.filter { it.artist == artist })) } }
                })
            }
        }
    }

    private fun albumsMenu(title: String, albums: List<Album>) = MenuPage(title) {
        albums.map { a -> MenuItem(a.title) { push(songsMenu(a.title, a.songs)) } }
    }

    private fun songsMenu(title: String, songs: List<Song>) = MenuPage(title) {
        songs.mapIndexed { i, s -> MenuItem(s.title, chevron = false) { playLocal(songs, i) } }
    }

    private fun ytMenu() = MenuPage("YouTube Music") {
        when {
            !yt.isInstalled() -> listOf(MenuItem("YouTube Music not installed", chevron = false))
            !ytAccess -> listOf(
                MenuItem("Allow Notification Access", chevron = false) { openNotificationAccess() },
                MenuItem("Open YouTube Music", chevron = false) { openYtMusic() },
            )
            else -> listOf(
                MenuItem("Now Playing") { activeSource = Source.YT; push(NowPlayingPage) },
                MenuItem("Up Next") { push(ytQueueMenu()) },
                MenuItem("Play / Pause", chevron = false) { activeSource = Source.YT; yt.playPause() },
                MenuItem("Open YouTube Music", chevron = false) { openYtMusic() },
            )
        }
    }

    private fun ytQueueMenu() = MenuPage("Up Next") {
        val q = ytQueue
        if (q.isEmpty()) listOf(MenuItem("Nothing queued — start music in YT Music", chevron = false))
        else q.map { item ->
            val mark = if (item.id == ytActiveId) "♪ " else ""
            MenuItem(mark + item.title, chevron = false) {
                activeSource = Source.YT
                yt.playQueueItem(item.id)
                push(NowPlayingPage)
            }
        }
    }

    private data class AppEntry(val label: String, val pkg: String, val activity: String)

    private fun loadApps(): List<AppEntry> {
        val app = getApplication<Application>()
        val pm = app.packageManager
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(query, 0)
            .filter { it.activityInfo.packageName != app.packageName }
            .map { AppEntry(it.loadLabel(pm).toString(), it.activityInfo.packageName, it.activityInfo.name) }
            .distinctBy { it.pkg + "/" + it.activity }
            .sortedBy { it.label.lowercase() }
    }

    private fun appsMenu(): MenuPage {
        val apps = loadApps()
        return MenuPage("Apps") {
            apps.map { a -> MenuItem(a.label, chevron = false) { launchApp(a.pkg, a.activity) } }
        }
    }

    private fun launchApp(pkg: String, activity: String) {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(pkg, activity)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try { getApplication<Application>().startActivity(intent) } catch (_: Exception) { }
    }

    /** Home button pressed while ClickWheel is the home screen: back to the main menu. */
    fun goHome() {
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        stack[0] = stack[0].first to 0
    }

    private fun openPhoneSettings() {
        getApplication<Application>().startActivity(
            Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    private fun settingsMenu() = MenuPage("Settings") {
        listOf(
            MenuItem("Theme: " + if (darkTheme) "Black" else "Silver", chevron = false) { toggleTheme() },
            MenuItem("Rescan Library", chevron = false) { reloadLibrary() },
            MenuItem("Phone Settings", chevron = false) { openPhoneSettings() },
            MenuItem("Notification Access", chevron = false) { openNotificationAccess() },
            MenuItem("Songs: ${library.songs.size}", chevron = false),
            MenuItem("Version 0.2.0", chevron = false),
        )
    }

    // ---------------- Navigation + wheel ----------------

    val top: Pair<Page, Int> get() = stack.last()

    private fun push(page: Page) { stack.add(page to 0) }

    fun menu() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }

    fun scroll(delta: Int) {
        val (page, sel) = top
        when (page) {
            is NowPlayingPage -> changeVolume(delta)
            is MenuPage -> {
                val n = page.items().size
                if (n == 0) return
                val newSel = (sel + delta).coerceIn(0, n - 1)
                if (newSel != sel) stack[stack.lastIndex] = page to newSel
            }
        }
    }

    /** True if the scroll actually moved (used for the haptic tick). */
    fun canScroll(delta: Int): Boolean {
        val (page, sel) = top
        return when (page) {
            is NowPlayingPage -> true
            is MenuPage -> (sel + delta) in 0 until page.items().size
        }
    }

    fun select() {
        val (page, sel) = top
        if (page is MenuPage) page.items().getOrNull(sel)?.onSelect?.invoke()
    }

    fun playPause() {
        if (activeSource == Source.YT) yt.playPause()
        else local?.let { if (it.isPlaying) it.pause() else if (it.mediaItemCount > 0) it.play() }
    }

    fun next() {
        if (activeSource == Source.YT) yt.next() else local?.seekToNextMediaItem()
    }

    fun previous() {
        if (activeSource == Source.YT) yt.previous()
        else local?.let { if (it.currentPosition > 3000) it.seekTo(0) else it.seekToPreviousMediaItem() }
    }

    private fun changeVolume(delta: Int) {
        audio.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            if (delta > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
            0,
        )
        readVolume()
        volumeVisibleUntil = SystemClock.elapsedRealtime() + 1800
    }

    private fun readVolume() {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat()
    }

    // ---------------- Playback ----------------

    private fun playLocal(songs: List<Song>, start: Int) {
        val c = local ?: return
        val items = songs.map { s ->
            MediaItem.Builder()
                .setMediaId(s.id.toString())
                .setUri(s.uri)
                .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(s.uri).build())
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(s.title)
                        .setArtist(s.artist)
                        .setAlbumTitle(s.album)
                        .setArtworkUri(s.artUri)
                        .build()
                )
                .build()
        }
        activeSource = Source.LOCAL
        c.setMediaItems(items, start, 0L)
        c.prepare()
        c.play()
        push(NowPlayingPage)
    }

    private fun shuffleAll() {
        if (library.songs.isEmpty()) { push(musicMenu()); return }
        playLocal(library.songs.shuffled(), 0)
    }

    private fun tick() {
        readVolume()
        battery = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
        charging = batteryManager.isCharging
        val c = local
        val yts = if (ytAccess) yt.snapshot() else null
        ytQueue = yts?.queue.orEmpty()
        ytActiveId = yts?.activeQueueId ?: -1L

        // Follow whichever source is actually playing
        if (c?.isPlaying == true) activeSource = Source.LOCAL
        else if (yts?.playing == true) activeSource = Source.YT

        nowPlaying = when {
            activeSource == Source.YT && yts != null -> NowPlaying(
                source = Source.YT,
                title = yts.title, artist = yts.artist, album = yts.album,
                artBitmap = yts.art,
                durationMs = yts.durationMs, positionMs = yts.positionMs,
                playing = yts.playing,
                index = yts.queue.indexOfFirst { it.id == yts.activeQueueId }.let { if (it < 0) 0 else it + 1 },
                count = yts.queue.size,
            )
            c != null && c.mediaItemCount > 0 -> {
                val md = c.mediaMetadata
                NowPlaying(
                    source = Source.LOCAL,
                    title = md.title?.toString() ?: "",
                    artist = md.artist?.toString() ?: "",
                    album = md.albumTitle?.toString() ?: "",
                    artUri = md.artworkUri,
                    artBytes = md.artworkData,
                    durationMs = c.duration.coerceAtLeast(0L),
                    positionMs = c.currentPosition.coerceAtLeast(0L),
                    playing = c.isPlaying,
                    index = c.currentMediaItemIndex + 1,
                    count = c.mediaItemCount,
                )
            }
            else -> null
        }
    }

    // ---------------- Library / settings ----------------

    fun reloadLibrary() {
        viewModelScope.launch {
            val lib = withContext(Dispatchers.IO) {
                try { Library.load(getApplication()) } catch (e: Exception) { Library.EMPTY }
            }
            library = lib
            libraryLoaded = true
        }
    }

    fun refreshYtAccess() { ytAccess = yt.hasAccess() }

    private fun toggleTheme() {
        darkTheme = !darkTheme
        prefs.edit().putBoolean("dark", darkTheme).apply()
    }

    private fun openNotificationAccess() {
        getApplication<Application>().startActivity(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    private fun openYtMusic() {
        val app = getApplication<Application>()
        app.packageManager.getLaunchIntentForPackage(YtRemote.YT_MUSIC)?.let {
            app.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    override fun onCleared() {
        MediaController.releaseFuture(controllerFuture)
    }
}
