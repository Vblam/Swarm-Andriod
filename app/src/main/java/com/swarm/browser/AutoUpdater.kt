package com.swarm.browser

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object AutoUpdater {

    data class ReleaseInfo(
        val tagName: String,
        val version: String,
        val title: String,
        val notes: String,
        val apkUrl: String
    )

    fun checkForUpdates(activity: Activity, silent: Boolean) {
        if (!silent) {
            Toast.makeText(activity, "Checking for Swarm updates...", Toast.LENGTH_SHORT).show()
        }
        Thread {
            try {
                val repo = BuildConfig.UPDATE_REPO
                val apiUrl = "https://api.github.com/repos/$repo/releases/latest"
                val conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10000
                    readTimeout = 10000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "Swarm-Android/${BuildConfig.VERSION_NAME}")
                }
                val code = conn.responseCode
                if (code != 200) {
                    conn.disconnect()
                    if (!silent) {
                        runOnUiSafe(activity) {
                            Toast.makeText(
                                activity,
                                "Update check failed (HTTP $code). Make sure repo $repo is public.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                    return@Thread
                }

                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val json = JSONObject(body)
                val tagName = json.optString("tag_name", "").trim()
                val remoteVersion = tagName.removePrefix("v").removePrefix("V").trim()
                val title = json.optString("name", tagName).ifBlank { tagName }
                val notes = json.optString("body", "").trim()

                val assets = json.optJSONArray("assets")
                var apkUrl = ""
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.optJSONObject(i) ?: continue
                        val name = a.optString("name", "")
                        val dl = a.optString("browser_download_url", "")
                        if (name.endsWith(".apk", ignoreCase = true) && dl.isNotBlank()) {
                            apkUrl = dl
                            break
                        }
                    }
                }

                if (apkUrl.isBlank()) {
                    if (!silent) {
                        runOnUiSafe(activity) {
                            Toast.makeText(activity, "No APK found in latest release.", Toast.LENGTH_SHORT).show()
                        }
                    }
                    return@Thread
                }

                if (isNewerVersion(remoteVersion, BuildConfig.VERSION_NAME)) {
                    val info = ReleaseInfo(tagName, remoteVersion, title, notes, apkUrl)
                    runOnUiSafe(activity) {
                        showUpdateDialog(activity, info)
                    }
                } else if (!silent) {
                    runOnUiSafe(activity) {
                        Toast.makeText(
                            activity,
                            "Swarm v${BuildConfig.VERSION_NAME} is up to date!",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            } catch (e: Exception) {
                if (!silent) {
                    runOnUiSafe(activity) {
                        Toast.makeText(
                            activity,
                            "Update check error: ${e.message}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }.start()
    }

    private fun showUpdateDialog(activity: Activity, info: ReleaseInfo) {
        val msg = buildString {
            append("Current: v${BuildConfig.VERSION_NAME}\n")
            append("Latest: v${info.version}")
            if (info.notes.isNotBlank()) {
                append("\n\n")
                append(info.notes.take(400))
            }
        }

        AlertDialog.Builder(activity)
            .setTitle("⚡ Swarm Update Available")
            .setMessage(msg)
            .setPositiveButton("Update Now") { _, _ ->
                startUpdateFlow(activity, info)
            }
            .setNegativeButton("Later", null)
            .show()
    }

    private fun startUpdateFlow(activity: Activity, info: ReleaseInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !activity.packageManager.canRequestPackageInstalls()
        ) {
            AlertDialog.Builder(activity)
                .setTitle("Allow App Updates")
                .setMessage("Enable \"Allow from this source\" for Swarm once so it can install updates automatically, then tap Update again.")
                .setPositiveButton("Open Settings") { _, _ ->
                    val intent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${activity.packageName}")
                    )
                    activity.startActivity(intent)
                }
                .setNegativeButton("Cancel", null)
                .show()
            return
        }
        downloadAndInstall(activity, info)
    }

    private fun downloadAndInstall(activity: Activity, info: ReleaseInfo) {
        val dp = activity.resources.displayMetrics.density
        val pad = (20 * dp).toInt()

        val statusTv = TextView(activity).apply {
            text = "Downloading Swarm v${info.version}..."
            setTextColor(Color.parseColor("#F5F3FF"))
            textSize = 14f
        }
        val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            max = 100
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (12 * dp).toInt() }
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            addView(statusTv)
            addView(bar)
        }

        val dialog = AlertDialog.Builder(activity)
            .setTitle("Updating Swarm")
            .setView(box)
            .setCancelable(false)
            .create()
        dialog.show()

        Thread {
            try {
                val updatesDir = File(activity.cacheDir, "updates").apply { mkdirs() }
                // Clean old cached APKs
                updatesDir.listFiles()?.forEach { it.delete() }
                val apkFile = File(updatesDir, "Swarm-Android-v${info.version}.apk")

                val conn = openWithRedirects(info.apkUrl)
                val code = conn.responseCode
                if (code != 200) {
                    conn.disconnect()
                    throw Exception("HTTP $code")
                }

                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    FileOutputStream(apkFile).use { output ->
                        val buf = ByteArray(16 * 1024)
                        var downloaded = 0L
                        var lastUpdate = 0L
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            if (now - lastUpdate > 120) {
                                lastUpdate = now
                                val mb = downloaded / (1024f * 1024f)
                                runOnUiSafe(activity) {
                                    if (total > 0) {
                                        val pct = ((downloaded * 100) / total).toInt().coerceIn(0, 100)
                                        bar.isIndeterminate = false
                                        bar.progress = pct
                                        val totalMb = total / (1024f * 1024f)
                                        statusTv.text = String.format(
                                            "Downloading v%s... %d%% (%.1f / %.1f MB)",
                                            info.version, pct, mb, totalMb
                                        )
                                    } else {
                                        statusTv.text = String.format(
                                            "Downloading v%s... %.1f MB",
                                            info.version, mb
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                conn.disconnect()

                runOnUiSafe(activity) {
                    if (dialog.isShowing) dialog.dismiss()
                    launchInstaller(activity, apkFile)
                }
            } catch (e: Exception) {
                runOnUiSafe(activity) {
                    if (dialog.isShowing) dialog.dismiss()
                    Toast.makeText(
                        activity,
                        "Update download failed: ${e.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }.start()
    }

    private fun openWithRedirects(startUrl: String): HttpURLConnection {
        var currentUrl = startUrl
        repeat(6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15000
                readTimeout = 30000
                setRequestProperty("User-Agent", "Swarm-Android/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code in 301..303 || code == 307 || code == 308) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw Exception("Empty redirect")
                currentUrl = URL(URL(currentUrl), loc).toString()
            } else {
                return conn
            }
        }
        throw Exception("Too many redirects")
    }

    private fun launchInstaller(activity: Activity, apkFile: File) {
        val uri = FileProvider.getUriForFile(
            activity,
            "${activity.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        activity.startActivity(intent)
    }

    private fun isNewerVersion(remote: String, local: String): Boolean {
        val r = remote.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val l = local.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val maxLen = maxOf(r.size, l.size)
        for (i in 0 until maxLen) {
            val rv = r.getOrElse(i) { 0 }
            val lv = l.getOrElse(i) { 0 }
            if (rv != lv) return rv > lv
        }
        return false
    }

    private fun runOnUiSafe(activity: Activity, block: () -> Unit) {
        if (!activity.isFinishing && !activity.isDestroyed) {
            activity.runOnUiThread {
                if (!activity.isFinishing && !activity.isDestroyed) {
                    block()
                }
            }
        }
    }
}
