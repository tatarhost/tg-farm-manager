package `fun`.tatarhost.tgfarmmanager

import android.content.Context
import org.drinkless.tdlib.JsonClient
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

data class TgChat(
    val id: Long,
    val title: String,
    val kind: String,
    val unreadCount: Int = 0,
    val lastMessage: String = ""
)

data class TgMessage(val id: Long, val text: String, val outgoing: Boolean, val date: Int)

class TdLibGateway(
    private val context: Context,
    private val onAuthorization: (String) -> Unit,
    private val onChats: (List<TgChat>) -> Unit,
    private val onMessages: (List<TgMessage>) -> Unit,
    private val onError: (String) -> Unit,
    private val onQrLink: (String) -> Unit = {}
) {
    private var clientId = -1
    private val running = AtomicBoolean(false)
    private val chats = LinkedHashMap<Long, TgChat>()
    private val botUsers = HashSet<Long>()
    private val userIdsByChat = HashMap<Long, Long>()
    private val messages = ArrayList<TgMessage>()
    private var currentChatId = 0L
    private var pendingSearchOpen = false
    private var initialSyncComplete = false
    private var apiId = 0
    private var apiHash = ""

    fun connect(id: Int, hash: String, databaseKey: String) {
        if (running.get()) return
        apiId = id
        apiHash = hash
        try {
            clientId = JsonClient.createClientId()
            running.set(true)
            thread(name = "tdlib-receiver", isDaemon = true) {
                while (running.get()) {
                    try {
                        val response = JsonClient.receive(1.0) ?: continue
                        handle(JSONObject(response), databaseKey)
                    } catch (e: Exception) {
                        if (running.get()) onError(e.message ?: "Ошибка TDLib")
                    }
                }
            }
            send(JSONObject().put("@type", "getAuthorizationState"))
        } catch (e: UnsatisfiedLinkError) {
            running.set(false)
            onError("Нативная библиотека TDLib не загружена: ${e.message}")
        } catch (e: Exception) {
            running.set(false)
            onError(e.message ?: "Не удалось запустить TDLib")
        }
    }

    private fun handle(update: JSONObject, databaseKey: String) {
        when (update.optString("@type")) {
            "updateAuthorizationState" -> {
                val state = update.optJSONObject("authorization_state")?.optString("@type") ?: "unknown"
                onAuthorization(state)
                if (state == "authorizationStateWaitOtherDeviceConfirmation") {
                    val link = update.optJSONObject("authorization_state")?.optString("link").orEmpty()
                    if (link.isNotBlank()) onQrLink(link)
                }
                when (state) {
                    "authorizationStateWaitTdlibParameters" -> {
                        val files = File(context.filesDir, "tdlib-files").apply { mkdirs() }
                        val database = File(context.filesDir, "tdlib-db").apply { mkdirs() }
                        send(JSONObject().put("@type", "setTdlibParameters")
                            .put("parameters", JSONObject()
                                .put("database_directory", database.absolutePath)
                                .put("files_directory", files.absolutePath)
                                .put("use_file_database", true)
                                .put("use_chat_info_database", true)
                                .put("use_message_database", true)
                                .put("use_secret_chats", false)
                                .put("api_id", apiId)
                                .put("api_hash", apiHash)
                                .put("system_language_code", "ru")
                                .put("device_model", android.os.Build.MODEL ?: "Android")
                                .put("system_version", android.os.Build.VERSION.RELEASE ?: "Android")
                                .put("application_version", "0.2.0")
                                .put("enable_storage_optimizer", true)
                                .put("ignore_file_names", false)))
                    }
                    "authorizationStateWaitEncryptionKey" ->
                        send(JSONObject().put("@type", "checkDatabaseEncryptionKey").put("encryption_key", databaseKey))
                    "authorizationStateReady" -> loadChats()
                }
            }
            "updateNewChat" -> update.optJSONObject("chat")?.let { saveChat(it, initialSyncComplete) }
            "updateNewMessage" -> update.optJSONObject("message")?.let { saveMessage(it) }
            "updateChatTitle", "updateChatLastMessage", "updateChatUnreadMentionCount",
            "updateChatReadInbox", "updateChatNotificationSettings" -> {
                val id = update.optLong("chat_id")
                if (id != 0L) send(JSONObject().put("@type", "getChat").put("chat_id", id))
            }
            "updateUser" -> {
                val user = update.optJSONObject("user")
                if (user != null && user.optBoolean("is_bot")) {
                    val userId = user.optLong("id")
                    botUsers.add(userId)
                    userIdsByChat.filterValues { it == userId }.keys.forEach { id ->
                        chats[id]?.let { chats[id] = it.copy(kind = "bot") }
                    }
                    publishChats()
                }
            }
            "chat" -> {
                saveChat(update, false)
                if (pendingSearchOpen) {
                    pendingSearchOpen = false
                    openChat(update.optLong("id"))
                }
            }
            "chats" -> {
                val ids = update.optJSONArray("chat_ids")
                if (ids != null) for (i in 0 until ids.length()) {
                    val id = ids.optLong(i)
                    if (id != 0L) send(JSONObject().put("@type", "getChat").put("chat_id", id))
                }
                initialSyncComplete = true
            }
            "messages" -> {
                messages.clear()
                val items = update.optJSONArray("messages")
                if (items != null) for (i in 0 until items.length()) {
                    items.optJSONObject(i)?.let { messages.add(parseMessage(it)) }
                }
                publishMessages()
            }
            "error" -> onError("${update.optInt("code")}: ${update.optString("message")}")
        }
    }

    private fun saveChat(chat: JSONObject, applyRules: Boolean) {
        val id = chat.optLong("id")
        if (id == 0L) return
        val type = chat.optJSONObject("type")
        val typeName = type?.optString("@type") ?: ""
        val userId = if (typeName == "chatTypePrivate") type.optLong("user_id") else 0L
        if (userId != 0L) userIdsByChat[id] = userId
        val kind = when {
            userId != 0L && botUsers.contains(userId) -> "bot"
            typeName == "chatTypeSupergroup" && type?.optBoolean("is_channel") == true -> "channel"
            typeName == "chatTypeSupergroup" || typeName == "chatTypeBasicGroup" -> "group"
            userId != 0L -> "private"
            else -> "other"
        }
        val content = chat.optJSONObject("last_message")?.optJSONObject("content")
        val last = content?.optJSONObject("text")?.optString("text")
            ?: content?.optJSONObject("caption")?.optString("text") ?: ""
        chats[id] = TgChat(id, chat.optString("title", "Чат"), kind, chat.optInt("unread_count"), last)
        publishChats()
        if (applyRules) applyNewChatRules(chats[id]!!)
    }

    private fun saveMessage(message: JSONObject) {
        if (message.optLong("chat_id") != currentChatId) return
        messages.add(0, parseMessage(message))
        if (messages.size > 100) messages.removeAt(messages.lastIndex)
        publishMessages()
    }

    private fun parseMessage(message: JSONObject): TgMessage {
        val content = message.optJSONObject("content")
        val type = content?.optString("@type") ?: ""
        val text = when (type) {
            "messageText" -> content?.optJSONObject("text")?.optString("text").orEmpty()
            "messagePhoto" -> content?.optJSONObject("caption")?.optString("text")?.ifBlank { "Фото" } ?: "Фото"
            "messageVideo" -> content?.optJSONObject("caption")?.optString("text")?.ifBlank { "Видео" } ?: "Видео"
            "messageDocument" -> content?.optJSONObject("caption")?.optString("text")?.ifBlank { "Файл" } ?: "Файл"
            else -> if (type.isBlank()) "Сообщение" else "[${type.removePrefix("message")}]"
        }
        return TgMessage(message.optLong("id"), text, message.optBoolean("is_outgoing"), message.optInt("date"))
    }

    private fun applyNewChatRules(chat: TgChat) {
        val prefs = context.getSharedPreferences("farm_settings", Context.MODE_PRIVATE)
        val excluded = prefs.getStringSet("whitelist_ids", emptySet())?.contains(chat.id.toString()) == true
        if (excluded) return
        if (prefs.getBoolean("auto_archive_${chat.kind}", false)) archiveChat(chat.id)
        if (prefs.getBoolean("auto_mute_${chat.kind}", false)) muteChat(chat.id, true)
    }

    private fun publishChats() {
        onChats(chats.values.sortedWith(compareByDescending<TgChat> { it.unreadCount }.thenBy { it.title.lowercase() }))
    }

    private fun publishMessages() = onMessages(messages.toList())

    fun requestQrLogin() = send(JSONObject().put("@type", "requestQrCodeAuthentication").put("other_user_ids", org.json.JSONArray()))

    fun sendPhone(phone: String) = send(JSONObject().put("@type", "setAuthenticationPhoneNumber")
        .put("phone_number", phone.trim()).put("settings", JSONObject.NULL))
    fun sendCode(code: String) = send(JSONObject().put("@type", "checkAuthenticationCode").put("code", code.trim()))
    fun sendPassword(password: String) = send(JSONObject().put("@type", "checkAuthenticationPassword").put("password", password))
    fun sendRegistration(firstName: String, lastName: String) {
        send(JSONObject().put("@type", "registerUser")
            .put("first_name", firstName.trim())
            .put("last_name", lastName.trim()))
    }

    fun loadChats() {
        send(JSONObject().put("@type", "loadChats")
            .put("chat_list", JSONObject().put("@type", "chatListMain")).put("limit", 100))
    }

    fun searchAndOpen(username: String) {
        val name = username.trim().removePrefix("@")
        if (name.isBlank()) return
        pendingSearchOpen = true
        send(JSONObject().put("@type", "searchPublicChat").put("username", name))
    }

    fun openChat(id: Long) {
        if (id == 0L) return
        currentChatId = id
        messages.clear()
        publishMessages()
        send(JSONObject().put("@type", "openChat").put("chat_id", id))
        send(JSONObject().put("@type", "getChatHistory").put("chat_id", id)
            .put("from_message_id", 0).put("offset", 0).put("limit", 40).put("only_local", false))
    }

    fun sendText(id: Long, text: String) {
        if (text.isBlank()) return
        val content = JSONObject().put("@type", "inputMessageText")
            .put("text", JSONObject().put("@type", "formattedText").put("text", text).put("entities", org.json.JSONArray()))
        send(JSONObject().put("@type", "sendMessage").put("chat_id", id)
            .put("input_message_content", content))
    }

    fun archiveChat(id: Long) = send(JSONObject().put("@type", "addChatToList")
        .put("chat_id", id).put("chat_list", JSONObject().put("@type", "chatListArchive")))

    fun unarchiveChat(id: Long) = send(JSONObject().put("@type", "addChatToList")
        .put("chat_id", id).put("chat_list", JSONObject().put("@type", "chatListMain")))

    fun muteChat(id: Long, mute: Boolean) {
        val settings = JSONObject().put("@type", "chatNotificationSettings")
            .put("use_default_mute_for", false).put("mute_for", if (mute) 31536000 else 0)
            .put("use_default_sound", true).put("sound_id", 0)
            .put("use_default_show_preview", true).put("show_preview", true)
            .put("use_default_mute_stories", true).put("mute_stories", false)
            .put("use_default_story_sound", true).put("story_sound_id", 0)
            .put("use_default_show_story_poster", true).put("show_story_poster", true)
            .put("use_default_disable_pinned_message_notifications", true)
            .put("disable_pinned_message_notifications", false)
            .put("use_default_disable_mention_notifications", true)
            .put("disable_mention_notifications", false)
        send(JSONObject().put("@type", "setChatNotificationSettings").put("chat_id", id)
            .put("notification_settings", settings))
    }

    private fun send(request: JSONObject) {
        if (clientId < 0 || !running.get()) return
        try { JsonClient.send(clientId, request.toString()) }
        catch (e: Exception) { onError(e.message ?: "Не удалось отправить запрос") }
    }

    fun close() { running.set(false) }
}
