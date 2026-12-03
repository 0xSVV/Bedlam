package ru.shapovalov.bedlam.feature.session.ui

import android.annotation.SuppressLint
import android.graphics.Color
import android.net.http.SslError
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.ui.theme.spacing

private const val SPEED_TEST_URL = "https://speed.cloudflare.com/"
private const val SPEED_TEST_HOST = "speed.cloudflare.com"

private class SpeedTestWebViewClient(
    private val onPageReady: () -> Unit,
    private val onLoadFailed: () -> Unit,
) : WebViewClient() {

    override fun shouldOverrideUrlLoading(
        view: WebView,
        request: WebResourceRequest,
    ): Boolean = !request.url.scheme.equals("https", ignoreCase = true) ||
        request.url.host != SPEED_TEST_HOST

    override fun onPageFinished(view: WebView, url: String?) {
        onPageReady()
    }

    override fun onReceivedError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceError,
    ) {
        if (request.isForMainFrame) onLoadFailed()
    }

    override fun onReceivedHttpError(
        view: WebView,
        request: WebResourceRequest,
        errorResponse: WebResourceResponse,
    ) {
        if (request.isForMainFrame && errorResponse.statusCode >= 400) onLoadFailed()
    }

    override fun onReceivedSslError(
        view: WebView,
        handler: SslErrorHandler,
        error: SslError,
    ) {
        handler.cancel()
        onLoadFailed()
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun SpeedTestWebView(
    modifier: Modifier = Modifier,
    reloadToken: Int = 0,
) {
    var failed by remember { mutableStateOf(false) }
    var loadingProgress by remember { mutableIntStateOf(0) }
    var pageReady by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(reloadToken) {
        if (reloadToken == 0) return@LaunchedEffect
        failed = false
        pageReady = false
        loadingProgress = 0
        webViewRef?.reload()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        webViewRef?.onResume()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        webViewRef?.onPause()
    }

    if (failed) {
        SpeedTestError(
            onRetry = {
                failed = false
                pageReady = false
                loadingProgress = 0
            },
            modifier = modifier,
        )
        return
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val webView = try {
                    WebView(ctx)
                } catch (_: Throwable) {
                    failed = true
                    return@AndroidView android.view.View(ctx)
                }
                webView.apply {
                    setBackgroundColor(Color.TRANSPARENT)
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        cacheMode = WebSettings.LOAD_DEFAULT
                        mediaPlaybackRequiresUserGesture = true
                        allowFileAccess = false
                        allowContentAccess = false
                    }
                    webViewClient = SpeedTestWebViewClient(
                        onPageReady = { pageReady = true },
                        onLoadFailed = { failed = true },
                    )
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            loadingProgress = newProgress
                            if (newProgress >= 100) pageReady = true
                        }
                    }
                    loadUrl(SPEED_TEST_URL)
                }.also { webViewRef = it }
            },
            onRelease = { view ->
                val webView = view as? WebView ?: return@AndroidView
                if (webViewRef === webView) webViewRef = null
                webView.onPause()
                webView.stopLoading()
                webView.loadUrl("about:blank")
                webView.clearCache(true)
                runCatching { CookieManager.getInstance().removeAllCookies(null) }
                    .onFailure { /* CookieManager unavailable if WebView provider is updating */ }
                webView.destroy()
            },
        )
        if (!pageReady) {
            val animatedProgress by animateFloatAsState(
                targetValue = (loadingProgress / 100f).coerceIn(0.05f, 1f),
                label = "speed-test-progress",
            )
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter),
            )
        }
    }
}

@Composable
internal fun SpeedTestError(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val spacing = MaterialTheme.spacing
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxSize()
            .padding(spacing.large),
    ) {
        Text(
            text = stringResource(R.string.session_speed_test_error),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(
            onClick = onRetry,
            modifier = Modifier.padding(top = spacing.medium),
        ) {
            Text(stringResource(R.string.session_action_retry))
        }
    }
}
