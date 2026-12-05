package app.ilux.luxplay

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.ilux.luxplay.ui.*

private val Colors = darkColorScheme(
    primary = Color(0xFF5EE6C5), onPrimary = Color(0xFF00211A),
    secondaryContainer = Color(0xFF1F4A41), onSecondaryContainer = Color(0xFFD5FFF3),
    background = Color(0xFF0B0F17), surface = Color(0xFF0B0F17), surfaceVariant = Color(0xFF1B2433),
)

class MainActivity : ComponentActivity() {
    private val vm: PlayerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = Colors) { App(vm) } }
    }
}

@Composable
private fun App(vm: PlayerViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val tabs = listOf(
        "Xếp hạng" to Icons.Default.Leaderboard, "Tìm kiếm" to Icons.Default.Search,
        "Thư viện" to Icons.Default.LibraryMusic, "Cài đặt" to Icons.Default.Settings,
    )
    val audioPermission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE
    val audio = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vm.loadLocal() else vm.message = "Chưa có quyền đọc nhạc trong máy"
    }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    Surface(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.safeDrawingPadding()) {
            val wide = maxWidth > maxHeight
            Column {
                Row(Modifier.weight(1f)) {
                    if (wide) NavigationRail {
                        tabs.forEachIndexed { i, (label, icon) ->
                            NavigationRailItem(tab == i, { tab = i; vm.closeAlbum() }, { Icon(icon, null) }, Modifier.weight(1f), label = { Text(label) })
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        vm.message?.let { TextButton({ vm.message = null }) { Text("$it (chạm để đóng)") } }
                        val album = vm.album
                        if (album != null) {
                            BackHandler { vm.closeAlbum() }
                            TextButton({ vm.closeAlbum() }, Modifier.height(56.dp)) { Text("‹ ${album.first.title}") }
                            TrackList(album.second, vm, "Album không có file phát được")
                        } else when (tab) {
                            0 -> ChartsScreen(vm)
                            1 -> SearchScreen(vm)
                            2 -> LibraryScreen(vm) { audio.launch(audioPermission) }
                            else -> SettingsScreen()
                        }
                    }
                }
                MiniPlayer(vm) { expanded = true }
                if (!wide) NavigationBar {
                    tabs.forEachIndexed { i, (label, icon) ->
                        NavigationBarItem(tab == i, { tab = i; vm.closeAlbum() }, { Icon(icon, null) }, label = { Text(label) })
                    }
                }
            }
        }
        if (expanded) {
            BackHandler { expanded = false }
            FullPlayer(vm) { expanded = false }
        }
    }
}
