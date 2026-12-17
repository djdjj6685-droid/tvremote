package com.example.tvremote

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.view.KeyEvent
import android.webkit.JavascriptInterface
import android.webkit.WebView

class MainActivity : Activity() {
    private lateinit var tv: TvClient
    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF0B0C10.toInt()
        window.navigationBarColor = 0xFF0B0C10.toInt()
        tv = TvClient(this)
        web = WebView(this)
        web.setBackgroundColor(0xFF0B0C10.toInt())
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.isLongClickable = false
        web.setOnLongClickListener { true }
        web.addJavascriptInterface(Bridge(), "Android")
        web.loadUrl("file:///android_asset/index.html")
        setContentView(web)
    }

    override fun onStart() { super.onStart(); tv.start() }
    override fun onStop() { super.onStop(); tv.stop() }

    // Кнопки громкости телефона управляют громкостью телевизора
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP -> { tv.key("KEY_VOLUP"); true }
        KeyEvent.KEYCODE_VOLUME_DOWN -> { tv.key("KEY_VOLDOWN"); true }
        else -> super.onKeyDown(keyCode, event)
    }

    inner class Bridge {
        @JavascriptInterface fun key(k: String): Boolean = tv.key(k)
        @JavascriptInterface fun text(t: String): Boolean = tv.text(t)
        @JavascriptInterface fun app(id: String): Boolean = tv.app(id)
        @JavascriptInterface fun status(): String = tv.state
        @JavascriptInterface fun getIp(): String = tv.ip
        @JavascriptInterface fun setIp(v: String) { tv.ip = v; tv.reconnect() }
        @JavascriptInterface fun reconnect() { tv.reconnect() }
    }
}
