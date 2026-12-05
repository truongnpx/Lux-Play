package app.ilux.luxplay.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.media3.common.Player
import app.ilux.luxplay.data.Store

@Composable
private fun Control(icon: ImageVector, label: String, size: Dp = 64.dp, active: Boolean = false, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(size)) {
        Icon(
            icon, label, Modifier.size(size * 0.65f),
            tint = if (active) MaterialTheme.colorScheme.primary else LocalContentColor.current,
        )
    }
}

@Composable
fun MiniPlayer(vm: PlayerViewModel, onExpand: () -> Unit) {
    val n = vm.now
    val t = n.track ?: return
    Surface(tonalElevation = 6.dp) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onExpand).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(t.artwork, 56.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
            Control(Icons.Default.SkipPrevious, "Bài trước", onClick = vm::previous)
            Control(if (n.playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Phát hoặc dừng") { vm.toggle() }
            Control(Icons.Default.SkipNext, "Bài sau", onClick = vm::next)
        }
    }
}

@Composable
fun FullPlayer(vm: PlayerViewModel, onClose: () -> Unit) {
    val n = vm.now
    val t = n.track
    val library by Store.library.collectAsState()
    Surface(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.safeDrawingPadding().padding(16.dp)) {
            val wide = maxWidth > maxHeight
            val art = if (wide) min(maxHeight * 0.8f, maxWidth * 0.4f) else min(maxWidth * 0.8f, maxHeight * 0.4f)
            val controls: @Composable ColumnScope.() -> Unit = {
                Text(t?.title ?: "Chưa phát bài nào", style = MaterialTheme.typography.headlineMedium, maxLines = 2, textAlign = TextAlign.Center)
                Text(t?.artist.orEmpty(), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                if (t?.lossless == true) Text("LOSSLESS", color = MaterialTheme.colorScheme.primary)
                if (n.duration > 0) {
                    var drag by remember { mutableStateOf<Float?>(null) }
                    Slider(
                        value = drag ?: (n.position.toFloat() / n.duration).coerceIn(0f, 1f),
                        onValueChange = { drag = it },
                        onValueChangeFinished = { drag?.let { vm.seek((it * n.duration).toLong()) }; drag = null },
                    )
                    Text("${time(n.position)} / ${time(n.duration)}")
                } else Text("Trực tiếp")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Control(Icons.Default.SkipPrevious, "Bài trước", 80.dp, onClick = vm::previous)
                    Control(if (n.playing) Icons.Default.PauseCircle else Icons.Default.PlayCircle, "Phát hoặc dừng", 112.dp, true) { vm.toggle() }
                    Control(Icons.Default.SkipNext, "Bài sau", 80.dp, onClick = vm::next)
                }
                Row {
                    Control(Icons.Default.Shuffle, "Trộn bài", active = n.shuffle, onClick = vm::toggleShuffle)
                    Control(
                        if (n.repeat == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                        "Lặp lại", active = n.repeat != Player.REPEAT_MODE_OFF, onClick = vm::cycleRepeat,
                    )
                    val fav = library.favorites.any { it.id == t?.id }
                    Control(if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Yêu thích", active = fav) {
                        t?.let { Store.toggleFavorite(it) }
                    }
                }
            }
            if (wide) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Artwork(t?.artwork, art)
                Column(Modifier.weight(1f).padding(start = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, content = controls)
            } else Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
                Artwork(t?.artwork, art)
                Spacer(Modifier.height(16.dp))
                controls()
            }
            Control(Icons.Default.KeyboardArrowDown, "Thu nhỏ", onClick = onClose)
        }
    }
}

private fun time(ms: Long) = "%d:%02d".format(ms / 60_000, ms / 1000 % 60)
