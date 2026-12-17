package com.swarm.browser

import android.content.Context
import android.net.Uri
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

object AdblockEngine {
    @Volatile
    var enabled: Boolean = true

    private val blockedCount = AtomicLong(0)
    private val initialized = AtomicBoolean(false)

    @Volatile
    private var dynamicHosts: Set<String> = emptySet()

    fun count(): Long = blockedCount.get()

    fun ruleCount(): Int = coreAdHosts.size + dynamicHosts.size

    fun incrementBlocked() {
        blockedCount.incrementAndGet()
    }

    // Never block core auth, captchas, or main video CDNs
    private val allowlistHosts = hashSetOf(
        "accounts.google.com",
        "challenges.cloudflare.com",
        "hcaptcha.com",
        "recaptcha.net",
        "arkoselabs.com",
        "googlevideo.com",
        "ytimg.com",
        "ggpht.com",
        "github.com",
        "githubusercontent.com",
        "twitch.tv",
        "ttvnw.net",
        "jtvnw.net",
        "kick.com"
    )

    // Built-in instant blocklist covering Google/YouTube, programmatic, mobile, streaming, anime & adult ad/popunder networks
    private val coreAdHosts = hashSetOf(
        // Google / YouTube Ads & Trackers
        "doubleclick.net", "googleadservices.com", "googlesyndication.com",
        "adservice.google.com", "pagead2.googlesyndication.com", "tpc.googlesyndication.com",
        "adclick.g.doubleclick.net", "googleads.g.doubleclick.net", "static.doubleclick.net",
        "pubads.g.doubleclick.net", "securepubads.g.doubleclick.net", "cm.g.doubleclick.net",
        "stats.g.doubleclick.net", "mediavisor.doubleclick.net", "s0.2mdn.net", "2mdn.net",
        "imasdk.googleapis.com", "ads.youtube.com", "google-analytics.com",
        "ssl.google-analytics.com", "www.google-analytics.com", "googletagmanager.com",
        "googletagservices.com", "fundingchoicesmessages.google.com", "adtrafficquality.google",
        // Major Programmatic & Mobile Ad Networks
        "amazon-adsystem.com", "aax.amazon-adsystem.com", "c.amazon-adsystem.com",
        "adnxs.com", "ib.adnxs.com", "adsrvr.org", "criteo.com", "criteo.net",
        "outbrain.com", "widgets.outbrain.com", "taboola.com", "cdn.taboola.com",
        "scorecardresearch.com", "quantserve.com", "zedo.com", "rubiconproject.com",
        "pubmatic.com", "openx.net", "casalemedia.com", "moatads.com", "advertising.com",
        "adform.net", "smartadserver.com", "yieldmo.com", "33across.com", "sharethrough.com",
        "triplelift.com", "teads.tv", "indexww.com", "lijit.com", "sovrn.com", "gumgum.com",
        "media.net", "contextual.media.net", "bidswitch.net", "spotxchange.com", "spotx.tv",
        "adsafeprotected.com", "doubleverify.com", "iasds01.com", "krxd.net", "bluekai.com",
        "demdex.net", "omtrdc.net", "rlcdn.com", "tapad.com", "turn.com", "mathtag.com",
        "adroll.com", "perfectaudience.com", "buysellads.com", "carbonads.net", "srv.carbonads.net",
        "flashtalking.com", "serving-sys.com", "sizmek.com", "innovid.com", "springserve.com",
        "aniview.com", "connatix.com", "primis.tech", "vidoomy.com", "unruly.co",
        "adcolony.com", "applovin.com", "unityads.unity3d.com", "vungle.com", "chartboost.com",
        "inmobi.com", "ironsrc.com", "supersonicads.com", "fyber.com", "smaato.net",
        "mopub.com", "startappservice.com", "tapjoy.com", "admob.com",
        // Adult / Streaming / Anime / Popunder / Click-Hijack Ad Networks
        "popads.net", "popcash.net", "propellerads.com", "propellerclick.com",
        "monetag.com", "alwingulla.com", "dolohen.com", "glizauvo.net", "rtmark.net",
        "adsterra.com", "highcpmgate.com", "highrevenuegate.com", "profitablegate.com",
        "effectivegatecpm.com", "topcreativeformat.com", "highperformanceformat.com",
        "revenuecpmgate.com", "wayfarerorthodox.com", "wpadmngr.com",
        "hilltopads.net", "hilltopads.com", "clickadu.com", "clickaine.com",
        "exoclick.com", "exosrv.com", "realsrv.com", "magsrv.com", "pemsrv.com",
        "syndication.realsrv.com", "syndication.exoclick.com", "syndication.exosrv.com",
        "juicyads.com", "jads.co", "trafficjunky.net", "trafficjunky.com",
        "trafficstars.com", "tsyndicate.com", "trafficfactory.biz",
        "ero-advertising.com", "adxpansion.com", "plugrush.com", "adtng.com",
        "doublepimp.com", "crakrevenue.com", "stripst.com", "mnaspm.com", "rmhfrtnd.com",
        "xlirdr.com", "bidgear.com", "adspyglass.com", "asacdn.com", "irtyc.com",
        "bbrdbr.com", "twinrdsrv.com", "twinrdengine.com", "trwl1.com", "trackwilltrk.com",
        "adcash.com", "acscdn.com", "acint.net", "galaksion.com", "evadav.com",
        "pushhouse.com", "richpush.co", "onclkds.com", "onclickalgo.com", "onclickmax.com",
        "onclickperformance.com", "adskeeper.com", "adskeeper.co.uk", "mgid.com",
        "revcontent.com", "zergnet.com", "content.ad", "a-ads.com", "coinzilla.com",
        "bitmedia.io", "admaven.com", "pushame.com", "notix.io", "izooto.com",
        "subscribers.com", "gravitec.net", "zeroredirect1.com", "zeroredirect2.com",
        "bongacams.org", "bngpt.com", "bngprm.com", "chaturbate.eu", "doppiocdn.net",
        "tsyndicate.net", "adnium.com", "adxpansion.net", "traffichunt.com", "trafficforce.com",
        "adxxx.com", "adxxx.org", "ero-ads.com", "prpops.com", "popunder.net",
        // Social / Telemetry / Analytics Trackers
        "hotjar.com", "static.hotjar.com", "clarity.ms", "branch.io", "adjust.com",
        "appsflyer.com", "mixpanel.com", "segment.io", "api.segment.io", "amplitude.com",
        "bat.bing.com", "ads.twitter.com", "analytics.twitter.com", "ads-api.twitter.com",
        "pixel.facebook.com", "an.facebook.com", "connect.facebook.net",
        "ads.tiktok.com", "analytics.tiktok.com", "ads.reddit.com", "events.redditmedia.com",
        "spade.twitch.tv", "countess.twitch.tv", "ads.linkedin.com", "px.ads.linkedin.com",
        "snap.licdn.com", "tr.snapchat.com", "sc-static.net", "ct.pinterest.com",
        "fullstory.com", "mouseflow.com", "crazyegg.com", "luckyorange.com", "newrelic.com",
        "bam.nr-data.net", "sentry.io", "browser-intake-datadoghq.com"
    )

