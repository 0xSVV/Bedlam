package ru.shapovalov.bedlam.feature.session.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color as AndroidColor
import android.net.http.SslError
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.Window
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.ui.theme.spacing
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val SPEED_TEST_URL = "https://speed.cloudflare.com/"
private const val SPEED_TEST_HOST = "speed.cloudflare.com"
private const val LOADING_FADE_DURATION_MS = 240
private const val HEADER_COLOR_ANIM_DURATION_MS = 220
private const val INTERACTION_RESAMPLE_EARLY_DELAY_MS = 100L
private const val INTERACTION_RESAMPLE_LATE_DELAY_MS = 400L
private const val FLOATING_BACK_CLEARANCE_DP = 80
private val POST_HYDRATION_SAMPLE_DELAYS_MS = longArrayOf(250L, 600L, 1_000L)

private val CSS_RGB_REGEX = Regex(
    """^rgba?\(\s*(\d{1,3})\s*[, ]\s*(\d{1,3})\s*[, ]\s*(\d{1,3})(?:\s*[,/]\s*([0-9]*\.?[0-9]+))?\s*\)$"""
)

internal fun parseCssRgbColor(raw: String?): Color? {
    val cleaned = raw
        ?.trim()
        ?.removeSurrounding("\"")
        ?.trim()
        ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        ?: return null
    val match = CSS_RGB_REGEX.matchEntire(cleaned) ?: return null
    val r = match.groupValues[1].toIntOrNull()?.takeIf { it in 0..255 } ?: return null
    val g = match.groupValues[2].toIntOrNull()?.takeIf { it in 0..255 } ?: return null
    val b = match.groupValues[3].toIntOrNull()?.takeIf { it in 0..255 } ?: return null
    val alphaStr = match.groupValues[4]
    if (alphaStr.isNotEmpty()) {
        val alpha = alphaStr.toFloatOrNull() ?: return null
        if (alpha < 0.99f) return null
    }
    return Color(red = r, green = g, blue = b)
}

private const val SAMPLE_TOP_COLOR_JS = """
(function() {
  var c = document.createElement('canvas');
  c.width = 1;
  c.height = 1;
  var ctx = c.getContext('2d');
  if (!ctx) return '';

  function sampleElements(els) {
    ctx.clearRect(0, 0, 1, 1);
    for (var i = 0; i < els.length; i++) {
      var el = els[i];
      if (!el) continue;
      var bg = getComputedStyle(el).backgroundColor;
      if (!bg) continue;
      ctx.fillStyle = 'rgba(0, 0, 0, 0)';
      ctx.fillStyle = bg;
      ctx.fillRect(0, 0, 1, 1);
    }
    var d = ctx.getImageData(0, 0, 1, 1).data;
    return d[3] >= 250 ? ('rgb(' + d[0] + ', ' + d[1] + ', ' + d[2] + ')') : '';
  }

  if (typeof document.elementsFromPoint === 'function') {
    var ptEls = Array.prototype.slice.call(document.elementsFromPoint(2, 2)).reverse();
    var ptColor = sampleElements(ptEls);
    if (ptColor) return ptColor;
  }

  return sampleElements([
    document.documentElement,
    document.body,
    document.querySelector('header')
  ]);
})();
"""

private fun speedTestPolishScript(bottomPaddingDp: Int): String =
    """
    (function() {
      var style = document.getElementById('bedlam-speedtest-polish');
      if (!style) {
        style = document.createElement('style');
        style.id = 'bedlam-speedtest-polish';
        (document.head || document.documentElement).appendChild(style);
      }
      style.textContent =
        'html, body {' +
        '  -webkit-tap-highlight-color: transparent !important;' +
        '  overscroll-behavior: none !important;' +
        '  -webkit-user-select: none;' +
        '  user-select: none;' +
        '}' +
        'input, textarea, [contenteditable] {' +
        '  -webkit-user-select: text;' +
        '  user-select: text;' +
        '}' +
        '::-webkit-scrollbar { display: none !important; }' +
        'body { padding-bottom: ${bottomPaddingDp}px !important; }';
    })();
    $SAMPLE_TOP_COLOR_JS
    """.trimIndent()

private fun sampleTopBackgroundColor(
    webView: WebView,
    onHeaderColorDetected: (Color) -> Unit,
) {
    webView.evaluateJavascript(SAMPLE_TOP_COLOR_JS) { result ->
        parseCssRgbColor(result)?.let(onHeaderColorDetected)
    }
}

