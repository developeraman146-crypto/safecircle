package com.safecircle.ui

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import com.safecircle.R
import com.safecircle.data.CircleRepository
import com.safecircle.security.WebShield

/**
 * An optional, minimal in-app browser that enforces the user's own blocklist and forces
 * SafeSearch parameters.
 *
 * Why it exists at all: Android does not let a normal app filter another browser's traffic, so
 * a "website blocker" that claims to do that would be lying. This view gives the blocklist a
 * real, working surface — and it is deliberately tiny: no history, no storage, no cookie
 * persistence, no JavaScript bridges, and a WebView client that checks every navigation
 * against [WebShield].
 *
 * It is not wired into the main navigation in v5.0.0; it is exposed for circles that want a
 * safe browser from the Protect tab's domain card in a future release, and it is the reference
 * implementation for how the blocklist is meant to be honoured. See docs/PRIVACY.md §6.
 */
class WebShieldView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
) : FrameLayout(context, attrs, defStyle) {

    private val webView: WebView
    private val shield = WebShield(CircleRepository(context).rules)

    init {
        LayoutInflater.from(context).inflate(R.layout.view_web_shield, this, true)
        webView = findViewById(R.id.webView)
        configure()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configure() {
        // Conservative defaults: no JavaScript, no file access, no mixed content, no cookies.
        webView.settings.apply {
            javaScriptEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            domStorageEnabled = false
            databaseEnabled = false
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
        }
        android.webkit.CookieManager.getInstance().setAcceptCookie(false)
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: android.webkit.WebResourceRequest,
            ): Boolean {
                val url = request.url.toString()
                if (shield.isBlocked(url)) {
                    showBlocked(url)
                    return true
                }
                view.loadUrl(WebShield.withSafeSearch(url))
                return true
            }

            override fun onPageFinished(view: WebView, url: String) {
                // Belt-and-braces: a client-side redirect also gets checked.
                if (shield.isBlocked(url)) showBlocked(url)
            }
        }
    }

    fun load(url: String) {
        if (shield.isBlocked(url)) {
            showBlocked(url)
            return
        }
        webView.loadUrl(WebShield.withSafeSearch(url))
    }

    fun destroy() {
        runCatching { webView.destroy() }
    }

    private fun showBlocked(url: String) {
        findViewById<android.widget.TextView>(R.id.tvBlockedUrl).text = url
        findViewById<android.widget.LinearLayout>(R.id.blockedOverlay).visibility = VISIBLE
        findViewById<android.widget.Button>(R.id.btnBlockedClose).setOnClickListener {
            findViewById<android.widget.LinearLayout>(R.id.blockedOverlay).visibility = GONE
        }
    }
}
