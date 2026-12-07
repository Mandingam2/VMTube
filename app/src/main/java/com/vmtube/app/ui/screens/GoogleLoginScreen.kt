@file:OptIn(ExperimentalMaterial3Api::class)

package com.vmtube.app.ui.screens

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.util.YouTubeCookieSanitizer

/**
 * Extracts YouTube-only cookies from Android WebView's CookieManager without mixing
 * `.google.com` / `accounts.google.com` tokens that cause HTTP 401 on Innertube.
 */
fun extractYouTubeCookiesFromWebView(cm: CookieManager = CookieManager.getInstance()): String {
    cm.flush()
    val rawList = listOf(
        cm.getCookie("https://m.youtube.com").orEmpty(),
        cm.getCookie("https://music.youtube.com").orEmpty(),
        cm.getCookie("https://www.youtube.com").orEmpty()
    )
    return YouTubeCookieSanitizer.mergeYouTubeCookies(rawList)
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GoogleLoginScreen(
    onCookiesCaptured: (String) -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalAppStrings.current
    var progress by remember { mutableIntStateOf(0) }
    var captured by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopAppBar(
                title = { Text(strings.googleLoginTitle) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            if (!captured) {
                                val ytOnly = extractYouTubeCookiesFromWebView()
                                if (YouTubeCookieSanitizer.hasValidYouTubeAuth(ytOnly)) {
                                    captured = true
                                    onCookiesCaptured(ytOnly)
                                } else {
                                    onBack()
                                }
                            }
                        }
                    ) {
                        Text(strings.googleLoginDoneBtn)
                    }
                }
            )

            Text(
                text = strings.googleLoginHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )

            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Box(modifier = Modifier.weight(1f)) {
                AndroidView(
                    factory = { ctx ->
                        val cookieManager = CookieManager.getInstance()
                        cookieManager.setAcceptCookie(true)

                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            cookieManager.setAcceptThirdPartyCookies(this, true)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.userAgentString = settings.userAgentString
                                .replace("; wv", "")
                                .replace("Version/4.0 ", "")

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean = false

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    val currentUrl = url.orEmpty()
                                    val isYouTubeLanding = currentUrl.startsWith("https://www.youtube.com") ||
                                        currentUrl.startsWith("https://m.youtube.com") ||
                                        currentUrl.startsWith("https://music.youtube.com")
                                    if (!captured && isYouTubeLanding) {
                                        // Allow Set-Cookie redirects on YouTube to flush before capturing
                                        view?.postDelayed({
                                            if (captured) return@postDelayed
                                            val ytCookies = extractYouTubeCookiesFromWebView(cookieManager)
                                            if (YouTubeCookieSanitizer.hasValidYouTubeAuth(ytCookies)) {
                                                captured = true
                                                onCookiesCaptured(ytCookies)
                                            }
                                        }, 500L)
                                    }
                                }
                            }

                            loadUrl(LOGIN_URL)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

private const val LOGIN_URL =
    "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fwww.youtube.com%2F"