private fun applySpeedTestPolish(
    webView: WebView,
    bottomPaddingDp: Int,
    onHeaderColorDetected: (Color) -> Unit,
) {
    webView.evaluateJavascript(speedTestPolishScript(bottomPaddingDp)) { result ->
        parseCssRgbColor(result)?.let(onHeaderColorDetected)
    }
}

private tailrec fun Context.findActivityWindow(): Window? = when (this) {
    is Activity -> window
    is ContextWrapper -> baseContext.findActivityWindow()
    else -> null
}

private class InteractiveSpeedTestWebView(context: Context) : WebView(context) {

    var onTouchFinished: ((WebView) -> Unit)? = null
    private val touchSlopPx = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private var downX = 0f
    private var downY = 0f
    private var destroyed = false
    private val earlyResampleRunnable = Runnable {
        if (!destroyed) onTouchFinished?.invoke(this)
    }
    private val lateResampleRunnable = Runnable {
        if (!destroyed) onTouchFinished?.invoke(this)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!destroyed) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.x
                    downY = ev.y
                }

                MotionEvent.ACTION_UP -> {
                    if (hypot(ev.x - downX, ev.y - downY) <= touchSlopPx) {
                        removeCallbacks(earlyResampleRunnable)
                        removeCallbacks(lateResampleRunnable)
                        postDelayed(earlyResampleRunnable, INTERACTION_RESAMPLE_EARLY_DELAY_MS)
                        postDelayed(lateResampleRunnable, INTERACTION_RESAMPLE_LATE_DELAY_MS)
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(earlyResampleRunnable)
        removeCallbacks(lateResampleRunnable)
        super.onDetachedFromWindow()
    }

    override fun destroy() {
        destroyed = true
        removeCallbacks(earlyResampleRunnable)
        removeCallbacks(lateResampleRunnable)
        super.destroy()
    }
}

