package dev.mythings.meldroid.ui

import android.graphics.Color
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.roundToInt

@Composable
fun CanvasWebView(
    page: CanvasHtml,
    targetRow: Int?,
    scrollToTop: Int,
    scrollToBottom: Int,
    dark: Boolean,
    onToggleToolbar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val toggleToolbar = rememberUpdatedState(onToggleToolbar)
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
    val paneCssPx = 13f * 0.62f * (page.columns + 10)
    val visibleCssPx = paneCssPx * 1.33f
    val initialScale = ((screenWidthPx / visibleCssPx) * 100f)
        .roundToInt()
        .coerceIn(15, 100)

    var webView by remember { mutableStateOf<WebView?>(null) }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(if (dark) Color.rgb(18, 18, 18) else Color.rgb(250, 250, 250))
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = false
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = false
                settings.setBuiltInZoomControls(true)
                settings.setDisplayZoomControls(false)
                settings.setSupportZoom(true)
                settings.textZoom = 100
                isHorizontalScrollBarEnabled = false
                isVerticalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                isFocusable = true
                isFocusableInTouchMode = true
                isLongClickable = true
                setPadding(0, 0, 0, 0)
                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun toggleToolbar() {
                            toggleToolbar.value()
                        }
                    },
                    "MeldroidHost",
                )
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        view?.scrollTo(0, 0)
                    }
                }
                setInitialScale(initialScale)
                tag = page.html
                loadDataWithBaseURL(null, page.html, "text/html", "UTF-8", null)
                webView = this
            }
        },
        update = { view ->
            if (view.tag != page.html) {
                view.tag = page.html
                view.setInitialScale(initialScale)
                view.loadDataWithBaseURL(null, page.html, "text/html", "UTF-8", null)
            }
        },
    )

    LaunchedEffect(targetRow) {
        val row = targetRow ?: return@LaunchedEffect
        webView?.evaluateJavascript(
            "var e=document.getElementById('r$row'); if(e){e.scrollIntoView({block:'start'});}",
            null,
        )
    }

    LaunchedEffect(scrollToTop) {
        if (scrollToTop > 0) {
            webView?.evaluateJavascript("window.scrollTo(0, 0);", null)
        }
    }

    LaunchedEffect(scrollToBottom) {
        if (scrollToBottom > 0) {
            webView?.evaluateJavascript(
                "window.scrollTo(0, document.body.scrollHeight);",
                null,
            )
        }
    }
}
