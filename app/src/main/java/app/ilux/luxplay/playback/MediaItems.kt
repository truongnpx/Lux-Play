package app.ilux.luxplay.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import app.ilux.luxplay.data.Track
import org.json.JSONObject

private const val KEY = "track"

fun Track.toMediaItem(): MediaItem {
    val extras = Bundle().apply { putString(KEY, toJson().toString()) }
    val meta = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(artist)
        .setGenre(genre)
        .setArtworkUri(artwork?.let(Uri::parse))
        .setIsBrowsable(isCollection)
        .setIsPlayable(!isCollection && !external)
        .setExtras(extras)
        .build()
    val builder = MediaItem.Builder().setMediaId(id).setMediaMetadata(meta)
    if (playable) {
        builder.setUri(url)
        // URI trong requestMetadata mới được truyền từ controller sang service.
        builder.setRequestMetadata(
            MediaItem.RequestMetadata.Builder().setMediaUri(Uri.parse(url)).setExtras(extras).build(),
        )
    }
    return builder.build()
}

fun MediaItem.toTrack(): Track? {
    val json = mediaMetadata.extras?.getString(KEY) ?: requestMetadata.extras?.getString(KEY) ?: return null
    return runCatching { Track.fromJson(JSONObject(json)) }.getOrNull()
}

fun folder(id: String, title: String): MediaItem = MediaItem.Builder()
    .setMediaId(id)
    .setMediaMetadata(
        MediaMetadata.Builder().setTitle(title).setIsBrowsable(true).setIsPlayable(false).build(),
    )
    .build()
