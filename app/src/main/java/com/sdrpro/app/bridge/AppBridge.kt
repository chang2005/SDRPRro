package com.sdrpro.app.bridge

import android.content.Context
import android.webkit.JavascriptInterface

/**
 * WebView <-> 原生 的最小桥。前端只允许通过它读设备能力、下发调谐/增益指令。
 * 现在全部是桩，接入驱动时替换内部实现，签名保持不变。
 */
class AppBridge(private val context: Context) {

    @JavascriptInterface
    fun deviceCaps(): String = "[]"

    @JavascriptInterface
    fun modeCatalog(): String = "[]"

    @JavascriptInterface
    fun tune(freqHz: Long): Boolean = false

    @JavascriptInterface
    fun setRate(rateHz: Int): Boolean = false

    @JavascriptInterface
    fun setGain(db: Double): Boolean = false

    @JavascriptInterface
    fun startStream(): Boolean = false

    @JavascriptInterface
    fun stopStream(): Boolean = false
}