    private val urlSubstrings = arrayOf(
        "youtube.com/api/stats/ads",
        "youtube.com/pagead/",
        "youtube.com/ptracking",
        "youtube.com/get_midroll_info",
        "youtube.com/youtubei/v1/log_event",
        "/pagead/adview",
        "/pagead/interaction",
        "/pagead/js/adsbygoogle",
        "googlesyndication.com/pagead",
        "doubleclick.net/pagead",
        "doubleclick.net/gampad",
        "/adserver/",
        "/adservice/",
        "/ad-provider",
        "/adprovider",
        "/popunder",
        "/pop.js",
        "/pops.js",
        "/vast.xml",
        "/vpaid",
        "/exo/",
        "prebid.js",
        "ad_break",
        "adunit=",
        "adsense",
        "show_ads.js",
        "spot_id=",
        "zoneid=",
        "idzone=",
        "ban_id=",
        "click_id=",
        "syndication.realsrv",
        "syndication.exosrv",
        "syndication.exoclick",
        "/banners/ad",
        "/ads/banner",
        "/ads/pop",
        "/ads/vast"
    )

    private val adSubdomainPrefixes = arrayOf(
        "ads.", "ad.", "ad1.", "ad2.", "ad3.", "adserver.", "adservice.",
        "adsystem.", "adtrack.", "tracker.", "pixel.", "telemetry.",
        "analytics.", "pop.", "pops.", "popunder.", "clk.", "click.",
        "trk.", "banners.", "syndication.", "creative."
    )

