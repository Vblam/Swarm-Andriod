package com.swarm.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class DownloadEntry(
    val downloadId: Long,
    val fileName: String,
    val url: String,
    val mimeType: String,
    val timestamp: Long
)

object DownloadStore {
    private const val PREFS = "swarm_downloads"
    private const val KEY = "items"
    private const val MAX_ITEMS = 100

    fun load(context: Context): MutableList<DownloadEntry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        val out = mutableListOf<DownloadEntry>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optLong("id", -1L)
                val name = o.optString("name", "")
                if (id > 0 && name.isNotBlank()) {
                    out.add(
                        DownloadEntry(
                            downloadId = id,
                            fileName = name,
                            url = o.optString("url", ""),
                            mimeType = o.optString("mime", "*/*"),
                            timestamp = o.optLong("ts", 0L)
                        )
                    )
                }
            }
        } catch (_: Exception) {}
        return out
    }

    private fun save(context: Context, list: List<DownloadEntry>) {
        val arr = JSONArray()
        list.take(MAX_ITEMS).forEach { e ->
            arr.put(JSONObject().apply {
                put("id", e.downloadId)
                put("name", e.fileName)
                put("url", e.url)
                put("mime", e.mimeType)
                put("ts", e.timestamp)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, arr.toString()).apply()
    }

    fun record(context: Context, downloadId: Long, fileName: String, url: String, mimeType: String) {
        val list = load(context)
        list.add(0, DownloadEntry(downloadId, fileName, url, mimeType.ifBlank { "*/*" }, System.currentTimeMillis()))
        save(context, list)
    }

    fun remove(context: Context, downloadId: Long) {
        val list = load(context)
        list.removeAll { it.downloadId == downloadId }
        save(context, list)
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, "[]").apply()
    }
}
