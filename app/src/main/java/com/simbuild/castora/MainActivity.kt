package com.simbuild.castora

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.framework.CastButtonFactory
import com.google.android.gms.cast.framework.CastContext
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Night = Color(0xFF080D18)
private val Panel = Color(0xFF111A29)
private val PanelAlt = Color(0xFF182538)
private val Cyan = Color(0xFF55E6E0)
private val PrimaryText = Color(0xFFF3F7FC)
private val MutedText = Color(0xFF9BAABD)

data class LocalVideo(
    val id: Long,
    val name: String,
    val uri: Uri,
    val folder: String,
    val sizeBytes: Long,
    val durationMs: Long
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(8, 13, 24)
        window.navigationBarColor = android.graphics.Color.rgb(8, 13, 24)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Cyan,
                onPrimary = Night,
                background = Night,
                surface = Panel,
                onSurface = PrimaryText,
                secondary = MutedText
            )) {
                CastoraApp()
            }
        }
    }
}

@Composable
private fun CastoraApp() {
    val context = LocalContext.current
    var hasPermission by remember { mutableStateOf(hasVideoPermission()) }
    var permissionAsked by remember { mutableStateOf(false) }
    var videos by remember { mutableStateOf<List<LocalVideo>>(emptyList()) }
    var selectedVideo by remember { mutableStateOf<LocalVideo?>(null) }
    var showDevices by remember { mutableStateOf(false) }
    var expandedFolder by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasPermission = result.values.any { it }
        permissionAsked = true
    }

    fun requestMediaPermission() {
        val permissions = when {
            Build.VERSION.SDK_INT >= 34 -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
            Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO)
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        permissionLauncher.launch(permissions)
    }

    LaunchedEffect(Unit) {
        if (!hasPermission && !permissionAsked) requestMediaPermission()
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            loading = true
            videos = withContext(Dispatchers.IO) { queryVideos(context) }
            loading = false
        }
    }

    Box(Modifier.fillMaxSize().background(Night)) {
        when {
            selectedVideo != null -> VideoPlayerScreen(
                video = selectedVideo!!,
                onBack = { selectedVideo = null }
            )
            showDevices -> DevicePickerScreen(onBack = { showDevices = false })
            !hasPermission -> PermissionScreen(onGrant = { requestMediaPermission() })
            else -> LibraryScreen(
                videos = videos,
                loading = loading,
                expandedFolder = expandedFolder,
                onFolderClick = { folder ->
                    expandedFolder = if (expandedFolder == folder) null else folder
                },
                onVideoClick = { selectedVideo = it },
                onDeviceClick = { showDevices = true }
            )
        }
    }
}

