package com.swarm.browser

import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.util.Base64
import java.io.File

data class SwarmTheme(
    val preset: String = "juicer",
    val accent: String = "#9146ff",
    val accent2: String = "#53fc18",
    val bar: String = "#100d1d",
    val bg: String = "#07060d",
    val text: String = "#f3f4f6",
    val bgUrl: String = "",
    val bgOpacity: Int = 40, // 0..100 dim overlay
    val bgBlur: Int = 0      // 0..20 px blur on Swarm Home
)

object ThemeStore {
    private const val PREFS = "swarm_theme_prefs"
    private const val BG_FILE_NAME = "theme_bg.dat"
    private const val BG_MIME_KEY = "bg_mime"

    val PRESETS: List<Pair<String, SwarmTheme>> = listOf(
        "Juicer" to SwarmTheme("juicer", "#9146ff", "#53fc18", "#100d1d", "#07060d", "#f3f4f6"),
        "Indigo" to SwarmTheme("indigo", "#6366f1", "#38bdf8", "#0f1024", "#080915", "#f1f5f9"),
        "Crimson" to SwarmTheme("crimson", "#ef4444", "#fb923c", "#1a0c10", "#0c0608", "#fef2f2"),
        "Emerald" to SwarmTheme("emerald", "#10b981", "#34d399", "#0a1714", "#050d0b", "#ecfdf5"),
        "Amber" to SwarmTheme("amber", "#f59e0b", "#fde047", "#18130a", "#0d0a05", "#fffbeb"),
        "OLED" to SwarmTheme("oled", "#a855f7", "#22d3ee", "#000000", "#000000", "#ffffff")
    )

    fun load(context: Context): SwarmTheme {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return SwarmTheme(
            preset = p.getString("preset", "juicer") ?: "juicer",
            accent = p.getString("accent", "#9146ff") ?: "#9146ff",
            accent2 = p.getString("accent2", "#53fc18") ?: "#53fc18",
            bar = p.getString("bar", "#100d1d") ?: "#100d1d",
            bg = p.getString("bg", "#07060d") ?: "#07060d",
            text = p.getString("text", "#f3f4f6") ?: "#f3f4f6",
            bgUrl = p.getString("bgUrl", "") ?: "",
            bgOpacity = p.getInt("bgOpacity", 40).coerceIn(0, 100),
            bgBlur = p.getInt("bgBlur", 0).coerceIn(0, 20)
        )
    }

    fun save(context: Context, theme: SwarmTheme) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("preset", theme.preset)
            .putString("accent", safeHex(theme.accent, "#9146ff"))
            .putString("accent2", safeHex(theme.accent2, "#53fc18"))
            .putString("bar", safeHex(theme.bar, "#100d1d"))
            .putString("bg", safeHex(theme.bg, "#07060d"))
            .putString("text", safeHex(theme.text, "#f3f4f6"))
            .putString("bgUrl", theme.bgUrl.trim())
            .putInt("bgOpacity", theme.bgOpacity.coerceIn(0, 100))
            .putInt("bgBlur", theme.bgBlur.coerceIn(0, 20))
            .apply()
    }

    fun saveBgFromUri(context: Context, uri: Uri): Boolean {
        return try {
            val mime = context.contentResolver.getType(uri) ?: "image/gif"
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return false
            if (bytes.isEmpty() || bytes.size > 12 * 1024 * 1024) return false
            File(context.filesDir, BG_FILE_NAME).writeBytes(bytes)
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(BG_MIME_KEY, mime)
                .putString("bgUrl", "")
                .apply()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun clearBg(context: Context) {
        try {
            File(context.filesDir, BG_FILE_NAME).delete()
        } catch (_: Exception) {}
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(BG_MIME_KEY)
            .putString("bgUrl", "")
            .apply()
    }

    fun getLocalBgDataUrl(context: Context): String? {
        return try {
            val file = File(context.filesDir, BG_FILE_NAME)
            if (!file.exists() || file.length() == 0L) return null
            if (file.length() > 12 * 1024 * 1024) return null
            val mime = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(BG_MIME_KEY, "image/gif") ?: "image/gif"
            val b64 = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
            "data:$mime;base64,$b64"
        } catch (_: Exception) {
            null
        }
    }

    fun hasCustomBg(context: Context): Boolean {
        val f = File(context.filesDir, BG_FILE_NAME)
        return f.exists() && f.length() > 0L || load(context).bgUrl.isNotBlank()
    }

    fun safeHex(raw: String, fallback: String): String {
        val clean = raw.trim().let { if (it.startsWith("#")) it else "#$it" }
        return try {
            Color.parseColor(clean)
            if (clean.length == 7 || clean.length == 4) clean.lowercase() else fallback
        } catch (_: Exception) {
            fallback
        }
    }

    fun parseColor(hex: String, fallback: String): Int {
        return try {
            Color.parseColor(safeHex(hex, fallback))
        } catch (_: Exception) {
            Color.parseColor(fallback)
        }
    }

    // Feature toggles stored alongside theme prefs for zero bloat
    fun is7tvEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enable_7tv", true)

    fun set7tvEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enable_7tv", enabled).apply()
    }

    fun isSponsorBlockEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enable_sb", true)

    fun setSponsorBlockEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enable_sb", enabled).apply()
    }

    fun isCookieDismisserEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enable_cookie_dismiss", true)

    fun setCookieDismisserEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enable_cookie_dismiss", enabled).apply()
    }

    fun isStripTrackersEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("strip_trackers", true)

    fun setStripTrackersEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("strip_trackers", enabled).apply()
    }

    fun isBarAtBottom(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("bar_at_bottom", true)

    fun setBarAtBottom(context: Context, atBottom: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("bar_at_bottom", atBottom).apply()
    }
}
