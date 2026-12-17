package com.swarm.browser

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.os.Message
import android.webkit.CookieManager
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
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
import androidx.webkit.ScriptHandler
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private data class BrowserTab(
        val id: Long,
        val webView: WebView,
        var title: String = "Swarm Home",
        var url: String = SwarmHome.HOME_URL,
        var desktopMode: Boolean = false,
        var forceDark: Boolean = false,
        var speed: Float = 1.0f,
        var preview: Bitmap? = null,
        var adScriptHandler: ScriptHandler? = null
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

    private lateinit var tabSwitcherOverlay: LinearLayout
    private lateinit var tabSwitcherTitle: TextView
    private lateinit var tabGridContainer: LinearLayout
    private lateinit var btnNewTabOverlay: TextView
    private lateinit var btnCloseTabOverlay: TextView

    private lateinit var historyOverlay: LinearLayout
    private lateinit var historySearch: EditText
    private lateinit var historyListContainer: LinearLayout
    private lateinit var btnClearHistory: TextView
    private lateinit var btnCloseHistory: TextView

    private val tabs = mutableListOf<BrowserTab>()
    private var activeIndex = 0
    private var nextTabId = 1L

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    private val desktopUa =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        AdblockEngine.init(this)
        try {
            ServiceWorkerController.getInstance().setServiceWorkerClient(object : ServiceWorkerClient() {
                override fun shouldInterceptRequest(request: WebResourceRequest?): WebResourceResponse? {
                    val u = request?.url?.toString() ?: return null
                    if (AdblockEngine.shouldBlock(u, isMainFrame = false)) {
                        runOnUiThread { updateShieldsUi() }
                        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                    }
                    return null
                }
            })
        } catch (_: Exception) {}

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

        tabSwitcherOverlay = findViewById(R.id.tabSwitcherOverlay)
        tabSwitcherTitle = findViewById(R.id.tabSwitcherTitle)
        tabGridContainer = findViewById(R.id.tabGridContainer)
        btnNewTabOverlay = findViewById(R.id.btnNewTabOverlay)
        btnCloseTabOverlay = findViewById(R.id.btnCloseTabOverlay)

        historyOverlay = findViewById(R.id.historyOverlay)
        historySearch = findViewById(R.id.historySearch)
        historyListContainer = findViewById(R.id.historyListContainer)
        btnClearHistory = findViewById(R.id.btnClearHistory)
        btnCloseHistory = findViewById(R.id.btnCloseHistory)

        setupControls()
        setupBackGesture()

        val initialUrl = intent?.dataString
        openNewTab(initialUrl ?: SwarmHome.HOME_URL, activate = true)

        window.decorView.postDelayed({
            AutoUpdater.checkForUpdates(this, silent = true)
        }, 2500L)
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
            tabs.forEach { syncDocumentStartScript(it) }
            updateShieldsUi()
            val msg = if (AdblockEngine.enabled) {
                "Swarm Shields ON (${AdblockEngine.ruleCount()} domains · ${AdblockEngine.cosmeticSiteCount()} sites)"
            } else {
                "Swarm Shields OFF"
            }
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            currentTab()?.webView?.reload()
        }

        btnShields.setOnLongClickListener {
            showShieldsInspector()
            true
        }

        btnTabs.setOnClickListener { openTabSwitcher() }
        btnCloseTabOverlay.setOnClickListener { tabSwitcherOverlay.visibility = View.GONE }
        btnNewTabOverlay.setOnClickListener {
            tabSwitcherOverlay.visibility = View.GONE
            openNewTab(SwarmHome.HOME_URL, activate = true)
        }

        btnCloseHistory.setOnClickListener { historyOverlay.visibility = View.GONE }
        btnClearHistory.setOnClickListener {
            HistoryStore.clear(this)
            renderHistoryList("")
            Toast.makeText(this, "History cleared", Toast.LENGTH_SHORT).show()
        }
        historySearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderHistoryList(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })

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
                if (tabSwitcherOverlay.visibility == View.VISIBLE) {
                    tabSwitcherOverlay.visibility = View.GONE
                    return
                }
                if (historyOverlay.visibility == View.VISIBLE) {
                    historyOverlay.visibility = View.GONE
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

    private fun capturePreview(tab: BrowserTab) {
        val wv = tab.webView
        val w = wv.width
        val h = wv.height
        if (w <= 0 || h <= 0) return
        try {
            val scale = (320f / w.toFloat()).coerceAtMost(0.45f)
            val bw = (w * scale).toInt().coerceAtLeast(120)
            val bh = (h * scale).toInt().coerceAtLeast(160)
            val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.RGB_565)
            val canvas = Canvas(bmp)
            canvas.scale(scale, scale)
            canvas.translate(-wv.scrollX.toFloat(), -wv.scrollY.toFloat())
            wv.draw(canvas)
            tab.preview = bmp
        } catch (_: Exception) {}
    }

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
        s.javaScriptCanOpenWindowsAutomatically = false
        s.setSupportMultipleWindows(true)

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)

        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val u = request?.url?.toString() ?: return null
                if (AdblockEngine.shouldBlock(u, isMainFrame = request.isForMainFrame)) {
                    runOnUiThread { updateShieldsUi() }
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                val uStr = uri.toString()
                if (AdblockEngine.shouldBlock(uStr, isMainFrame = true)) {
                    runOnUiThread { updateShieldsUi() }
                    return true
                }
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

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                if (AdblockEngine.enabled && url != null && url.startsWith("http")) {
                    AdblockEngine.buildSiteCosmeticJs(url)?.let { view?.evaluateJavascript(it, null) }
                }
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                if (AdblockEngine.enabled && url != null && url.startsWith("http")) {
                    view?.evaluateJavascript(AdblockEngine.DOCUMENT_START_SCRIPT, null)
                    AdblockEngine.buildSiteCosmeticJs(url)?.let { view?.evaluateJavascript(it, null) }
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                val tab = tabs.find { it.id == tabId } ?: return
                if (!url.isNullOrBlank() && url != "about:blank" && !url.startsWith("data:") && !url.startsWith("https://swarm.local")) {
                    tab.url = url
                    HistoryStore.record(this@MainActivity, tab.title, url)
                }
                if (AdblockEngine.enabled && tab.url.startsWith("http")) {
                    view?.evaluateJavascript(AdblockEngine.DOCUMENT_START_SCRIPT, null)
                    AdblockEngine.buildSiteCosmeticJs(tab.url)?.let { view?.evaluateJavascript(it, null) }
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
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                if (AdblockEngine.enabled) {
                    if (!isUserGesture) {
                        AdblockEngine.recordBlocked("popup/redirect blocked")
                        updateShieldsUi()
                        return false
                    }
                    val hit = view?.hitTestResult
                    val type = hit?.type ?: WebView.HitTestResult.UNKNOWN_TYPE
                    val extra = hit?.extra
                    val isRealLink = (type == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                        type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE)
                    if (!isRealLink || extra.isNullOrBlank() || !extra.startsWith("http")) {
                        // Kill video-tap popunders and invisible overlay hijacks
                        AdblockEngine.recordBlocked("popup/redirect blocked")
                        updateShieldsUi()
                        return false
                    }
                    if (AdblockEngine.shouldBlock(extra, isMainFrame = true)) {
                        updateShieldsUi()
                        return false
                    }
                    openNewTab(extra, activate = true)
                    return false
                }
                val hitUrl = view?.hitTestResult?.extra
                if (!hitUrl.isNullOrBlank() && hitUrl.startsWith("http")) {
                    openNewTab(hitUrl, activate = true)
                }
                return false
            }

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
                    if (tab.url.startsWith("http")) {
                        HistoryStore.updateTitle(this@MainActivity, tab.url, title)
                    }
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
        currentTab()?.let { capturePreview(it) }
        val id = nextTabId++
        val wv = createConfiguredWebView(id)
        val tab = BrowserTab(id = id, webView = wv, url = url)
        syncDocumentStartScript(tab)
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
        currentTab()?.let { if (activeIndex != index) capturePreview(it) }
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
            val next = when {
                index < activeIndex -> activeIndex - 1
                index == activeIndex -> index.coerceAtMost(tabs.lastIndex)
                else -> activeIndex
            }
            switchToTab(next)
        }
    }

    private fun openTabSwitcher() {
        currentTab()?.let { capturePreview(it) }
        renderTabGrid()
        tabSwitcherOverlay.visibility = View.VISIBLE
    }

    private fun renderTabGrid() {
        tabSwitcherTitle.text = "Tabs (${tabs.size})"
        tabGridContainer.removeAllViews()

        var row: LinearLayout? = null
        tabs.forEachIndexed { idx, tab ->
            if (idx % 2 == 0) {
                row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(10) }
                }
                tabGridContainer.addView(row)
            }

            val isActive = idx == activeIndex
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, dp(220), 1f).apply {
                    if (idx % 2 == 0) rightMargin = dp(5) else leftMargin = dp(5)
                }
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#130F24"))
                    cornerRadius = dp(14).toFloat()
                    setStroke(
                        dp(if (isActive) 2 else 1),
                        Color.parseColor(if (isActive) "#53FC18" else "#4D9146FF")
                    )
                }
                clipToOutline = true
                setOnClickListener {
                    switchToTab(idx)
                    tabSwitcherOverlay.visibility = View.GONE
                }
            }

            // Card header: title + X close button for ANY tab
            val header = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(Color.parseColor("#1B1533"))
                setPadding(dp(10), dp(6), dp(6), dp(6))
            }

            val titleTv = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                text = tab.title.ifBlank { tab.url }
                setTextColor(Color.parseColor("#F5F3FF"))
                textSize = 12f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }

            val closeBtn = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
                gravity = Gravity.CENTER
                text = "✕"
                setTextColor(Color.parseColor("#FCA5A5"))
                textSize = 13f
                setOnClickListener {
                    closeTab(idx)
                    renderTabGrid()
                }
            }

            header.addView(titleTv)
            header.addView(closeBtn)
            card.addView(header)

            // Live webpage screenshot preview
            val img = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(Color.parseColor("#0A0814"))
                if (tab.preview != null) {
                    setImageBitmap(tab.preview)
                } else {
                    setImageResource(R.drawable.swarm_logo)
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                    setPadding(dp(28), dp(28), dp(28), dp(28))
                }
            }
            card.addView(img)
            row?.addView(card)
        }

        // Keep single odd card half-width cleanly
        if (tabs.size % 2 == 1 && row != null) {
            val spacer = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(220), 1f).apply { leftMargin = dp(5) }
            }
            row?.addView(spacer)
        }
    }

    private fun openHistoryPage() {
        historySearch.setText("")
        renderHistoryList("")
        historyOverlay.visibility = View.VISIBLE
    }

    private fun renderHistoryList(query: String) {
        historyListContainer.removeAllViews()
        val q = query.trim().lowercase()
        val items = HistoryStore.load(this).filter {
            q.isEmpty() || it.title.lowercase().contains(q) || it.url.lowercase().contains(q)
        }
        if (items.isEmpty()) {
            val empty = TextView(this).apply {
                text = if (q.isEmpty()) "No history yet." else "No matching history."
                setTextColor(Color.parseColor("#A8A2C2"))
                textSize = 14f
                setPadding(dp(12), dp(24), dp(12), dp(24))
                gravity = Gravity.CENTER
            }
            historyListContainer.addView(empty)
            return
        }

        val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
        items.forEach { item ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
                setPadding(dp(12), dp(10), dp(8), dp(10))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#130F24"))
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), Color.parseColor("#339146FF"))
                }
                setOnClickListener {
                    historyOverlay.visibility = View.GONE
                    navigateActive(item.url)
                }
            }

            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val titleTv = TextView(this).apply {
                text = item.title
                setTextColor(Color.parseColor("#F5F3FF"))
                textSize = 13.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }

            val timeStr = if (item.timestamp > 0) fmt.format(Date(item.timestamp)) else ""
            val metaTv = TextView(this).apply {
                text = "${item.url}  ·  $timeStr"
                setTextColor(Color.parseColor("#A8A2C2"))
                textSize = 11.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }

            val delBtn = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
                gravity = Gravity.CENTER
                text = "✕"
                setTextColor(Color.parseColor("#FCA5A5"))
                textSize = 13f
                setOnClickListener {
                    HistoryStore.delete(this@MainActivity, item.url)
                    renderHistoryList(historySearch.text.toString())
                }
            }

            col.addView(titleTv)
            col.addView(metaTv)
            row.addView(col)
            row.addView(delBtn)
            historyListContainer.addView(row)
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

    private fun showOverflowMenu(anchor: View) {
        val tab = currentTab() ?: return
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, "↻ Reload")
        popup.menu.add(0, 2, 1, "→ Forward")
        popup.menu.add(0, 9, 2, "🕒 History")
        popup.menu.add(0, 3, 3, if (tab.desktopMode) "✓ Desktop Site" else "Desktop Site")
        popup.menu.add(0, 4, 4, if (tab.forceDark) "✓ Force Dark Mode" else "🌙 Force Dark Mode")
        popup.menu.add(0, 5, 5, "⚡ Video Speed (${tab.speed}x)")
        popup.menu.add(0, 6, 6, "🟣 Watch xQc on Twitch")
        popup.menu.add(0, 7, 7, "🟢 Watch xQc on Kick")
        popup.menu.add(0, 8, 8, "🧹 Clear Cache")
        popup.menu.add(0, 10, 9, "🔄 Check for Updates (v${BuildConfig.VERSION_NAME})")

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
                9 -> openHistoryPage()
                10 -> AutoUpdater.checkForUpdates(this, silent = false)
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

    private fun syncDocumentStartScript(tab: BrowserTab) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        try {
            tab.adScriptHandler?.remove()
            tab.adScriptHandler = null
            if (AdblockEngine.enabled) {
                tab.adScriptHandler = WebViewCompat.addDocumentStartJavaScript(
                    tab.webView,
                    AdblockEngine.DOCUMENT_START_SCRIPT,
                    setOf("*")
                )
            }
        } catch (_: Exception) {}
    }

    private fun showShieldsInspector() {
        val recent = AdblockEngine.recentBlockedUrls()
        val msg = buildString {
            appendLine("Status: ${if (AdblockEngine.enabled) "ON" else "OFF"}")
            appendLine("Network domains loaded: ${AdblockEngine.ruleCount()}")
            appendLine("Site-specific cosmetic rules: ${AdblockEngine.cosmeticSiteCount()} sites")
            appendLine("Blocked this session: ${AdblockEngine.count()}")
            appendLine()
            if (recent.isEmpty()) {
                appendLine("No blocked requests yet.")
            } else {
                appendLine("Recent blocked:")
                recent.take(12).forEach { appendLine("• $it") }
            }
        }
        AlertDialog.Builder(this)
            .setTitle("🛡 Swarm Shields Inspector")
            .setMessage(msg.trim())
            .setPositiveButton("OK", null)
            .show()
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(urlInput.windowToken, 0)
    }
}
