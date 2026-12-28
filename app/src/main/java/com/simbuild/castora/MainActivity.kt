package com.simbuild.castora

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.DocumentsContract
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.layout.statusBars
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
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.framework.CastButtonFactory
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.MediaTrack
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import java.net.Inet4Address
import java.net.NetworkInterface

private var Night = Color(0xFF080D18)
private var Panel = Color(0xFF111A29)
private var PanelAlt = Color(0xFF182538)
private var Cyan = Color(0xFF55E6E0)
private var PrimaryText = Color(0xFFF3F7FC)
private var MutedText = Color(0xFF9BAABD)

private fun applyPalette(theme: String) {
    when (theme) {
        "amoled" -> { Night = Color(0xFF000000); Panel = Color(0xFF090909); PanelAlt = Color(0xFF141414); Cyan = Color.White; PrimaryText = Color.White; MutedText = Color(0xFFAAAAAA) }
        "light" -> { Night = Color(0xFFF5F6F8); Panel = Color.White; PanelAlt = Color(0xFFE9EDF2); Cyan = Color(0xFF1769AA); PrimaryText = Color(0xFF18202A); MutedText = Color(0xFF5E6875) }
        else -> { Night = Color(0xFF080D18); Panel = Color(0xFF111A29); PanelAlt = Color(0xFF182538); Cyan = Color(0xFF55E6E0); PrimaryText = Color(0xFFF3F7FC); MutedText = Color(0xFF9BAABD) }
    }
}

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
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val theme = getSharedPreferences("castora", Context.MODE_PRIVATE).getString("theme", "dark") ?: "dark"
        applyPalette(theme)
        val light = theme == "light"
        window.statusBarColor = if (theme == "amoled") android.graphics.Color.BLACK else if (light) android.graphics.Color.rgb(245,247,250) else android.graphics.Color.rgb(8, 13, 24)
        window.navigationBarColor = window.statusBarColor
        window.decorView.systemUiVisibility = if (light) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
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
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var hasPermission by remember { mutableStateOf(hasVideoPermission(context)) }
    var permissionAsked by remember { mutableStateOf(false) }
    var videos by remember { mutableStateOf<List<LocalVideo>>(emptyList()) }
    var selectedVideo by remember { mutableStateOf<LocalVideo?>(null) }
    var currentVideo by remember { mutableStateOf<LocalVideo?>(null) }
    var activeDlnaDevice by remember { mutableStateOf<DlnaDevice?>(null) }
    var dlnaConnected by remember { mutableStateOf(false) }
    var showDevices by remember { mutableStateOf(false) }
    var returnToRemoteAfterDeviceSelection by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var appTheme by remember { mutableStateOf(context.getSharedPreferences("castora", Context.MODE_PRIVATE).getString("theme", "dark") ?: "dark") }
    var folderTree by remember { mutableStateOf(context.getSharedPreferences("castora", Context.MODE_PRIVATE).getString("folder_tree", null)) }
    var showRemote by remember { mutableStateOf(false) }
    var showWebTab by remember { mutableStateOf(false) }
    var expandedFolder by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    BackHandler(enabled = showSettings || showRemote || showDevices || showWebTab) {
        when {
            showSettings -> showSettings = false
            showWebTab -> showWebTab = false
            showDevices -> {
                showDevices = false
                if (!returnToRemoteAfterDeviceSelection) showRemote = false
                returnToRemoteAfterDeviceSelection = false
            }
            showRemote -> showRemote = false
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            folderTree = uri.toString()
            context.getSharedPreferences("castora", Context.MODE_PRIVATE).edit().putString("folder_tree", folderTree).apply()
            if (hasPermission) scope.launch { loading = true; videos = withContext(Dispatchers.IO) { queryVideos(context, folderTree) }; loading = false }
        }
    }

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
            videos = withContext(Dispatchers.IO) { queryVideos(context, folderTree) }
            loading = false
        }
    }

    Box(Modifier.fillMaxSize().background(Night)) {
        when {
            showSettings -> SettingsScreen(
                appTheme = appTheme,
                folderTree = folderTree,
                onThemeChange = { theme -> appTheme = theme; applyPalette(theme); (context as? ComponentActivity)?.window?.let { window -> val light = theme == "light"; window.statusBarColor = if (theme == "amoled") android.graphics.Color.BLACK else if (light) android.graphics.Color.rgb(245,247,250) else android.graphics.Color.rgb(8,13,24); window.navigationBarColor = window.statusBarColor; window.decorView.systemUiVisibility = if (light) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0 }; context.getSharedPreferences("castora", Context.MODE_PRIVATE).edit().putString("theme", theme).apply() },
                onChooseFolder = { folderPicker.launch(null) },
                onClearFolder = { folderTree = null; context.getSharedPreferences("castora", Context.MODE_PRIVATE).edit().remove("folder_tree").apply(); scope.launch { loading = true; videos = withContext(Dispatchers.IO) { queryVideos(context, null) }; loading = false } },
                onBack = { showSettings = false }
            )
            showDevices -> DevicePickerScreen(
                onBack = {
                    showDevices = false
                    if (!returnToRemoteAfterDeviceSelection) showRemote = false
                    returnToRemoteAfterDeviceSelection = false
                },
                onDlnaDeviceSelected = { device ->
                    val switchingFromRemote = returnToRemoteAfterDeviceSelection
                    // Switching to DLNA should not leave an old Google Cast session taking priority.
                    runCatching { CastContext.getSharedInstance(context).sessionManager.endCurrentSession(true) }
                    activeDlnaDevice = device
                    dlnaConnected = false
                    showDevices = false
                    returnToRemoteAfterDeviceSelection = false
                    if (!switchingFromRemote) currentVideo = null
                    showRemote = true

                    val videoToResume = if (switchingFromRemote) currentVideo else null
                    if (videoToResume != null) scope.launch {
                        try {
                            val streamUrl = withContext(Dispatchers.IO) {
                                LocalMediaHttpServer.urlFor(context, videoToResume)
                            }
                            withContext(Dispatchers.IO) {
                                DlnaController.play(
                                    device,
                                    streamUrl,
                                    videoToResume.name,
                                    context.contentResolver.getType(videoToResume.uri) ?: "video/mp4"
                                )
                            }
                            dlnaConnected = true
                        } catch (error: Exception) {
                            dlnaConnected = false
                            Toast.makeText(
                                context,
                                "Couldn't switch receiver: ${error.message ?: "playback was rejected"}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            )
            showWebTab -> WebTabScreen(onBack = { showWebTab = false })
            showRemote -> RemoteControlScreen(
                device = activeDlnaDevice,
                connected = dlnaConnected,
                video = currentVideo,
                videos = videos,
                onPlayVideo = { video ->
                    currentVideo = video
                    if (CastMediaSender.isConnected(context)) {
                        CastMediaSender.play(context, video)
                    } else {
                        val target = activeDlnaDevice
                        if (target != null) scope.launch {
                            try {
                                val streamUrl = withContext(Dispatchers.IO) { LocalMediaHttpServer.urlFor(context, video) }
                                withContext(Dispatchers.IO) {
                                    DlnaController.play(target, streamUrl, video.name, context.contentResolver.getType(video.uri) ?: "video/mp4")
                                }
                                dlnaConnected = true
                            } catch (error: Exception) {
                                dlnaConnected = false
                                Toast.makeText(context, "Playback failed: ${error.message ?: "receiver rejected the video"}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                },
                onBack = { showRemote = false },
                onChangeDevice = {
                    returnToRemoteAfterDeviceSelection = true
                    showDevices = true
                }
            )
            !hasPermission -> PermissionScreen(onGrant = { requestMediaPermission() })
            else -> LibraryScreen(
                videos = videos,
                loading = loading,
                expandedFolder = expandedFolder,
                onFolderClick = { folder ->
                    expandedFolder = if (expandedFolder == folder) null else folder
                },
                onSettingsClick = { showSettings = true },
                onVideoClick = { video ->
                    currentVideo = video
                    val dlnaTarget = activeDlnaDevice
                    when {
                        dlnaTarget != null -> scope.launch {
                            try {
                                val streamUrl = withContext(Dispatchers.IO) {
                                    LocalMediaHttpServer.urlFor(context, video)
                                }
                                withContext(Dispatchers.IO) {
                                    DlnaController.play(
                                        dlnaTarget,
                                        streamUrl,
                                        video.name,
                                        context.contentResolver.getType(video.uri) ?: "video/mp4"
                                    )
                                }
                                dlnaConnected = true
                                showRemote = true
                            } catch (error: Exception) {
                                dlnaConnected = false
                                Toast.makeText(
                                    context,
                                    "Castora couldn't start playback: ${error.message ?: "receiver rejected the video"}",
                                    Toast.LENGTH_LONG
                                ).show()
                                showRemote = true
                            }
                        }
                        CastMediaSender.isConnected(context) -> {
                            if (runCatching { CastMediaSender.play(context, video) }.getOrDefault(false)) {
                                showRemote = true
                            } else {
                                showRemote = true
                            }
                        }
                        else -> showRemote = true
                    }
                },
                onDeviceClick = { showDevices = true },
                onWebClick = { showWebTab = true }
            )
        }
    }
}

@Composable
private fun SettingsScreen(
    appTheme: String,
    folderTree: String?,
    onThemeChange: (String) -> Unit,
    onChooseFolder: () -> Unit,
    onClearFolder: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("‹", color = PrimaryText, fontSize = 30.sp, modifier = Modifier.clickable(onClick = onBack))
            Spacer(Modifier.size(14.dp))
            Column {
                Text("Settings", color = PrimaryText, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                Text("Make Castora feel right for you", color = MutedText, fontSize = 12.sp)
            }
        }
        Text("APPEARANCE", color = MutedText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Surface(color = Panel, shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("App theme", color = PrimaryText, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text("Choose a comfortable look", color = MutedText, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("amoled" to "AMOLED", "dark" to "Dark", "light" to "White").forEach { (theme, label) ->
                        Surface(
                            modifier = Modifier.weight(1f).clickable { onThemeChange(theme) },
                            color = if (appTheme == theme) Cyan.copy(alpha = 0.18f) else PanelAlt,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(Modifier.padding(9.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (theme == "light") Icons.Default.LightMode else Icons.Default.DarkMode, null, tint = Cyan, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(5.dp))
                                Text(label, color = PrimaryText, fontWeight = FontWeight.Medium, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
        Text("VIDEO LIBRARY", color = MutedText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Surface(color = Panel, shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Library location", color = PrimaryText, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text(folderTree?.let { runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(it)).substringAfter(":", "Selected folder") }.getOrDefault("Custom folder selected") } ?: "All video folders on this device", color = MutedText, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Button(onClick = onChooseFolder, colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Night), modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Folder, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Choose folder")
                }
                if (folderTree != null) TextButton(onClick = onClearFolder) { Text("Show all folders", color = Cyan) }
            }
        }
        Text("CASTING", color = MutedText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Surface(color = Panel, shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Receiver compatibility", color = PrimaryText, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text("Google Cast and DLNA are separate. The receiver controls which audio, subtitle, aspect-ratio and volume options are supported.", color = MutedText, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.weight(1f))
        Text("Castora · Simple video casting", color = MutedText, fontSize = 11.sp, modifier = Modifier.padding(bottom = 12.dp))
    }
}

@Composable
private fun LibraryScreen(
    videos: List<LocalVideo>,
    loading: Boolean,
    expandedFolder: String?,
    onFolderClick: (String) -> Unit,
    onVideoClick: (LocalVideo) -> Unit,
    onDeviceClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onWebClick: () -> Unit
) {
    val folders = remember(videos) { videos.groupBy { it.folder }.toSortedMap(String.CASE_INSENSITIVE_ORDER) }
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("Castora", fontSize = 23.sp, fontWeight = FontWeight.SemiBold, color = PrimaryText)
                Text("Your videos, all in one place", fontSize = 13.sp, color = MutedText)
            }
            Icon(Icons.Default.Settings, contentDescription = "Settings", tint = Cyan, modifier = Modifier.size(26.dp).clickable(onClick = onSettingsClick))
        }
        Surface(modifier = Modifier.fillMaxWidth().clickable(onClick = onWebClick), color = Panel, shape = RoundedCornerShape(16.dp)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Default.Search, contentDescription = null, tint = Cyan, modifier = Modifier.size(22.dp))
                Column(Modifier.weight(1f)) {
                    Text("New Tab · Web", color = PrimaryText, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                    Text("Open websites or paste a video link", color = MutedText, fontSize = 12.sp)
                }
                Text("›", color = MutedText, fontSize = 25.sp)
            }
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
private fun WebTabScreen(onBack: () -> Unit) {
    var address by remember { mutableStateOf("") }
    var currentUrl by remember { mutableStateOf("https://www.google.com") }
    var webView by remember { mutableStateOf<WebView?>(null) }
    val shortcuts = listOf(
        "Google" to "https://www.google.com",
        "YouTube" to "https://m.youtube.com",
        "Wikipedia" to "https://www.wikipedia.org",
        "Reddit" to "https://www.reddit.com",
        "Instagram" to "https://www.instagram.com",
        "Facebook" to "https://www.facebook.com"
    )
    fun openAddress(raw: String) {
        val value = raw.trim()
        if (value.isBlank()) return
        currentUrl = when {
            value.startsWith("https://", true) || value.startsWith("http://", true) -> value
            value.contains(" ") || !value.contains(".") -> "https://www.google.com/search?q=" + Uri.encode(value)
            else -> "https://$value"
        }
        address = currentUrl
    }
    Column(
        Modifier.fillMaxSize().background(Night).windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("‹", color = PrimaryText, fontSize = 30.sp, modifier = Modifier.clickable(onClick = onBack))
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text("New Tab", color = PrimaryText, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text("Browse and play web videos", color = MutedText, fontSize = 12.sp)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("Search or paste video link", color = MutedText, fontSize = 13.sp) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = PrimaryText, unfocusedTextColor = PrimaryText,
                    focusedBorderColor = Cyan, unfocusedBorderColor = PanelAlt,
                    cursorColor = Cyan, focusedContainerColor = Panel, unfocusedContainerColor = Panel
                )
            )
            Button(onClick = { openAddress(address); webView?.let { it.loadUrl(currentUrl) } }, colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Night)) {
                Text("Go")
            }
        }
        if (currentUrl == "https://www.google.com") {
            Text("QUICK ACCESS", color = MutedText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                shortcuts.chunked(3).forEach { rowItems ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowItems.forEach { (label, url) ->
                            Surface(
                                modifier = Modifier.weight(1f).clickable {
                                    address = url
                                    currentUrl = url
                                    webView?.loadUrl(url)
                                },
                                color = Panel, shape = RoundedCornerShape(12.dp)
                            ) {
                                Box(Modifier.padding(vertical = 14.dp, horizontal = 4.dp), contentAlignment = Alignment.Center) {
                                    Text(label, color = PrimaryText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        AndroidView(
            modifier = Modifier.fillMaxWidth().weight(1f),
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.loadsImagesAutomatically = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {}
                    webView = this
                    loadUrl(currentUrl)
                }
            },
            update = { view ->
                webView = view
                if (view.url != currentUrl) view.loadUrl(currentUrl)
            }
        )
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
private fun DevicePickerScreen(onBack: () -> Unit, onDlnaDeviceSelected: (DlnaDevice) -> Unit) {
    val context = LocalContext.current
    var devices by remember { mutableStateOf<List<DlnaDevice>>(emptyList()) }
    var scanning by remember { mutableStateOf(true) }
    var scanError by remember { mutableStateOf(false) }
    var showConnectionDoctor by remember { mutableStateOf(false) }
    var connectionReport by remember { mutableStateOf("") }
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
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("‹", color = PrimaryText, fontSize = 28.sp, modifier = Modifier.clickable(onClick = onBack))
            Column(Modifier.weight(1f)) {
                Text("Devices", color = PrimaryText, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text("Same local network · phone hotspot supported", color = MutedText, fontSize = 12.sp)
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
            Text("DLNA", color = PrimaryText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(if (scanning) "Scanning…" else "${devices.size} found", color = MutedText, fontSize = 11.sp)
        }
        when {
            scanning -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(color = Cyan)
                    Text("Searching Wi-Fi and hotspot network interfaces", color = MutedText, fontSize = 12.sp)
                }
            }
            devices.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Cast, null, tint = MutedText, modifier = Modifier.size(34.dp))
                    Text(if (scanError) "Couldn’t scan the network" else "No DLNA devices found", color = PrimaryText, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text("For Beam on your laptop: connect it to this phone hotspot, start Beam DLNA receiver, then scan again. Some hotspot firmware blocks device discovery.", color = MutedText, fontSize = 12.sp)
                    TextButton(onClick = {
                        scanning = true
                        scanError = false
                    }) { Text("Scan again", color = Cyan) }
                }
            }
            else -> LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(devices, key = { it.location }) { device ->
                    Surface(modifier = Modifier.fillMaxWidth().clickable { onDlnaDeviceSelected(device) }, color = Panel, shape = RoundedCornerShape(14.dp)) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Default.Cast, null, tint = Cyan, modifier = Modifier.size(23.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(device.name, color = PrimaryText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(listOf(device.manufacturer, "DLNA").filter { it.isNotBlank() }.joinToString(" · "), color = MutedText, fontSize = 11.sp)
                            }
                            Text("Connect", color = Cyan, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
        Text("Discovery is not the same as connection. Select a DLNA receiver, then choose a video to send.", color = MutedText, fontSize = 11.sp)
        TextButton(onClick = {
            val addresses = runCatching {
                NetworkInterface.getNetworkInterfaces().toList()
                    .filter { it.isUp && !it.isLoopback }
                    .flatMap { iface ->
                        iface.inetAddresses.toList()
                            .filterIsInstance<Inet4Address>()
                            .filter { !it.isLoopbackAddress && it.isSiteLocalAddress }
                            .map { "${iface.name}: ${it.hostAddress}" }
                    }.distinct()
            }.getOrDefault(emptyList())
            connectionReport = (listOf(
                if (addresses.isEmpty()) "No private IPv4 address found." else "Phone local IPv4 addresses:"
            ) + addresses + listOf(
                "",
                "Hotspot checklist:",
                "• Connect laptop to this phone's hotspot.",
                "• Start Beam and enable its DLNA receiver.",
                "• Allow Beam through the laptop firewall on Private networks.",
                "• Tap Scan again.",
                "",
                "If Beam still isn't listed, hotspot firmware may block SSDP multicast. Use the same Wi-Fi network or manual receiver discovery."
            )).joinToString("\n")
            showConnectionDoctor = true
        }) { Text("Connection Doctor · IP check", color = Cyan) }
    }
    if (showConnectionDoctor) {
        AlertDialog(
            onDismissRequest = { showConnectionDoctor = false },
            title = { Text("Connection Doctor") },
            text = { Text(connectionReport, color = MutedText) },
            confirmButton = { TextButton(onClick = { showConnectionDoctor = false; scanning = true; scanError = false }) { Text("Scan again", color = Cyan) } },
            dismissButton = { TextButton(onClick = { showConnectionDoctor = false }) { Text("Close") } }
        )
    }
}

@Composable
private fun RemoteControlScreen(
    device: DlnaDevice?,
    connected: Boolean,
    video: LocalVideo?,
    videos: List<LocalVideo>,
    onPlayVideo: (LocalVideo) -> Unit,
    onBack: () -> Unit,
    onChangeDevice: () -> Unit
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val castConnected = CastMediaSender.isConnected(context)
    val castName = CastMediaSender.connectedDeviceName(context)
    var playing by remember { mutableStateOf(true) }
    var volume by remember { mutableStateOf(0.65f) }
    var tracks by remember { mutableStateOf<List<MediaTrack>>(emptyList()) }
    var showAudioPicker by remember { mutableStateOf(false) }
    var showSubtitlePicker by remember { mutableStateOf(false) }
    var showPlaylist by remember { mutableStateOf(false) }
    var positionMs by remember(video?.uri) { mutableStateOf(0L) }
    var durationMs by remember(video?.uri) { mutableStateOf(video?.durationMs ?: 0L) }
    var lastTransportState by remember(video?.uri) { mutableStateOf("UNKNOWN") }
    var notice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(castConnected, video?.uri) {
        tracks = CastMediaSender.tracks(context)
    }

    LaunchedEffect(device, connected, castConnected, video?.uri, videos) {
        while (true) {
            if (!castConnected && connected && device != null) {
                val status = withContext(Dispatchers.IO) { DlnaController.queryPlaybackStatus(device) }
                if (status != null) {
                    positionMs = status.positionMs
                    if (status.durationMs > 0L) durationMs = status.durationMs
                    playing = status.state.equals("PLAYING", true)
                    val previousState = lastTransportState
                    lastTransportState = status.state
                    if (previousState.equals("PLAYING", true) && status.state.equals("STOPPED", true)) {
                        val index = videos.indexOfFirst { it.id == video?.id }
                        videos.getOrNull(index + 1)?.let { next ->
                            onPlayVideo(next)
                            positionMs = 0L
                            durationMs = next.durationMs
                        }
                    }
                }
            }
            delay(2000)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("‹", color = PrimaryText, fontSize = 28.sp, modifier = Modifier.clickable(onClick = onBack))
            Column(Modifier.weight(1f)) {
                Text("Remote", color = PrimaryText, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text("Playback controls", color = MutedText, fontSize = 12.sp)
            }
        }

        Surface(color = Panel, shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(if (castConnected || connected) "CONNECTED TO" else "SELECTED DEVICE", color = MutedText, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                Text(castName ?: device?.name ?: "No active device", color = PrimaryText, fontSize = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (castConnected) "Google Cast" else if (connected) "DLNA · connected" else if (device != null) "DLNA · ready to cast" else "Choose a device to begin", color = Cyan, fontSize = 12.sp)
                TextButton(onClick = onChangeDevice, modifier = Modifier.align(Alignment.Start)) {
                    Text("Change device", color = Cyan)
                }
            }
        }

        Surface(color = PanelAlt, shape = RoundedCornerShape(16.dp)) {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(68.dp).background(Color(0xFF0D1725), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Movie, null, tint = Cyan, modifier = Modifier.size(30.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(video?.name ?: "Nothing playing yet", color = PrimaryText, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(if (video != null) "Selected from Home" else "Select a video from Home", color = MutedText, fontSize = 12.sp)
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().background(PanelAlt, RoundedCornerShape(14.dp)).padding(8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).clickable { onChangeDevice() }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.Cast, null, tint = Cyan, modifier = Modifier.size(24.dp))
                Text("Device", color = PrimaryText, fontSize = 11.sp)
            }
            Column(Modifier.weight(1f).clickable { showPlaylist = true }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.Movie, null, tint = PrimaryText, modifier = Modifier.size(24.dp))
                Text("Playlist", color = PrimaryText, fontSize = 11.sp)
            }
            Column(Modifier.weight(1f).clickable { showSubtitlePicker = true }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.Subtitles, null, tint = PrimaryText, modifier = Modifier.size(24.dp))
                Text("Subtitle", color = PrimaryText, fontSize = 11.sp)
            }
            Column(Modifier.weight(1f).clickable { showAudioPicker = true }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.Tune, null, tint = PrimaryText, modifier = Modifier.size(24.dp))
                Text("Audio track", color = PrimaryText, fontSize = 11.sp)
            }
        }

        Spacer(Modifier.height(24.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(
                Modifier.size(250.dp).background(Color(0xFF35383D), RoundedCornerShape(125.dp)).padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Surface(
                        modifier = Modifier.size(64.dp).clickable {
                            if (castConnected) {
                                val pos = runCatching { (CastContext.getSharedInstance(context).sessionManager.currentCastSession?.remoteMediaClient?.approximateStreamPosition ?: 0L) - 10_000L }.getOrDefault(0L).coerceAtLeast(0L)
                                CastMediaSender.seek(context, pos)
                            } else if (device != null) scope.launch { runCatching { withContext(Dispatchers.IO) { DlnaController.seek(device, 0L) } } }
                        }, color = Color(0xFF41454B), shape = RoundedCornerShape(50)
                    ) { Box(contentAlignment = Alignment.Center) { Text("⏮", color = PrimaryText, fontSize = 22.sp) } }
                    Surface(
                        modifier = Modifier.size(82.dp).clickable {
                            playing = !playing
                            if (castConnected) { if (playing) CastMediaSender.resume(context) else CastMediaSender.pause(context) }
                            else if (device != null) scope.launch {
                                runCatching { withContext(Dispatchers.IO) { if (playing) DlnaController.resume(device) else DlnaController.pause(device) } }
                                    .onFailure { notice = "Playback control failed: ${it.message ?: "receiver did not respond"}" }
                            }
                        }, color = Color(0xFF41454B), shape = RoundedCornerShape(50)
                    ) { Box(contentAlignment = Alignment.Center) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = null, tint = PrimaryText, modifier = Modifier.size(38.dp)) } }
                    Surface(
                        modifier = Modifier.size(64.dp).clickable {
                            if (castConnected) {
                                val pos = runCatching { (CastContext.getSharedInstance(context).sessionManager.currentCastSession?.remoteMediaClient?.approximateStreamPosition ?: 0L) + 10_000L }.getOrDefault(10_000L)
                                CastMediaSender.seek(context, pos)
                            } else if (device != null && video != null) scope.launch {
                                runCatching { withContext(Dispatchers.IO) { DlnaController.seek(device, 10_000L) } }
                                    .onFailure { notice = "Seek failed: ${it.message ?: "receiver did not respond"}" }
                            }
                        }, color = Color(0xFF41454B), shape = RoundedCornerShape(50)
                    ) { Box(contentAlignment = Alignment.Center) { Text("⏭", color = PrimaryText, fontSize = 22.sp) } }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("−", color = PrimaryText, fontSize = 22.sp, modifier = Modifier.clickable { volume = (volume - 0.1f).coerceAtLeast(0f); if (castConnected) CastMediaSender.setVolume(context, volume.toDouble()) })
            Slider(value = volume, onValueChange = { volume = it; if (castConnected) CastMediaSender.setVolume(context, it.toDouble()) }, modifier = Modifier.weight(1f), enabled = castConnected)
            Text("+", color = PrimaryText, fontSize = 22.sp, modifier = Modifier.clickable { volume = (volume + 0.1f).coerceAtMost(1f); if (castConnected) CastMediaSender.setVolume(context, volume.toDouble()) })
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Slider(
                value = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
                onValueChange = { fraction -> positionMs = (durationMs * fraction).toLong() },
                onValueChangeFinished = {
                    if (durationMs > 0L) {
                        val target = positionMs
                        if (castConnected) CastMediaSender.seek(context, target)
                        else if (device != null) scope.launch {
                            runCatching { withContext(Dispatchers.IO) { DlnaController.seek(device, target) } }
                                .onFailure { notice = "Seek failed: ${it.message ?: "receiver does not support seeking"}" }
                        }
                    }
                },
                enabled = durationMs > 0L && (castConnected || (connected && device != null)),
                modifier = Modifier.fillMaxWidth()
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatDuration(positionMs), color = MutedText, fontSize = 11.sp)
                Text(formatDuration(durationMs), color = MutedText, fontSize = 11.sp)
            }
            Text(if (castConnected) "Google Cast · status from Cast session" else if (connected) "DLNA · receiver status sync every 2 seconds when supported" else "Connect to a receiver to sync playback", color = MutedText, fontSize = 10.sp)
        }

        TextButton(onClick = {
            if (castConnected) CastMediaSender.stop(context)
            if (device != null) scope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { DlnaController.stop(device) } }
            notice = "Stop command sent."
        }) { Text("Stop playback", color = MutedText) }
        Spacer(Modifier.height(12.dp))
    }

    if (showPlaylist) {
        AlertDialog(
            onDismissRequest = { showPlaylist = false },
            title = { Text("Playlist · ${videos.size} videos") },
            text = {
                if (videos.isEmpty()) Text("No videos found in your library.", color = MutedText)
                else LazyColumn(Modifier.height(320.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(videos, key = { it.id }) { item ->
                        TextButton(onClick = {
                            onPlayVideo(item)
                            positionMs = 0L
                            durationMs = item.durationMs
                            showPlaylist = false
                        }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(item.name, color = PrimaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(formatDuration(item.durationMs), color = MutedText, fontSize = 11.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showPlaylist = false }) { Text("Close") } }
        )
    }
    if (showAudioPicker) {
        val audioTracks = tracks.filter { it.type == MediaTrack.TYPE_AUDIO }
        AlertDialog(
            onDismissRequest = { showAudioPicker = false },
            title = { Text("Audio track") },
            text = {
                if (!castConnected || audioTracks.isEmpty()) Text("The connected receiver has not reported selectable audio tracks.", color = MutedText)
                else Column { audioTracks.forEach { track ->
                    TextButton(onClick = {
                        CastMediaSender.activateTrack(context, track.id, MediaTrack.TYPE_AUDIO)
                        showAudioPicker = false
                    }) { Text(listOfNotNull(track.name, track.language).joinToString(" · ").ifBlank { "Audio track ${track.id}" }) }
                } }
            },
            confirmButton = { TextButton(onClick = { showAudioPicker = false }) { Text("Close") } }
        )
    }
    if (showSubtitlePicker) {
        val subtitleTracks = tracks.filter { it.type == MediaTrack.TYPE_TEXT }
        AlertDialog(
            onDismissRequest = { showSubtitlePicker = false },
            title = { Text("Subtitles") },
            text = {
                Column {
                    TextButton(onClick = {
                        CastMediaSender.activateTrack(context, null, MediaTrack.TYPE_TEXT)
                        showSubtitlePicker = false
                    }) { Text("Off") }
                    if (!castConnected || subtitleTracks.isEmpty()) {
                        Text("The connected receiver has not reported selectable subtitle tracks.", color = MutedText)
                    } else subtitleTracks.forEach { track ->
                        TextButton(onClick = {
                            CastMediaSender.activateTrack(context, track.id, MediaTrack.TYPE_TEXT)
                            showSubtitlePicker = false
                        }) { Text(listOfNotNull(track.name, track.language).joinToString(" · ").ifBlank { "Subtitle ${track.id}" }) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSubtitlePicker = false }) { Text("Close") } }
        )
    }
    notice?.let { message ->
        AlertDialog(
            onDismissRequest = { notice = null },
            title = { Text("Playback") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { notice = null }) { Text("OK") } }
        )
    }
}

private fun hasVideoPermission(context: android.content.Context): Boolean {
    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE
    return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED ||
        (Build.VERSION.SDK_INT >= 34 && ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED)
}

private fun queryVideos(context: Context, folderTree: String? = null): List<LocalVideo> {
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
