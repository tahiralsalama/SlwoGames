package com.slwogames.tv.overlay

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

class SlwoAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        isRunning = true
        TvOverlayService.notifyAccessibilityChanged()
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
    override fun onDestroy() {
        isRunning = false
        instance = null
        super.onDestroy()
    }
    companion object {
        @Volatile var isRunning = false; private set
        @Volatile var instance: SlwoAccessibilityService? = null; private set
    }
}
