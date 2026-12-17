package com.swarm.browser

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream

class MainActivity : AppCompatActivity() {

    private data class BrowserTab(
        val id: Long,
        val webView: WebView,
        var title: String = "Swarm Home",
        var url: String = SwarmHome.HOME_URL,
        var desktopMode: Boolean = false,
        var forceDark: Boolean = false,
        var speed: Float = 1.0f
    )

    private lateinit var webViewHost: FrameLayout
    private lateinit var fullscreenHost: FrameLayout
    private lateinit var browserShell: LinearLayout
    private lateinit var urlInput: EditText
    private lateinit var progressBar: ProgressBar
    private lateinit var btnBack: TextView
    private lateinit var btnHome: ImageView
    private lateinit var btnShields: TextView
    private lateinit var btnTabs: TextView
    private lateinit var btnMenu: TextView

    private val tabs = mutableListOf<BrowserTab>()
    private var activeIndex = 0
    private var nextTabId = 1L

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    private val desktopUa =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        webViewHost = findViewById(R.id.webViewHost)
        fullscreenHost = findViewById(R.id.fullscreenHost)
        browserShell = findViewById(R.id.browserShell)
        urlInput = findViewById(R.id.urlInput)
        progressBar = findViewById(R.id.progressBar)
        btnBack = findViewById(R.id.btnBack)
        btnHome = findViewById(R.id.btnHome)
        btnShields = findViewById(R.id.btnShields)
        btnTabs = findViewById(R.id.btnTabs)
        btnMenu = findViewById(R.id.btnMenu)

        setupControls()
        setupBackGesture()

