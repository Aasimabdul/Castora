package com.simbuild.castora

import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

private val VIDEO_LINK = Regex("\\.(mp4|m4v|webm|mkv|mov|m3u8|mpd|m3u)(?:[?#].*)?$|\\.ism/manifest(?:[?#].*)?$", RegexOption.IGNORE_CASE)
private const val HOME = "https://www.google.com"

/** A small browser that lists the video links a page loads, so they can be sent to the TV. */
@Composable
internal fun WebTabScreen(onBack: () -> Unit, onCast: (LocalVideo) -> Unit) {
    var address by remember { mutableStateOf("") }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var pageTitle by remember { mutableStateOf("") }
    val found = remember { mutableStateListOf<String>() }
    var showFound by remember { mutableStateOf(false) }

    val focus = LocalFocusManager.current

    fun add(url: String) {
        if (url.startsWith("http") && url !in found && found.size < 30) found.add(url)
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
        focus.clearFocus() // closes the keyboard so the Cast button is visible
        webView?.loadUrl(url)
    }
    BackHandler { if (webView?.canGoBack() == true) webView?.goBack() else onBack() }

    Column(
        Modifier.fillMaxSize().background(Night).windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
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
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "Google" to HOME, "Wikipedia" to "https://www.wikipedia.org", "Archive" to "https://archive.org/details/movies",
                "Reddit" to "https://www.reddit.com", "Facebook" to "https://www.facebook.com"
            ).forEach { (label, url) ->
                Surface(Modifier.clickable { open(url) }, color = Panel, shape = RoundedCornerShape(20.dp)) {
                    Text(label, Modifier.padding(horizontal = 14.dp, vertical = 8.dp), color = PrimaryText, fontSize = 12.sp)
                }
            }
        }
        AndroidView(
            modifier = Modifier.fillMaxWidth().weight(1f),
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                            val url = request.url.toString()
                            if (VIDEO_LINK.containsMatchIn(url)) view.post { add(url) }
                            return null
                        }
                        override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                            found.clear()
                            address = url
                            if (VIDEO_LINK.containsMatchIn(url)) add(url)
                        }
                        override fun onPageFinished(view: WebView, url: String) {
                            pageTitle = view.title.orEmpty()
                            // videos that are already in the page
                            view.evaluateJavascript(
                                "Array.from(document.querySelectorAll('video,video source')).map(function(v){return v.currentSrc||v.src}).join('\\n')"
                            ) { result -> result.trim('"').split("\\n").forEach { add(it) } }
                        }
                    }
                    webView = this
                    loadUrl(HOME)
                }
            },
            onRelease = { it.destroy() }
        )
        Button(
            onClick = { showFound = true },
            enabled = found.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Night)
        ) {
            Icon(Icons.Filled.Cast, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (found.isEmpty()) "Play a video to find it" else "Cast video (${found.size} found)")
        }
    }
    if (showFound) {
        AlertDialog(
            onDismissRequest = { showFound = false },
            title = { Text("Videos on this page") },
            text = {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(found.size) { i ->
                        val url = found[i]
                        val name = Uri.parse(url).lastPathSegment ?: pageTitle.ifBlank { "Web video" }
                        TextButton(onClick = {
                            showFound = false
                            onCast(LocalVideo(-1L - url.hashCode().toLong().and(0xffffffffL), name, Uri.parse(url), "Web", 0L, 0L))
                        }) { Text(name, color = PrimaryText, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showFound = false }) { Text("Close") } }
        )
    }
}
