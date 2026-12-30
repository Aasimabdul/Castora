package com.simbuild.castora

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.cast.MediaTrack
import com.google.android.gms.cast.framework.CastContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Sheet { NONE, PLAYLIST, SUBTITLES, AUDIO }

@Composable
internal fun RemoteControlScreen(
    device: DlnaDevice?,
    connected: Boolean,
    video: LocalVideo?,
    videos: List<LocalVideo>,
    onPlayVideo: (LocalVideo) -> Unit,
    onBack: () -> Unit,
    onChangeDevice: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var castConnected by remember { mutableStateOf(CastMediaSender.isConnected(context)) }
    var playing by remember { mutableStateOf(true) }
    var volume by remember { mutableStateOf(0.5f) }
    var sheet by remember { mutableStateOf(Sheet.NONE) }
    var positionMs by remember(video?.uri) { mutableStateOf(0L) }
    var durationMs by remember(video?.uri) { mutableStateOf(video?.durationMs ?: 0L) }
    var seeking by remember { mutableStateOf(false) }
    var lastState by remember(video?.uri) { mutableStateOf("UNKNOWN") }
    var notice by remember { mutableStateOf<String?>(null) }
    val index = videos.indexOfFirst { it.id == video?.id }
    val active = castConnected || (connected && device != null)

    fun dlna(what: String, command: (DlnaDevice) -> Unit) {
        val target = device ?: return
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { command(target) } }
                .onFailure { notice = "$what failed: ${it.message ?: "receiver did not respond"}" }
        }
    }
    fun seekTo(ms: Long) {
        val target = if (durationMs > 0L) ms.coerceIn(0L, durationMs) else ms.coerceAtLeast(0L)
        positionMs = target
        if (castConnected) CastMediaSender.seek(context, target) else dlna("Seek") { DlnaController.seek(it, target) }
    }
    fun applyVolume() {
        if (castConnected) CastMediaSender.setVolume(context, volume.toDouble())
        else { val percent = (volume * 100).toInt(); dlna("Volume") { DlnaController.setVolume(it, percent) } }
    }

    LaunchedEffect(device, connected, video?.uri, videos) {
        while (true) {
            castConnected = CastMediaSender.isConnected(context)
            if (castConnected) {
                val client = runCatching { CastContext.getSharedInstance(context).sessionManager.currentCastSession?.remoteMediaClient }.getOrNull()
                if (client != null && !seeking) {
                    positionMs = client.approximateStreamPosition
                    if (client.streamDuration > 0L) durationMs = client.streamDuration
                    playing = !client.isPaused
                }
            } else if (connected && device != null) {
                val status = withContext(Dispatchers.IO) { DlnaController.queryPlaybackStatus(device) }
                if (status != null && !seeking) {
                    positionMs = status.positionMs
                    if (status.durationMs > 0L) durationMs = status.durationMs
                    playing = status.state.equals("PLAYING", true)
                    val previous = lastState
                    lastState = status.state
                    if (previous.equals("PLAYING", true) && status.state.equals("STOPPED", true) && index >= 0) {
                        videos.getOrNull(index + 1)?.let(onPlayVideo)
                    }
                }
            }
            delay(1000)
        }
    }

    Column(
        Modifier.fillMaxSize().background(Night).windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars).verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Back", tint = PrimaryText) }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Surface(Modifier.clickable(onClick = onChangeDevice), color = Panel, shape = RoundedCornerShape(20.dp)) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(if (active) Cyan else MutedText, CircleShape))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            CastMediaSender.connectedDeviceName(context)?.let { "$it · Cast" }
                                ?: device?.let { "${it.name} · DLNA" } ?: "Choose a device",
                            color = PrimaryText, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            IconButton(onClick = {
                if (castConnected) CastMediaSender.stop(context)
                dlna("Stop") { DlnaController.stop(it) }
                CastService.stop(context)
                playing = false
            }) { Icon(Icons.Filled.Stop, "Stop", tint = MutedText) }
        }

        Surface(color = Panel, shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(150.dp).background(PanelAlt, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Movie, null, tint = Cyan, modifier = Modifier.size(52.dp))
                }
                Spacer(Modifier.height(14.dp))
                Text(video?.name ?: "Nothing playing yet", color = PrimaryText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                Text(if (active) "Now casting" else "Not connected", color = MutedText, fontSize = 12.sp)
                Slider(
                    value = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f,
                    onValueChange = { seeking = true; positionMs = (durationMs * it).toLong() },
                    onValueChangeFinished = { seeking = false; seekTo(positionMs) },
                    enabled = active && durationMs > 0L
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatDuration(positionMs), color = MutedText, fontSize = 11.sp)
                    Text(formatDuration(durationMs), color = MutedText, fontSize = 11.sp)
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            RoundButton(Icons.Filled.SkipPrevious, "Previous video", 48.dp, index > 0) { onPlayVideo(videos[index - 1]) }
            RoundButton(Icons.Filled.Replay10, "Back 10 seconds", 60.dp, active) { seekTo(positionMs - 10_000L) }
            RoundButton(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play", 84.dp, active, accent = true) {
                playing = !playing
                if (castConnected) { if (playing) CastMediaSender.resume(context) else CastMediaSender.pause(context) }
                else if (playing) dlna("Play") { DlnaController.resume(it) } else dlna("Pause") { DlnaController.pause(it) }
            }
            RoundButton(Icons.Filled.Forward10, "Forward 10 seconds", 60.dp, active) { seekTo(positionMs + 10_000L) }
            RoundButton(Icons.Filled.SkipNext, "Next video", 48.dp, index >= 0 && index < videos.lastIndex) { onPlayVideo(videos[index + 1]) }
        }

        Surface(color = Panel, shape = RoundedCornerShape(18.dp)) {
            val canVolume = castConnected || (device != null && device.renderingUrl.isNotBlank())
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.VolumeDown, null, tint = MutedText)
                Slider(value = volume, onValueChange = { volume = it }, onValueChangeFinished = { applyVolume() },
                    enabled = canVolume, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
                Icon(Icons.Filled.VolumeUp, null, tint = MutedText)
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionTile(Icons.Filled.PlaylistPlay, "Playlist", Modifier.weight(1f)) { sheet = Sheet.PLAYLIST }
            ActionTile(Icons.Filled.Subtitles, "Subtitles", Modifier.weight(1f)) { sheet = Sheet.SUBTITLES }
            ActionTile(Icons.Filled.Tune, "Audio", Modifier.weight(1f)) { sheet = Sheet.AUDIO }
            ActionTile(Icons.Filled.Cast, "Device", Modifier.weight(1f), onChangeDevice)
        }
    }

    if (sheet != Sheet.NONE) {
        val type = if (sheet == Sheet.AUDIO) MediaTrack.TYPE_AUDIO else MediaTrack.TYPE_TEXT
        val tracks = if (sheet == Sheet.PLAYLIST) emptyList() else CastMediaSender.tracks(context).filter { it.type == type }
        AlertDialog(
            onDismissRequest = { sheet = Sheet.NONE },
            title = { Text(if (sheet == Sheet.PLAYLIST) "Playlist · ${videos.size} videos" else if (sheet == Sheet.AUDIO) "Audio track" else "Subtitles") },
            text = {
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    if (sheet == Sheet.PLAYLIST) {
                        items(videos, key = { it.id }) { item ->
                            TextButton(onClick = { onPlayVideo(item); sheet = Sheet.NONE }, modifier = Modifier.fillMaxWidth()) {
                                Text(item.name, color = PrimaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    } else {
                        if (tracks.isEmpty()) item { Text("The receiver has not reported selectable tracks.", color = MutedText) }
                        else if (sheet == Sheet.SUBTITLES) item {
                            TextButton(onClick = { CastMediaSender.activateTrack(context, null, type); sheet = Sheet.NONE }) { Text("Off") }
                        }
                        items(tracks, key = { it.id }) { track ->
                            TextButton(onClick = { CastMediaSender.activateTrack(context, track.id, type); sheet = Sheet.NONE }) {
                                Text(listOfNotNull(track.name, track.language).joinToString(" · ").ifBlank { "Track ${track.id}" })
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { sheet = Sheet.NONE }) { Text("Close") } }
        )
    }
    notice?.let {
        AlertDialog(
            onDismissRequest = { notice = null },
            title = { Text("Playback") },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { notice = null }) { Text("OK") } }
        )
    }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, size: Dp, enabled: Boolean, accent: Boolean = false, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.size(size).clickable(enabled = enabled, onClick = onClick),
        color = if (accent) Cyan else PanelAlt,
        shape = CircleShape
    ) {
        Box(contentAlignment = Alignment.Center) {
            val tint = if (accent) Night else PrimaryText
            Icon(icon, label, tint = if (enabled) tint else tint.copy(alpha = 0.35f), modifier = Modifier.size(size / 2))
        }
    }
}

@Composable
private fun ActionTile(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(modifier.clickable(onClick = onClick), color = Panel, shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = Cyan, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(6.dp))
            Text(label, color = PrimaryText, fontSize = 11.sp)
        }
    }
}