        val initialUrl = intent?.dataString
        openNewTab(initialUrl ?: SwarmHome.HOME_URL, activate = true)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val incoming = intent.dataString
        if (!incoming.isNullOrBlank()) {
            openNewTab(incoming, activate = true)
        }
    }

    private fun setupControls() {
        btnBack.setOnClickListener {
            val wv = currentTab()?.webView ?: return@setOnClickListener
            if (wv.canGoBack()) wv.goBack() else loadHome(currentTab()!!)
        }

        btnHome.setOnClickListener {
            currentTab()?.let { loadHome(it) }
        }

        btnShields.setOnClickListener {
            AdblockEngine.enabled = !AdblockEngine.enabled
            updateShieldsUi()
            val msg = if (AdblockEngine.enabled) "Swarm Shields ON" else "Swarm Shields OFF"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            currentTab()?.webView?.reload()
        }

        btnTabs.setOnClickListener { showTabSwitcher() }
        btnMenu.setOnClickListener { showOverflowMenu(it) }

        urlInput.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_GO ||
                (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            ) {
                navigateActive(urlInput.text.toString())
                hideKeyboard()
                urlInput.clearFocus()
                true
            } else false
        }
    }

    private fun setupBackGesture() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customView != null) {
                    exitFullscreenVideo()
                    return
                }
                val tab = currentTab()
                if (tab != null && tab.webView.canGoBack()) {
                    tab.webView.goBack()
                } else if (tabs.size > 1) {
                    closeTab(activeIndex)
                } else {
                    finish()
                }
            }
        })
    }

    private fun currentTab(): BrowserTab? = tabs.getOrNull(activeIndex)

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(tabId: Long): WebView {
        val wv = WebView(this)
        wv.setBackgroundColor(Color.parseColor("#07060D"))
        val s = wv.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.databaseEnabled = true
        s.mediaPlaybackRequiresUserGesture = false
        s.builtInZoomControls = true
        s.displayZoomControls = false
        s.useWideViewPort = true
        s.loadWithOverviewMode = true
        s.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        s.cacheMode = WebSettings.LOAD_DEFAULT

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)

        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val u = request?.url?.toString() ?: return null
                if (AdblockEngine.shouldBlock(u)) {
                    runOnUiThread { updateShieldsUi() }
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase() ?: ""
                if (scheme == "http" || scheme == "https") {
                    return false
                }
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                    true
                } catch (_: Exception) {
                    true
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                val tab = tabs.find { it.id == tabId } ?: return
                if (!url.isNullOrBlank() && url != "about:blank") {
                    if (!url.startsWith("data:")) {
                        tab.url = url
                    }
                }
                if (AdblockEngine.enabled && tab.url.startsWith("http")) {
                    view?.evaluateJavascript(AdblockEngine.COSMETIC_AND_YT_SCRIPT, null)
                }
                if (tab.forceDark && tab.url.startsWith("http")) {
                    applyForceDark(tab, true)
                }
                if (tab.speed != 1.0f && tab.url.startsWith("http")) {
                    applyVideoSpeed(tab, tab.speed)
                }
                if (tab.id == currentTab()?.id) {
                    syncBarToActiveTab()
                }
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (tabId == currentTab()?.id) {
                    progressBar.progress = newProgress
                    progressBar.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                val tab = tabs.find { it.id == tabId } ?: return
                if (!title.isNullOrBlank()) {
                    tab.title = title
                }
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null) return
                if (customView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                fullscreenHost.addView(view)
                fullscreenHost.visibility = View.VISIBLE
                browserShell.visibility = View.GONE
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                hideSystemBars(true)
            }

            override fun onHideCustomView() {
                exitFullscreenVideo()
            }
        }

        wv.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            try {
                val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                val req = DownloadManager.Request(Uri.parse(url))
                req.setMimeType(mimeType)
                val cookies = CookieManager.getInstance().getCookie(url)
                if (!cookies.isNullOrEmpty()) req.addRequestHeader("cookie", cookies)
                req.addRequestHeader("User-Agent", userAgent)
                req.setTitle(fileName)
                req.setDescription("Downloading via Swarm")
                req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                dm.enqueue(req)
                Toast.makeText(this, "Downloading $fileName", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Download failed: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }

        return wv
    }

    private fun exitFullscreenVideo() {
        customView?.let { fullscreenHost.removeView(it) }
        customView = null
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
        fullscreenHost.visibility = View.GONE
        browserShell.visibility = View.VISIBLE
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        hideSystemBars(false)
    }

    private fun hideSystemBars(hide: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (hide) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun openNewTab(url: String, activate: Boolean) {
        val id = nextTabId++
        val wv = createConfiguredWebView(id)
        val tab = BrowserTab(id = id, webView = wv, url = url)
        tabs.add(tab)
        if (url == SwarmHome.HOME_URL) {
            loadHome(tab)
        } else {
            wv.loadUrl(url)
        }
        if (activate) {
            switchToTab(tabs.lastIndex)
        } else {
            updateTabCount()
        }
    }

    private fun loadHome(tab: BrowserTab) {
        tab.url = SwarmHome.HOME_URL
        tab.title = "Swarm Home"
        val html = SwarmHome.renderHtml(this, AdblockEngine.count())
        tab.webView.loadDataWithBaseURL("https://swarm.local/", html, "text/html", "UTF-8", null)
        if (tab.id == currentTab()?.id) {
            syncBarToActiveTab()
        }
    }

    private fun switchToTab(index: Int) {
        if (index !in tabs.indices) return
        activeIndex = index
        webViewHost.removeAllViews()
        val tab = tabs[activeIndex]
        webViewHost.addView(
            tab.webView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        syncBarToActiveTab()
        updateTabCount()
    }

    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        val removed = tabs.removeAt(index)
        removed.webView.stopLoading()
        removed.webView.destroy()
        if (tabs.isEmpty()) {
            openNewTab(SwarmHome.HOME_URL, activate = true)
        } else {
            val next = index.coerceAtMost(tabs.lastIndex)
            switchToTab(next)
        }
    }

    private fun navigateActive(rawInput: String) {
        val tab = currentTab() ?: return
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || trimmed == SwarmHome.HOME_URL) {
            loadHome(tab)
            return
        }
        val target = when {
            trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true) -> trimmed
            !trimmed.contains(" ") && trimmed.contains(".") -> "https://$trimmed"
            else -> "https://www.google.com/search?q=${Uri.encode(trimmed)}"
        }
        tab.url = target
        tab.webView.loadUrl(target)
    }

    private fun syncBarToActiveTab() {
        val tab = currentTab() ?: return
        if (!urlInput.hasFocus()) {
            urlInput.setText(if (tab.url == SwarmHome.HOME_URL) "" else tab.url)
        }
        updateShieldsUi()
        updateTabCount()
    }

    private fun updateShieldsUi() {
        if (AdblockEngine.enabled) {
            btnShields.setBackgroundResource(R.drawable.bg_shield_on)
            btnShields.setTextColor(Color.parseColor("#B7FF9A"))
            btnShields.text = "🛡 ${AdblockEngine.count()}"
        } else {
            btnShields.setBackgroundResource(R.drawable.bg_shield_off)
            btnShields.setTextColor(Color.parseColor("#FECACA"))
            btnShields.text = "🛡 OFF"
        }
    }

    private fun updateTabCount() {
        btnTabs.text = tabs.size.toString()
    }

    private fun showTabSwitcher() {
        val labels = tabs.mapIndexed { i, t ->
            val prefix = if (i == activeIndex) "● " else "   "
            "$prefix${t.title.take(36)}"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Tabs (${tabs.size})")
            .setItems(labels) { _, which -> switchToTab(which) }
            .setPositiveButton("+ New Tab") { _, _ -> openNewTab(SwarmHome.HOME_URL, activate = true) }
            .setNeutralButton("Close Current") { _, _ -> closeTab(activeIndex) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showOverflowMenu(anchor: View) {
        val tab = currentTab() ?: return
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, "↻ Reload")
        popup.menu.add(0, 2, 1, "→ Forward")
        popup.menu.add(0, 3, 2, if (tab.desktopMode) "✓ Desktop Site" else "Desktop Site")
        popup.menu.add(0, 4, 3, if (tab.forceDark) "✓ Force Dark Mode" else "🌙 Force Dark Mode")
        popup.menu.add(0, 5, 4, "⚡ Video Speed (${tab.speed}x)")
        popup.menu.add(0, 6, 5, "🟣 Watch xQc on Twitch")
        popup.menu.add(0, 7, 6, "🟢 Watch xQc on Kick")
        popup.menu.add(0, 8, 7, "🧹 Clear Cache")

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> tab.webView.reload()
                2 -> if (tab.webView.canGoForward()) tab.webView.goForward()
                3 -> {
                    tab.desktopMode = !tab.desktopMode
                    tab.webView.settings.userAgentString = if (tab.desktopMode) desktopUa else null
                    tab.webView.reload()
                }
                4 -> {
                    tab.forceDark = !tab.forceDark
                    applyForceDark(tab, tab.forceDark)
                }
                5 -> showSpeedPicker(tab)
                6 -> openNewTab("https://www.twitch.tv/xqc", activate = true)
                7 -> openNewTab("https://kick.com/xqc", activate = true)
                8 -> {
                    tab.webView.clearCache(true)
                    Toast.makeText(this, "Cache cleared", Toast.LENGTH_SHORT).show()
                }
            }
            true
        }
        popup.show()
    }

    private fun applyForceDark(tab: BrowserTab, enable: Boolean) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(tab.webView.settings, enable)
        }
        val js = if (enable) {
            "(() => { let s = document.getElementById('__swarmDark'); if (!s) { s = document.createElement('style'); s.id='__swarmDark'; s.textContent='html{filter:invert(0.92) hue-rotate(180deg)!important;background:#0b0e14!important} img,video,canvas,iframe{filter:invert(1) hue-rotate(180deg)!important}'; document.head.appendChild(s); } })();"
        } else {
            "(() => { const s = document.getElementById('__swarmDark'); if (s) s.remove(); })();"
        }
        tab.webView.evaluateJavascript(js, null)
    }

    private fun showSpeedPicker(tab: BrowserTab) {
        val speeds = arrayOf("0.5x", "1.0x", "1.25x", "1.5x", "2.0x", "3.0x")
        val vals = floatArrayOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f)
        AlertDialog.Builder(this)
            .setTitle("Video Playback Speed")
            .setItems(speeds) { _, which ->
                tab.speed = vals[which]
                applyVideoSpeed(tab, tab.speed)
                Toast.makeText(this, "Speed set to ${speeds[which]}", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun applyVideoSpeed(tab: BrowserTab, rate: Float) {
        val js = "(() => { document.querySelectorAll('video,audio').forEach(m => { try { m.playbackRate = $rate; } catch(_){} }); })();"
        tab.webView.evaluateJavascript(js, null)
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(urlInput.windowToken, 0)
    }
}