    fun init(context: Context) {
        if (!initialized.compareAndSet(false, true)) return
        val appCtx = context.applicationContext
        Thread {
            val loaded = HashSet<String>(131072)
            // 1. Load massive bundled community blocklist from APK assets
            try {
                appCtx.assets.open("adblock_hosts.txt").use { stream ->
                    BufferedReader(InputStreamReader(stream)).useLines { lines ->
                        lines.forEach { raw ->
                            val d = raw.trim().lowercase()
                            if (d.isNotEmpty() && !d.startsWith("#")) {
                                loaded.add(d)
                            }
                        }
                    }
                }
            } catch (_: Exception) {}

            // 2. Merge cached live-updated list if present
            val liveFile = File(appCtx.filesDir, "adblock_hosts_live.txt")
            if (liveFile.exists()) {
                try {
                    liveFile.bufferedReader().useLines { lines ->
                        lines.forEach { raw ->
                            val d = raw.trim().lowercase()
                            if (d.isNotEmpty() && !d.startsWith("#")) {
                                loaded.add(d)
                            }
                        }
                    }
                } catch (_: Exception) {}
            }

            if (loaded.isNotEmpty()) {
                dynamicHosts = loaded
            }

            // 3. Refresh live community lists once every 3 days in background
            val threeDaysMs = 3L * 24L * 60L * 60L * 1000L
            if (!liveFile.exists() || (System.currentTimeMillis() - liveFile.lastModified() > threeDaysMs)) {
                refreshLiveLists(liveFile)
            }
        }.start()
    }

    private fun refreshLiveLists(targetFile: File) {
        val sources = listOf(
            "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/domains/light.txt",
            "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=plain&showintro=0&mimetype=plaintext"
        )
        val fresh = HashSet<String>(131072)
        fresh.addAll(dynamicHosts)
        var fetchedAny = false
        for (src in sources) {
            try {
                val conn = (URL(src).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 15000
                    setRequestProperty("User-Agent", "Swarm-Android/${BuildConfig.VERSION_NAME}")
                }
                if (conn.responseCode == 200) {
                    conn.inputStream.bufferedReader().useLines { lines ->
                        lines.forEach { raw ->
                            val l = raw.trim().lowercase()
                            if (l.isNotEmpty() && !l.startsWith("#") && !l.startsWith("!")) {
                                val d = l.substringBefore("#").trim().split(Regex("\\s+")).lastOrNull() ?: ""
                                if (d.contains(".") && !d.contains("/") && d != "localhost") {
                                    fresh.add(d)
                                }
                            }
                        }
                    }
                    fetchedAny = true
                }
                conn.disconnect()
            } catch (_: Exception) {}
        }
        if (fetchedAny && fresh.isNotEmpty()) {
            dynamicHosts = fresh
            try {
                targetFile.bufferedWriter().use { w ->
                    for (d in fresh) {
                        w.write(d)
                        w.newLine()
                    }
                }
            } catch (_: Exception) {}
        }
    }

    fun shouldBlock(url: String, isMainFrame: Boolean = false): Boolean {
        if (!enabled) return false
        val lower = url.lowercase()
        if (lower.startsWith("data:") || lower.startsWith("blob:") ||
            lower.startsWith("about:") || lower.startsWith("https://swarm.local")
        ) {
            return false
        }
        val host = try {
            Uri.parse(lower).host ?: return false
        } catch (_: Exception) {
            return false
        }

        if (isAllowlisted(host)) {
            return false
        }

        if (matchesHostSet(host)) {
            blockedCount.incrementAndGet()
            return true
        }

        if (!isMainFrame) {
            for (prefix in adSubdomainPrefixes) {
                if (host.startsWith(prefix)) {
                    blockedCount.incrementAndGet()
                    return true
                }
            }
        }

        for (sub in urlSubstrings) {
            if (lower.contains(sub)) {
                blockedCount.incrementAndGet()
                return true
            }
        }
        return false
    }

