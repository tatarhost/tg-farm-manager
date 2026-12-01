package `fun`.tatarhost.tgfarmmanager

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import android.graphics.BitmapFactory
import android.util.Base64

private val Blue = Color(0xFF315F9B)
private val Ink = Color(0xFF18212B)
private val Muted = Color(0xFF697586)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val dark = androidx.compose.foundation.isSystemInDarkTheme()
            val scheme = if (android.os.Build.VERSION.SDK_INT >= 31) {
                if (dark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
            } else if (dark) darkColorScheme(primary = Color(0xFFADC7FF))
            else lightColorScheme(primary = Blue, secondary = Color(0xFF526783))
            MaterialTheme(colorScheme = scheme) {
                FarmApp(this)
            }
        }
    }
}

@Composable
private fun FarmApp(activity: MainActivity) {
    val context = LocalContext.current
    var authState by remember { mutableStateOf("notStarted") }
    var chats by remember { mutableStateOf(emptyList<TgChat>()) }
    var messages by remember { mutableStateOf(emptyList<TgMessage>()) }
    var error by remember { mutableStateOf("") }
    var qrData by remember { mutableStateOf("") }
    var page by remember { mutableIntStateOf(0) }
    var selectedChat by remember { mutableStateOf<TgChat?>(null) }

    val gateway = remember {
        GramJsGateway(
            activity = activity,
            onAuthorization = { value -> activity.runOnUiThread { authState = value } },
            onChats = { value -> activity.runOnUiThread { chats = value } },
            onMessages = { value -> activity.runOnUiThread { messages = value } },
            onError = { value -> activity.runOnUiThread { error = value } },
            onQrCode = { value -> activity.runOnUiThread { qrData = value } }
        )
    }
    DisposableEffect(Unit) { onDispose { gateway.close() } }

    if (authState != "authorizationStateReady") {
        AuthScreen(
            authState = authState,
            error = error,
            qrData = qrData,
            onConnect = {
                error = ""
                gateway.connect()
            },
            onPhone = { gateway.sendPhone(it); error = "" },
            onCode = { gateway.sendCode(it); error = "" },
            onPassword = { gateway.sendPassword(it); error = "" },
            onEmail = { gateway.sendEmail(it); error = "" },
            onEmailCode = { gateway.sendEmailCode(it); error = "" },
            onRegister = { first, last -> gateway.sendRegistration(first, last) }
        )
    } else if (selectedChat != null) {
        ConversationScreen(
            chat = selectedChat!!,
            messages = messages,
            onBack = { selectedChat = null },
            onSend = { gateway.sendText(selectedChat!!.id, it) }
        )
    } else {
        Scaffold(
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(selected = page == 0, onClick = { page = 0 },
                        icon = { Icon(Icons.Default.Chat, null) }, label = { Text("Обзор") })
                    NavigationBarItem(selected = page == 1, onClick = { page = 1 },
                        icon = { Icon(Icons.Default.Archive, null) }, label = { Text("Чаты") })
                    NavigationBarItem(selected = page == 2, onClick = { page = 2 },
                        icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Правила") })
                    NavigationBarItem(selected = page == 3, onClick = { page = 3 },
                        icon = { Icon(Icons.Default.Extension, null) }, label = { Text("Плагины") })
                }
            }
        ) { padding ->
            when (page) {
                0 -> OverviewScreen(Modifier.padding(padding), chats.size, onOpenChats = { page = 1 })
                1 -> ChatsScreen(
                    Modifier.padding(padding), chats,
                    onOpen = { chat -> selectedChat = chat; gateway.openChat(chat.id) },
                    onArchive = { gateway.archiveChat(it) },
                    onMute = { gateway.muteChat(it, true) },
                    onImportant = { id, important -> setImportant(context, id, important) },
                    onSearchBot = { gateway.searchAndOpen(it) }
                )
                2 -> RulesScreen(Modifier.padding(padding), context.getSharedPreferences("farm_settings", Context.MODE_PRIVATE))
                else -> PluginManagerScreen()
            }
        }
    }
}

