package com.simbuild.castora

import android.content.Context
import android.content.MutableContextWrapper
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

private val VIDEO_LINK = Regex("\\.(mp4|m4v|webm|mkv|mov|m3u8|mpd|m3u|mp4v|ogv)(?:[?#].*)?$|\\.ism/manifest(?:[?#].*)?$", RegexOption.IGNORE_CASE)
private const val HOME = "https://www.google.com"
private const val PREFS = "castora"
private const val MAX_SITES = 20

/** Lightweight browser with persistent bookmarks/recent sites and detected media URLs. */
@Composable
internal fun WebTabScreen(onBack: () -> Unit, onCast: (LocalVideo) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE) }
    var address by Session::webAddress
    var webView by remember { mutableStateOf(Session.webView) }
    var pageTitle by Session::webTitle
    var pageError by Session::webError
    var bookmarks by remember { mutableStateOf(prefs.getString("web_bookmarks", "").orEmpty().split("\n").filter { it.startsWith("http") }.distinct()) }
    var recentSites by remember { mutableStateOf(prefs.getString("web_recent", "").orEmpty().split("\n").filter { it.startsWith("http") }.distinct()) }
    val found = Session.webFound
    var dimmed by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf<Pair<View, WebChromeClient.CustomViewCallback>?>(null) }
    val mirror = needsMirroring(address)
    var showFound by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val isBookmarked = address in bookmarks

    // Pages opened from inside the WebView are saved by it; reload the chips to match.
    LaunchedEffect(address) {
        recentSites = prefs.getString("web_recent", "").orEmpty().split("\n").filter { it.startsWith("http") }.distinct()
    }
    fun rememberSite(url: String) {
        if (!url.startsWith("http")) return
        val updated = (listOf(url) + recentSites.filterNot { it == url }).take(MAX_SITES)
        recentSites = updated
        prefs.edit().putString("web_recent", updated.joinToString("\n")).apply()
    }
    fun open(raw: String) {
        val value = raw.trim()
        if (value.isBlank()) return
        val url = when {
            value.startsWith("https://", true) || value.startsWith("http://", true) -> value
            value.contains(" ") || !value.contains(".") -> "$HOME/search?q=" + Uri.encode(value)
            else -> "https://$value"
        }
        address = url
        pageError = null
        rememberSite(url)
        focus.clearFocus()
        webView?.loadUrl(url)
    }
    fun toggleBookmark() {
        val url = address.trim()
        if (!url.startsWith("http")) return
        val updated = if (url in bookmarks) bookmarks - url else (listOf(url) + bookmarks).take(MAX_SITES)
        bookmarks = updated
        prefs.edit().putString("web_bookmarks", updated.joinToString("\n")).apply()
        Toast.makeText(context, if (url in updated) "Bookmark saved" else "Bookmark removed", Toast.LENGTH_SHORT).show()
    }
    fun setImmersive(on: Boolean) {
        val activity = context.findActivity() ?: return
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (on) {
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            bars.show(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            if (!dimmed) activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
    fun exitFullscreen() {
        if (fullscreen != null) setImmersive(false)
        fullscreen?.let { (view, callback) ->
            (view.parent as? ViewGroup)?.removeView(view)
            callback.onCustomViewHidden()
        }
        fullscreen = null
    }
    BackHandler {
        when {
            fullscreen != null -> exitFullscreen()
            webView?.canGoBack() == true -> webView?.goBack()
            else -> onBack()
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            exitFullscreen()
            setScreenDimmed(context, false)
        }
    }

    Column(
        Modifier.fillMaxSize().background(Night).windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Back", tint = PrimaryText) }
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("Search or paste video link", color = MutedText, fontSize = 13.sp) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { open(address) }),
                shape = RoundedCornerShape(24.dp)
            )
            TextButton(onClick = { open(address) }) { Text("Go", color = Cyan) }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(onClick = { toggleBookmark() }, enabled = address.startsWith("http")) {
                Icon(if (isBookmarked) Icons.Filled.Star else Icons.Filled.StarBorder, "Bookmark", tint = Cyan)
            }
            TextButton(onClick = { showBookmarks = !showBookmarks }) { Text(if (showBookmarks) "Recent sites" else "Bookmarks", color = Cyan) }
            TextButton(onClick = { webView?.goBack() }, enabled = webView?.canGoBack() == true) { Text("Back", color = PrimaryText) }
            TextButton(onClick = { webView?.goForward() }, enabled = webView?.canGoForward() == true) { Text("Forward", color = PrimaryText) }
            TextButton(onClick = { webView?.reload(); pageError = null }) { Text("Reload", color = PrimaryText) }
        }
        val quickSites = if (showBookmarks) bookmarks else (listOf("https://www.google.com", "https://www.youtube.com", "https://archive.org/details/movies") + recentSites).distinct().take(12)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (quickSites.isEmpty()) {
                Text(if (showBookmarks) "No bookmarks yet — tap ☆ to save a page." else "Recent pages will appear here.", color = MutedText, fontSize = 12.sp, modifier = Modifier.padding(8.dp))
            }
            quickSites.forEach { url ->
                val label = runCatching { Uri.parse(url).host?.removePrefix("www.") ?: url }.getOrDefault(url)
                Surface(Modifier.clickable { open(url) }, color = Panel, shape = RoundedCornerShape(20.dp)) {
                    Text(label, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), color = PrimaryText, fontSize = 12.sp, maxLines = 1)
                }
            }
        }
        pageError?.let {
            Surface(color = Panel, shape = RoundedCornerShape(12.dp)) {
                Text("${it}. Some websites block embedded browsers or require a supported app.", Modifier.padding(10.dp), color = MutedText, fontSize = 12.sp)
            }
        }
        AndroidView(
            modifier = Modifier.fillMaxWidth().weight(1f),
            factory = { viewContext ->
                // A swappable context: dialogs need the Activity, but the WebView must not keep it alive.
                val view = Session.webView?.also { (it.context as MutableContextWrapper).baseContext = viewContext }
                    ?: createWebView(MutableContextWrapper(viewContext)).also { Session.webView = it }
                (view.parent as? ViewGroup)?.removeView(view)
                view.webChromeClient = object : WebChromeClient() {
                    override fun onShowCustomView(custom: View, callback: CustomViewCallback) {
                        val root = viewContext.findActivity()?.window?.decorView as? ViewGroup ?: return callback.onCustomViewHidden()
                        custom.setBackgroundColor(android.graphics.Color.BLACK)
                        root.addView(custom, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                        fullscreen = custom to callback
                        setImmersive(true)
                    }
                    override fun onHideCustomView() { exitFullscreen() }
                }
                webView = view
                view
            },
            // The WebView is kept for next time; only detach the screen-specific callbacks.
            onRelease = {
                it.webChromeClient = WebChromeClient()
                (it.context as MutableContextWrapper).baseContext = it.context.applicationContext
            }
        )
        if (mirror) {
            Text(
                "This site can't send a video link to a TV. Mirror the screen, then play it here in full screen.",
                color = MutedText, fontSize = 12.sp
            )
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (mirror || found.isEmpty()) {
                Button(
                    onClick = { openScreenMirroring(context) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Night)
                ) { Text("Mirror screen") }
                OutlinedButton(
                    onClick = {
                        dimmed = !dimmed
                        setScreenDimmed(context, dimmed)
                    }
                ) { Text(if (dimmed) "Brighten" else "Dim screen", color = PrimaryText) }
            } else {
                Button(
                    onClick = { showFound = true },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Night)
                ) {
                    Icon(Icons.Filled.Cast, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Choose video to cast (${found.size})")
                }
                OutlinedButton(onClick = { openScreenMirroring(context) }) { Text("Mirror", color = PrimaryText) }
            }
        }
    }
    if (showFound) {
        AlertDialog(
            onDismissRequest = { showFound = false },
            title = { Text("Detected media streams") },
            text = {
                Column {
                    Text("Direct streams only. Login-protected and DRM streams may not play on TVs.", color = MutedText, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                    androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        items(found.size) { i ->
                            val url = found[i]
                            val name = Uri.parse(url).lastPathSegment?.takeIf { it.isNotBlank() } ?: pageTitle.ifBlank { "Web video ${ i + 1 }" }
                            TextButton(onClick = {
                                showFound = false
                                onCast(LocalVideo(-1L - url.hashCode().toLong().and(0xffffffffL), name, Uri.parse(url), "Web", 0L, 0L))
                            }) { Text(name, color = PrimaryText, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showFound = false }) { Text("Close") } }
        )
    }
}

private fun addFound(url: String) {
    val found = Session.webFound
    if ((url.startsWith("http://") || url.startsWith("https://")) && VIDEO_LINK.containsMatchIn(url) &&
        !needsMirroring(Session.webAddress) && url !in found && found.size < 40
    ) found.add(url)
}

private fun saveRecent(context: Context, url: String) {
    if (!url.startsWith("http")) return
    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val old = prefs.getString("web_recent", "").orEmpty().split("\n").filter { it.startsWith("http") }
    prefs.edit().putString("web_recent", (listOf(url) + old.filterNot { it == url }).distinct().take(MAX_SITES).joinToString("\n")).apply()
}

/** Built once per process. It only talks to [Session], so it can outlive the screen. */
private fun createWebView(context: Context): WebView = WebView(context).apply {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.useWideViewPort = true
    settings.loadWithOverviewMode = true
    settings.mediaPlaybackRequiresUserGesture = true
    // Direct download links that the page serves as video are castable too.
    setDownloadListener { url, _, _, mimeType, _ ->
        val playable = mimeType.orEmpty().let { it.startsWith("video/", true) || it.contains("mpegurl", true) }
        val found = Session.webFound
        if (playable && url.startsWith("http") && !needsMirroring(url) && url !in found && found.size < 40) found.add(url)
    }
    webViewClient = object : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val url = request.url.toString()
            if (VIDEO_LINK.containsMatchIn(url)) view.post { addFound(url) }
            return null
        }
        override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
            Session.webError = null
            Session.webFound.clear()
            Session.webAddress = url
            saveRecent(view.context, url)
            addFound(url)
        }
        // Sites such as YouTube change pages without a full load.
        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            if (url.startsWith("http") && url != Session.webAddress) {
                Session.webAddress = url
                Session.webFound.clear()
            }
        }
        override fun onPageFinished(view: WebView, url: String) {
            Session.webTitle = view.title.orEmpty()
            view.evaluateJavascript(
                "Array.from(document.querySelectorAll('video,video source')).map(function(v){return v.currentSrc||v.src}).filter(Boolean).join('\\n')"
            ) { result ->
                result.trim('"').replace("\\\\n", "\n").split("\n").forEach { addFound(it) }
            }
        }
        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) Session.webError = error.description?.toString() ?: "Page failed to load"
        }
    }
    loadUrl(Session.webAddress)
}