    private fun isAllowlisted(host: String): Boolean {
        if (allowlistHosts.contains(host)) return true
        var idx = host.indexOf('.')
        while (idx != -1 && idx + 1 < host.length) {
            val parent = host.substring(idx + 1)
            if (allowlistHosts.contains(parent)) return true
            idx = host.indexOf('.', idx + 1)
        }
        return false
    }

    private fun matchesHostSet(host: String): Boolean {
        val dyn = dynamicHosts
        if (coreAdHosts.contains(host) || dyn.contains(host)) return true
        var idx = host.indexOf('.')
        while (idx != -1 && idx + 1 < host.length) {
            val parent = host.substring(idx + 1)
            if (coreAdHosts.contains(parent) || dyn.contains(parent)) return true
            idx = host.indexOf('.', idx + 1)
        }
        return false
    }

    // Universal cosmetic ad-hider + invisible click-overlay killer + popup blocker + YouTube ad-skipper
    const val COSMETIC_AND_YT_SCRIPT = """
        (function() {
          const css = `
            ytm-promoted-sparkles-web-renderer,
            ytm-promoted-video-renderer,
            ytm-companion-ad-renderer,
            ytm-ad-slot-renderer,
            ad-slot-renderer,
            ytd-ad-slot-renderer,
            ytd-promoted-sparkles-web-renderer,
            ytd-in-feed-ad-layout-renderer,
            ytd-banner-promo-renderer,
            .ad-showing .video-ads,
            .ytp-ad-overlay-container,
            .ytp-ad-message-container,
            .ytp-ad-module,
            ins.adsbygoogle,
            [id^="google_ads_iframe"],
            [id^="div-gpt-ad"],
            [class*="ad-banner"],
            [class*="ad_banner"],
            [class*="ad-container"],
            [class*="ad-wrapper"],
            [class*="ad-spot"],
            [class*="ad_spot"],
            [class*="ad-slot"],
            [class*="adSlot"],
            [class*="adsbox"],
            [class*="sponsored-ad"],
            [class*="exo-native"],
            [id*="exo-native"],
            [class*="tj-ad"],
            [data-ad-slot],
            [data-zone],
            [data-exoclick],
            iframe[src*="doubleclick"],
            iframe[src*="googlesyndication"],
            iframe[src*="adnxs"],
            iframe[src*="adsterra"],
            iframe[src*="exoclick"],
            iframe[src*="exosrv"],
            iframe[src*="realsrv"],
            iframe[src*="magsrv"],
            iframe[src*="pemsrv"],
            iframe[src*="tsyndicate"],
            iframe[src*="trafficjunky"],
            iframe[src*="juicyads"],
            iframe[src*="popads"],
            iframe[src*="mgid"],
            iframe[src*="taboola"],
            iframe[src*="outbrain"],
            iframe[src*="chaturbate"],
            iframe[src*="stripchat"],
            iframe[src*="livejasmin"],
            iframe[src*="bongacams"],
            iframe[src*="ads"],
            iframe[src*="banner"],
            div[id*="taboola"],
            div[id*="outbrain"],
            div[class*="outbrain"],
            div[class*="taboola"],
            a[href*="syndication."],
            a[href*="exoclick."],
            a[href*="trafficjunky."],
            a[href*="juicyads."],
            a[href*="tsyndicate."],
            a[href*="magsrv."],
            a[href*="realsrv."],
            a[href*="crakrevenue."],
            a[href*="highrevenuegate."],
            a[href*="highcpmgate."],
            a[href*="profitablegate."] {
              display: none !important;
              visibility: hidden !important;
              height: 0 !important;
              max-height: 0 !important;
              min-height: 0 !important;
              pointer-events: none !important;
            }
          `;

          const injectStyle = () => {
            const root = document.head || document.documentElement;
            if (!root) return false;
            if (!document.getElementById('__swarmAdCss')) {
              const s = document.createElement('style');
              s.id = '__swarmAdCss';
              s.textContent = css;
              root.appendChild(s);
            }
            return true;
          };

          // Neutralize invisible full-screen click-hijack overlays (common on streaming & adult sites)
          const killOverlays = () => {
            try {
              const vw = window.innerWidth || 360;
              const vh = window.innerHeight || 640;
              document.querySelectorAll('a, div, iframe').forEach(el => {
                if (el.id === '__swarmAdCss') return;
                const st = window.getComputedStyle(el);
                if (!st) return;
                const pos = st.position;
                if (pos !== 'fixed' && pos !== 'absolute') return;
                const z = parseInt(st.zIndex, 10);
                if (isNaN(z) || z < 999) return;
                const r = el.getBoundingClientRect();
                const isHuge = r.width >= vw * 0.65 && r.height >= vh * 0.45;
                const isTransparent =
                  parseFloat(st.opacity) < 0.08 ||
                  st.backgroundColor === 'rgba(0, 0, 0, 0)' ||
                  st.backgroundColor === 'transparent';
                const tag = el.tagName;
                if (isHuge && isTransparent && (tag === 'A' || (tag === 'DIV' && el.children.length === 0))) {
                  el.style.setProperty('display', 'none', 'important');
                  el.style.setProperty('pointer-events', 'none', 'important');
                }
              });
            } catch (_) {}
          };

          const cleanDom = () => {
            injectStyle();
            document.querySelectorAll(
              'ins.adsbygoogle, ytm-ad-slot-renderer, ad-slot-renderer, ytm-promoted-sparkles-web-renderer, ytm-promoted-video-renderer'
            ).forEach(el => {
              try { el.remove(); } catch (_) {}
            });
            killOverlays();
          };

          cleanDom();

          if (!window.__swarmMobileHooksInstalled) {
            window.__swarmMobileHooksInstalled = true;

            // Block scripted popunders / ad window.open calls
            const origOpen = window.open;
            window.open = function(u) {
              try {
                if (!u || typeof u !== 'string') return null;
                const targetHost = new URL(u, location.href).hostname.toLowerCase();
                const curHost = location.hostname.toLowerCase();
                if (targetHost !== curHost && !targetHost.endsWith('.' + curHost)) {
                  return null;
                }
              } catch (_) {
                return null;
              }
              return origOpen ? origOpen.apply(this, arguments) : null;
            };

            // Block dynamic off-domain <a target="_blank">.click() popunder scripts
            const origAClick = HTMLAnchorElement.prototype.click;
            HTMLAnchorElement.prototype.click = function() {
              try {
                if (this.target === '_blank' && this.href) {
                  const targetHost = new URL(this.href, location.href).hostname.toLowerCase();
                  const curHost = location.hostname.toLowerCase();
                  if (targetHost !== curHost && !targetHost.endsWith('.' + curHost)) {
                    return;
                  }
                }
              } catch (_) {}
              return origAClick.apply(this, arguments);
            };

            if (document.documentElement) {
              const mo = new MutationObserver(cleanDom);
              try { mo.observe(document.documentElement, { childList: true, subtree: true }); } catch (_) {}
            }
            setInterval(cleanDom, 1500);

            if (location.hostname.includes('youtube.com')) {
              setInterval(() => {
                const skip = document.querySelector('.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button, button[class*="skip"]');
                if (skip) { try { skip.click(); } catch (_) {} }
                const adPlayer = document.querySelector('.ad-showing video, .ad-interrupting video');
                if (adPlayer) {
                  try {
                    adPlayer.muted = true;
                    if (isFinite(adPlayer.duration) && adPlayer.duration > 0) {
                      adPlayer.currentTime = adPlayer.duration;
                    } else {
                      adPlayer.playbackRate = 16;
                    }
                  } catch (_) {}
                }
              }, 250);
            }
          }
        })();
    """
}