@Composable
private fun AuthScreen(
    authState: String,
    error: String,
    qrData: String,
    onConnect: () -> Unit,
    onPhone: (String) -> Unit,
    onCode: (String) -> Unit,
    onPassword: (String) -> Unit,
    onEmail: (String) -> Unit,
    onEmailCode: (String) -> Unit,
    onRegister: (String, String) -> Unit
) {
    var email by remember { mutableStateOf("") }
    var emailCode by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var firstName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 30.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("TG / FARM MANAGER", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        Text("Подключение Telegram", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text("Прямое подключение к Telegram через MTProto. Авторизация и сессия хранятся на устройстве.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(22.dp))

        when (authState) {
            "notStarted" -> {
                Text("Войди в свой аккаунт, используя QR-код Telegram.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Button(onClick = onConnect, modifier = Modifier.fillMaxWidth()) { Text("Войти через Telegram") }
                Spacer(Modifier.height(12.dp))
                Text("API-ключи настроены разработчиком. Сессия хранится на устройстве в зашифрованном виде.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            "authorizationStateWaitOtherDeviceConfirmation" -> {
                Text("Открой Telegram на другом устройстве → Настройки → Устройства → Подключить устройство.")
                if (qrData.startsWith("data:image/")) {
                    val bytes = remember(qrData) { Base64.decode(qrData.substringAfter("base64,"), Base64.DEFAULT) }
                    val bitmap = remember(qrData) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
                    bitmap?.let { Image(bitmap = it, contentDescription = "QR-код входа в Telegram", modifier = Modifier.fillMaxWidth().height(260.dp)) }
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                Text("QR-код обновляется автоматически. Никому не пересылай его.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            "authorizationStateWaitPhoneNumber" -> {
                Text("Введи номер телефона аккаунта Telegram.")
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(phone, { phone = it }, Modifier.fillMaxWidth(), label = { Text("Номер телефона") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { onPhone(phone) }, modifier = Modifier.fillMaxWidth(), enabled = phone.isNotBlank()) { Text("Получить код") }
            }
            "authorizationStateWaitCode" -> {
                Text("Введи код подтверждения из Telegram.")
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(code, { code = it }, Modifier.fillMaxWidth(), label = { Text("Код") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { onCode(code) }, modifier = Modifier.fillMaxWidth(), enabled = code.isNotBlank()) { Text("Подтвердить") }
            }
            "authorizationStateWaitPassword" -> {
                Text("Для аккаунта включена двухэтапная проверка.")
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Пароль 2FA") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { onPassword(password) }, modifier = Modifier.fillMaxWidth(), enabled = password.isNotBlank()) { Text("Войти") }
            }
            "authorizationStateWaitEmailAddress" -> {
                Text("Telegram запросил почту для подтверждения входа.")
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text("Почта") }, singleLine = true)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { onEmail(email) }, modifier = Modifier.fillMaxWidth(), enabled = email.isNotBlank()) { Text("Продолжить") }
            }
            "authorizationStateWaitEmailCode" -> {
                Text("Введи код подтверждения из почты.")
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(emailCode, { emailCode = it }, Modifier.fillMaxWidth(), label = { Text("Код из почты") }, singleLine = true)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { onEmailCode(emailCode) }, modifier = Modifier.fillMaxWidth(), enabled = emailCode.isNotBlank()) { Text("Подтвердить") }
            }
            "authorizationStateReady" -> Unit
            "authorizationStateWaitTdlibParameters", "authorizationStateWaitEncryptionKey" -> {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Подключаемся к Telegram…", modifier = Modifier.padding(top = 12.dp))
            }
            "authorizationStateWaitOtherDeviceConfirmation" -> Text("Подтверди вход на другом устройстве Telegram.")
            "authorizationStateWaitRegistration" -> {
                Text("Создание аккаунта Telegram")
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(firstName, { firstName = it }, Modifier.fillMaxWidth(), label = { Text("Имя") }, singleLine = true)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(lastName, { lastName = it }, Modifier.fillMaxWidth(), label = { Text("Фамилия (необязательно)") }, singleLine = true)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { onRegister(firstName, lastName) }, modifier = Modifier.fillMaxWidth(), enabled = firstName.isNotBlank()) { Text("Зарегистрироваться") }
            }
            "authorizationStateLoggingOut", "authorizationStateClosing" -> Text("Завершение подключения…")
            else -> Text("Состояние: $authState")
        }
        AnimatedVisibility(error.isNotBlank()) {
            Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 14.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text("Не отправляй код входа, пароль или API Hash другим людям. Приложение не использует собственный сервер.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun OverviewScreen(modifier: Modifier, count: Int, onOpenChats: () -> Unit) {
    Column(modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("TG / FARM MANAGER", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text("Панель", style = MaterialTheme.typography.headlineLarge)
        Card(shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("TELEGRAM ПОДКЛЮЧЁН", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text("Аккаунт синхронизирован", style = MaterialTheme.typography.titleLarge)
                Text("Чаты загружаются напрямую через MTProto. Боты открываются как обычные диалоги — команды отправляются вручную.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                FilledTonalButton(onClick = onOpenChats) { Text("Открыть чаты") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(count.toString(), "Чатов", Modifier.weight(1f))
            StatCard("MTProto", "Движок", Modifier.weight(1f))
        }
        Text("Возможности", style = MaterialTheme.typography.titleMedium)
        StatusRow("Архив и Mute", "Действия в Telegram")
        StatusRow("Боты и группы", "Открытие диалогов")
        StatusRow("История сообщений", "Загрузка и отправка")
    }
}

@Composable
private fun StatCard(value: String, label: String, modifier: Modifier) {
    Card(modifier, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(18.dp)) {
            Text(value, style = MaterialTheme.typography.headlineMedium)
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun StatusRow(title: String, subtitle: String) {
    ListItem(headlineContent = { Text(title) }, supportingContent = { Text(subtitle) })
}

@Composable
private fun ChatsScreen(
    modifier: Modifier,
    chats: List<TgChat>,
    onOpen: (TgChat) -> Unit,
    onArchive: (Long) -> Unit,
    onMute: (Long) -> Unit,
    onImportant: (Long, Boolean) -> Unit,
    onSearchBot: (String) -> Unit
) {
    var botName by remember { mutableStateOf("") }
    Column(modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("Чаты", style = MaterialTheme.typography.headlineLarge)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(botName, { botName = it }, Modifier.weight(1f), label = { Text("Открыть бота или публичный чат") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true)
            IconButton(onClick = { onSearchBot(botName) }, enabled = botName.isNotBlank()) { Icon(Icons.Default.Search, "Найти") }
        }
        Text("${chats.size} диалогов", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(chats, key = { it.id }) { chat ->
                var important by remember(chat.id) { mutableStateOf(false) }
                Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().animateContentSize()) {
                    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { onOpen(chat) }.padding(vertical = 4.dp)) {
                            Text(chat.title, style = MaterialTheme.typography.titleSmall)
                            Text("${chat.kind.uppercase()}  •  ${chat.lastMessage.ifBlank { "Нет сообщений" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        IconButton(onClick = { important = !important; onImportant(chat.id, important) }) {
                            Icon(Icons.Default.Star, "Важный чат", tint = if (important) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onMute(chat.id) }) { Icon(Icons.Default.Notifications, "Отключить уведомления") }
                        IconButton(onClick = { onArchive(chat.id) }) { Icon(Icons.Default.Archive, "В архив") }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConversationScreen(
    chat: TgChat,
    messages: List<TgMessage>,
    onBack: () -> Unit,
    onSend: (String) -> Unit
) {
    var draft by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Column { Text(chat.title); Text(chat.kind, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Назад") } }
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), reverseLayout = true, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(messages, key = { it.id }) { message ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (message.outgoing) Arrangement.End else Arrangement.Start) {
                    Surface(color = if (message.outgoing) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(16.dp)) {
                        Text(message.text, Modifier.widthIn(max = 300.dp).padding(12.dp))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(draft, { draft = it }, Modifier.weight(1f), placeholder = { Text("Сообщение или команда боту") }, maxLines = 4)
            IconButton(onClick = { onSend(draft); draft = "" }, enabled = draft.isNotBlank()) { Icon(Icons.Default.Send, "Отправить") }
        }
    }
}

@Composable
private fun RulesScreen(modifier: Modifier, prefs: android.content.SharedPreferences) {
    val transition = rememberInfiniteTransition(label = "gear")
    val rotation by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
        label = "gearRotation"
    )
    Column(modifier.fillMaxSize().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Правила", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.weight(1f))
            Icon(Icons.Default.Settings, null, modifier = Modifier.size(30.dp).rotate(rotation), tint = MaterialTheme.colorScheme.primary)
        }
        Text("Автоматизация личных чатов", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { RuleSwitch("Архивировать каналы", "Новые каналы по мере появления", "auto_archive_channel", prefs) }
            item { RuleSwitch("Архивировать группы", "Новые группы и супергруппы", "auto_archive_group", prefs) }
            item { RuleSwitch("Архивировать ботов", "Новые диалоги с ботами", "auto_archive_bot", prefs) }
            item { RuleSwitch("Mute каналов", "Отключать уведомления у новых каналов", "auto_mute_channel", prefs) }
            item { RuleSwitch("Mute групп", "Отключать уведомления у новых групп", "auto_mute_group", prefs) }
            item { RuleSwitch("Mute ботов", "Отключать уведомления у новых ботов", "auto_mute_bot", prefs) }
            item {
                Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(top = 8.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Важные чаты", style = MaterialTheme.typography.titleMedium)
                        Text("Помечай чат звездой в списке. Такие чаты исключаются из автоархива и автоматического Mute.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(top = 4.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Ограничения", style = MaterialTheme.typography.titleMedium)
                        Text("Автоматизация применяется только к новым чатам после начальной синхронизации. Нет массовых подписок, накрутки или автоматического выполнения заданий ботов.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun RuleSwitch(title: String, subtitle: String, key: String, prefs: android.content.SharedPreferences) {
    var checked by remember(key) { mutableStateOf(prefs.getBoolean(key, false)) }
    Card(shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = {
                checked = it
                prefs.edit().putBoolean(key, it).apply()
            })
        }
    }
}

private fun setImportant(context: android.content.Context, id: Long, important: Boolean) {
    val prefs = context.getSharedPreferences("farm_settings", android.content.Context.MODE_PRIVATE)
    val ids = prefs.getStringSet("whitelist_ids", emptySet())?.toMutableSet() ?: mutableSetOf()
    if (important) ids.add(id.toString()) else ids.remove(id.toString())
    prefs.edit().putStringSet("whitelist_ids", ids).apply()
}
