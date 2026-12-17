package com.swarm.browser

import android.content.Context
import android.util.Base64

object SwarmHome {
    const val HOME_URL = "swarm://home"

    fun renderHtml(context: Context, adsBlocked: Long): String {
        val logoB64 = try {
            val stream = context.resources.openRawResource(R.drawable.swarm_logo)
            val bytes = stream.readBytes()
            stream.close()
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (_: Exception) {
            ""
        }
        val avatarHtml = if (logoB64.isNotEmpty()) {
            "<img class='avatar' src='data:image/png;base64,$logoB64' alt='xQc' />"
        } else ""

        return """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1">
<title>Swarm Juicer</title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; }
  body {
    min-height: 100vh;
    background:
      radial-gradient(circle at 20% 0%, rgba(145,70,255,0.32), transparent 48%),
      radial-gradient(circle at 85% 12%, rgba(83,252,24,0.14), transparent 42%),
      #07060d;
    color: #f5f3ff;
    font-family: system-ui, -apple-system, sans-serif;
    padding: 28px 18px 40px;
    display: flex; flex-direction: column; align-items: center; gap: 18px;
  }
  .head { display: flex; align-items: center; gap: 14px; margin-top: 8px; }
  .avatar {
    width: 58px; height: 58px; border-radius: 50%; object-fit: cover;
    border: 2px solid #9146ff;
    box-shadow: 0 0 22px rgba(145,70,255,0.55), 0 0 8px rgba(83,252,24,0.35);
  }
  .clock { font-size: 46px; font-weight: 700; letter-spacing: -1px; line-height: 1; }
  .badge {
    font-size: 11px; font-weight: 800; letter-spacing: 1px; text-transform: uppercase;
    padding: 5px 13px; border-radius: 999px;
    background: rgba(145,70,255,0.16); border: 1px solid rgba(145,70,255,0.38);
    color: #d8b4fe;
  }
  .search-form {
    width: 100%; max-width: 480px; display: flex; gap: 8px;
    background: rgba(255,255,255,0.06); border: 1px solid rgba(145,70,255,0.35);
    border-radius: 16px; padding: 8px 10px;
  }
  .search-form input {
    flex: 1; background: transparent; border: none; outline: none;
    color: #fff; font-size: 15px;
  }
  .search-form button {
    background: #9146ff; color: #fff; border: none; border-radius: 11px;
    padding: 8px 14px; font-weight: 700; font-size: 13px;
  }
  .stats {
    display: grid; grid-template-columns: 1fr 1fr; gap: 10px;
    width: 100%; max-width: 480px;
  }
  .stat {
    background: rgba(145,70,255,0.09); border: 1px solid rgba(145,70,255,0.24);
    border-radius: 14px; padding: 12px; text-align: center;
  }
  .stat .v { font-size: 20px; font-weight: 800; color: #86efac; }
  .stat .l { font-size: 11px; color: #a8a2c2; margin-top: 2px; text-transform: uppercase; }
  .grid {
    display: grid; grid-template-columns: repeat(2, 1fr); gap: 10px;
    width: 100%; max-width: 480px;
  }
  .tile {
    display: flex; align-items: center; gap: 10px;
    padding: 13px 14px; border-radius: 14px; text-decoration: none;
    background: rgba(255,255,255,0.05); border: 1px solid rgba(255,255,255,0.1);
    color: #f5f3ff; font-weight: 700; font-size: 13.5px;
  }
  .dot { width: 9px; height: 9px; border-radius: 50%; flex-shrink: 0; }
</style>
</head>
<body>
  <div class="head">
    $avatarHtml
    <div class="clock" id="clk">--:--</div>
  </div>
  <div class="badge" id="quote">I ENJOYED MY STAY · xqcL</div>
  <form class="search-form" onsubmit="event.preventDefault(); go();">
    <input id="q" type="text" placeholder="Search the web, chat..." autocomplete="off">
    <button type="submit">Go Agane</button>
  </form>
  <div class="stats">
    <div class="stat"><div class="v">$adsBlocked</div><div class="l">Ads Sniped</div></div>
    <div class="stat"><div class="v" style="color:#c4b5fd">GPU ON</div><div class="l">Swarm Mobile</div></div>
  </div>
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
  qEl.textContent = quotes[qi];
  qEl.onclick = () => { qi = (qi + 1) % quotes.length; qEl.textContent = quotes[qi]; };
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
