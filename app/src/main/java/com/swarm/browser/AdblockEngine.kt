package com.swarm.browser

import android.net.Uri
import java.util.concurrent.atomic.AtomicLong

object AdblockEngine {
    @Volatile
    var enabled: Boolean = true

    private val blockedCount = AtomicLong(0)

    fun count(): Long = blockedCount.get()

    private val adHosts = hashSetOf(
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
        // Popup / Redirect / Streaming / Anime Site Ad Networks
        "popads.net", "popcash.net", "propellerads.com", "propellerclick.com",
        "monetag.com", "alwingulla.com", "dolohen.com", "glizauvo.net",
        "adsterra.com", "highcpmgate.com", "highrevenuegate.com", "profitablegate.com",
        "effectivegatecpm.com", "topcreativeformat.com", "highperformanceformat.com",
        "revenuecpmgate.com", "pl1.highrevenuegate.com", "wayfarerorthodox.com",
        "hilltopads.net", "hilltopads.com", "clickadu.com", "clickaine.com",
        "exoclick.com", "exosrv.com", "realsrv.com", "syndication.realsrv.com",
        "juicyads.com", "trafficjunky.net", "trafficstars.com", "trafficfactory.biz",
        "adcash.com", "acscdn.com", "acint.net", "galaksion.com", "evadav.com",
        "pushhouse.com", "richpush.co", "onclkds.com", "onclickalgo.com", "onclickmax.com",
        "onclickperformance.com", "adskeeper.com", "adskeeper.co.uk", "mgid.com",
        "revcontent.com", "zergnet.com", "content.ad", "a-ads.com", "coinzilla.com",
        "bitmedia.io", "admaven.com", "d1v9u0bgi1uimx.cloudfront.net", "pushame.com",
        "notix.io", "izooto.com", "subscribers.com", "gravitec.net",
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
        "/popunder",
        "/vast.xml",
        "/vpaid",
        "prebid.js",
        "ad_break",
        "adunit=",
        "adsense",
        "show_ads.js"
    )

    fun shouldBlock(url: String): Boolean {
        if (!enabled) return false
        val lower = url.lowercase()
        if (lower.startsWith("data:") || lower.startsWith("blob:") || lower.startsWith("about:")) {
            return false
        }
        val host = try {
            Uri.parse(lower).host ?: return false
        } catch (_: Exception) {
            return false
        }

        // Never break auth/login/captcha hosts
        if (host.contains("accounts.google.") || host.contains("challenges.cloudflare.") ||
            host.contains("hcaptcha.") || host.contains("recaptcha.") || host.contains("arkoselabs.")
        ) {
            return false
        }

        if (matchesHost(host)) {
            blockedCount.incrementAndGet()
            return true
        }

        // Block obvious ad subdomains (ads.*, adserver.*, adtrack.*, pop.*)
        if (host.startsWith("ads.") || host.startsWith("ad.") || host.startsWith("adserver.") ||
            host.startsWith("adservice.") || host.startsWith("tracker.") || host.startsWith("pixel.") ||
            host.startsWith("telemetry.") || host.startsWith("analytics.")
        ) {
            blockedCount.incrementAndGet()
            return true
        }

        for (sub in urlSubstrings) {
            if (lower.contains(sub)) {
                blockedCount.incrementAndGet()
                return true
            }
        }
        return false
    }

    private fun matchesHost(host: String): Boolean {
        if (adHosts.contains(host)) return true
        var idx = host.indexOf('.')
        while (idx != -1 && idx + 1 < host.length) {
            val parent = host.substring(idx + 1)
            if (adHosts.contains(parent)) return true
            idx = host.indexOf('.', idx + 1)
        }
        return false
    }

    // Aggressive cosmetic ad-hider + popup blocker + YouTube mobile ad-skipper
    const val COSMETIC_AND_YT_SCRIPT = """
        (function() {
          if (window.__swarmMobileInjected) return;
          window.__swarmMobileInjected = true;

          // Block ad popups opened by scripts on streaming/anime sites
          const origOpen = window.open;
          window.open = function(u) {
            try {
              if (!u || typeof u !== 'string') return null;
              const l = u.toLowerCase();
              if (l.includes('pop') || l.includes('ad') || l.includes('click') || l.includes('track') || l.includes('redirect')) {
                return null;
              }
            } catch (_) {}
            return origOpen ? origOpen.apply(this, arguments) : null;
          };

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
            [class*="adsbox"],
            [class*="sponsored-ad"],
            iframe[src*="doubleclick"],
            iframe[src*="googlesyndication"],
            iframe[src*="adnxs"],
            iframe[src*="adsterra"],
            iframe[src*="exoclick"],
            iframe[src*="popads"],
            iframe[src*="mgid"],
            iframe[src*="taboola"],
            iframe[src*="outbrain"],
            div[id*="taboola"],
            div[id*="outbrain"],
            div[class*="outbrain"],
            div[class*="taboola"] {
              display: none !important;
              visibility: hidden !important;
              height: 0 !important;
              min-height: 0 !important;
              pointer-events: none !important;
            }
          `;
          const injectStyle = () => {
            if (!document.getElementById('__swarmAdCss')) {
              const s = document.createElement('style');
              s.id = '__swarmAdCss';
              s.textContent = css;
              (document.head || document.documentElement).appendChild(s);
            }
          };
          injectStyle();

          const cleanDom = () => {
            injectStyle();
            document.querySelectorAll('ins.adsbygoogle, ytm-ad-slot-renderer, ad-slot-renderer, ytm-promoted-sparkles-web-renderer, ytm-promoted-video-renderer').forEach(el => {
              try { el.remove(); } catch(_) {}
            });
          };

          const mo = new MutationObserver(cleanDom);
          try { mo.observe(document.documentElement, { childList: true, subtree: true }); } catch(_) {}
          cleanDom();

          if (location.hostname.includes('youtube.com')) {
            setInterval(() => {
              const skip = document.querySelector('.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button, button[class*="skip"]');
              if (skip) { try { skip.click(); } catch(_) {} }
              const adPlayer = document.querySelector('.ad-showing video, .ad-interrupting video');
              if (adPlayer) {
                try {
                  adPlayer.muted = true;
                  if (isFinite(adPlayer.duration) && adPlayer.duration > 0) {
                    adPlayer.currentTime = adPlayer.duration;
                  } else {
                    adPlayer.playbackRate = 16;
                  }
                } catch(_) {}
              }
            }, 250);
          }
        })();
    """
}
