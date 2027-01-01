package com.simbuild.castora

import android.net.Uri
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
    var address by remember { mutableStateOf(HOME) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var pageTitle by remember { mutableStateOf("") }
    var pageError by remember { mutableStateOf<String?>(null) }
    var bookmarks by remember { mutableStateOf(prefs.getString("web_bookmarks", "").orEmpty().split("\n").filter { it.startsWith("http") }.distinct()) }
    var recentSites by remember { mutableStateOf(prefs.getString("web_recent", "").orEmpty().split("\n").filter { it.startsWith("http") }.distinct()) }
    val found = remember { mutableStateListOf<String>() }
    var showFound by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val isBookmarked = address in bookmarks

    fun add(url: String) {
        if ((url.startsWith("http://") || url.startsWith("https://")) && VIDEO_LINK.containsMatchIn(url) && url !in found && found.size < 40) found.add(url)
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
    BackHandler { if (webView?.canGoBack() == true) webView?.goBack() else onBack() }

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
                WebView(viewContext).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.mediaPlaybackRequiresUserGesture = true
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                            val url = request.url.toString()
                            if (VIDEO_LINK.containsMatchIn(url)) view.post { add(url) }
                            return null
                        }
                        override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                            pageError = null
                            found.clear()
                            address = url
                            rememberSite(url)
                            add(url)
                        }
                        override fun onPageFinished(view: WebView, url: String) {
                            pageTitle = view.title.orEmpty()
                            view.evaluateJavascript(
                                "Array.from(document.querySelectorAll('video,video source')).map(function(v){return v.currentSrc||v.src}).filter(Boolean).join('\\n')"
                            ) { result ->
                                result.trim('"').replace("\\\\n", "\n").split("\n").forEach { add(it) }
                            }
                        }
                        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                            if (request.isForMainFrame) pageError = error.description?.toString() ?: "Page failed to load"
                        }
                    }
                    webView = this
                    loadUrl(HOME)
                }
            },
            onRelease = { it.stopLoading(); it.destroy() }
        )
        Button(
            onClick = { showFound = true },
            enabled = found.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Night)
        ) {
            Icon(Icons.Filled.Cast, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (found.isEmpty()) "No direct stream detected" else "Choose video to cast (${found.size})")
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