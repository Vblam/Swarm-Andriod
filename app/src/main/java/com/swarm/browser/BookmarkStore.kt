package com.swarm.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class BookmarkEntry(
    val title: String,
    val url: String,
    val pinned: Boolean = false
)

object BookmarkStore {
    private const val PREFS = "swarm_bookmarks"
    private const val KEY = "items"

    fun load(context: Context): MutableList<BookmarkEntry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        val out = mutableListOf<BookmarkEntry>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url", "")
                if (url.isNotBlank()) {
                    out.add(
                        BookmarkEntry(
                            title = o.optString("title", url),
                            url = url,
                            pinned = o.optBoolean("pinned", false)
                        )
                    )
                }
            }
        } catch (_: Exception) {}
        return out
    }

    private fun save(context: Context, list: List<BookmarkEntry>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(JSONObject().apply {
                put("title", e.title)
                put("url", e.url)
                put("pinned", e.pinned)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, arr.toString()).apply()
    }

    fun isBookmarked(context: Context, url: String): Boolean =
        load(context).any { it.url == url }

    fun toggleBookmark(context: Context, title: String, url: String): Boolean {
        if (!url.startsWith("http")) return false
        val list = load(context)
        val existing = list.indexOfFirst { it.url == url }
        return if (existing >= 0) {
            list.removeAt(existing)
            save(context, list)
            false
        } else {
            list.add(0, BookmarkEntry(title.ifBlank { url }, url, pinned = false))
            save(context, list)
            true
        }
    }

    fun pinToHome(context: Context, title: String, url: String): Boolean {
        if (!url.startsWith("http")) return false
        val list = load(context)
        val existing = list.indexOfFirst { it.url == url }
        val nowPinned = if (existing >= 0) {
            val toggled = !list[existing].pinned
            list[existing] = list[existing].copy(pinned = toggled)
            toggled
        } else {
            list.add(0, BookmarkEntry(title.ifBlank { url }, url, pinned = true))
            true
        }
        save(context, list)
        return nowPinned
    }

    fun delete(context: Context, url: String) {
        val list = load(context)
        list.removeAll { it.url == url }
        save(context, list)
    }

    fun pinnedItems(context: Context): List<BookmarkEntry> =
        load(context).filter { it.pinned }
}
