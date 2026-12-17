package com.example.tvremote

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

class TvClient(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("tv", Context.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private val client: OkHttpClient

    @Volatile var state = "offline"   // offline | waiting | ready
    @Volatile private var socket: WebSocket? = null
    @Volatile private var running = false
    private var gen = 0

    init {
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(c: Array<X509Certificate>, a: String) {}
            override fun checkServerTrusted(c: Array<X509Certificate>, a: String) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        }
        val ssl = SSLContext.getInstance("TLS")
        ssl.init(null, arrayOf<TrustManager>(trustAll), SecureRandom())
        client = OkHttpClient.Builder()
            .sslSocketFactory(ssl.socketFactory, trustAll)
            .hostnameVerifier { _, _ -> true }
            .pingInterval(10, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .build()
    }

    var ip: String
        get() = prefs.getString("ip", "") ?: ""
        set(v) { prefs.edit().putString("ip", v.trim()).apply() }

    fun start() { if (!running) { running = true; open() } }

    fun stop() {
        running = false
        gen++
        socket?.cancel()
        socket = null
        state = "offline"
    }

    fun reconnect() {
        socket?.cancel()
        socket = null
        if (running) open()
    }

    private fun open() {
        val host = ip
        if (host.isEmpty()) { state = "offline"; return }
        val my = ++gen
        val name = Base64.encodeToString("PhoneRemote".toByteArray(), Base64.NO_WRAP)
        var url = "wss://$host:8002/api/v2/channels/samsung.remote.control?name=$name"
        val token = prefs.getString("token", "") ?: ""
        if (token.isNotEmpty()) url += "&token=$token"
        state = "offline"
        socket = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                if (my == gen) state = "waiting"
            }

            override fun onMessage(ws: WebSocket, text: String) {
                if (my != gen) return
                try {
                    val d = JSONObject(text)
                    if (d.optString("event") == "ms.channel.connect") {
                        val t = d.optJSONObject("data")?.optString("token") ?: ""
                        if (t.isNotEmpty()) prefs.edit().putString("token", t).apply()
                        state = "ready"
                    }
                } catch (_: Exception) {
                }
            }

            override fun onClosing(ws: WebSocket, code: Int, reason: String) { ws.close(1000, null) }
            override fun onClosed(ws: WebSocket, code: Int, reason: String) { retry(my) }
            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) { retry(my) }
        })
    }

    private fun retry(my: Int) {
        if (my != gen) return
        state = "offline"
        if (running) handler.postDelayed({ if (my == gen && running) open() }, 2000)
    }

    private fun send(o: JSONObject): Boolean = state == "ready" && (socket?.send(o.toString()) ?: false)

    private fun remote(cmd: String, data: String, type: String) = send(
        JSONObject().put("method", "ms.remote.control").put(
            "params",
            JSONObject().put("Cmd", cmd).put("DataOfCmd", data).put("Option", "false").put("TypeOfRemote", type)
        )
    )

    fun key(k: String) = remote("Click", k, "SendRemoteKey")

    fun text(t: String) =
        remote(Base64.encodeToString(t.toByteArray(), Base64.NO_WRAP), "base64", "SendInputString")

    fun app(id: String) = send(
        JSONObject().put("method", "ms.channel.emit").put(
            "params",
            JSONObject().put("event", "ed.apps.launch").put("to", "host").put(
                "data", JSONObject().put("action_type", "DEEP_LINK").put("appId", id)
            )
        )
    )
}
