package com.swarm.browser

import android.net.Uri
import java.util.concurrent.atomic.AtomicLong

object AdblockEngine {
    @Volatile
    var enabled: Boolean = true

    private val blockedCount = AtomicLong(0)

    fun count(): Long = blockedCount.get()

    private val adHosts = hashSetOf(
        "doubleclick.net",
        "googleadservices.com",
        "googlesyndication.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "tpc.googlesyndication.com",
        "adclick.g.doubleclick.net",
        "google-analytics.com",
        "ssl.google-analytics.com",
        "www.google-analytics.com",
        "googletagmanager.com",
        "googletagservices.com",
        "ads.youtube.com",
        "ad.doubleclick.net",
        "pubads.g.doubleclick.net",
        "securepubads.g.doubleclick.net",
        "amazon-adsystem.com",
        "aax.amazon-adsystem.com",
        "adnxs.com",
        "adsrvr.org",
        "criteo.com",
        "criteo.net",
        "outbrain.com",
        "taboola.com",
        "scorecardresearch.com",
        "quantserve.com",
        "zedo.com",
        "rubiconproject.com",
        "pubmatic.com",
        "openx.net",
        "casalemedia.com",
        "moatads.com",
        "advertising.com",
        "adcolony.com",
        "applovin.com",
        "unityads.unity3d.com",
        "vungle.com",
        "chartboost.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "exoclick.com",
        "juicyads.com",
        "trafficjunky.net",
        "revcontent.com",
        "mgid.com",
        "hotjar.com",
        "clarity.ms",
        "branch.io",
        "adjust.com",
        "appsflyer.com",
        "mixpanel.com",
        "segment.io",
        "amplitude.com",
        "bat.bing.com",
        "ads.twitter.com",
        "analytics.twitter.com",
        "ads-api.twitter.com",
        "pixel.facebook.com",
        "an.facebook.com",
        "ads.tiktok.com",
        "analytics.tiktok.com",
        "spade.twitch.tv",
        "countess.twitch.tv"
    )

    private val urlSubstrings = arrayOf(
        "youtube.com/api/stats/ads",
        "youtube.com/pagead/",
        "youtube.com/ptracking",
        "youtube.com/get_midroll_info",
        "/pagead/adview",
        "/pagead/interaction",
        "googlesyndication.com/pagead",
        "doubleclick.net/pagead"
    )

    fun shouldBlock(url: String): Boolean {
        if (!enabled) return false
        val lower = url.lowercase()
        if (lower.startsWith("data:") || lower.startsWith("blob:") || lower.startsWith("about:")) {
            return false
        }
        for (sub in urlSubstrings) {
            if (lower.contains(sub)) {
                blockedCount.incrementAndGet()
                return true
            }
        }
        val host = try {
            Uri.parse(lower).host ?: return false
        } catch (_: Exception) {
            return false
        }
        if (matchesHost(host)) {
            blockedCount.incrementAndGet()
            return true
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

    // Cosmetic ad-hiding + YouTube mobile ad skipper
    const val COSMETIC_AND_YT_SCRIPT = """
        (function() {
          if (window.__swarmMobileInjected) return;
          window.__swarmMobileInjected = true;
          const style = document.createElement('style');
          style.textContent = `
            ytm-promoted-sparkles-web-renderer,
            ytm-promoted-video-renderer,
            ytm-companion-ad-renderer,
            .ad-showing .video-ads,
            .ytp-ad-overlay-container,
            .ytp-ad-message-container,
            ad-slot-renderer,
            ytd-ad-slot-renderer,
            ytd-promoted-sparkles-web-renderer,
            [id^="google_ads_iframe"],
            ins.adsbygoogle { display: none !important; }
          `;
          (document.head || document.documentElement).appendChild(style);

          if (location.hostname.includes('youtube.com')) {
            setInterval(() => {
              const skip = document.querySelector('.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button');
              if (skip) skip.click();
              const player = document.querySelector('.ad-showing video');
              if (player && isFinite(player.duration) && player.duration > 0) {
                player.muted = true;
                player.currentTime = player.duration;
              }
            }, 350);
          }
        })();
    """
}
