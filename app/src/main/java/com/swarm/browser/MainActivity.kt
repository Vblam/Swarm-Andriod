package com.swarm.browser

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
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
import android.os.Message
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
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
import android.widget.HorizontalScrollView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.webkit.ScriptHandler
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private data class BrowserTab(
        val id: Long,
        val webView: SwarmWebView,
        val isPrivate: Boolean = false,
        var title: String = if (isPrivate) "Private Tab" else "Swarm Home",
        var url: String = SwarmHome.HOME_URL,
        var desktopMode: Boolean = false,
        var forceDark: Boolean = false,
        var readerMode: Boolean = false,
        var speed: Float = 1.0f,
        var zoomPct: Int = 100,
        var preview: Bitmap? = null,
        var adScriptHandler: ScriptHandler? = null
    )

    private data class ClosedTab(val url: String, val isPrivate: Boolean, val title: String)

    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var webViewHost: FrameLayout
    private lateinit var fullscreenHost: FrameLayout
    private lateinit var browserShell: LinearLayout
    private lateinit var bottomBar: LinearLayout
    private lateinit var urlInput: EditText
    private lateinit var progressBar: ProgressBar
    private lateinit var btnBack: TextView
    private lateinit var btnHome: ImageView
    private lateinit var btnShields: TextView
    private lateinit var btnTabs: TextView
    private lateinit var btnMenu: TextView

    private lateinit var findBar: LinearLayout
    private lateinit var findInput: EditText
    private lateinit var findCount: TextView
    private lateinit var btnFindPrev: TextView
    private lateinit var btnFindNext: TextView
    private lateinit var btnFindClose: TextView

    private lateinit var tabSwitcherOverlay: LinearLayout
    private lateinit var tabSwitcherTitle: TextView
    private lateinit var tabGridContainer: LinearLayout
    private lateinit var btnNewTabOverlay: TextView
    private lateinit var btnNewPrivateTabOverlay: TextView
    private lateinit var btnCloseTabOverlay: TextView

    private lateinit var historyOverlay: LinearLayout
    private lateinit var historySearch: EditText
    private lateinit var historyListContainer: LinearLayout
    private lateinit var btnClearHistory: TextView
    private lateinit var btnCloseHistory: TextView

    private lateinit var bookmarksOverlay: LinearLayout
    private lateinit var bookmarksSearch: EditText
    private lateinit var bookmarksListContainer: LinearLayout
    private lateinit var btnCloseBookmarks: TextView

    private lateinit var downloadsOverlay: LinearLayout
    private lateinit var downloadsListContainer: LinearLayout
    private lateinit var btnClearDownloads: TextView
    private lateinit var btnCloseDownloads: TextView

    private val tabs = mutableListOf<BrowserTab>()
    private val closedTabs = ArrayDeque<ClosedTab>()
    private var activeIndex = 0
    private var nextTabId = 1L
    private var backgroundPlayEnabled = true
    private var themePreviewRefresh: (() -> Unit)? = null
    private var undoToastView: View? = null

    private val bgPickerLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val ok = ThemeStore.saveBgFromUri(this, uri)
            if (ok) {
                Toast.makeText(this, "Background GIF/Image saved!", Toast.LENGTH_SHORT).show()
                applyActiveTheme(reloadHome = true)
                themePreviewRefresh?.invoke()
            } else {
                Toast.makeText(this, "Could not load image (max 12 MB)", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    private val desktopUa =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val backgroundPlayJs = """
        (function() {
          if (window.__swarmBgPlayHooked) return;
          window.__swarmBgPlayHooked = true;
          try {
            Object.defineProperty(document, 'hidden', { get: () => false, configurable: true });
            Object.defineProperty(document, 'visibilityState', { get: () => 'visible', configurable: true });
            document.addEventListener('visibilitychange', e => e.stopImmediatePropagation(), true);
            window.addEventListener('pagehide', e => e.stopImmediatePropagation(), true);
          } catch (_) {}
        })();
    """.trimIndent()

    private val readerModeEnableJs = """
        (function() {
          if (document.getElementById('__swarmReader')) return;
          const main = document.querySelector('article, main, [role="main"], .post-content, .article-body') || document.body;
          const title = document.title || location.hostname;
          const blocks = [];
          main.querySelectorAll('h1,h2,h3,p,li,blockquote,pre').forEach(el => {
            const t = (el.innerText || '').trim();
            if (t.length > 25 || /^H[1-3]$/.test(el.tagName)) {
              blocks.push('<' + el.tagName.toLowerCase() + '>' + t.replace(/</g,'&lt;') + '</' + el.tagName.toLowerCase() + '>');
            }
          });
          const bodyHtml = blocks.length ? blocks.join('') : '<p>' + (main.innerText || '').replace(/</g,'&lt;').replace(/\n+/g,'</p><p>') + '</p>';
          const overlay = document.createElement('div');
          overlay.id = '__swarmReader';
          overlay.style.cssText = 'position:fixed;inset:0;z-index:2147483647;background:#0d0b16;color:#ebe7f5;overflow-y:auto;padding:24px 18px 80px;font-family:Georgia,serif;line-height:1.72;font-size:18px;';
          overlay.innerHTML = '<div style="max-width:680px;margin:0 auto;">' +
            '<h1 style="font-family:system-ui,sans-serif;font-size:24px;line-height:1.3;color:#fff;margin-bottom:18px;">' + title.replace(/</g,'&lt;') + '</h1>' +
            bodyHtml + '</div>';
          document.body.appendChild(overlay);
        })();
    """.trimIndent()

    private val readerModeDisableJs =
        "(() => { const el = document.getElementById('__swarmReader'); if (el) el.remove(); })();"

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

        swipeRefresh = findViewById(R.id.swipeRefresh)
        webViewHost = findViewById(R.id.webViewHost)
        fullscreenHost = findViewById(R.id.fullscreenHost)
        browserShell = findViewById(R.id.browserShell)
        bottomBar = findViewById(R.id.bottomBar)
        urlInput = findViewById(R.id.urlInput)
        progressBar = findViewById(R.id.progressBar)
        btnBack = findViewById(R.id.btnBack)
        btnHome = findViewById(R.id.btnHome)
        btnShields = findViewById(R.id.btnShields)
        btnTabs = findViewById(R.id.btnTabs)
        btnMenu = findViewById(R.id.btnMenu)

        findBar = findViewById(R.id.findBar)
        findInput = findViewById(R.id.findInput)
        findCount = findViewById(R.id.findCount)
        btnFindPrev = findViewById(R.id.btnFindPrev)
        btnFindNext = findViewById(R.id.btnFindNext)
        btnFindClose = findViewById(R.id.btnFindClose)

        tabSwitcherOverlay = findViewById(R.id.tabSwitcherOverlay)
        tabSwitcherTitle = findViewById(R.id.tabSwitcherTitle)
        tabGridContainer = findViewById(R.id.tabGridContainer)
        btnNewTabOverlay = findViewById(R.id.btnNewTabOverlay)
        btnNewPrivateTabOverlay = findViewById(R.id.btnNewPrivateTabOverlay)
        btnCloseTabOverlay = findViewById(R.id.btnCloseTabOverlay)

        historyOverlay = findViewById(R.id.historyOverlay)
        historySearch = findViewById(R.id.historySearch)
        historyListContainer = findViewById(R.id.historyListContainer)
        btnClearHistory = findViewById(R.id.btnClearHistory)
        btnCloseHistory = findViewById(R.id.btnCloseHistory)

        bookmarksOverlay = findViewById(R.id.bookmarksOverlay)
        bookmarksSearch = findViewById(R.id.bookmarksSearch)
        bookmarksListContainer = findViewById(R.id.bookmarksListContainer)
        btnCloseBookmarks = findViewById(R.id.btnCloseBookmarks)

        downloadsOverlay = findViewById(R.id.downloadsOverlay)
        downloadsListContainer = findViewById(R.id.downloadsListContainer)
        btnClearDownloads = findViewById(R.id.btnClearDownloads)
        btnCloseDownloads = findViewById(R.id.btnCloseDownloads)

        setupControls()
        setupSwipeGestures()
        setupBackGesture()
        applyActiveTheme(reloadHome = false)
        applyBarPosition()

        val initialUrl = intent?.dataString
        openNewTab(initialUrl ?: SwarmHome.HOME_URL, activate = true, isPrivate = false)

        window.decorView.postDelayed({
            AutoUpdater.checkForUpdates(this, silent = true)
        }, 2500L)
    }

    override fun onResume() {
        super.onResume()
        BackgroundMediaService.stop(this)
        currentTab()?.webView?.onResume()
    }

    override fun onPause() {
        super.onPause()
        val tab = currentTab() ?: return
        if (tab.isPrivate) {
            // NEVER allow background playback in Private/Incognito mode
            tab.webView.backgroundPlayEnabled = false
            tab.webView.evaluateJavascript(
                "document.querySelectorAll('video,audio').forEach(m => { try { m.pause(); } catch(_){} });",
                null
            )
            tab.webView.onPause()
            BackgroundMediaService.stop(this)
        } else if (backgroundPlayEnabled && tab.url.startsWith("http")) {
            tab.webView.backgroundPlayEnabled = true
            BackgroundMediaService.start(this, tab.title)
        } else {
            tab.webView.backgroundPlayEnabled = false
            tab.webView.onPause()
            BackgroundMediaService.stop(this)
        }
    }

    override fun onDestroy() {
        BackgroundMediaService.stop(this)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val incoming = intent.dataString
        if (!incoming.isNullOrBlank()) {
            openNewTab(incoming, activate = true, isPrivate = false)
        }
    }

    private fun setupControls() {
        // Pull-to-refresh only when scrolled to top of page
        swipeRefresh.setColorSchemeColors(Color.parseColor("#53FC18"), Color.parseColor("#9146FF"))
        swipeRefresh.setProgressBackgroundColorSchemeColor(Color.parseColor("#130F24"))
        swipeRefresh.setOnChildScrollUpCallback { _, _ ->
            (currentTab()?.webView?.scrollY ?: 0) > 0
        }
        swipeRefresh.setOnRefreshListener {
            val tab = currentTab()
            if (tab == null || tab.url == SwarmHome.HOME_URL) {
                swipeRefresh.isRefreshing = false
                tab?.let { loadHome(it) }
            } else {
                tab.webView.reload()
            }
        }

        btnBack.setOnClickListener {
            val tab = currentTab() ?: return@setOnClickListener
            if (tab.webView.canGoBack()) tab.webView.goBack() else loadHome(tab)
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
            openNewTab(SwarmHome.HOME_URL, activate = true, isPrivate = false)
        }
        btnNewPrivateTabOverlay.setOnClickListener {
            tabSwitcherOverlay.visibility = View.GONE
            openNewTab(SwarmHome.HOME_URL, activate = true, isPrivate = true)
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

        btnCloseBookmarks.setOnClickListener { bookmarksOverlay.visibility = View.GONE }
        bookmarksSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderBookmarksList(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        btnCloseDownloads.setOnClickListener { downloadsOverlay.visibility = View.GONE }
        btnClearDownloads.setOnClickListener {
            DownloadStore.clear(this)
            renderDownloadsList()
            Toast.makeText(this, "Downloads list cleared", Toast.LENGTH_SHORT).show()
        }

        // Find-in-Page controls
        findInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString() ?: ""
                val wv = currentTab()?.webView ?: return
                if (q.isEmpty()) {
                    wv.clearMatches()
                    findCount.text = "0/0"
                } else {
                    wv.findAllAsync(q)
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        btnFindPrev.setOnClickListener { currentTab()?.webView?.findNext(false) }
        btnFindNext.setOnClickListener { currentTab()?.webView?.findNext(true) }
        btnFindClose.setOnClickListener { closeFindBar() }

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

    @SuppressLint("ClickableViewAccessibility")
    private fun setupSwipeGestures() {
        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (e1 == null || tabs.size < 2) return false
                val dx = e2.x - e1.x
                val dy = e2.y - e1.y
                if (abs(dx) > dp(55) && abs(dx) > abs(dy) * 1.4f) {
                    val next = if (dx < 0) (activeIndex + 1) % tabs.size else (activeIndex - 1 + tabs.size) % tabs.size
                    switchToTab(next)
                    Toast.makeText(this@MainActivity, tabs[next].title.take(28), Toast.LENGTH_SHORT).show()
                    return true
                }
                return false
            }
        })
        val touchListener = View.OnTouchListener { _, event ->
            detector.onTouchEvent(event)
            false
        }
        bottomBar.setOnTouchListener(touchListener)
        urlInput.setOnTouchListener(touchListener)
    }

    private fun setupBackGesture() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customView != null) {
                    exitFullscreenVideo()
                    return
                }
                if (findBar.visibility == View.VISIBLE) {
                    closeFindBar()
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
                if (bookmarksOverlay.visibility == View.VISIBLE) {
                    bookmarksOverlay.visibility = View.GONE
                    return
                }
                if (downloadsOverlay.visibility == View.VISIBLE) {
                    downloadsOverlay.visibility = View.GONE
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
    private fun createConfiguredWebView(tabId: Long, isPrivate: Boolean): SwarmWebView {
        val wv = SwarmWebView(this)
        wv.backgroundPlayEnabled = !isPrivate && backgroundPlayEnabled
        wv.setBackgroundColor(Color.parseColor("#07060D"))
        val s = wv.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.databaseEnabled = !isPrivate
        s.mediaPlaybackRequiresUserGesture = false
        s.builtInZoomControls = true
        s.displayZoomControls = false
        s.useWideViewPort = true
        s.loadWithOverviewMode = true
        s.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        s.cacheMode = if (isPrivate) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
        s.javaScriptCanOpenWindowsAutomatically = false
        s.setSupportMultipleWindows(true)

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, !isPrivate)

        wv.setFindListener { activeMatchOrdinal, numberOfMatches, _ ->
            if (tabId == currentTab()?.id) {
                val cur = if (numberOfMatches > 0) activeMatchOrdinal + 1 else 0
                findCount.text = "$cur/$numberOfMatches"
            }
        }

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
                    if (ThemeStore.isStripTrackersEnabled(this@MainActivity)) {
                        val cleaned = SwarmScripts.stripTrackingParams(uStr)
                        if (cleaned != uStr) {
                            view?.loadUrl(cleaned)
                            return true
                        }
                    }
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
                val tab = tabs.find { it.id == tabId }
                if (AdblockEngine.enabled && url != null && url.startsWith("http")) {
                    view?.evaluateJavascript(AdblockEngine.DOCUMENT_START_SCRIPT, null)
                    AdblockEngine.buildSiteCosmeticJs(url)?.let { view?.evaluateJavascript(it, null) }
                }
                if (tab != null && !tab.isPrivate && backgroundPlayEnabled && url != null && url.startsWith("http")) {
                    view?.evaluateJavascript(backgroundPlayJs, null)
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (tabId == currentTab()?.id) {
                    swipeRefresh.isRefreshing = false
                }
                val tab = tabs.find { it.id == tabId } ?: return
                tab.readerMode = false
                if (!url.isNullOrBlank() && url != "about:blank" && !url.startsWith("data:") && !url.startsWith("https://swarm.local")) {
                    tab.url = url
                    if (!tab.isPrivate) {
                        HistoryStore.record(this@MainActivity, tab.title, url)
                    }
                }
                if (AdblockEngine.enabled && tab.url.startsWith("http")) {
                    view?.evaluateJavascript(AdblockEngine.DOCUMENT_START_SCRIPT, null)
                    AdblockEngine.buildSiteCosmeticJs(tab.url)?.let { view?.evaluateJavascript(it, null) }
                }
                if (!tab.isPrivate && backgroundPlayEnabled && tab.url.startsWith("http")) {
                    view?.evaluateJavascript(backgroundPlayJs, null)
                }
                if (tab.forceDark && tab.url.startsWith("http")) {
                    applyForceDark(tab, true)
                }
                if (tab.speed != 1.0f && tab.url.startsWith("http")) {
                    applyVideoSpeed(tab, tab.speed)
                }
                if (tab.url.startsWith("http")) {
                    tab.webView.settings.textZoom = tab.zoomPct
                    if (ThemeStore.isCookieDismisserEnabled(this@MainActivity)) {
                        view?.evaluateJavascript(SwarmScripts.COOKIE_DISMISSER_JS, null)
                    }
                    if (ThemeStore.is7tvEnabled(this@MainActivity) && SwarmScripts.is7tvHost(tab.url)) {
                        val js7tv = SwarmScripts.get7tvScript(this@MainActivity)
                        if (js7tv.isNotEmpty()) {
                            view?.evaluateJavascript(js7tv, null)
                        }
                    }
                    if (ThemeStore.isSponsorBlockEnabled(this@MainActivity) && SwarmScripts.isYouTubeHost(tab.url)) {
                        view?.evaluateJavascript(SwarmScripts.SPONSOR_BLOCK_JS, null)
                    }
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
                val parentPrivate = tabs.find { it.id == tabId }?.isPrivate ?: false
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
                        AdblockEngine.recordBlocked("popup/redirect blocked")
                        updateShieldsUi()
                        return false
                    }
                    if (AdblockEngine.shouldBlock(extra, isMainFrame = true)) {
                        updateShieldsUi()
                        return false
                    }
                    openNewTab(extra, activate = true, isPrivate = parentPrivate)
                    return false
                }
                val hitUrl = view?.hitTestResult?.extra
                if (!hitUrl.isNullOrBlank() && hitUrl.startsWith("http")) {
                    openNewTab(hitUrl, activate = true, isPrivate = parentPrivate)
                }
                return false
            }

            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (tabId == currentTab()?.id) {
                    progressBar.progress = newProgress
                    progressBar.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                    if (newProgress >= 100) swipeRefresh.isRefreshing = false
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                val tab = tabs.find { it.id == tabId } ?: return
                if (!title.isNullOrBlank()) {
                    tab.title = title
                    if (!tab.isPrivate && tab.url.startsWith("http")) {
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
                val dlId = dm.enqueue(req)
                DownloadStore.record(this, dlId, fileName, url, mimeType ?: "*/*")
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

    private fun openNewTab(url: String, activate: Boolean, isPrivate: Boolean = false) {
        currentTab()?.let { capturePreview(it) }
        val id = nextTabId++
        val wv = createConfiguredWebView(id, isPrivate)
        val tab = BrowserTab(id = id, webView = wv, isPrivate = isPrivate, url = url)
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
        tab.title = if (tab.isPrivate) "🕶 Private Home" else "Swarm Home"
        tab.readerMode = false
        val pinned = if (tab.isPrivate) emptyList() else BookmarkStore.pinnedItems(this)
        val html = SwarmHome.renderHtml(this, AdblockEngine.count(), pinned, tab.isPrivate)
        tab.webView.loadDataWithBaseURL("https://swarm.local/", html, "text/html", "UTF-8", null)
        if (tab.id == currentTab()?.id) {
            syncBarToActiveTab()
        }
    }

    private fun switchToTab(index: Int) {
        if (index !in tabs.indices) return
        currentTab()?.let { if (activeIndex != index) capturePreview(it) }
        closeFindBar()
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
        syncPrivacyWindowFlag()
        syncBarToActiveTab()
        updateTabCount()
    }

    private fun syncPrivacyWindowFlag() {
        val isPriv = currentTab()?.isPrivate == true
        if (isPriv) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            urlInput.hint = "🕶 Private search or URL..."
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            urlInput.hint = "Search or URL..."
        }
    }

    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        val removed = tabs.removeAt(index)
        if (!removed.isPrivate && removed.url.isNotBlank()) {
            closedTabs.addLast(ClosedTab(removed.url, false, removed.title))
            while (closedTabs.size > 10) closedTabs.removeFirst()
        }
        removed.webView.stopLoading()
        if (removed.isPrivate) {
            removed.webView.clearCache(true)
            removed.webView.clearFormData()
            removed.webView.clearHistory()
            if (tabs.none { it.isPrivate }) {
                CookieManager.getInstance().removeSessionCookies(null)
            }
        }
        removed.webView.destroy()
        if (tabs.isEmpty()) {
            openNewTab(SwarmHome.HOME_URL, activate = true, isPrivate = false)
        } else {
            val next = when {
                index < activeIndex -> activeIndex - 1
                index == activeIndex -> index.coerceAtMost(tabs.lastIndex)
                else -> activeIndex
            }
            switchToTab(next)
        }
        if (!removed.isPrivate) showUndoClosedTabBar(removed.title)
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
            val strokeColor = when {
                isActive && tab.isPrivate -> "#C084FC"
                isActive -> "#53FC18"
                tab.isPrivate -> "#9333EA"
                else -> "#4D9146FF"
            }
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, dp(220), 1f).apply {
                    if (idx % 2 == 0) rightMargin = dp(5) else leftMargin = dp(5)
                }
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(if (tab.isPrivate) "#160E2B" else "#130F24"))
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(if (isActive) 2 else 1), Color.parseColor(strokeColor))
                }
                clipToOutline = true
                setOnClickListener {
                    switchToTab(idx)
                    tabSwitcherOverlay.visibility = View.GONE
                }
            }

            val header = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(Color.parseColor(if (tab.isPrivate) "#26164A" else "#1B1533"))
                setPadding(dp(10), dp(6), dp(6), dp(6))
            }

            val titleTv = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                val baseTitle = tab.title.ifBlank { tab.url }
                text = if (tab.isPrivate && !baseTitle.startsWith("🕶")) "🕶 $baseTitle" else baseTitle
                setTextColor(Color.parseColor(if (tab.isPrivate) "#E9D5FF" else "#F5F3FF"))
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
            historyListContainer.addView(emptyLabel(if (q.isEmpty()) "No history yet." else "No matching history."))
            return
        }

        val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
        items.forEach { item ->
            val row = listRowCard {
                historyOverlay.visibility = View.GONE
                navigateActive(item.url)
            }
            val col = listTextCol(item.title, "${item.url}  ·  ${if (item.timestamp > 0) fmt.format(Date(item.timestamp)) else ""}")
            val delBtn = iconActionBtn("✕", "#FCA5A5") {
                HistoryStore.delete(this, item.url)
                renderHistoryList(historySearch.text.toString())
            }
            row.addView(col)
            row.addView(delBtn)
            historyListContainer.addView(row)
        }
    }

    private fun openBookmarksPage() {
        bookmarksSearch.setText("")
        renderBookmarksList("")
        bookmarksOverlay.visibility = View.VISIBLE
    }

    private fun renderBookmarksList(query: String) {
        bookmarksListContainer.removeAllViews()
        val q = query.trim().lowercase()
        val items = BookmarkStore.load(this).filter {
            q.isEmpty() || it.title.lowercase().contains(q) || it.url.lowercase().contains(q)
        }
        if (items.isEmpty()) {
            bookmarksListContainer.addView(emptyLabel("No bookmarks yet. Tap ⋮ → Bookmark Page to save sites."))
            return
        }

        items.forEach { item ->
            val row = listRowCard {
                bookmarksOverlay.visibility = View.GONE
                navigateActive(item.url)
            }
            val sub = if (item.pinned) "📌 Pinned to Home  ·  ${item.url}" else item.url
            val col = listTextCol(item.title, sub)
            val pinBtn = iconActionBtn("📌", if (item.pinned) "#53FC18" else "#A8A2C2") {
                val pinned = BookmarkStore.pinToHome(this, item.title, item.url)
                Toast.makeText(this, if (pinned) "Pinned to Home" else "Unpinned from Home", Toast.LENGTH_SHORT).show()
                renderBookmarksList(bookmarksSearch.text.toString())
                tabs.filter { it.url == SwarmHome.HOME_URL && !it.isPrivate }.forEach { loadHome(it) }
            }
            val delBtn = iconActionBtn("✕", "#FCA5A5") {
                BookmarkStore.delete(this, item.url)
                renderBookmarksList(bookmarksSearch.text.toString())
                tabs.filter { it.url == SwarmHome.HOME_URL && !it.isPrivate }.forEach { loadHome(it) }
            }
            row.addView(col)
            row.addView(pinBtn)
            row.addView(delBtn)
            bookmarksListContainer.addView(row)
        }
    }

    private fun openDownloadsPage() {
        renderDownloadsList()
        downloadsOverlay.visibility = View.VISIBLE
    }

    private fun renderDownloadsList() {
        downloadsListContainer.removeAllViews()
        val items = DownloadStore.load(this)
        if (items.isEmpty()) {
            downloadsListContainer.addView(emptyLabel("No downloads yet."))
            return
        }

        val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())

        items.forEach { item ->
            var statusLabel = "Saved"
            var isDone = false
            try {
                val q = DownloadManager.Query().setFilterById(item.downloadId)
                dm.query(q)?.use { c ->
                    if (c.moveToFirst()) {
                        val st = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                        val soFar = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                        val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                        statusLabel = when (st) {
                            DownloadManager.STATUS_SUCCESSFUL -> {
                                isDone = true
                                "Completed (${formatBytes(total)})"
                            }
                            DownloadManager.STATUS_RUNNING -> {
                                if (total > 0) "Downloading ${(soFar * 100 / total)}%" else "Downloading..."
                            }
                            DownloadManager.STATUS_PENDING -> "Queued..."
                            DownloadManager.STATUS_PAUSED -> "Paused"
                            DownloadManager.STATUS_FAILED -> "Failed"
                            else -> "Saved"
                        }
                    }
                }
            } catch (_: Exception) {}

            val row = listRowCard {
                openDownloadedFile(dm, item)
            }
            val timeStr = if (item.timestamp > 0) fmt.format(Date(item.timestamp)) else ""
            val col = listTextCol(item.fileName, "$statusLabel  ·  $timeStr")

            val shareBtn = iconActionBtn("📤", "#C4B5FD") {
                shareDownloadedFile(dm, item, isDone)
            }
            val delBtn = iconActionBtn("✕", "#FCA5A5") {
                DownloadStore.remove(this, item.downloadId)
                renderDownloadsList()
            }
            row.addView(col)
            row.addView(shareBtn)
            row.addView(delBtn)
            downloadsListContainer.addView(row)
        }
    }

    private fun openDownloadedFile(dm: DownloadManager, item: DownloadEntry) {
        try {
            val uri = dm.getUriForDownloadedFile(item.downloadId)
            if (uri != null) {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, item.mimeType)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(intent)
            } else {
                startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
            }
        } catch (_: Exception) {
            try {
                startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
            } catch (_: Exception) {
                Toast.makeText(this, "Cannot open file", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun shareDownloadedFile(dm: DownloadManager, item: DownloadEntry, isDone: Boolean) {
        try {
            val uri = if (isDone) dm.getUriForDownloadedFile(item.downloadId) else null
            if (uri != null) {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = item.mimeType
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(share, "Share ${item.fileName}"))
            } else {
                Toast.makeText(this, "Wait for download to finish", Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
            Toast.makeText(this, "Unable to share file", Toast.LENGTH_SHORT).show()
        }
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes <= 0) return ""
        return when {
            bytes >= 1024 * 1024 * 1024 -> String.format("%.1f GB", bytes / (1024.0 * 1024 * 1024))
            bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024))
            bytes >= 1024 -> String.format("%.0f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }

    private fun emptyLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Color.parseColor("#A8A2C2"))
        textSize = 14f
        setPadding(dp(12), dp(24), dp(12), dp(24))
        gravity = Gravity.CENTER
    }

    private fun listRowCard(onClick: () -> Unit): LinearLayout = LinearLayout(this).apply {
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
        setOnClickListener { onClick() }
    }

    private fun listTextCol(title: String, subtitle: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        addView(TextView(this@MainActivity).apply {
            text = title
            setTextColor(Color.parseColor("#F5F3FF"))
            textSize = 13.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        addView(TextView(this@MainActivity).apply {
            text = subtitle
            setTextColor(Color.parseColor("#A8A2C2"))
            textSize = 11.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
    }

    private fun iconActionBtn(symbol: String, colorHex: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
            gravity = Gravity.CENTER
            text = symbol
            setTextColor(Color.parseColor(colorHex))
            textSize = 13.5f
            setOnClickListener { onClick() }
        }

    private fun openFindBar() {
        findBar.visibility = View.VISIBLE
        findInput.setText("")
        findCount.text = "0/0"
        findInput.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(findInput, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun closeFindBar() {
        if (findBar.visibility == View.VISIBLE) {
            findBar.visibility = View.GONE
            currentTab()?.webView?.clearMatches()
            hideKeyboard()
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
        val priv = currentTab()?.isPrivate == true
        btnTabs.text = if (priv) "🕶${tabs.size}" else tabs.size.toString()
    }

    private fun showOverflowMenu(anchor: View) {
        val tab = currentTab() ?: return
        val isHttp = tab.url.startsWith("http")
        val isBookmarked = isHttp && BookmarkStore.isBookmarked(this, tab.url)

        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, "↻ Reload")
        popup.menu.add(0, 2, 1, "→ Forward")
        popup.menu.add(0, 11, 2, "🕶 New Private Tab")
        if (closedTabs.isNotEmpty()) {
            popup.menu.add(0, 21, 2, "↩ Reopen Closed Tab")
        }
        popup.menu.add(0, 12, 3, if (isBookmarked) "★ Remove Bookmark" else "☆ Bookmark Page")
        popup.menu.add(0, 13, 4, "📌 Pin to Home")
        popup.menu.add(0, 14, 5, "⭐ Bookmarks")
        popup.menu.add(0, 9, 6, "🕒 History")
        popup.menu.add(0, 15, 7, "⬇ Downloads")
        popup.menu.add(0, 16, 8, "🔍 Find in Page")
        popup.menu.add(0, 17, 9, "📤 Share Page")
        popup.menu.add(0, 18, 10, "📋 Copy URL")
        popup.menu.add(0, 19, 11, if (tab.readerMode) "✓ 📖 Reader Mode" else "📖 Reader Mode")
        popup.menu.add(0, 20, 12, if (backgroundPlayEnabled) "✓ 🎧 Background Play" else "🎧 Background Play")
        popup.menu.add(0, 3, 13, if (tab.desktopMode) "✓ Desktop Site" else "Desktop Site")
        popup.menu.add(0, 4, 14, if (tab.forceDark) "✓ Force Dark Mode" else "🌙 Force Dark Mode")
        popup.menu.add(0, 5, 15, "⚡ Video Speed (${tab.speed}x)")
        popup.menu.add(0, 22, 16, "🔎 Zoom (${tab.zoomPct}%)")
        popup.menu.add(0, 23, 17, "🎨 Theme Studio")
        popup.menu.add(0, 24, 18, if (ThemeStore.isBarAtBottom(this)) "↕ Move Bar to Top" else "↕ Move Bar to Bottom")
        popup.menu.add(0, 25, 19, if (ThemeStore.is7tvEnabled(this)) "✓ 🐸 7TV Emotes" else "🐸 7TV Emotes")
        popup.menu.add(0, 26, 20, if (ThemeStore.isSponsorBlockEnabled(this)) "✓ ⏭ SponsorBlock" else "⏭ SponsorBlock")
        popup.menu.add(0, 27, 21, if (ThemeStore.isCookieDismisserEnabled(this)) "✓ 🍪 Cookie Dismisser" else "🍪 Cookie Dismisser")
        popup.menu.add(0, 28, 22, if (ThemeStore.isStripTrackersEnabled(this)) "✓ 🧹 Clean URL Copy" else "🧹 Clean URL Copy")
        popup.menu.add(0, 8, 23, "🧹 Clear Cache")
        popup.menu.add(0, 10, 24, "🔄 Check for Updates (v${BuildConfig.VERSION_NAME})")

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
                8 -> {
                    tab.webView.clearCache(true)
                    Toast.makeText(this, "Cache cleared", Toast.LENGTH_SHORT).show()
                }
                9 -> openHistoryPage()
                10 -> AutoUpdater.checkForUpdates(this, silent = false)
                11 -> openNewTab(SwarmHome.HOME_URL, activate = true, isPrivate = true)
                12 -> {
                    if (!isHttp) {
                        Toast.makeText(this, "Open a website first", Toast.LENGTH_SHORT).show()
                    } else {
                        val added = BookmarkStore.toggleBookmark(this, tab.title, tab.url)
                        Toast.makeText(this, if (added) "Bookmarked!" else "Bookmark removed", Toast.LENGTH_SHORT).show()
                    }
                }
                13 -> {
                    if (!isHttp) {
                        Toast.makeText(this, "Open a website first", Toast.LENGTH_SHORT).show()
                    } else {
                        val pinned = BookmarkStore.pinToHome(this, tab.title, tab.url)
                        Toast.makeText(this, if (pinned) "Pinned to Home!" else "Unpinned from Home", Toast.LENGTH_SHORT).show()
                        tabs.filter { it.url == SwarmHome.HOME_URL && !it.isPrivate }.forEach { loadHome(it) }
                    }
                }
                14 -> openBookmarksPage()
                15 -> openDownloadsPage()
                16 -> openFindBar()
                17 -> {
                    if (isHttp) {
                        val shareUrl = if (ThemeStore.isStripTrackersEnabled(this)) SwarmScripts.stripTrackingParams(tab.url) else tab.url
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, tab.title)
                            putExtra(Intent.EXTRA_TEXT, shareUrl)
                        }
                        startActivity(Intent.createChooser(share, "Share URL"))
                    }
                }
                18 -> {
                    if (isHttp) {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val copyUrl = if (ThemeStore.isStripTrackersEnabled(this)) SwarmScripts.stripTrackingParams(tab.url) else tab.url
                        cm.setPrimaryClip(ClipData.newPlainText("URL", copyUrl))
                        Toast.makeText(this, if (copyUrl != tab.url) "Clean URL copied!" else "URL copied!", Toast.LENGTH_SHORT).show()
                    }
                }
                19 -> {
                    if (isHttp) {
                        tab.readerMode = !tab.readerMode
                        tab.webView.evaluateJavascript(
                            if (tab.readerMode) readerModeEnableJs else readerModeDisableJs,
                            null
                        )
                    }
                }
                20 -> {
                    backgroundPlayEnabled = !backgroundPlayEnabled
                    tabs.forEach { t ->
                        t.webView.backgroundPlayEnabled = !t.isPrivate && backgroundPlayEnabled
                    }
                    Toast.makeText(
                        this,
                        if (backgroundPlayEnabled) "Background Play ON (disabled in Private tabs)" else "Background Play OFF",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                21 -> reopenLastClosedTab()
                22 -> showZoomPicker(tab)
                23 -> showThemeStudioDialog()
                24 -> {
                    val next = !ThemeStore.isBarAtBottom(this)
                    ThemeStore.setBarAtBottom(this, next)
                    applyBarPosition()
                }
                25 -> {
                    val next = !ThemeStore.is7tvEnabled(this)
                    ThemeStore.set7tvEnabled(this, next)
                    Toast.makeText(this, if (next) "7TV Emotes ON" else "7TV Emotes OFF", Toast.LENGTH_SHORT).show()
                }
                26 -> {
                    val next = !ThemeStore.isSponsorBlockEnabled(this)
                    ThemeStore.setSponsorBlockEnabled(this, next)
                    Toast.makeText(this, if (next) "SponsorBlock ON" else "SponsorBlock OFF", Toast.LENGTH_SHORT).show()
                }
                27 -> {
                    val next = !ThemeStore.isCookieDismisserEnabled(this)
                    ThemeStore.setCookieDismisserEnabled(this, next)
                    Toast.makeText(this, if (next) "Cookie Dismisser ON" else "Cookie Dismisser OFF", Toast.LENGTH_SHORT).show()
                }
                28 -> {
                    val next = !ThemeStore.isStripTrackersEnabled(this)
                    ThemeStore.setStripTrackersEnabled(this, next)
                    Toast.makeText(this, if (next) "Clean URL stripping ON" else "Clean URL stripping OFF", Toast.LENGTH_SHORT).show()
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

    private fun reopenLastClosedTab() {
        val last = if (closedTabs.isNotEmpty()) closedTabs.removeLast() else return
        openNewTab(last.url, activate = true, isPrivate = last.isPrivate)
    }

    private fun showUndoClosedTabBar(title: String) {
        undoToastView?.let { webViewHost.removeView(it) }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(9), dp(10), dp(9))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6161126"))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), ThemeStore.parseColor(ThemeStore.load(this@MainActivity).accent, "#9146ff"))
            }
        }
        val label = TextView(this).apply {
            text = "Closed: ${title.take(20)}"
            setTextColor(Color.WHITE)
            textSize = 13f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val undoBtn = TextView(this).apply {
            text = "UNDO"
            setTextColor(ThemeStore.parseColor(ThemeStore.load(this@MainActivity).accent2, "#53fc18"))
            textSize = 13f
            setPadding(dp(12), dp(4), dp(6), dp(4))
            setOnClickListener {
                webViewHost.removeView(bar)
                undoToastView = null
                reopenLastClosedTab()
            }
        }
        bar.addView(label)
        bar.addView(undoBtn)
        val lp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        ).apply {
            setMargins(dp(14), 0, dp(14), dp(14))
        }
        undoToastView = bar
        webViewHost.addView(bar, lp)
        bar.postDelayed({
            if (undoToastView === bar) {
                webViewHost.removeView(bar)
                undoToastView = null
            }
        }, 4200L)
    }

    private fun applyBarPosition() {
        val atBottom = ThemeStore.isBarAtBottom(this)
        browserShell.removeView(bottomBar)
        browserShell.removeView(progressBar)
        if (atBottom) {
            browserShell.addView(progressBar, browserShell.childCount)
            browserShell.addView(bottomBar, browserShell.childCount)
        } else {
            browserShell.addView(bottomBar, 0)
            browserShell.addView(progressBar, 1)
        }
    }

    private fun applyActiveTheme(reloadHome: Boolean) {
        val theme = ThemeStore.load(this)
        val barColor = ThemeStore.parseColor(theme.bar, "#100d1d")
        val bgColor = ThemeStore.parseColor(theme.bg, "#07060d")
        val textColor = ThemeStore.parseColor(theme.text, "#f3f4f6")
        val accentColor = ThemeStore.parseColor(theme.accent, "#9146ff")
        val accent2Color = ThemeStore.parseColor(theme.accent2, "#53fc18")

        bottomBar.setBackgroundColor(barColor)
        webViewHost.setBackgroundColor(bgColor)
        findViewById<View>(R.id.rootContainer)?.setBackgroundColor(bgColor)
        urlInput.setTextColor(textColor)
        btnBack.setTextColor(textColor)
        btnMenu.setTextColor(textColor)
        btnTabs.setTextColor(textColor)
        progressBar.progressTintList = android.content.res.ColorStateList.valueOf(accent2Color)
        window.statusBarColor = barColor
        window.navigationBarColor = barColor
        findBar.setBackgroundColor(barColor)

        val pill = GradientDrawable().apply {
            setColor(Color.argb(38, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)))
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), Color.argb(120, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)))
        }
        urlInput.background = pill

        if (reloadHome) {
            tabs.filter { it.url == SwarmHome.HOME_URL && !it.isPrivate }.forEach { loadHome(it) }
        }
    }

    private fun showZoomPicker(tab: BrowserTab) {
        val levels = arrayOf("75%", "90%", "100% (Reset)", "115%", "125%", "150%", "175%")
        val vals = intArrayOf(75, 90, 100, 115, 125, 150, 175)
        AlertDialog.Builder(this)
            .setTitle("Page Zoom (${tab.zoomPct}%)")
            .setItems(levels) { _, which ->
                tab.zoomPct = vals[which]
                tab.webView.settings.textZoom = tab.zoomPct
                Toast.makeText(this, "Zoom set to ${tab.zoomPct}%", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showThemeStudioDialog() {
        var draft = ThemeStore.load(this)
        val palette = listOf("#9146ff", "#53fc18", "#ff5a1f", "#38bdf8", "#ef4444", "#f59e0b", "#10b981", "#ec4899", "#100d1d", "#07060d", "#000000", "#f3f4f6")

        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        scroll.addView(root)

        // CS2-style live preview card
        val previewBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(12))
        }
        val prevTopBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        val prevDot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(8) }
        }
        val prevAddr = TextView(this).apply {
            text = "swarm://home"
            textSize = 11f
            setPadding(dp(8), dp(3), dp(8), dp(3))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val prevShield = TextView(this).apply {
            text = "🛡 ON"
            textSize = 10f
            setPadding(dp(8), dp(3), dp(8), dp(3))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(6) }
        }
        prevTopBar.addView(prevDot)
        prevTopBar.addView(prevAddr)
        prevTopBar.addView(prevShield)
        val prevBody = TextView(this).apply {
            text = "LIVE PREVIEW · Go Agane"
            gravity = Gravity.CENTER
            textSize = 13f
            setPadding(dp(8), dp(18), dp(8), dp(18))
        }
        previewBox.addView(prevTopBar)
        previewBox.addView(prevBody)
        root.addView(previewBox, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

        val urlField = EditText(this).apply {
            hint = "Image / GIF URL (optional)"
            setText(draft.bgUrl)
            textSize = 13f
            singleLine = true
        }

        val dimLabel = TextView(this).apply { textSize = 12f }
        val blurLabel = TextView(this).apply { textSize = 12f }
        val swatches = mutableMapOf<String, View>()

        fun updatePreview() {
            val accent = ThemeStore.parseColor(draft.accent, "#9146ff")
            val accent2 = ThemeStore.parseColor(draft.accent2, "#53fc18")
            val bar = ThemeStore.parseColor(draft.bar, "#100d1d")
            val bg = ThemeStore.parseColor(draft.bg, "#07060d")
            val txt = ThemeStore.parseColor(draft.text, "#f3f4f6")
            previewBox.background = GradientDrawable().apply {
                setColor(bg)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), accent)
            }
            prevTopBar.background = GradientDrawable().apply {
                setColor(bar)
                cornerRadius = dp(8).toFloat()
            }
            prevDot.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(accent2) }
            prevAddr.setTextColor(txt)
            prevAddr.background = GradientDrawable().apply {
                setColor(Color.argb(45, Color.red(accent), Color.green(accent), Color.blue(accent)))
                cornerRadius = dp(6).toFloat()
            }
            prevShield.setTextColor(accent2)
            prevShield.background = GradientDrawable().apply {
                setColor(Color.argb(38, Color.red(accent2), Color.green(accent2), Color.blue(accent2)))
                cornerRadius = dp(6).toFloat()
            }
            prevBody.setTextColor(txt)
            val bgStatus = when {
                draft.bgUrl.isNotBlank() -> " · URL BG"
                ThemeStore.hasCustomBg(this@MainActivity) -> " · GIF/IMG BG"
                else -> ""
            }
            prevBody.text = "LIVE PREVIEW · ${draft.preset.uppercase()}$bgStatus"
            dimLabel.text = "Dim overlay: ${draft.bgOpacity}%"
            blurLabel.text = "Background blur: ${draft.bgBlur}px"
            swatches["accent"]?.setBackgroundColor(accent)
            swatches["accent2"]?.setBackgroundColor(accent2)
            swatches["bar"]?.setBackgroundColor(bar)
            swatches["bg"]?.setBackgroundColor(bg)
            swatches["text"]?.setBackgroundColor(txt)
        }
        themePreviewRefresh = { updatePreview() }

        // Preset row
        val presetScroll = HorizontalScrollView(this)
        val presetRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        presetScroll.addView(presetRow)
        for ((name, pTheme) in ThemeStore.PRESETS) {
            val btn = TextView(this).apply {
                text = name
                textSize = 12f
                setTextColor(Color.WHITE)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                background = GradientDrawable().apply {
                    setColor(ThemeStore.parseColor(pTheme.accent, "#9146ff"))
                    cornerRadius = dp(12).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) }
                setOnClickListener {
                    draft = draft.copy(
                        preset = pTheme.preset,
                        accent = pTheme.accent,
                        accent2 = pTheme.accent2,
                        bar = pTheme.bar,
                        bg = pTheme.bg,
                        text = pTheme.text
                    )
                    updatePreview()
                }
            }
            presetRow.addView(btn)
        }
        root.addView(presetScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        // Color picker rows
        fun addColorRow(key: String, labelText: String, getVal: () -> String, setVal: (String) -> Unit) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), 0, dp(4))
            }
            val swatch = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(10) }
                setBackgroundColor(ThemeStore.parseColor(getVal(), "#9146ff"))
            }
            swatches[key] = swatch
            val lbl = TextView(this).apply {
                text = labelText
                textSize = 13f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val pickBtn = TextView(this).apply {
                text = "Pick"
                textSize = 12f
                setPadding(dp(10), dp(4), dp(10), dp(4))
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply { setColor(Color.parseColor("#2A2242")); cornerRadius = dp(8).toFloat() }
                setOnClickListener {
                    val items = palette.toTypedArray()
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Pick $labelText Color")
                        .setItems(items) { _, idx ->
                            setVal(items[idx])
                            draft = draft.copy(preset = "custom")
                            updatePreview()
                        }
                        .setNeutralButton("Custom Hex") { _, _ ->
                            val input = EditText(this@MainActivity).apply { setText(getVal()); singleLine = true }
                            AlertDialog.Builder(this@MainActivity)
                                .setTitle("Hex (#RRGGBB)")
                                .setView(input)
                                .setPositiveButton("Set") { _, _ ->
                                    setVal(ThemeStore.safeHex(input.text.toString(), getVal()))
                                    draft = draft.copy(preset = "custom")
                                    updatePreview()
                                }
                                .setNegativeButton("Cancel", null)
                                .show()
                        }
                        .show()
                }
            }
            row.addView(swatch)
            row.addView(lbl)
            row.addView(pickBtn)
            root.addView(row)
        }
        addColorRow("accent", "Accent", { draft.accent }, { draft = draft.copy(accent = it) })
        addColorRow("accent2", "Secondary Accent", { draft.accent2 }, { draft = draft.copy(accent2 = it) })
        addColorRow("bar", "Toolbar", { draft.bar }, { draft = draft.copy(bar = it) })
        addColorRow("bg", "Background", { draft.bg }, { draft = draft.copy(bg = it) })
        addColorRow("text", "Text", { draft.text }, { draft = draft.copy(text = it) })

        // Gallery GIF/Image buttons
        val bgBtnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(6))
        }
        val pickGifBtn = TextView(this).apply {
            text = "🖼 Pick GIF / Image"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply { setColor(Color.parseColor("#9146ff")); cornerRadius = dp(10).toFloat() }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
            setOnClickListener { bgPickerLauncher.launch("image/*") }
        }
        val clearBgBtn = TextView(this).apply {
            text = "Clear BG"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#FCA5A5"))
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply { setColor(Color.parseColor("#2A1B24")); cornerRadius = dp(10).toFloat() }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            setOnClickListener {
                ThemeStore.clearBg(this@MainActivity)
                draft = draft.copy(bgUrl = "")
                urlField.setText("")
                applyActiveTheme(reloadHome = true)
                updatePreview()
            }
        }
        bgBtnRow.addView(pickGifBtn)
        bgBtnRow.addView(clearBgBtn)
        root.addView(bgBtnRow)
        root.addView(urlField)

        // Dim & Blur sliders
        root.addView(dimLabel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        val dimSeek = SeekBar(this).apply {
            max = 90
            progress = draft.bgOpacity.coerceIn(0, 90)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) { draft = draft.copy(bgOpacity = p); updatePreview() }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        root.addView(dimSeek)

        root.addView(blurLabel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        val blurSeek = SeekBar(this).apply {
            max = 20
            progress = draft.bgBlur.coerceIn(0, 20)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) { draft = draft.copy(bgBlur = p); updatePreview() }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        root.addView(blurSeek)

        updatePreview()

        AlertDialog.Builder(this)
            .setTitle("🎨 Custom Theme Studio")
            .setView(scroll)
            .setPositiveButton("Apply") { _, _ ->
                draft = draft.copy(bgUrl = urlField.text.toString().trim())
                ThemeStore.save(this, draft)
                applyActiveTheme(reloadHome = true)
                themePreviewRefresh = null
                Toast.makeText(this, "Theme applied!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel") { _, _ -> themePreviewRefresh = null }
            .setOnDismissListener { themePreviewRefresh = null }
            .show()
    }

}
