package com.metrolist.music.soundcloud

import android.annotation.SuppressLint
import android.os.Message
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.metrolist.music.LocalPlayerAwareWindowInsets
import com.metrolist.music.LocalPlayerConnection
import com.metrolist.music.R
import com.metrolist.music.extensions.toMediaItem
import com.metrolist.music.models.MediaMetadata
import com.metrolist.music.playback.queues.ListQueue
import com.metrolist.music.ui.component.LocalMenuState
import com.metrolist.music.ui.theme.screenHeaderBrush
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun SoundCloudTrack.metadata() = MediaMetadata(id, title, listOf(MediaMetadata.Artist(artistId, artist)), duration, artwork, explicit = explicit)

@Composable
internal fun soundCloudError(error: SoundCloudFailure) = stringResource(when (error) {
    SoundCloudFailure.AUTH -> R.string.sc_error_auth
    SoundCloudFailure.VERIFY -> R.string.sc_error_verify
    SoundCloudFailure.UNAVAILABLE -> R.string.sc_error_unavailable
    SoundCloudFailure.NETWORK -> R.string.sc_error_network
})

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SoundCloudIntegrationScreen(navController: NavController) {
    val context = LocalContext.current
    val repository = remember { SoundCloudRepository.get(context) }
    val scope = rememberCoroutineScope()
    val connection = LocalPlayerConnection.current
    val menu = LocalMenuState.current
    var requestedLikes by rememberSaveable { mutableStateOf(false) }
    var account by remember { mutableStateOf(repository.accountName()) }
    var tracks by remember { mutableStateOf(emptyList<SoundCloudTrack>()) }
    var next by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<SoundCloudFailure?>(null) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) account = repository.accountName()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    fun load(more: Boolean = false) {
        if (busy) return
        val page = if (more) next ?: return else null
        requestedLikes = true
        busy = true
        error = null
        if (!more) { tracks = emptyList(); next = null }
        scope.launch {
            try {
                val result = repository.likes(page)
                tracks = (if (more) tracks + result.tracks else result.tracks).distinctBy { it.id }
                next = result.next?.takeIf { it != page }
            } catch (cancel: CancellationException) { throw cancel }
            catch (failure: SoundCloudException) { error = failure.reason }
            catch (_: Exception) { error = SoundCloudFailure.NETWORK }
            finally { busy = false }
        }
    }
    Scaffold(
        modifier = Modifier.windowInsetsPadding(LocalPlayerAwareWindowInsets.current),
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.sc_title)) },
                modifier = Modifier.background(screenHeaderBrush()),
                colors = TopAppBarDefaults.topAppBarColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                navigationIcon = { IconButton(onClick = { navController.navigateUp() }) {
                    Icon(painterResource(R.drawable.arrow_back), stringResource(R.string.back))
                } })
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.sc_description), style = MaterialTheme.typography.bodyMedium)
            if (account == null) FilledTonalButton(onClick = { navController.navigate("settings/integrations/soundcloud/login") }) {
                Icon(painterResource(R.drawable.login), null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.sc_connect))
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                Text(account.orEmpty(), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                TextButton(enabled = !busy, onClick = {
                    repository.disconnect()
                    clearSoundCloudCookies()
                    account = null
                    tracks = emptyList(); next = null; requestedLikes = false
                }) { Text(stringResource(R.string.sc_disconnect)) }
            }
            if (account != null) OutlinedButton(enabled = !busy, onClick = { load() }) {
                Text(stringResource(R.string.sc_likes))
            }
            error?.let {
                Text(soundCloudError(it), color = MaterialTheme.colorScheme.error)
                if (it == SoundCloudFailure.AUTH || it == SoundCloudFailure.VERIFY) TextButton(onClick = {
                    navController.navigate("settings/integrations/soundcloud/login")
                }) { Text(stringResource(R.string.sc_connect)) }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(tracks, key = { it.id }) { track ->
                    val edits = com.metrolist.music.utils.rememberSongEdits(track.id, track) { it.metadata() }
                    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                        Row(Modifier.fillMaxWidth().clickable(enabled = connection != null) {
                            connection?.playQueue(ListQueue(title = context.getString(R.string.sc_title),
                                items = tracks.map { it.metadata().toMediaItem() }, startIndex = tracks.indexOf(track)))
                        }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(edits?.thumbnailUrl ?: track.artwork, null, Modifier.size(56.dp), contentScale = ContentScale.Crop)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(edits?.title ?: track.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(edits?.artists?.joinToString { it.name } ?: track.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { menu.show { SoundCloudMenu(track.metadata(), menu::dismiss) } }) {
                                Icon(painterResource(R.drawable.more_vert), stringResource(R.string.more_content))
                            }
                        }
                    }
                }
                if (next != null) item {
                    TextButton(enabled = !busy, onClick = { load(more = true) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.sc_more))
                    }
                }
                if (tracks.isEmpty() && !busy && requestedLikes && error == null) item { Text(stringResource(R.string.sc_empty)) }
            }
        }
    }
}

