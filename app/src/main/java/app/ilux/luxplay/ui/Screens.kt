package app.ilux.luxplay.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.ilux.luxplay.data.SoundMode
import app.ilux.luxplay.data.Store

@Composable
fun <T> Chips(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(12.dp), Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            FilterChip(o == selected, { onSelect(o) }, { Text(label(o)) }, Modifier.height(48.dp))
        }
    }
}

@Composable
fun ChartsScreen(vm: PlayerViewModel) {
    Column {
        Chips(Chart.entries, vm.chart, { it.label }, vm::loadChart)
        TrackList(vm.charts, vm, "Chưa có dữ liệu")
    }
}

@Composable
fun SearchScreen(vm: PlayerViewModel) {
    var q by rememberSaveable { mutableStateOf("") }
    Column {
        OutlinedTextField(
            q, { q = it },
            Modifier.fillMaxWidth().padding(12.dp),
            placeholder = { Text("Tìm bài hát, nghệ sĩ, đài radio") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { vm.search(q) }),
        )
        TrackList(vm.results, vm, "Nhập từ khóa rồi bấm tìm")
    }
}

@Composable
fun LibraryScreen(vm: PlayerViewModel, requestAudio: () -> Unit) {
    val library by Store.library.collectAsState()
    var tab by rememberSaveable { mutableStateOf("Yêu thích") }
    val fixed = listOf("Yêu thích", "Gần đây", "Trong máy", "Máy chủ")
    val names = fixed + library.playlists.keys.map { "♫ $it" }
    Column {
        Chips(names, tab, { it }) {
            tab = it
            if (it == "Trong máy") { requestAudio(); vm.loadLocal() }
            if (it == "Máy chủ") vm.loadServer()
        }
        val playlist = tab.removePrefix("♫ ")
        if (tab.startsWith("♫ ")) TextButton({ Store.deletePlaylist(playlist); tab = "Yêu thích" }) {
            Text("Xóa playlist này")
        }
        val state = when (tab) {
            "Yêu thích" -> ListState(tracks = library.favorites)
            "Gần đây" -> ListState(tracks = library.recent)
            "Trong máy" -> vm.local
            "Máy chủ" -> vm.server
            else -> ListState(tracks = library.playlists[playlist].orEmpty())
        }
        TrackList(state, vm, "Danh sách trống")
    }
}

@Composable
fun SettingsScreen() {
    val s by Store.settings.collectAsState()
    val sleepAt by Store.sleepAt.collectAsState()
    var url by remember { mutableStateOf(s.serverUrl) }
    var user by remember { mutableStateOf(s.serverUser) }
    var pass by remember { mutableStateOf(s.serverPassword) }
    var key by remember { mutableStateOf(s.audiusKey) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Title("Chế độ âm thanh")
        Chips(SoundMode.entries, s.soundMode, { it.label }) { Store.saveSettings(s.copy(soundMode = it)) }

        Title("Chất lượng")
        ListItem(
            headlineContent = { Text("Ưu tiên lossless") },
            supportingContent = {
                Text("Dùng FLAC/WAV khi nguồn có. Tốn dung lượng mạng; Bluetooth vẫn có thể nén âm thanh.")
            },
            trailingContent = { Switch(s.lossless, { Store.saveSettings(s.copy(lossless = it)) }) },
        )

        Title(if (sleepAt > 0) "Hẹn giờ tắt (đang bật)" else "Hẹn giờ tắt")
        Chips(listOf(0, 15, 30, 60, 90), -1, { if (it == 0) "Tắt hẹn" else "$it phút" }) {
            Store.sleepAt.value = if (it == 0) 0L else System.currentTimeMillis() + it * 60_000L
        }

        Title("Máy chủ nhạc riêng (Navidrome / Subsonic)")
        Field("Địa chỉ, ví dụ https://nhac.example.com", url) { url = it }
        Field("Tên đăng nhập", user) { user = it }
        Field("Mật khẩu", pass, secret = true) { pass = it }
        Title("Audius API key (không bắt buộc)")
        Field("API key", key) { key = it }
        Button(
            { Store.saveSettings(s.copy(serverUrl = url.trim(), serverUser = user.trim(), serverPassword = pass, audiusKey = key.trim())) },
            Modifier.padding(16.dp).height(56.dp),
        ) { Text("Lưu kết nối") }
    }
}

@Composable
private fun Title(text: String) =
    Text(text, Modifier.padding(start = 16.dp, top = 16.dp), style = MaterialTheme.typography.titleLarge)

@Composable
private fun Field(label: String, value: String, secret: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        label = { Text(label) }, singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
    )
}
