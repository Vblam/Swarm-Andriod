package com.swarm.browser

import android.content.Context
import android.net.Uri

object SwarmScripts {
    private val TRACKING_PARAMS = setOf(
        "fbclid", "gclid", "dclid", "msclkid", "mc_eid", "mc_cid",
        "ref_src", "ref_url", "igshid", "si", "yclid", "_openstat",
        "mkt_tok", "vero_id", "oly_enc_id", "oly_anon_id"
    )

    private var cached7tvJs: String? = null

    fun stripTrackingParams(rawUrl: String): String {
        if (!rawUrl.startsWith("http://") && !rawUrl.startsWith("https://")) return rawUrl
        return try {
            val uri = Uri.parse(rawUrl)
            val names = uri.queryParameterNames
            if (names.isEmpty()) return rawUrl
            var changed = false
            val builder = uri.buildUpon().clearQuery()
            for (name in names) {
                val lower = name.lowercase()
                if (lower.startsWith("utm_") || TRACKING_PARAMS.contains(lower)) {
                    changed = true
                    continue
                }
                for (value in uri.getQueryParameters(name)) {
                    builder.appendQueryParameter(name, value)
                }
            }
            if (changed) builder.build().toString() else rawUrl
        } catch (_: Exception) {
            rawUrl
        }
    }

    fun get7tvScript(context: Context): String {
        cached7tvJs?.let { return it }
        val loaded = try {
            context.assets.open("seventv_inject.js").bufferedReader().use { it.readText() }
        } catch (_: Exception) {
            ""
        }
        cached7tvJs = loaded
        return loaded
    }

    fun is7tvHost(url: String): Boolean {
        val u = url.lowercase()
        return u.contains("twitch.tv") || u.contains("kick.com")
    }

    fun isYouTubeHost(url: String): Boolean {
        val u = url.lowercase()
        return u.contains("youtube.com/watch") || u.contains("m.youtube.com/watch")
    }

    val SPONSOR_BLOCK_JS: String = """
        (function() {
          if (window.__swarmSbInstalled) return;
          window.__swarmSbInstalled = true;
          let lastVid = null;
          let segments = [];
          function getVid() {
            try { return new URL(location.href).searchParams.get('v'); } catch (_) { return null; }
          }
          function loadSegments(vid) {
            if (!vid || vid === lastVid) return;
            lastVid = vid;
            segments = [];
            fetch('https://sponsor.ajay.app/api/skipSegments?videoID=' + encodeURIComponent(vid) + '&categories=["sponsor","selfpromo","intro","outro","interaction"]')
              .then(r => r.ok ? r.json() : [])
              .then(data => {
                if (Array.isArray(data)) {
                  segments = data.map(d => d.segment).filter(s => Array.isArray(s) && s.length === 2);
                }
              }).catch(() => {});
          }
          function tick() {
            const vid = getVid();
            if (vid !== lastVid) loadSegments(vid);
            if (!segments.length) return;
            const v = document.querySelector('video');
            if (!v || v.paused) return;
            const t = v.currentTime;
            for (let i = 0; i < segments.length; i++) {
              const s = segments[i];
              if (t >= s[0] && t < s[1] - 0.3) {
                v.currentTime = s[1];
                break;
              }
            }
          }
          setInterval(tick, 900);
        })();
    """.trimIndent()

    val COOKIE_DISMISSER_JS: String = """
        (function() {
          if (window.__swarmCookieDismissed) return;
          window.__swarmCookieDismissed = true;
          const acceptTexts = [
            'accept all', 'accept cookies', 'i accept', 'allow all', 'agree', 'got it',
            'reject all', 'decline all', 'only necessary', 'continue without accepting'
          ];
          const selectors = [
            '#onetrust-reject-all-handler', '#onetrust-accept-btn-handler',
            '#CybotCookiebotDialogBodyButtonDecline', '#CybotCookiebotDialogBodyLevelButtonLevelOptinAllowAll',
            '[data-testid="cookie-policy-dialog-accept-button"]',
            'button[aria-label*="Accept" i]', 'button[aria-label*="Reject" i]',
            '.cc-dismiss', '.cc-allow', '.js-accept-cookies', '#accept-cookies'
          ];
          function dismiss() {
            for (const sel of selectors) {
              const el = document.querySelector(sel);
              if (el && el.offsetParent !== null) {
                try { el.click(); return true; } catch (_) {}
              }
            }
            const btns = document.querySelectorAll('button, [role="button"]');
            for (let i = 0; i < btns.length && i < 60; i++) {
              const b = btns[i];
              if (!b || b.offsetParent === null) continue;
              const txt = (b.innerText || b.textContent || '').trim().toLowerCase();
              if (!txt || txt.length > 34) continue;
              if (acceptTexts.some(t => txt === t)) {
                const parent = b.closest('[class*="cookie" i], [id*="cookie" i], [class*="consent" i], [id*="consent" i], [role="dialog"]');
                if (parent) {
                  try { b.click(); return true; } catch (_) {}
                }
              }
            }
            return false;
          }
          dismiss();
          setTimeout(dismiss, 1400);
          setTimeout(dismiss, 3200);
        })();
    """.trimIndent()
}
