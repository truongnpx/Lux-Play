package app.ilux.luxplay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import android.content.Intent
import android.net.Uri
import app.ilux.luxplay.data.Store
import app.ilux.luxplay.data.Track
import coil.compose.AsyncImage

@Composable
fun Artwork(url: String?, size: Dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Default.MusicNote, null, Modifier.size(size / 2))
        if (url != null) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
fun TrackList(state: ListState, vm: PlayerViewModel, empty: String, modifier: Modifier = Modifier) {
    val library by Store.library.collectAsState()
    var adding by remember { mutableStateOf<Track?>(null) }
    var opening by remember { mutableStateOf<Track?>(null) }
    when {
        state.loading -> Box(modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        state.error != null -> Box(modifier.fillMaxSize(), Alignment.Center) {
            Text(state.error, color = MaterialTheme.colorScheme.error)
        }
        state.tracks.isEmpty() -> Box(modifier.fillMaxSize(), Alignment.Center) { Text(empty) }
        else -> LazyColumn(modifier.fillMaxSize()) {
            if (state.tracks.any { it.playable }) item {
                Button(
                    onClick = { vm.play(state.tracks.filter { it.playable }) },
                    modifier = Modifier.padding(horizontal = 12.dp).height(56.dp),
                ) {
                    Icon(Icons.Default.PlayArrow, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Phát tất cả")
                }
            }
            items(state.tracks) { t ->
                Row(
                    Modifier.fillMaxWidth().clickable { if (t.external) opening = t else vm.open(state.tracks, t) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(t.artwork, 64.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                        Text(t.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOf(t.artist, t.source.label, if (t.lossless) "LOSSLESS" else "")
                                .filter { it.isNotEmpty() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val fav = library.favorites.any { it.id == t.id }
                    if (t.external) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, "Mở bằng ứng dụng khác", Modifier.size(32.dp))
                    } else if (t.isCollection) {
                        Icon(Icons.Default.ChevronRight, "Mở album", Modifier.size(32.dp))
                    } else {
                        IconButton({ Store.toggleFavorite(t) }, Modifier.size(56.dp)) {
                            Icon(
                                if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Yêu thích",
                                tint = if (fav) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                            )
                        }
                        IconButton({ adding = t }, Modifier.size(56.dp)) {
                            Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "Thêm vào playlist")
                        }
                    }
                }
            }
        }
    }
    opening?.let { OpenWithDialog(it, vm) { opening = null } }
    adding?.let { track ->
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { adding = null },
            title = { Text("Thêm vào playlist") },
            text = {
                Column {
                    library.playlists.keys.take(5).forEach { p ->
                        TextButton({ Store.addToPlaylist(p, track); adding = null }) { Text(p) }
                    }
                    OutlinedTextField(name, { name = it }, label = { Text("Playlist mới") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(
                    { Store.addToPlaylist(name.trim(), track); adding = null },
                    enabled = name.isNotBlank(),
                ) { Text("Tạo và thêm") }
            },
            dismissButton = { TextButton({ adding = null }) { Text("Đóng") } },
        )
    }
}

@Composable
private fun OpenWithDialog(track: Track, vm: PlayerViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    val q = Uri.encode("${track.title} ${track.artist}")
    val targets = listOf(
        "Zing MP3" to "https://zingmp3.vn/tim-kiem/tat-ca?q=$q",
        "YouTube" to "https://www.youtube.com/results?search_query=$q",
        "TikTok" to "https://www.tiktok.com/search?q=$q",
        "Spotify" to "https://open.spotify.com/search/$q",
        "Apple Music" to track.url,
    ).filter { it.second.isNotEmpty() }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Nghe \"${track.title}\" trên") },
        text = {
            Column {
                targets.forEach { (name, link) ->
                    TextButton(
                        {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }
                                .onSuccess { if (vm.now.playing) vm.toggle() }
                                .onFailure { vm.message = "Thiết bị không mở được liên kết" }
                            onClose()
                        },
                        Modifier.fillMaxWidth().height(56.dp),
                    ) { Text(name) }
                }
            }
        },
        confirmButton = { TextButton(onClose) { Text("Đóng") } },
    )
}
