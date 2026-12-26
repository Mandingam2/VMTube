@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.vmtube.app.tv

import android.annotation.SuppressLint
import android.net.Uri
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.util.YouTubeCookieSanitizer
import com.vmtube.app.ui.screens.extractYouTubeCookiesFromWebView
import kotlin.math.roundToInt

enum class TvWebViewAuthKind {
    GOOGLE,
    DISCORD
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TvWebViewLoginOverlay(
    kind: TvWebViewAuthKind,
    initialUrl: String,
    onGoogleCookiesCaptured: (String) -> Unit,
    onDiscordCallbackUri: (Uri) -> Unit,
    onClose: () -> Unit
) {
    val strings = LocalAppStrings.current
    var progress by remember { mutableIntStateOf(0) }
    var completed by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    var cursorXFraction by remember { mutableFloatStateOf(0.5f) }
    var cursorYFraction by remember { mutableFloatStateOf(0.45f) }
    val cursorFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { cursorFocus.requestFocus() }
    }

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onClose()
        }
    }

    Surface(
        color = Color(0xFF0E1015),
        modifier = Modifier.fillMaxSize()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF171A23))
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (kind == TvWebViewAuthKind.GOOGLE) strings.tvWebViewTitleGoogle else strings.tvWebViewTitleDiscord,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = strings.tvWebViewCursorHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.7f)
                    )
                }
                if (kind == TvWebViewAuthKind.GOOGLE) {
                    TvFocusableButton(onClick = {
                        if (!completed) {
                            val cookies = extractYouTubeCookiesFromWebView()
                            if (YouTubeCookieSanitizer.hasValidYouTubeAuth(cookies)) {
                                completed = true
                                onGoogleCookiesCaptured(cookies)
                            } else {
                                onClose()
                            }
                        }
                    }) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.tvWebViewDoneBtn)
                    }
                }
                TvFocusableButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.tvWebViewBackBtn)
                }
            }

            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .focusRequester(cursorFocus)
                    .focusable()
                    .onPreviewKeyEvent { ev ->
                        val native = ev.nativeKeyEvent
                        val wv = webViewRef ?: return@onPreviewKeyEvent false
                        val step = 0.032f
                        when (native.keyCode) {
                            KeyEvent.KEYCODE_DPAD_LEFT -> {
                                if (native.action == KeyEvent.ACTION_DOWN) {
                                    cursorXFraction = (cursorXFraction - step).coerceIn(0.02f, 0.98f)
                                }
                                true
                            }
                            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                if (native.action == KeyEvent.ACTION_DOWN) {
                                    cursorXFraction = (cursorXFraction + step).coerceIn(0.02f, 0.98f)
                                }
                                true
                            }
                            KeyEvent.KEYCODE_DPAD_UP -> {
                                if (native.action == KeyEvent.ACTION_DOWN) {
                                    cursorYFraction = (cursorYFraction - step).coerceIn(0.02f, 0.98f)
                                    if (cursorYFraction <= 0.12f) {
                                        wv.scrollBy(0, -140)
                                    }
                                }
                                true
                            }
                            KeyEvent.KEYCODE_DPAD_DOWN -> {
                                if (native.action == KeyEvent.ACTION_DOWN) {
                                    cursorYFraction = (cursorYFraction + step).coerceIn(0.02f, 0.98f)
                                    if (cursorYFraction >= 0.88f) {
                                        wv.scrollBy(0, 140)
                                    }
                                }
                                true
                            }
                            KeyEvent.KEYCODE_DPAD_CENTER,
                            KeyEvent.KEYCODE_ENTER -> {
                                if (native.action == KeyEvent.ACTION_UP) {
                                    val x = cursorXFraction * wv.width.coerceAtLeast(1)
                                    val y = cursorYFraction * wv.height.coerceAtLeast(1)
                                    val downTime = SystemClock.uptimeMillis()
                                    val downEv = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
                                    val upEv = MotionEvent.obtain(downTime, downTime + 40L, MotionEvent.ACTION_UP, x, y, 0)
                                    wv.dispatchTouchEvent(downEv)
                                    wv.dispatchTouchEvent(upEv)
                                    downEv.recycle()
                                    upEv.recycle()
                                }
                                true
                            }
                            else -> false
                        }
                    }
            ) {
                val density = LocalDensity.current
                val widthPx = with(density) { maxWidth.toPx() }
                val heightPx = with(density) { maxHeight.toPx() }

                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            isFocusable = false
                            isFocusableInTouchMode = false
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val uri = request?.url ?: return false
                                    val scheme = uri.scheme.orEmpty()
                                    if (kind == TvWebViewAuthKind.DISCORD && (
                                            scheme.equals("discord-1583180092463513854", ignoreCase = true) ||
                                                (scheme.equals("vmtube", ignoreCase = true) && uri.host.equals("discord-auth", ignoreCase = true))
                                            )
                                    ) {
                                        if (!completed) {
                                            completed = true
                                            onDiscordCallbackUri(uri)
                                        }
                                        return true
                                    }
                                    return false
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    if (kind == TvWebViewAuthKind.GOOGLE && !completed && !url.isNullOrBlank()) {
                                        val isYouTubeHost = url.contains("music.youtube.com") ||
                                            url.contains("m.youtube.com") ||
                                            url.contains("www.youtube.com")
                                        if (isYouTubeHost) {
                                            val cookies = extractYouTubeCookiesFromWebView()
                                            if (YouTubeCookieSanitizer.hasValidYouTubeAuth(cookies)) {
                                                completed = true
                                                onGoogleCookiesCaptured(cookies)
                                            }
                                        }
                                    }
                                }
                            }
                            loadUrl(initialUrl)
                            webViewRef = this
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                val dotSizePx = with(density) { 22.dp.toPx() }
                val offsetX = ((widthPx * cursorXFraction) - dotSizePx / 2f).roundToInt()
                val offsetY = ((heightPx * cursorYFraction) - dotSizePx / 2f).roundToInt()

                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                    shape = CircleShape,
                    border = BorderStroke(2.5.dp, Color.White),
                    modifier = Modifier
                        .offset { IntOffset(offsetX, offsetY) }
                        .size(22.dp)
                ) {}
            }
        }
    }
}
