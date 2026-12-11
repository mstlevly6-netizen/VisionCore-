package com.visioncore.app.security

import android.app.Activity
import android.view.WindowManager

object ScreenshotGuard {
    fun setProtected(activity: Activity?, enabled: Boolean) {
        val window = activity?.window ?: return
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
