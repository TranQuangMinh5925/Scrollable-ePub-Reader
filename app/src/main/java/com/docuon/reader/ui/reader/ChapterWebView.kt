package com.docuon.reader.ui.reader

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.docuon.reader.epub.ChapterComposer
import com.docuon.reader.epub.ReaderStyle
import com.docuon.reader.reader.BookResourceServer
import org.json.JSONObject

class ReaderJsBridge(
    private val onScrollCallback: (Float) -> Unit,
    private val onTapCallback: () -> Unit,
    private val onNextCallback: () -> Unit,
    private val onPrevCallback: () -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onScroll(fraction: Float) {
        mainHandler.post { onScrollCallback(fraction) }
    }

    @JavascriptInterface
    fun onTap() {
        mainHandler.post { onTapCallback() }
    }

    @JavascriptInterface
    fun next() {
        mainHandler.post { onNextCallback() }
    }

    @JavascriptInterface
    fun prev() {
        mainHandler.post { onPrevCallback() }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ChapterWebView(
    html: String,
    loadId: Long,
    restoreProgressProvider: () -> Float,
    restoreFragment: String?,
    scrollToFragmentRequest: Pair<Long, String>?,
    isLocked: Boolean,
    style: ReaderStyle,
    resourceServer: BookResourceServer?,
    onScroll: (Float) -> Unit,
    onTap: () -> Unit,
    onNextChapter: () -> Unit,
    onPrevChapter: () -> Unit,
    onInternalLink: (zipPath: String, fragment: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnScroll by rememberUpdatedState(onScroll)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnNext by rememberUpdatedState(onNextChapter)
    val currentOnPrev by rememberUpdatedState(onPrevChapter)
    val currentOnInternalLink by rememberUpdatedState(onInternalLink)
    val currentServer by rememberUpdatedState(resourceServer)
    val currentRestoreProgressProvider by rememberUpdatedState(restoreProgressProvider)
    val currentRestoreFragment by rememberUpdatedState(restoreFragment)
    val currentStyle by rememberUpdatedState(style)
    val currentIsLocked by rememberUpdatedState(isLocked)

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var lastLoadedId by remember { mutableLongStateOf(-1L) }

    LaunchedEffect(style, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        wv.setBackgroundColor(Color.parseColor(style.theme.bg))
        val quotedCss = JSONObject.quote(ChapterComposer.styleCss(style))
        wv.evaluateJavascript("if (window.dcSetStyle) window.dcSetStyle($quotedCss);", null)
    }

    LaunchedEffect(isLocked, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        wv.settings.setSupportZoom(!isLocked)
        wv.settings.builtInZoomControls = !isLocked
        wv.evaluateJavascript("if (window.dcSetLocked) window.dcSetLocked($isLocked);", null)
    }

    LaunchedEffect(scrollToFragmentRequest, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        val frag = scrollToFragmentRequest?.second ?: return@LaunchedEffect
        val quoted = JSONObject.quote(frag)
        wv.evaluateJavascript("if (window.dcScrollToFragment) window.dcScrollToFragment($quoted);", null)
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                removeJavascriptInterface("DC")
                destroy()
            }
            webViewRef = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                setBackgroundColor(Color.parseColor(style.theme.bg))
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = false
                    allowFileAccess = false
                    allowContentAccess = false
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    setSupportZoom(!isLocked)
                    builtInZoomControls = !isLocked
                    displayZoomControls = false
                    useWideViewPort = true
                    loadWithOverviewMode = true
                }
                addJavascriptInterface(
                    ReaderJsBridge(
                        onScrollCallback = { currentOnScroll(it) },
                        onTapCallback = { currentOnTap() },
                        onNextCallback = { currentOnNext() },
                        onPrevCallback = { currentOnPrev() },
                    ),
                    "DC",
                )
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): WebResourceResponse? {
                        val uri = request?.url ?: return null
                        return currentServer?.handle(uri)
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean {
                        if (currentIsLocked) return true
                        val uri = request?.url ?: return true
                        if (uri.scheme == "https" && uri.host == "appassets.androidplatform.net") {
                            val path = uri.path.orEmpty()
                            if ((path.isEmpty() || path == "/") && !uri.fragment.isNullOrEmpty()) {
                                return false
                            }
                            if (path.startsWith("/book/")) {
                                currentOnInternalLink(path.removePrefix("/book/"), uri.fragment)
                            }
                        }
                        return true
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        if (view == null) return
                        view.setBackgroundColor(Color.parseColor(currentStyle.theme.bg))
                        val quotedCss = JSONObject.quote(ChapterComposer.styleCss(currentStyle))
                        view.evaluateJavascript("if (window.dcSetStyle) window.dcSetStyle($quotedCss);", null)
                        view.evaluateJavascript("if (window.dcSetLocked) window.dcSetLocked($currentIsLocked);", null)

                        val frag = currentRestoreFragment
                        if (!frag.isNullOrEmpty()) {
                            val quotedFrag = JSONObject.quote(frag)
                            view.evaluateJavascript(
                                "if (window.dcScrollToFragment) window.dcScrollToFragment($quotedFrag);",
                                null,
                            )
                        } else {
                            val rawProgress = currentRestoreProgressProvider()
                            val progress = if (rawProgress.isFinite()) rawProgress.coerceIn(0f, 1f) else 0f
                            view.evaluateJavascript(
                                "if (window.dcRestore) window.dcRestore($progress); else window.scrollTo(0, 0);",
                                null,
                            )
                        }
                    }
                }
                webViewRef = this
            }
        },
        update = { webView ->
            if (lastLoadedId != loadId) {
                lastLoadedId = loadId
                webView.scrollTo(0, 0)
                webView.setBackgroundColor(Color.parseColor(style.theme.bg))
                webView.loadDataWithBaseURL(
                    "${ChapterComposer.ORIGIN}/",
                    html,
                    "text/html",
                    "UTF-8",
                    null,
                )
            }
        },
    )
}
