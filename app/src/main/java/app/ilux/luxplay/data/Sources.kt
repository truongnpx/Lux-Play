package app.ilux.luxplay.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

private suspend fun httpGet(url: String): String = withContext(Dispatchers.IO) {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 10_000
    c.readTimeout = 15_000
    c.setRequestProperty("User-Agent", "LuxPlay/1.0 (https://ilux.app)")
    try {
        if (c.responseCode !in 200..299) error("Máy chủ trả lỗi ${c.responseCode}")
        c.inputStream.bufferedReader().use { it.readText() }
    } finally {
        c.disconnect()
    }
}

private fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

/** Nhạc trong máy, thẻ nhớ, USB (những gì Android đã lập chỉ mục). */
object LocalSource {
    suspend fun tracks(context: Context, losslessOnly: Boolean): List<Track> = withContext(Dispatchers.IO) {
        val base: Uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val cols = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.MIME_TYPE,
        )
        val out = mutableListOf<Track>()
        context.contentResolver.query(
            base, cols, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null,
            "${MediaStore.Audio.Media.TITLE} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val mime = c.getString(3).orEmpty()
                // ALAC nằm trong m4a nên không phân biệt được qua MIME.
                val lossless = mime.contains("flac") || mime.contains("wav")
                if (losslessOnly && !lossless) continue
                out += Track(
                    id = "local:$id",
                    title = c.getString(1).orEmpty(),
                    artist = c.getString(2).orEmpty(),
                    source = Source.LOCAL,
                    url = ContentUris.withAppendedId(base, id).toString(),
                    lossless = lossless,
                )
            }
        }
        out
    }
}

/** Audius: nền tảng nhạc do nghệ sĩ tự đăng, có API công khai. */
object AudiusSource {
    private const val BASE = "https://api.audius.co/v1"

    private fun auth(): String {
        val key = Store.settings.value.audiusKey
        return "app_name=LuxPlay" + if (key.isBlank()) "" else "&api_key=${enc(key)}"
    }

    suspend fun trending(period: String): List<Track> =
        parse(httpGet("$BASE/tracks/trending?time=$period&${auth()}"))

    suspend fun search(q: String): List<Track> =
        parse(httpGet("$BASE/tracks/search?query=${enc(q)}&${auth()}"))

    /** Gộp nhiều từ khóa, xen kẽ kết quả và bỏ trùng. Từ khóa nào lỗi thì bỏ qua. */
    suspend fun mix(queries: List<String>): List<Track> = coroutineScope {
        val results = queries.map { q ->
            async {
                try {
                    Result.success(search(q))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
        }.map { it.await() }
        if (results.all { it.isFailure }) throw results.first().exceptionOrNull()!!
        val lists = results.map { it.getOrDefault(emptyList()) }
        (0 until (lists.maxOfOrNull { it.size } ?: 0))
            .flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }
            .distinctBy { it.id }
    }

    private fun parse(body: String): List<Track> =
        JSONObject(body).optJSONArray("data").objects()
            .filter { it.optBoolean("is_streamable", true) }
            .map { o ->
                val id = o.getString("id")
                Track(
                    id = "audius:$id",
                    title = o.optString("title"),
                    artist = o.optJSONObject("user")?.optString("name").orEmpty(),
                    source = Source.AUDIUS,
                    url = "$BASE/tracks/$id/stream?${auth()}",
                    artwork = o.optJSONObject("artwork")?.optString("480x480")?.ifEmpty { null },
                    genre = o.optString("genre"),
                )
            }
}

enum class VietMix(val id: String, val label: String, val queries: List<String>) {
    YOUNG("vn-young", "Nhạc trẻ", listOf("nhạc trẻ", "nhac tre", "vpop")),
    TIKTOK("vn-tiktok", "TikTok Việt", listOf("tiktok việt nam", "tiktok vietnam", "nhạc tiktok")),
    REMIX("vn-remix", "Remix / Vinahouse", listOf("vinahouse", "việt remix", "nhạc trẻ remix")),
    BOLERO("vn-bolero", "Bolero", listOf("bolero", "nhạc vàng", "trữ tình")),
}

/** Bảng xếp hạng công khai của Apple Music tại Việt Nam (chỉ thông tin bài hát). */
object AppleChartSource {
    suspend fun vietnam(): List<Track> {
        val body = httpGet("https://rss.marketingtools.apple.com/api/v2/vn/music/most-played/50/songs.json")
        return JSONObject(body).getJSONObject("feed").optJSONArray("results").objects().map { o ->
            Track(
                id = "apple:${o.getString("id")}",
                title = o.optString("name"),
                artist = o.optString("artistName"),
                source = Source.APPLE,
                url = o.optString("url"),
                artwork = o.optString("artworkUrl100").ifEmpty { null },
            )
        }
    }
}

/** Internet Archive: chỉ lấy netlabel và bản thu trực tiếp (etree). */
object ArchiveSource {
    private const val SCOPE = "collection:(netlabels OR etree) AND mediatype:(audio OR etree)"

    suspend fun top(sort: String): List<Track> = query(SCOPE, sort)

    suspend fun search(q: String): List<Track> {
        val safe = q.replace(Regex("[^\\p{L}\\p{N} ]"), " ").trim()
        return if (safe.isEmpty()) emptyList() else query("($safe) AND $SCOPE", "downloads")
    }