@Composable
private fun LibraryScreen(
    videos: List<LocalVideo>,
    loading: Boolean,
    expandedFolder: String?,
    onFolderClick: (String) -> Unit,
    onVideoClick: (LocalVideo) -> Unit,
    onDeviceClick: () -> Unit
) {
    val folders = remember(videos) { videos.groupBy { it.folder }.toSortedMap(String.CASE_INSENSITIVE_ORDER) }
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("Good evening", fontSize = 23.sp, fontWeight = FontWeight.SemiBold, color = PrimaryText)
                Text("Your videos, all in one place", fontSize = 13.sp, color = MutedText)
            }
            Icon(Icons.Default.Search, contentDescription = "Search", tint = Cyan, modifier = Modifier.size(26.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterPill("All videos", true)
            FilterPill("Folders", false)
            FilterPill("Recent", false)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("Folders", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = PrimaryText)
            Text("${folders.size} folders", fontSize = 12.sp, color = MutedText)
        }
        if (loading) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Cyan)
            }
        } else if (videos.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Movie, null, tint = MutedText, modifier = Modifier.size(40.dp))
                    Text("No videos found", color = PrimaryText, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    Text("Videos on this device will appear here.", color = MutedText, fontSize = 13.sp)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                folders.forEach { (folder, folderVideos) ->
                    item(key = "folder:$folder") {
                        FolderRow(folder, folderVideos.size, expandedFolder == folder, onClick = { onFolderClick(folder) })
                    }
                    if (expandedFolder == folder) {
                        items(folderVideos, key = { it.id }) { video ->
                            VideoRow(video, onClick = { onVideoClick(video) })
                        }
                    }
                }
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onDeviceClick),
            color = Panel,
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Default.Cast, contentDescription = null, tint = Cyan, modifier = Modifier.size(23.dp))
                Column(Modifier.weight(1f)) {
                    Text("Device", color = PrimaryText, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    Text("Choose a TV or streaming device", color = MutedText, fontSize = 11.sp)
                }
                Text("›", color = MutedText, fontSize = 25.sp)
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun FilterPill(label: String, selected: Boolean) {
    Surface(color = if (selected) Cyan else PanelAlt, shape = RoundedCornerShape(24.dp)) {
        Text(label, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp), color = if (selected) Night else MutedText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun FolderRow(folder: String, count: Int, expanded: Boolean, onClick: () -> Unit) {
    Surface(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick), color = Panel, shape = RoundedCornerShape(14.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(46.dp).background(PanelAlt, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Folder, null, tint = Cyan, modifier = Modifier.size(24.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(folder, color = PrimaryText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("$count videos", color = MutedText, fontSize = 12.sp)
            }
            Text(if (expanded) "⌃" else "›", color = Cyan, fontSize = 22.sp)
        }
    }
}

@Composable
private fun VideoRow(video: LocalVideo, onClick: () -> Unit) {
    Surface(modifier = Modifier.fillMaxWidth().padding(start = 12.dp).clickable(onClick = onClick), color = PanelAlt, shape = RoundedCornerShape(12.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(56.dp, 44.dp).background(Color(0xFF0D1725), RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.PlayArrow, null, tint = Cyan, modifier = Modifier.size(25.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(video.name, color = PrimaryText, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${formatSize(video.sizeBytes)} · ${formatDuration(video.durationMs)}", color = MutedText, fontSize = 11.sp)
            }
            Icon(Icons.Default.PlayArrow, null, tint = MutedText)
        }
    }
}

@Composable
private fun PermissionScreen(onGrant: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Default.Movie, null, tint = Cyan, modifier = Modifier.size(52.dp))
        Spacer(Modifier.height(20.dp))
        Text("Your videos, ready to play", color = PrimaryText, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text("Allow video access so Castora can show your local library. Your files stay on your device.", color = MutedText, fontSize = 14.sp)
        Spacer(Modifier.height(22.dp))
        Button(onClick = onGrant, colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Night)) {
            Text("Allow video access")
        }
    }
}

@Composable
private fun DevicePickerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var devices by remember { mutableStateOf<List<DlnaDevice>>(emptyList()) }
    var scanning by remember { mutableStateOf(true) }
    var scanError by remember { mutableStateOf(false) }
    val castContext = remember {
        runCatching { CastContext.getSharedInstance(context) }.getOrNull()
    }
    val connectedCastName = remember(castContext) {
        runCatching { castContext?.sessionManager?.currentCastSession?.castDevice?.friendlyName }.getOrNull()
    }

    LaunchedEffect(scanning) {
        if (!scanning) return@LaunchedEffect
        scanError = false
        try {
            devices = withContext(Dispatchers.IO) { DlnaDiscovery.discover(context) }
        } catch (_: Exception) {
            scanError = true
        } finally {
            scanning = false
        }
    }

    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("‹", color = PrimaryText, fontSize = 28.sp, modifier = Modifier.clickable(onClick = onBack))
            Column(Modifier.weight(1f)) {
                Text("Devices", color = PrimaryText, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text("Same Wi-Fi network", color = MutedText, fontSize = 12.sp)
            }
            Text("↻", color = Cyan, fontSize = 22.sp, modifier = Modifier.clickable {
                scanning = true
                scanError = false
            })
        }

        Text("GOOGLE CAST", color = MutedText, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        Surface(color = Panel, shape = RoundedCornerShape(16.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Default.Cast, null, tint = Cyan, modifier = Modifier.size(24.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(connectedCastName ?: "Chromecast and Cast TVs", color = PrimaryText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(if (connectedCastName != null) "Connected through Google Cast" else "Device picker provided by Google Cast SDK", color = MutedText, fontSize = 11.sp)
                }
                AndroidView(
                    modifier = Modifier.size(44.dp),
                    factory = { viewContext ->
                        MediaRouteButton(viewContext).apply {
                            runCatching { CastButtonFactory.setUpMediaRouteButton(viewContext, this) }
                        }
                    }
                )
            }
        }

        HorizontalDivider(color = PanelAlt)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("DLNA / UPnP", color = PrimaryText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(if (scanning) "Scanning…" else "${devices.size} found", color = MutedText, fontSize = 11.sp)
        }
        when {
            scanning -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(color = Cyan)
                    Text("Searching your local network", color = MutedText, fontSize = 12.sp)
                }
            }
            devices.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Cast, null, tint = MutedText, modifier = Modifier.size(34.dp))
                    Text(if (scanError) "Couldn’t scan the network" else "No DLNA devices found", color = PrimaryText, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text("Check that your TV and phone use the same Wi-Fi.", color = MutedText, fontSize = 12.sp)
                    TextButton(onClick = {
                        scanning = true
                        scanError = false
                    }) { Text("Scan again", color = Cyan) }
                }
            }
            else -> LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(devices, key = { it.location }) { device ->
                    Surface(color = Panel, shape = RoundedCornerShape(14.dp)) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Default.Cast, null, tint = Cyan, modifier = Modifier.size(23.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(device.name, color = PrimaryText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(listOf(device.manufacturer, "DLNA / UPnP").filter { it.isNotBlank() }.joinToString(" · "), color = MutedText, fontSize = 11.sp)
                            }
                            Text("Found", color = MutedText, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
        Text("Device discovery is active. Playback handoff and remote commands are the next integration step; a device is never marked connected just because it was discovered.", color = MutedText, fontSize = 11.sp)
    }
}

@Composable
private fun VideoPlayerScreen(video: LocalVideo, onBack: () -> Unit) {
    val context = LocalContext.current
    val player = remember(video.uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(video.uri))
            prepare()
            playWhenReady = true
        }
    }
    LaunchedEffect(Unit) {
        (context as? ComponentActivity)?.window?.decorView?.systemUiVisibility =
            (View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
        (context as? ComponentActivity)?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    androidx.compose.runtime.DisposableEffect(player) {
        onDispose {
            player.release()
            (context as? ComponentActivity)?.window?.decorView?.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
            (context as? ComponentActivity)?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = true
                    controllerShowTimeoutMs = 2500
                    controllerAutoShow = true
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    setKeepContentOnPlayerReset(true)
                }
            },
            update = { it.player = player }
        )
        Text("‹", modifier = Modifier.align(Alignment.TopStart).padding(16.dp).clickable(onClick = onBack), color = PrimaryText, fontSize = 28.sp)
    }
}

private fun ComponentActivity.hasVideoPermission(): Boolean {
    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE
    return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED ||
        (Build.VERSION.SDK_INT >= 34 && ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED)
}

private fun queryVideos(context: Context): List<LocalVideo> {
    val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    } else {
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    }
    val projection = arrayOf(
        MediaStore.Video.Media._ID,
        MediaStore.Video.Media.DISPLAY_NAME,
        MediaStore.Video.Media.SIZE,
        MediaStore.Video.Media.DURATION,
        MediaStore.Video.VideoColumns.BUCKET_DISPLAY_NAME
    )
    val videos = mutableListOf<LocalVideo>()
    context.contentResolver.query(
        collection,
        projection,
        null,
        null,
        "${MediaStore.Video.Media.DATE_ADDED} DESC"
    )?.use { cursor ->
        val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
        val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
        val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
        val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
        val folderColumn = cursor.getColumnIndex(MediaStore.Video.VideoColumns.BUCKET_DISPLAY_NAME)
        while (cursor.moveToNext()) {
            val id = cursor.getLong(idColumn)
            val name = cursor.getString(nameColumn) ?: "Video"
            val folder = if (folderColumn >= 0) cursor.getString(folderColumn).orEmpty().ifBlank { "Other videos" } else "Other videos"
            videos += LocalVideo(
                id = id,
                name = name,
                uri = ContentUris.withAppendedId(collection, id),
                folder = folder,
                sizeBytes = cursor.getLong(sizeColumn),
                durationMs = cursor.getLong(durationColumn)
            )
        }
    }
    return videos
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.0f MB", bytes / (1024.0 * 1024.0))
    else -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
}

private fun formatDuration(ms: Long): String {
    val seconds = ms / 1000
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    return if (hours > 0) String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds % 60)
    else String.format(Locale.US, "%d:%02d", minutes, seconds % 60)
}