private fun clearSoundCloudCookies() {
    val manager = CookieManager.getInstance()
    listOf("https://soundcloud.com", "https://m.soundcloud.com", "https://secure.soundcloud.com", "https://api-v2.soundcloud.com").forEach { url ->
        android.webkit.WebStorage.getInstance().deleteOrigin(url)
        manager.getCookie(url)?.split(';')?.forEach { cookie ->
            val name = cookie.substringBefore('=').trim()
            if (name.isNotEmpty()) {
                manager.setCookie(url, "$name=; Max-Age=0; Path=/; Secure")
                manager.setCookie(url, "$name=; Max-Age=0; Domain=.soundcloud.com; Path=/; Secure")
            }
        }
    }
    manager.flush()
}

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SoundCloudLoginScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<SoundCloudFailure?>(null) }
    var popup by remember { mutableStateOf<WebView?>(null) }
    var lastToken by remember { mutableStateOf<String?>(null) }
    var active by remember { mutableStateOf(true) }
    fun receive(token: String) {
        if (!active || busy || lastToken == token) return
        busy = true
        lastToken = token
        scope.launch {
            try {
                SoundCloudRepository.get(context).connect(token)
                CookieManager.getInstance().flush()
                navController.navigateUp()
            } catch (cancel: CancellationException) { throw cancel }
            catch (failure: SoundCloudException) { error = failure.reason }
            catch (_: Exception) { error = SoundCloudFailure.NETWORK }
            finally { busy = false }
        }
    }
    val client = remember {
        object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                request.url.scheme != "https" || (request.isForMainFrame && !soundCloudAuthHost(request.url.host))
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): android.webkit.WebResourceResponse? {
                val header = request.requestHeaders.entries.firstOrNull { it.key.equals("Authorization", true) }?.value
                soundCloudOAuthHeader(request.url.host, request.url.scheme, header)?.let { token -> view.post { receive(token) } }
                return null
            }
            override fun onPageFinished(view: WebView, url: String?) {
                val uri = url?.let(android.net.Uri::parse) ?: return
                if (uri.scheme != "https" || !(uri.host == "soundcloud.com" || uri.host?.endsWith(".soundcloud.com") == true)) return
                val cookie = CookieManager.getInstance().getCookie(url).orEmpty().split(';')
                    .firstOrNull { it.trim().startsWith("oauth_token=") }?.trim()?.substringAfter('=')
                if (cookie != null && cookie.length in 21..4096) { receive(cookie); return }
                view.evaluateJavascript("""
                    (function(){try{var a=window.__sc_hydration||[];for(var i=0;i<a.length;i++){
                    var s=a[i].data&&a[i].data.session;if(s&&(s.oauth_token||s.access_token))return s.oauth_token||s.access_token;
                    }}catch(e){}return null;})()
                """.trimIndent()) { result ->
                    val token = runCatching { org.json.JSONArray("[$result]").optString(0) }.getOrNull()
                    if (token != null && token != "null" && token.length in 21..4096 && token.none(Char::isWhitespace)) receive(token)
                }
            }
        }
    }
    fun configure(view: WebView) {
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        view.settings.allowFileAccess = false
        view.settings.allowContentAccess = false
        view.settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)
        view.webViewClient = client
    }
    val browser = remember {
        WebView(context).also { view ->
            configure(view)
            view.settings.setSupportMultipleWindows(true)
            view.webChromeClient = object : WebChromeClient() {
                override fun onCreateWindow(view: WebView, dialog: Boolean, gesture: Boolean, message: Message): Boolean {
                    if (!gesture || popup != null) return false
                    val child = WebView(context)
                    configure(child)
                    child.webChromeClient = object : WebChromeClient() {
                        override fun onCloseWindow(window: WebView) { popup = null; window.destroy() }
                    }
                    popup = child
                    (message.obj as WebView.WebViewTransport).webView = child
                    message.sendToTarget()
                    return true
                }
            }
            view.loadUrl("https://soundcloud.com/signin")
        }
    }
    DisposableEffect(Unit) { onDispose { active = false; popup?.destroy(); browser.destroy() } }
    Scaffold(modifier = Modifier.windowInsetsPadding(LocalPlayerAwareWindowInsets.current), topBar = {
        TopAppBar(title = { Text(stringResource(R.string.sc_connect)) }, navigationIcon = {
            IconButton(onClick = {
                val child = popup
                if (child != null) { popup = null; child.destroy() } else navController.navigateUp()
            }) { Icon(painterResource(R.drawable.arrow_back), stringResource(R.string.back)) }
        })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(stringResource(R.string.sc_login_help), Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
            error?.let {
                Text(soundCloudError(it), Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { lastToken = null; error = null; (popup ?: browser).reload() }) { Text(stringResource(R.string.sc_retry)) }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Box(Modifier.weight(1f)) {
                AndroidView(factory = { browser }, modifier = Modifier.fillMaxSize())
                popup?.let { child -> androidx.compose.runtime.key(child) { AndroidView(factory = { child }, modifier = Modifier.fillMaxSize()) } }
            }
        }
    }
}
