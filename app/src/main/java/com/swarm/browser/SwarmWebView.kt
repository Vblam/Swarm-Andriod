package com.swarm.browser

import android.content.Context
import android.view.View
import android.webkit.WebView

/**
 * Custom WebView that keeps HTML5 video/audio playing when the screen is locked
 * or the user switches apps whenever backgroundPlayEnabled is true.
 */
class SwarmWebView(context: Context) : WebView(context) {
    @Volatile
    var backgroundPlayEnabled: Boolean = true

    override fun onWindowVisibilityChanged(visibility: Int) {
        if (backgroundPlayEnabled && visibility != View.VISIBLE) {
            super.onWindowVisibilityChanged(View.VISIBLE)
        } else {
            super.onWindowVisibilityChanged(visibility)
        }
    }
}
