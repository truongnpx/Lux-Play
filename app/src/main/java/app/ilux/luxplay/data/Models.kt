package app.ilux.luxplay.data

import org.json.JSONObject

enum class Source(val label: String) {
    LOCAL("Trong máy"), AUDIUS("Audius"), ARCHIVE("Internet Archive"), RADIO("Radio"), SERVER("Máy chủ riêng"),
    APPLE("BXH Apple Music VN")
}

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val source: Source,
    val url: String = "",
    val artwork: String? = null,
    val genre: String = "",
    val lossless: Boolean = false,
    /** Album/bộ sưu tập: phải mở ra để lấy danh sách bài. */
    val isCollection: Boolean = false,
) {
    /** Chỉ là mục xếp hạng: app không có luồng phát, phải mở bằng dịch vụ chính chủ. */
    val external: Boolean get() = source == Source.APPLE
    val playable: Boolean get() = !isCollection && !external && url.isNotEmpty()

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("title", title).put("artist", artist).put("source", source.name)
        .put("url", url).put("artwork", artwork ?: "").put("genre", genre)
        .put("lossless", lossless).put("collection", isCollection)

    companion object {
        fun fromJson(o: JSONObject) = Track(
            id = o.getString("id"),
            title = o.optString("title"),
            artist = o.optString("artist"),
            source = Source.valueOf(o.getString("source")),
            url = o.optString("url"),
            artwork = o.optString("artwork").ifEmpty { null },
            genre = o.optString("genre"),
            lossless = o.optBoolean("lossless"),
            isCollection = o.optBoolean("collection"),
        )
    }
}

enum class SoundMode(val label: String) {
    AUTO("Tự động"), FLAT("Nguyên bản"), VOCAL("Bolero / Giọng hát"), POP("Pop"),
    ROCK("Rock"), EDM("EDM / Bass"), CLASSIC("Cổ điển / Jazz"), NIGHT("Ban đêm"), HIGHWAY("Cao tốc")
}

data class Settings(
    val lossless: Boolean = false,
    val soundMode: SoundMode = SoundMode.AUTO,
    val serverUrl: String = "",
    val serverUser: String = "",
    val serverPassword: String = "",
    val audiusKey: String = "",
)

data class Library(
    val favorites: List<Track> = emptyList(),
    val recent: List<Track> = emptyList(),
    val plays: Map<String, Int> = emptyMap(),
    val known: Map<String, Track> = emptyMap(),
    val playlists: Map<String, List<Track>> = emptyMap(),
) {
    val myTop: List<Track>
        get() = plays.entries.sortedByDescending { it.value }.mapNotNull { known[it.key] }.take(50)
}
