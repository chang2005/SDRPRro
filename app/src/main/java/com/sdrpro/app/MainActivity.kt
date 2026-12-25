package com.sdrpro.app

import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import com.sdrpro.app.bridge.AppBridge

/**
 * 壳工程：MUI 前端跑在 WebView 里，DSP 与设备驱动留在原生侧。
 * 桥接约定见 [AppBridge]。
 */
class MainActivity : AppCompatActivity() {

    private lateinit var web: WebView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            webViewClient = WebViewClient()
            addJavascriptInterface(AppBridge(this@MainActivity), "sdr")
        }
        setContentView(web)
        web.loadUrl("file:///android_asset/ui/index.html")
    }

    override fun onDestroy() {
        web.destroy()
        super.onDestroy()
    }
}
