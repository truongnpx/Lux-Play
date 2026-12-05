package app.ilux.luxplay.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import app.ilux.luxplay.MainActivity
import app.ilux.luxplay.data.ArchiveSource
import app.ilux.luxplay.data.AudiusSource
import app.ilux.luxplay.data.LocalSource
import app.ilux.luxplay.data.RadioSource
import app.ilux.luxplay.data.ServerSource
import app.ilux.luxplay.data.Store
import app.ilux.luxplay.data.Track
import app.ilux.luxplay.data.VietMix
import app.ilux.luxplay.data.searchAll
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/** Phát nhạc nền (kể cả tắt màn hình) và cung cấp cây thư viện cho Android Auto. */
class PlaybackService : MediaLibraryService() {
    private lateinit var player: ExoPlayer
    private var session: MediaLibrarySession? = null
    private val effects = AudioEffects()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val cache = ConcurrentHashMap<String, Track>()
    private val searches = ConcurrentHashMap<String, List<Track>>()

    override fun onCreate() {
        super.onCreate()
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                effects.attach(audioSessionId)
                applySound()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                mediaItem?.toTrack()?.let { Store.recordPlay(it) }
                applySound()
            }
        })
        effects.attach(player.audioSessionId)

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        session = MediaLibrarySession.Builder(this, player, Callback()).setSessionActivity(open).build()

        scope.launch { Store.settings.map { it.soundMode }.collectLatest { applySound() } }
        scope.launch {
            Store.sleepAt.collectLatest { at ->
                if (at > 0) {
                    delay((at - System.currentTimeMillis()).coerceAtLeast(0))
                    player.pause()
                    Store.sleepAt.value = 0
                }
            }
        }
    }

    private fun applySound() {
        val t = player.currentMediaItem?.toTrack()
        effects.apply(effects.resolve(Store.settings.value.soundMode, t?.genre.orEmpty(), t?.title.orEmpty()))
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        effects.release()
        session?.release()
        player.release()
        session = null
        super.onDestroy()
    }

    private fun remember(list: List<Track>): List<MediaItem> {
        val items = list.filterNot { it.external }
        items.forEach { cache[it.id] = it }
        return items.map { it.toMediaItem() }
    }

    private suspend fun children(parent: String): List<MediaItem> {
        val lib = Store.library.value
        return when {
            parent == "root" -> listOf(
                folder("fav", "Yêu thích"), folder("charts", "Bảng xếp hạng"),
                folder("viet", "Nhạc Việt"), folder("radio", "Radio Việt Nam"), folder("mine", "Thư viện"),
            )
            parent == "viet" -> VietMix.entries.map { folder(it.id, it.label) }
            parent.startsWith("vn-") ->
                remember(VietMix.entries.firstOrNull { it.id == parent }?.let { AudiusSource.mix(it.queries) }.orEmpty())
            parent == "charts" -> listOf(
                folder("top", "Top của tôi"), folder("audius", "Audius thịnh hành tuần"),
                folder("archive", "Internet Archive tuần"),
            )
            parent == "mine" -> listOf(folder("recent", "Nghe gần đây"), folder("local", "Nhạc trong máy")) +
                (if (ServerSource.configured) listOf(folder("server", "Máy chủ riêng")) else emptyList()) +
                lib.playlists.keys.map { folder("pl:$it", it) }
            parent == "fav" -> remember(lib.favorites)
            parent == "top" -> remember(lib.myTop)
            parent == "recent" -> remember(lib.recent)
            parent == "audius" -> remember(AudiusSource.trending("week"))
            parent == "archive" -> remember(ArchiveSource.top("week"))
            parent == "radio" -> remember(RadioSource.top("VN"))
            parent == "local" -> remember(LocalSource.tracks(this, Store.settings.value.lossless))
            parent == "server" -> remember(ServerSource.random())
            parent.startsWith("pl:") -> remember(lib.playlists[parent.removePrefix("pl:")].orEmpty())
            parent.startsWith("ia:") -> {
                val album = cache[parent] ?: Store.find(parent)
                if (album == null) emptyList() else remember(ArchiveSource.open(album))
            }
            else -> emptyList()
        }
    }

    private fun page(items: List<MediaItem>, page: Int, size: Int): ImmutableList<MediaItem> =
        ImmutableList.copyOf(items.drop((page.toLong() * size).coerceAtMost(items.size.toLong()).toInt()).take(size))

    private inner class Callback : MediaLibrarySession.Callback {
        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> =
            scope.future { LibraryResult.ofItem(folder("root", "Lux Play"), params) }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            try {
                LibraryResult.ofItemList(page(children(parentId), page, pageSize), params)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LibraryResult.ofError(SessionError.ERROR_IO)
            }
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = scope.future {
            val t = cache[mediaId] ?: Store.find(mediaId)
            if (t == null) LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            else LibraryResult.ofItem(t.toMediaItem(), null)
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> {
            scope.launch {
                val found = searchAll(this@PlaybackService, query)
                searches[query] = found
                session.notifySearchResultChanged(browser, query, found.size, params)
            }
            return scope.future { LibraryResult.ofVoid() }
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            LibraryResult.ofItemList(page(remember(searches[query].orEmpty()), page, pageSize), params)
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = scope.future {
            mediaItems.flatMap { item ->
                val query = item.requestMetadata.searchQuery
                val known = item.toTrack() ?: cache[item.mediaId] ?: Store.find(item.mediaId)
                when {
                    known != null && known.playable -> listOf(known.toMediaItem())
                    // Lệnh giọng nói: "phát <từ khóa>".
                    query != null -> {
                        val found = if (query.isBlank()) Store.library.value.favorites
                        else searchAll(this@PlaybackService, query)
                        remember(found.filter { it.playable }.take(30))
                    }
                    else -> emptyList()
                }
            }.toMutableList()
        }
    }
}
