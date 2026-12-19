package com.swarm.browser

import android.content.Context
import android.graphics.Color
import android.util.Base64

object SwarmHome {
    const val HOME_URL = "swarm://home"

    private fun escapeHtml(s: String): String =
        s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")

    private fun hexToRgba(hex: String, alpha: Float): String {
        return try {
            val c = Color.parseColor(ThemeStore.safeHex(hex, "#9146ff"))
            "rgba(${Color.red(c)},${Color.green(c)},${Color.blue(c)},$alpha)"
        } catch (_: Exception) {
            "rgba(145,70,255,$alpha)"
        }
    }

    fun renderHtml(
        context: Context,
        adsBlocked: Long,
        pinned: List<BookmarkEntry> = emptyList(),
        isPrivate: Boolean = false
    ): String {
        val theme = ThemeStore.load(context)
        val accent = if (isPrivate) "#a855f7" else ThemeStore.safeHex(theme.accent, "#9146ff")
        val accent2 = if (isPrivate) "#c084fc" else ThemeStore.safeHex(theme.accent2, "#53fc18")
        val bg = if (isPrivate) "#080512" else ThemeStore.safeHex(theme.bg, "#07060d")
        val text = if (isPrivate) "#f5f3ff" else ThemeStore.safeHex(theme.text, "#f3f4f6")
        val accentGlow = hexToRgba(accent, 0.34f)
        val accentSoft = hexToRgba(accent, 0.14f)
        val accentBorder = hexToRgba(accent, 0.38f)
        val accent2Glow = hexToRgba(accent2, 0.16f)
        val accent2Soft = hexToRgba(accent2, 0.08f)
        val accent2Border = hexToRgba(accent2, 0.34f)

        val bgSrc = if (isPrivate) null else {
            ThemeStore.getLocalBgDataUrl(context)
                ?: theme.bgUrl.trim().takeIf { it.startsWith("http://") || it.startsWith("https://") }
        }
        val bgLayerHtml = if (!bgSrc.isNullOrBlank()) {
            val safeSrc = escapeHtml(bgSrc)
            val blurCss = if (theme.bgBlur > 0) "filter: blur(${theme.bgBlur}px); transform: scale(1.06);" else ""
            val dimAlpha = (theme.bgOpacity / 100.0).coerceIn(0.0, 0.95)
            """
            <div class="bg-layer" style="background-image:url('$safeSrc');$blurCss"></div>
            <div class="bg-scrim" style="background:rgba(7,6,13,$dimAlpha);"></div>
            """.trimIndent()
        } else ""

        val logoB64 = try {
            val stream = context.resources.openRawResource(R.drawable.swarm_logo)
            val bytes = stream.readBytes()
            stream.close()
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (_: Exception) {
            ""
        }
        val avatarHtml = if (logoB64.isNotEmpty()) {
            "<img class='avatar' src='data:image/png;base64,$logoB64' alt='Swarm' />"
        } else ""

        val pinnedHtml = if (pinned.isNotEmpty() && !isPrivate) {
            val tiles = pinned.joinToString("\n") { b ->
                val safeTitle = escapeHtml(b.title.take(22))
                val safeUrl = escapeHtml(b.url)
                """<a class="tile pinned" href="$safeUrl"><span class="dot" style="background:$accent2"></span>$safeTitle</a>"""
            }
            """
            <div class="sec-label">📌 Pinned Speed Dial</div>
            <div class="grid">$tiles</div>
            """
        } else ""

        val privateBanner = if (isPrivate) {
            """
            <div class="priv-card">
              <div class="priv-title">🕶 Private Mode Active</div>
              <div class="priv-sub">No history saved · Screenshots blocked · Background play disabled · Cache cleared on close</div>
            </div>
            """
        } else ""

        val badgeText = if (isPrivate) "INCOGNITO · NO TRACKS" else "I ENJOYED MY STAY · xqcL"
        val bgGrad = if (isPrivate) {
            "radial-gradient(circle at 20% 0%, rgba(168,85,247,0.38), transparent 52%), $bg"
        } else {
            "radial-gradient(circle at 20% 0%, $accentGlow, transparent 48%), radial-gradient(circle at 85% 12%, $accent2Glow, transparent 42%), $bg"
        }

        return """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1">
<title>${if (isPrivate) "Swarm Private" else "Swarm Juicer"}</title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; }
  html, body {
    min-height: 100vh;
    background: $bgGrad;
    color: $text;
    font-family: system-ui, -apple-system, sans-serif;
  }
  body {
    position: relative;
    overflow-x: hidden;
    padding: 26px 18px 44px;
    display: flex; flex-direction: column; align-items: center; gap: 16px;
  }
  .bg-layer {
    position: fixed; inset: 0; z-index: 0;
    background-size: cover; background-position: center; background-repeat: no-repeat;
    pointer-events: none;
  }
  .bg-scrim {
    position: fixed; inset: 0; z-index: 1;
    pointer-events: none;
  }
  body > *:not(.bg-layer):not(.bg-scrim) {
    position: relative; z-index: 2;
  }
  .head { display: flex; align-items: center; gap: 14px; margin-top: 6px; }
  .avatar {
    width: 56px; height: 56px; border-radius: 50%; object-fit: cover;
    border: 2px solid $accent;
    box-shadow: 0 0 22px $accentGlow, 0 0 8px $accent2Glow;
  }
  .clock { font-size: 44px; font-weight: 700; letter-spacing: -1px; line-height: 1; text-shadow: 0 2px 12px rgba(0,0,0,0.45); }
  .badge {
    font-size: 11px; font-weight: 800; letter-spacing: 1px; text-transform: uppercase;
    padding: 5px 13px; border-radius: 999px;
    background: $accentSoft; border: 1px solid $accentBorder;
    color: $text;
  }
  .priv-card {
    width: 100%; max-width: 480px; padding: 13px 15px; border-radius: 14px;
    background: rgba(168,85,247,0.16); border: 1px solid rgba(192,132,252,0.45);
    text-align: center; backdrop-filter: blur(8px);
  }
  .priv-title { font-weight: 800; font-size: 14px; color: #e9d5ff; }
  .priv-sub { font-size: 12px; color: #c4b5fd; margin-top: 4px; line-height: 1.4; }
  .search-form {
    width: 100%; max-width: 480px; display: flex; gap: 8px;
    background: rgba(15,12,26,0.68); border: 1px solid $accentBorder;
    border-radius: 16px; padding: 8px 10px; backdrop-filter: blur(8px);
  }
  .search-form input {
    flex: 1; background: transparent; border: none; outline: none;
    color: $text; font-size: 15px;
  }
  .search-form button {
    background: $accent; color: #fff; border: none; border-radius: 11px;
    padding: 8px 14px; font-weight: 700; font-size: 13px;
  }
  .stats {
    display: grid; grid-template-columns: 1fr 1fr; gap: 10px;
    width: 100%; max-width: 480px;
  }
  .stat {
    background: rgba(15,12,26,0.62); border: 1px solid $accentBorder;
    border-radius: 14px; padding: 11px; text-align: center; backdrop-filter: blur(8px);
  }
  .stat .v { font-size: 19px; font-weight: 800; color: $accent2; }
  .stat .l { font-size: 11px; color: #cbd5e1; margin-top: 2px; text-transform: uppercase; opacity: 0.85; }
  .sec-label {
    width: 100%; max-width: 480px; font-size: 11.5px; font-weight: 700;
    color: $text; opacity: 0.85; text-transform: uppercase; letter-spacing: 0.7px; margin-bottom: -8px;
  }
  .grid {
    display: grid; grid-template-columns: repeat(2, 1fr); gap: 10px;
    width: 100%; max-width: 480px;
  }
  .tile {
    display: flex; align-items: center; gap: 10px;
    padding: 13px 14px; border-radius: 14px; text-decoration: none;
    background: rgba(15,12,26,0.62); border: 1px solid rgba(255,255,255,0.14);
    color: $text; font-weight: 700; font-size: 13.5px;
    overflow: hidden; white-space: nowrap; text-overflow: ellipsis;
    backdrop-filter: blur(8px);
  }
  .tile.pinned {
    border-color: $accent2Border;
    background: $accent2Soft;
  }
  .dot { width: 9px; height: 9px; border-radius: 50%; flex-shrink: 0; }
</style>
</head>
<body>
  $bgLayerHtml
  <div class="head">
    $avatarHtml
    <div class="clock" id="clk">--:--</div>
  </div>
  <div class="badge" id="quote">$badgeText</div>
  $privateBanner
  <form class="search-form" onsubmit="event.preventDefault(); go();">
    <input id="q" type="text" placeholder="${if (isPrivate) "Search privately..." else "Search the web, chat..."}" autocomplete="off">
    <button type="submit">Go Agane</button>
  </form>
  <div class="stats">
    <div class="stat"><div class="v">$adsBlocked</div><div class="l">Ads Sniped</div></div>
    <div class="stat"><div class="v" style="color:$accent">v${BuildConfig.VERSION_NAME}</div><div class="l">${if (isPrivate) "Private Tab" else "Swarm Mobile"}</div></div>
  </div>
  $pinnedHtml
  <div class="grid">
    <a class="tile" href="https://www.twitch.tv/xqc"><span class="dot" style="background:#9146ff"></span>xQc Twitch</a>
    <a class="tile" href="https://kick.com/xqc"><span class="dot" style="background:#53fc18"></span>xQc Kick</a>
    <a class="tile" href="https://www.youtube.com/@xQcOW"><span class="dot" style="background:#ef4444"></span>xQc YouTube</a>
    <a class="tile" href="https://www.youtube.com/@xQcClips"><span class="dot" style="background:#f97316"></span>xQc Clips</a>
    <a class="tile" href="https://www.reddit.com/r/xqcow/"><span class="dot" style="background:#ff4500"></span>r/xqcow</a>
    <a class="tile" href="https://x.com/xQc"><span class="dot" style="background:#e5e7eb"></span>@xQc on X</a>
    <a class="tile" href="https://www.youtube.com"><span class="dot" style="background:#ff0000"></span>YouTube</a>
    <a class="tile" href="https://www.twitch.tv"><span class="dot" style="background:#a855f7"></span>Twitch</a>
  </div>
<script>
  function tick() {
    const d = new Date();
    document.getElementById('clk').textContent =
      String(d.getHours()).padStart(2,'0') + ':' + String(d.getMinutes()).padStart(2,'0');
  }
  tick(); setInterval(tick, 15000);
  const quotes = ['I ENJOYED MY STAY · xqcL','GO AGANE · MOBILE MODE','CHAT IS THIS REAL?','NO ADS, PURE JUICE','DÜD ACTUALLY FAST'];
  let qi = Math.floor(Math.random() * quotes.length);
  const qEl = document.getElementById('quote');
  if (${if (isPrivate) "false" else "true"}) {
    qEl.textContent = quotes[qi];
    qEl.onclick = () => { qi = (qi + 1) % quotes.length; qEl.textContent = quotes[qi]; };
  }
  function go() {
    const raw = document.getElementById('q').value.trim();
    if (!raw) return;
    if (/^https?:\/\//i.test(raw)) location.href = raw;
    else if (!raw.includes(' ') && raw.includes('.')) location.href = 'https://' + raw;
    else location.href = 'https://www.google.com/search?q=' + encodeURIComponent(raw);
  }
</script>
</body>
</html>
        """
    }
}