private class SpeedTestWebViewClient(
    private val onCommitVisible: (WebView) -> Unit,
    private val onPageReady: (WebView) -> Unit,
    private val onLoadFailed: (WebView) -> Unit,
) : WebViewClient() {

    override fun shouldOverrideUrlLoading(
        view: WebView,
        request: WebResourceRequest,
    ): Boolean = !request.url.scheme.equals("https", ignoreCase = true) ||
        request.url.host != SPEED_TEST_HOST

    override fun onPageCommitVisible(view: WebView, url: String?) {
        onCommitVisible(view)
    }

    override fun onPageFinished(view: WebView, url: String?) {
        onPageReady(view)
    }

    override fun onReceivedError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceError,
    ) {
        if (request.isForMainFrame) onLoadFailed(view)
    }

    override fun onReceivedHttpError(
        view: WebView,
        request: WebResourceRequest,
        errorResponse: WebResourceResponse,
    ) {
        if (request.isForMainFrame && errorResponse.statusCode >= 400) onLoadFailed(view)
    }

    override fun onReceivedSslError(
        view: WebView,
        handler: SslErrorHandler,
        error: SslError,
    ) {
        handler.cancel()
        onLoadFailed(view)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SpeedTestScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val view = LocalView.current
    val defaultLightSystemBars = colorScheme.surface.luminance() > 0.5f
    val currentDefaultLightSystemBars by rememberUpdatedState(defaultLightSystemBars)
    var failed by remember { mutableStateOf(false) }
    var pageReady by remember { mutableStateOf(false) }
    var headerColor by remember { mutableStateOf<Color?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val navBarBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().value
    val bottomClearanceDp = (navBarBottomDp + FLOATING_BACK_CLEARANCE_DP).roundToInt()
    val currentBottomClearanceDp by rememberUpdatedState(bottomClearanceDp)

    val sampledHeaderColor = headerColor
    val targetBackdrop = if (!failed && pageReady) {
        sampledHeaderColor ?: colorScheme.surface
    } else {
        colorScheme.surface
    }

    val containerBackground by animateColorAsState(
        targetValue = targetBackdrop,
        animationSpec = tween(durationMillis = HEADER_COLOR_ANIM_DURATION_MS),
        label = "speed-test-backdrop",
    )

    val lightSystemBars = if (!failed && pageReady && sampledHeaderColor != null) {
        sampledHeaderColor.luminance() > 0.5f
    } else {
        defaultLightSystemBars
    }

    LaunchedEffect(view, lightSystemBars) {
        val window = view.context.findActivityWindow() ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = lightSystemBars
            isAppearanceLightNavigationBars = lightSystemBars
        }
    }

    DisposableEffect(view) {
        onDispose {
            val window = view.context.findActivityWindow() ?: return@onDispose
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = currentDefaultLightSystemBars
                isAppearanceLightNavigationBars = currentDefaultLightSystemBars
            }
        }
    }

    LaunchedEffect(pageReady, bottomClearanceDp) {
        if (!pageReady || failed) return@LaunchedEffect
        val webView = webViewRef ?: return@LaunchedEffect
        applySpeedTestPolish(webView, bottomClearanceDp) { headerColor = it }
        for (waitMs in POST_HYDRATION_SAMPLE_DELAYS_MS) {
            delay(waitMs)
            val active = webViewRef
            if (active != null && !failed) {
                sampleTopBackgroundColor(active) { headerColor = it }
            }
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        webViewRef?.onResume()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        webViewRef?.onPause()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(containerBackground),
    ) {
        if (failed) {
            SpeedTestError(
                onRetry = {
                    failed = false
                    pageReady = false
                    headerColor = null
                },
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            )
        } else {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                    ),
                factory = { ctx ->
                    val webView = try {
                        InteractiveSpeedTestWebView(ctx).apply {
                            onTouchFinished = { active ->
                                if (webViewRef === active && !failed) {
                                    sampleTopBackgroundColor(active) { headerColor = it }
                                }
                            }
                        }
                    } catch (_: Throwable) {
                        failed = true
                        return@AndroidView View(ctx)
                    }
                    webView.apply {
                        setBackgroundColor(AndroidColor.TRANSPARENT)
                        isVerticalScrollBarEnabled = false
                        isHorizontalScrollBarEnabled = false
                        overScrollMode = View.OVER_SCROLL_NEVER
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
                            setSupportZoom(false)
                            builtInZoomControls = false
                            displayZoomControls = false
                        }
                        webViewClient = SpeedTestWebViewClient(
                            onCommitVisible = { wv ->
                                if (webViewRef === wv && !failed) {
                                    applySpeedTestPolish(wv, currentBottomClearanceDp) { headerColor = it }
                                }
                            },
                            onPageReady = { wv ->
                                if (webViewRef === wv && !failed) {
                                    applySpeedTestPolish(wv, currentBottomClearanceDp) { headerColor = it }
                                    pageReady = true
                                }
                            },
                            onLoadFailed = { wv ->
                                if (webViewRef === wv) failed = true
                            },
                        )
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                if (!pageReady && !failed && newProgress >= 100 && view != null && webViewRef === view) {
                                    applySpeedTestPolish(view, currentBottomClearanceDp) { headerColor = it }
                                    pageReady = true
                                }
                            }
                        }
                        loadUrl(SPEED_TEST_URL)
                    }.also { webViewRef = it }
                },
                onRelease = { view ->
                    val webView = view as? WebView ?: return@AndroidView
                    if (webViewRef === webView) webViewRef = null
                    (webView as? InteractiveSpeedTestWebView)?.onTouchFinished = null
                    webView.webChromeClient = null
                    webView.webViewClient = WebViewClient()
                    webView.onPause()
                    webView.stopLoading()
                    webView.loadUrl("about:blank")
                    webView.clearCache(true)
                    runCatching { CookieManager.getInstance().removeAllCookies(null) }
                        .onFailure { /* CookieManager unavailable if WebView provider is updating */ }
                    webView.destroy()
                },
            )

            AnimatedVisibility(
                visible = !pageReady,
                exit = fadeOut(animationSpec = tween(durationMillis = LOADING_FADE_DURATION_MS)),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colorScheme.surface)
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent().changes.forEach { it.consume() }
                                }
                            }
                        },
                ) {
                    LoadingIndicator(modifier = Modifier.size(SpeedTestLoadingIndicatorSize))
                }
            }
        }

        SessionFloatingCircleButton(
            onClick = onBack,
            iconRes = R.drawable.ic_arrow_back,
            contentDescription = stringResource(R.string.action_back),
            shadowElevation = 2.dp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Start),
                )
                .padding(16.dp),
        )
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

private val SpeedTestLoadingIndicatorSize = 48.dp
