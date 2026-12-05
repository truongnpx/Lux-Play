package app.ilux.luxplay.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

/** Lưu cài đặt, yêu thích, lịch sử và playlist ngay trên thiết bị. */
object Store {
    private lateinit var prefs: SharedPreferences
    private val _settings = MutableStateFlow(Settings())
    private val _library = MutableStateFlow(Library())
    val settings = _settings.asStateFlow()
    val library = _library.asStateFlow()

    /** Thời điểm (epoch ms) hẹn giờ tắt; 0 = không hẹn. */
    val sleepAt = MutableStateFlow(0L)

    fun init(context: Context) {
        prefs = context.getSharedPreferences("luxplay", Context.MODE_PRIVATE)
        _settings.value = Settings(
            lossless = prefs.getBoolean("lossless", false),
            soundMode = runCatching { SoundMode.valueOf(prefs.getString("mode", "AUTO")!!) }
                .getOrDefault(SoundMode.AUTO),
            serverUrl = prefs.getString("serverUrl", "")!!,
            serverUser = prefs.getString("serverUser", "")!!,
            serverPassword = prefs.getString("serverPassword", "")!!,
            audiusKey = prefs.getString("audiusKey", "")!!,
        )
        _library.value = runCatching { readLibrary(prefs.getString("library", "{}")!!) }
            .getOrDefault(Library())
    }

    fun saveSettings(s: Settings) {
        _settings.value = s
        prefs.edit()
            .putBoolean("lossless", s.lossless).putString("mode", s.soundMode.name)
            .putString("serverUrl", s.serverUrl).putString("serverUser", s.serverUser)
            .putString("serverPassword", s.serverPassword).putString("audiusKey", s.audiusKey)
            .apply()
    }

    fun toggleFavorite(t: Track) = change { lib ->
        if (lib.favorites.any { it.id == t.id }) lib.copy(favorites = lib.favorites.filterNot { it.id == t.id })
        else lib.copy(favorites = listOf(t) + lib.favorites)
    }

    fun recordPlay(t: Track) = change { lib ->
        lib.copy(
            recent = (listOf(t) + lib.recent.filterNot { it.id == t.id }).take(50),
            plays = lib.plays + (t.id to (lib.plays[t.id] ?: 0) + 1),
            known = lib.known + (t.id to t),
        )
    }

    fun addToPlaylist(name: String, t: Track) = change { lib ->
        val list = lib.playlists[name].orEmpty().filterNot { it.id == t.id } + t
        lib.copy(playlists = lib.playlists + (name to list))
    }

    fun deletePlaylist(name: String) = change { it.copy(playlists = it.playlists - name) }

    fun find(id: String): Track? {
        val l = _library.value
        return l.known[id] ?: l.favorites.firstOrNull { it.id == id }
            ?: l.playlists.values.flatten().firstOrNull { it.id == id }
    }

    private fun change(block: (Library) -> Library) {
        _library.update(block)
        prefs.edit().putString("library", writeLibrary(_library.value)).apply()
    }

    private fun List<Track>.toArray() = JSONArray().also { a -> forEach { a.put(it.toJson()) } }

    private fun JSONArray?.toTracks(): List<Track> =
        if (this == null) emptyList() else (0 until length()).map { Track.fromJson(getJSONObject(it)) }

    private fun writeLibrary(l: Library): String {
        val plays = JSONObject().also { o -> l.plays.forEach { (k, v) -> o.put(k, v) } }
        val lists = JSONObject().also { o -> l.playlists.forEach { (k, v) -> o.put(k, v.toArray()) } }
        return JSONObject()
            .put("favorites", l.favorites.toArray()).put("recent", l.recent.toArray())
            .put("known", l.known.values.toList().toArray())
            .put("plays", plays).put("playlists", lists).toString()
    }

    private fun readLibrary(text: String): Library {
        val o = JSONObject(text)
        val plays = o.optJSONObject("plays") ?: JSONObject()
        val lists = o.optJSONObject("playlists") ?: JSONObject()
        return Library(
            favorites = o.optJSONArray("favorites").toTracks(),
            recent = o.optJSONArray("recent").toTracks(),
            known = o.optJSONArray("known").toTracks().associateBy { it.id },
            plays = plays.keys().asSequence().associateWith { plays.getInt(it) },
            playlists = lists.keys().asSequence().associateWith { lists.optJSONArray(it).toTracks() },
        )
    }
}
