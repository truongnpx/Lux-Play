package app.ilux.luxplay.ui

import android.app.Application
import android.content.ComponentName
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.ilux.luxplay.data.AppleChartSource
import app.ilux.luxplay.data.ArchiveSource
import app.ilux.luxplay.data.AudiusSource
import app.ilux.luxplay.data.LocalSource
import app.ilux.luxplay.data.RadioSource
import app.ilux.luxplay.data.ServerSource
import app.ilux.luxplay.data.Store
import app.ilux.luxplay.data.Track
import app.ilux.luxplay.data.VietMix
import app.ilux.luxplay.data.searchAll
import app.ilux.luxplay.playback.PlaybackService
import app.ilux.luxplay.playback.toMediaItem
import app.ilux.luxplay.playback.toTrack
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class Chart(val label: String) {
    VN_YOUNG("Nhạc trẻ"), VN_TIKTOK("TikTok Việt"), VN_REMIX("Remix / Vinahouse"), VN_BOLERO("Bolero"),
    VN_HOT("BXH Việt Nam"), WEEK("Audius tuần"), MONTH("Audius tháng"), ALL("Audius mọi thời"),
    ARCHIVE("Archive tuần"), RADIO_VN("Radio Việt Nam"), RADIO_WORLD("Radio thế giới"), MINE("Top của tôi")
}

data class ListState(val loading: Boolean = false, val tracks: List<Track> = emptyList(), val error: String? = null)

data class NowPlaying(
    val track: Track? = null,
    val playing: Boolean = false,
    val position: Long = 0,
    val duration: Long = 0,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
)

class PlayerViewModel(app: Application) : AndroidViewModel(app) {
    var chart by mutableStateOf(Chart.VN_YOUNG)
        private set
    var charts by mutableStateOf(ListState())
        private set
    var results by mutableStateOf(ListState())
        private set
    var local by mutableStateOf(ListState())
        private set
    var server by mutableStateOf(ListState())
        private set
    var album by mutableStateOf<Pair<Track, ListState>?>(null)
        private set
    var now by mutableStateOf(NowPlaying())
        private set
    var message by mutableStateOf<String?>(null)

    private val future = MediaController.Builder(
        app, SessionToken(app, ComponentName(app, PlaybackService::class.java)),
    ).buildAsync()
    private var controller: MediaController? = null
    private var searchJob: Job? = null
    private var chartJob: Job? = null
    private var lastError: String? = null

    init {
        future.addListener({
            controller = runCatching { future.get() }.getOrNull()
        }, MoreExecutors.directExecutor())
        viewModelScope.launch {
            while (true) {
                controller?.let { c ->
                    now = NowPlaying(
                        track = c.currentMediaItem?.toTrack(),
                        playing = c.isPlaying,
                        position = c.currentPosition.coerceAtLeast(0),
                        duration = c.duration.coerceAtLeast(0),
                        shuffle = c.shuffleModeEnabled,
                        repeat = c.repeatMode,
                    )
                    val error = c.playerError?.let { "${c.currentMediaItem?.mediaId}:${it.errorCode}" }
                    if (error != null && error != lastError) message = "Không phát được bài này"
                    lastError = error
                }
                delay(500)
            }
        }
        loadChart(Chart.VN_YOUNG)
    }

    private suspend fun load(block: suspend () -> List<Track>): ListState = try {
        ListState(tracks = block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ListState(error = e.message ?: "Không tải được")
    }

    fun loadChart(c: Chart) {
        chart = c
        chartJob?.cancel()
        charts = ListState(loading = true)
        chartJob = viewModelScope.launch {
            charts = load {
                when (c) {
                    Chart.VN_YOUNG -> AudiusSource.mix(VietMix.YOUNG.queries)
                    Chart.VN_TIKTOK -> AudiusSource.mix(VietMix.TIKTOK.queries)
                    Chart.VN_REMIX -> AudiusSource.mix(VietMix.REMIX.queries)
                    Chart.VN_BOLERO -> AudiusSource.mix(VietMix.BOLERO.queries)
                    Chart.VN_HOT -> AppleChartSource.vietnam()
                    Chart.WEEK -> AudiusSource.trending("week")
                    Chart.MONTH -> AudiusSource.trending("month")
                    Chart.ALL -> AudiusSource.trending("allTime")
                    Chart.ARCHIVE -> ArchiveSource.top("week")
                    Chart.RADIO_VN -> RadioSource.top("VN")
                    Chart.RADIO_WORLD -> RadioSource.top("")
                    Chart.MINE -> Store.library.value.myTop
                }
            }
        }
    }

    fun search(q: String) {
        searchJob?.cancel()
        if (q.isBlank()) return
        results = ListState(loading = true)
        searchJob = viewModelScope.launch { results = load { searchAll(getApplication(), q.trim()) } }
    }

    fun loadLocal() {
        local = ListState(loading = true)
        viewModelScope.launch {
            local = load { LocalSource.tracks(getApplication(), Store.settings.value.lossless) }
        }
    }

    fun loadServer() {
        server = ListState(loading = true)
        viewModelScope.launch { server = load { ServerSource.random() } }
    }

    fun open(list: List<Track>, t: Track) {
        if (t.isCollection) {
            album = t to ListState(loading = true)
            viewModelScope.launch {
                val state = load { ArchiveSource.open(t) }
                if (album?.first?.id == t.id) album = t to state
            }
        } else {
            val playable = list.filter { it.playable }
            play(playable, playable.indexOfFirst { it.id == t.id }.coerceAtLeast(0))
        }
    }

    fun closeAlbum() { album = null }

    fun play(list: List<Track>, index: Int = 0) {
        val c = controller ?: run { message = "Trình phát đang khởi động, thử lại"; return }
        if (list.isEmpty()) return
        message = null
        c.setMediaItems(list.map { it.toMediaItem() }, index, 0)
        c.prepare()
        c.play()
    }

    fun toggle() = controller?.run {
        if (isPlaying) pause() else {
            if (playbackState == Player.STATE_IDLE) prepare()
            play()
        }
    }

    fun next() { controller?.seekToNext() }
    fun previous() { controller?.seekToPrevious() }
    fun seek(ms: Long) { controller?.seekTo(ms) }
    fun toggleShuffle() { controller?.run { shuffleModeEnabled = !shuffleModeEnabled } }
    fun cycleRepeat() { controller?.run { repeatMode = (repeatMode + 1) % 3 } }

    override fun onCleared() = MediaController.releaseFuture(future)
}
