package `fun`.tatarhost.tgfarmmanager

import android.app.Activity
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import org.json.JSONObject

data class TgChat(
    val id: Long,
    val title: String,
    val kind: String,
    val unreadCount: Int = 0,
    val lastMessage: String = ""
)
data class TgMessage(val id: Long, val text: String, val outgoing: Boolean, val date: Int)

class GramJsGateway(
    private val activity: Activity,
    private val onAuthorization: (String) -> Unit,
    private val onChats: (List<TgChat>) -> Unit,
    private val onMessages: (List<TgMessage>) -> Unit,
    private val onError: (String) -> Unit,
    private val onQrCode: (String) -> Unit = {}
) {
    private val vault = SessionVault(activity)
    private var pageReady = false
    private var pendingConnect: String? = null
    private val assetLoader = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(activity))
        .build()

    val webView: WebView = WebView(activity).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = false
        settings.allowFileAccess = true
        settings.allowContentAccess = false
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        alpha = 0f
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        addJavascriptInterface(Bridge(), "AndroidBridge")
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: android.webkit.WebResourceRequest) =
                assetLoader.shouldInterceptRequest(request.url)

        }
    }

    init {
        (activity.window.decorView as? ViewGroup)?.addView(webView, FrameLayout.LayoutParams(1, 1))
        webView.loadUrl("https://appassets.androidplatform.net/assets/mtproto/index.html")
    }

    private inner class Bridge {
        @JavascriptInterface
        fun emit(raw: String) {
            try {
                val json = JSONObject(raw)
                when (json.optString("type")) {
                    "bridge_ready" -> {
                        pageReady = true
                        pendingConnect?.let { start ->
                            pendingConnect = null
                            launchConnect(start)
                        }
                    }
                    "state" -> {
                        val state = when (json.optString("state")) {
                            "connecting" -> "authorizationStateWaitTdlibParameters"
                            "ready" -> "authorizationStateReady"
                            "qr" -> "authorizationStateWaitOtherDeviceConfirmation"
                            else -> "notStarted"
                        }
                        activity.runOnUiThread { onAuthorization(state) }
                    }
                    "auth_prompt" -> {
                        val state = when (json.optString("kind")) {
                            "phone" -> "authorizationStateWaitPhoneNumber"
                            "code" -> "authorizationStateWaitCode"
                            "password" -> "authorizationStateWaitPassword"
                            "email" -> "authorizationStateWaitEmailAddress"
                            "email_code" -> "authorizationStateWaitEmailCode"
                            "names" -> "authorizationStateWaitRegistration"
                            else -> "notStarted"
                        }
                        activity.runOnUiThread { onAuthorization(state) }
                    }
                    "qr" -> {
                        val dataUrl = json.optString("dataUrl")
                        activity.runOnUiThread { onQrCode(dataUrl) }
                    }
                    "session" -> vault.save(json.optString("value"))
                    "dialogs" -> {
                        val items = json.optJSONArray("items") ?: return
                        val chats = (0 until items.length()).mapNotNull { index ->
                            val item = items.optJSONObject(index) ?: return@mapNotNull null
                            TgChat(
                                item.optString("id").toLongOrNull() ?: return@mapNotNull null,
                                item.optString("title", "Telegram"),
                                item.optString("kind", "other"),
                                item.optInt("unreadCount"),
                                item.optString("lastMessage")
                            )
                        }
                        activity.runOnUiThread { onChats(chats) }
                    }
                    "messages" -> {
                        val items = json.optJSONArray("items") ?: return
                        val messages = (0 until items.length()).mapNotNull { index ->
                            val item = items.optJSONObject(index) ?: return@mapNotNull null
                            TgMessage(
                                item.optString("id").toLongOrNull() ?: return@mapNotNull null,
                                item.optString("text"),
                                item.optBoolean("outgoing"),
                                item.optInt("date")
                            )
                        }
                        activity.runOnUiThread { onMessages(messages) }
                    }
                    "error", "notice" -> {
                        val message = json.optString("message", "Ошибка MTProto")
                        activity.runOnUiThread { onError(message) }
                    }
                }
            } catch (error: Exception) {
                activity.runOnUiThread { onError(error.message ?: "Ошибка моста Telegram") }
            }
        }
    }

    fun connect(id: Int, hash: String, databaseKey: String = "") = connect()

    fun connect() {
        val saved = vault.load().orEmpty()
        if (!pageReady) {
            pendingConnect = saved
            return
        }
        launchConnect(saved)
    }

    private fun launchConnect(session: String) {
        val script = "window.TelegramEngine && window.TelegramEngine.connect(${JSONObject.quote(session)});"
        webView.post { webView.evaluateJavascript(script, null) }
    }

    private fun provide(kind: String, value: String) {
        val script = "window.TelegramEngine && window.TelegramEngine.provide(${JSONObject.quote(kind)}, ${JSONObject.quote(value)});"
        webView.post { webView.evaluateJavascript(script, null) }
    }

    fun sendPhone(phone: String) = provide("phone", phone.trim())
    fun sendCode(code: String) = provide("code", code.trim())
    fun sendPassword(password: String) = provide("password", password)
    fun sendEmail(email: String) = provide("email", email.trim())
    fun sendEmailCode(code: String) = provide("email_code", code.trim())
    fun sendRegistration(firstName: String, lastName: String) {
        val names = org.json.JSONArray().put(firstName.trim()).put(lastName.trim()).toString()
        provide("names", names)
    }

    private fun call(method: String, args: String) {
        val script = "window.TelegramEngine && window.TelegramEngine.$method($args);"
        webView.post { webView.evaluateJavascript(script, null) }
    }

    fun loadChats() = call("refreshDialogs", "")
    fun searchAndOpen(username: String) = call("searchAndOpen", JSONObject.quote(username))
    fun openChat(id: Long) = call("openChat", JSONObject.quote(id.toString()))
    fun sendText(id: Long, text: String) = call("sendText", "${JSONObject.quote(id.toString())}, ${JSONObject.quote(text)}")
    fun archiveChat(id: Long) = call("archiveChat", JSONObject.quote(id.toString()))
    fun unarchiveChat(id: Long) = archiveChat(id)
    fun muteChat(id: Long, mute: Boolean) = call("muteChat", "${JSONObject.quote(id.toString())}, $mute")

    fun close() {
        runCatching { call("close", "") }
        webView.stopLoading()
        webView.removeJavascriptInterface("AndroidBridge")
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
    }
}
