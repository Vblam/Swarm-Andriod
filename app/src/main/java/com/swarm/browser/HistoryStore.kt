package com.swarm.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class HistoryItem(
    val title: String,
    val url: String,
    val timestamp: Long
)

object HistoryStore {
    private const val PREFS = "swarm_history_prefs"
    private const val KEY = "history_json"
    private const val MAX_ITEMS = 200

    fun load(context: Context): MutableList<HistoryItem> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "[]") ?: "[]"
        val out = mutableListOf<HistoryItem>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val u = o.optString("url", "")
                if (u.isNotBlank()) {
                    out.add(
                        HistoryItem(
                            title = o.optString("title", u),
                            url = u,
                            timestamp = o.optLong("ts", 0L)
                        )
                    )
                }
            }
        } catch (_: Exception) {}
        return out
    }

    private fun save(context: Context, list: List<HistoryItem>) {
        val arr = JSONArray()
        list.take(MAX_ITEMS).forEach {
            arr.put(JSONObject().apply {
                put("title", it.title)
                put("url", it.url)
                put("ts", it.timestamp)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, arr.toString())
            .apply()
    }

    fun record(context: Context, title: String, url: String) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        val list = load(context)
        list.removeAll { it.url == url }
        val cleanTitle = if (title.isBlank()) url else title.trim()
        list.add(0, HistoryItem(cleanTitle, url, System.currentTimeMillis()))
        save(context, list)
    }

    fun updateTitle(context: Context, url: String, title: String) {
        if (title.isBlank()) return
        val list = load(context)
        val idx = list.indexOfFirst { it.url == url }
        if (idx >= 0) {
            list[idx] = list[idx].copy(title = title.trim())
            save(context, list)
        }
    }

    fun delete(context: Context, url: String) {
        val list = load(context)
        list.removeAll { it.url == url }
        save(context, list)
    }

    fun clear(context: Context) {
        save(context, emptyList())
    }
}