    private suspend fun query(q: String, sort: String): List<Track> {
        val full = if (Store.settings.value.lossless) "$q AND format:Flac" else q
        val url = "https://archive.org/advancedsearch.php?q=${enc(full)}" +
            "&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator" +
            "&sort%5B%5D=${enc("$sort desc")}&rows=40&output=json"
        return JSONObject(httpGet(url)).getJSONObject("response").optJSONArray("docs").objects().map { o ->
            val id = o.getString("identifier")
            Track(
                id = "ia:$id",
                title = o.optString("title", id),
                artist = o.optString("creator"),
                source = Source.ARCHIVE,
                artwork = "https://archive.org/services/img/$id",
                isCollection = true,
            )
        }
    }

    suspend fun open(album: Track): List<Track> {
        val id = album.id.removePrefix("ia:")
        val files = JSONObject(httpGet("https://archive.org/metadata/${enc(id)}")).optJSONArray("files").objects()
        val flac = files.filter { it.optString("name").endsWith(".flac", true) }
        val mp3 = files.filter { it.optString("name").endsWith(".mp3", true) }
        val useFlac = flac.isNotEmpty() && (Store.settings.value.lossless || mp3.isEmpty())
        return (if (useFlac) flac else mp3).sortedBy { it.optString("name") }.map { f ->
            val name = f.getString("name")
            Track(
                id = "ia:$id/$name",
                title = f.optString("title").ifEmpty { name.substringAfterLast('/').substringBeforeLast('.') },
                artist = album.artist,
                source = Source.ARCHIVE,
                url = "https://archive.org/download/$id/${Uri.encode(name, "/")}",
                artwork = album.artwork,
                lossless = useFlac,
            )
        }
    }
}

/** Radio online qua danh bạ cộng đồng Radio Browser. */
object RadioSource {
    private const val BASE = "https://all.api.radio-browser.info/json/stations/search" +
        "?hidebroken=true&limit=60&order=clickcount&reverse=true"

    suspend fun top(country: String): List<Track> =
        parse(httpGet(if (country.isEmpty()) BASE else "$BASE&countrycode=$country"))

    suspend fun search(q: String): List<Track> = parse(httpGet("$BASE&name=${enc(q)}"))

    private fun parse(body: String) = JSONArray(body).objects().mapNotNull { o ->
        val url = o.optString("url_resolved")
        if (url.isEmpty()) null else Track(
            id = "radio:${o.optString("stationuuid")}",
            title = o.optString("name").trim(),
            artist = listOf(o.optString("country"), o.optString("codec")).filter { it.isNotEmpty() }.joinToString(" · "),
            source = Source.RADIO,
            url = url,
            artwork = o.optString("favicon").ifEmpty { null },
            genre = o.optString("tags"),
            lossless = o.optString("codec").equals("FLAC", true),
        )
    }
}

/** Máy chủ nhạc cá nhân tương thích Subsonic (Navidrome, Airsonic, ...). */
object ServerSource {
    val configured: Boolean
        get() = Store.settings.value.run { serverUrl.isNotBlank() && serverUser.isNotBlank() }

    private fun url(method: String, extra: String): String {
        val s = Store.settings.value
        val salt = ByteArray(8).also { SecureRandom().nextBytes(it) }.hex()
        val token = MessageDigest.getInstance("MD5").digest((s.serverPassword + salt).toByteArray()).hex()
        return "${s.serverUrl.trim().trimEnd('/')}/rest/$method?u=${enc(s.serverUser)}" +
            "&t=$token&s=$salt&v=1.16.1&c=LuxPlay&f=json$extra"
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    private suspend fun call(method: String, extra: String): JSONObject {
        check(configured) { "Chưa cấu hình máy chủ trong Cài đặt" }
        val r = JSONObject(httpGet(url(method, extra))).getJSONObject("subsonic-response")
        if (r.optString("status") != "ok") error(r.optJSONObject("error")?.optString("message") ?: "Lỗi máy chủ")
        return r
    }

    suspend fun random(): List<Track> =
        parse(call("getRandomSongs", "&size=100").optJSONObject("randomSongs")?.optJSONArray("song"))

    suspend fun search(q: String): List<Track> =
        parse(call("search3", "&songCount=50&query=${enc(q)}").optJSONObject("searchResult3")?.optJSONArray("song"))

    private fun parse(songs: JSONArray?) = songs.objects().map { o ->
        val id = o.getString("id")
        val suffix = o.optString("suffix").lowercase()
        val lossless = Store.settings.value.lossless && suffix in setOf("flac", "wav", "alac", "aiff")
        val quality = if (Store.settings.value.lossless) "&format=raw" else "&format=mp3&maxBitRate=320"
        Track(
            id = "server:$id",
            title = o.optString("title"),
            artist = o.optString("artist"),
            source = Source.SERVER,
            url = url("stream", "&id=${enc(id)}$quality"),
            artwork = o.optString("coverArt").takeIf { it.isNotEmpty() }
                ?.let { url("getCoverArt", "&id=${enc(it)}&size=480") },
            genre = o.optString("genre"),
            lossless = lossless,
        )
    }
}

/** Gộp kết quả; nguồn nào lỗi thì bỏ qua, các nguồn khác vẫn hiển thị. */
suspend fun searchAll(context: Context, q: String): List<Track> = coroutineScope {
    val jobs = listOf<suspend () -> List<Track>>(
        {
            LocalSource.tracks(context, Store.settings.value.lossless)
                .filter { it.title.contains(q, true) || it.artist.contains(q, true) }
        },
        { if (ServerSource.configured) ServerSource.search(q) else emptyList() },
        { if (Store.settings.value.lossless) emptyList() else AudiusSource.search(q) },
        { ArchiveSource.search(q).take(15) },
        { RadioSource.search(q).take(10) },
    )
    jobs.map { job ->
        async {
            try {
                job()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
        }
    }.flatMap { it.await() }
}
