package `fun`.tatarhost.tgfarmmanager

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Ink = Color(0xFF080808)
private val Panel = Color(0xFF151515)
private val Muted = Color(0xFF929292)
private val Paper = Color(0xFFF4F4F0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("farm_settings", MODE_PRIVATE)
        setContent {
            var page by remember { mutableStateOf(0) }
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Paper,
                    onPrimary = Ink,
                    background = Ink,
                    surface = Panel,
                    onSurface = Paper,
                    secondary = Muted
                )
            ) {
                Scaffold(
                    containerColor = Ink,
                    bottomBar = {
                        NavigationBar(containerColor = Panel, contentColor = Paper) {
                            NavigationBarItem(selected = page == 0, onClick = { page = 0 },
                                icon = { Icon(Icons.Default.Chat, null) }, label = { Text("Обзор") })
                            NavigationBarItem(selected = page == 1, onClick = { page = 1 },
                                icon = { Icon(Icons.Default.Archive, null) }, label = { Text("Каналы") })
                            NavigationBarItem(selected = page == 2, onClick = { page = 2 },
                                icon = { Icon(Icons.Default.History, null) }, label = { Text("История") })
                            NavigationBarItem(selected = page == 3, onClick = { page = 3 },
                                icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Настройки") })
                        }
                    }
                ) { padding ->
                    when (page) {
                        0 -> Overview(Modifier.padding(padding), onSettings = { page = 3 })
                        1 -> PlaceholderPage(Modifier.padding(padding), "Каналы", "После подключения Telegram здесь появятся новые каналы и правила их обработки.")
                        2 -> PlaceholderPage(Modifier.padding(padding), "История", "Здесь будет журнал обнаруженных подписок и выполненных действий.")
                        else -> SettingsPage(Modifier.padding(padding), prefs)
                    }
                }
            }
        }
    }
}

@Composable
private fun Overview(modifier: Modifier = Modifier, onSettings: () -> Unit) {
    Column(modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("TG / FARM MANAGER", style = MaterialTheme.typography.labelMedium, color = Muted)
                Text("Панель", style = MaterialTheme.typography.headlineLarge, color = Paper)
            }
            IconButton(onClick = onSettings) { Icon(Icons.Default.Tune, "Настройки", tint = Paper) }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("TELEGRAM", color = Muted, style = MaterialTheme.typography.labelMedium)
                Text("Нет подключения", color = Paper, style = MaterialTheme.typography.titleLarge)
                Text("TDLib ещё не подключена. Пока это начальная версия интерфейса — авторизация и управление реальными чатами появятся после интеграции библиотеки.", color = Muted, style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = onSettings) { Text("Открыть настройки") }
            }
        }
        Text("СТАТИСТИКА", color = Muted, style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("0", "Новых каналов", Modifier.weight(1f))
            StatCard("0", "В истории", Modifier.weight(1f))
        }
        Text("БЫСТРЫЙ СТАТУС", color = Muted, style = MaterialTheme.typography.labelMedium)
        StatusLine("Автосортировка", "Настраивается")
        StatusLine("Автоархив и Mute", "Ожидают подключения")
    }
}

@Composable
private fun StatCard(value: String, label: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(value, color = Paper, style = MaterialTheme.typography.headlineMedium)
            Text(label, color = Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun StatusLine(title: String, status: String) {
    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(15.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Paper)
        Text(status, color = Muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun PlaceholderPage(modifier: Modifier, title: String, description: String) {
    Column(modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(title, color = Paper, style = MaterialTheme.typography.headlineLarge)
        Text(description, color = Muted, style = MaterialTheme.typography.bodyLarge)
        Text("Подключение аккаунта Telegram ещё не настроено.", color = Muted)
    }
}

@Composable
private fun SettingsPage(modifier: Modifier, prefs: android.content.SharedPreferences) {
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 18.dp)) {
        Text("Настройки мода", color = Paper, style = MaterialTheme.typography.headlineLarge)
        Text("ПРАВИЛА ОБРАБОТКИ", color = Muted, style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(top = 22.dp, bottom = 8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                SettingSwitch("Автоархив", "Архивировать подходящие новые каналы", "auto_archive", prefs, Icons.Default.Archive)
            }
            item {
                SettingSwitch("Автоматический Mute", "Отключать уведомления у новых каналов", "auto_mute", prefs, Icons.Default.Notifications)
            }
            item {
                SettingSwitch("Автосортировка", "Распределять каналы по отдельной категории", "auto_sort", prefs, Icons.Default.Tune)
            }
            item {
                SettingSwitch("История подписок", "Сохранять локальный журнал обнаруженных каналов", "history", prefs, Icons.Default.History)
            }
            item {
                SettingSwitch("Белый список", "Не применять правила к отмеченным чатам", "whitelist", prefs, Icons.Default.Chat)
            }
            item {
                Spacer(Modifier.height(12.dp))
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Важно", color = Paper, style = MaterialTheme.typography.titleMedium)
                        Text("Сейчас переключатели сохраняются на устройстве. Они ещё не выполняют действия в Telegram: для этого потребуется подключить и протестировать TDLib. Автоматические действия будут включаться только по твоим правилам, с исключениями для важных чатов.", color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text("TG FARM MANAGER  •  0.1.0", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    subtitle: String,
    key: String,
    prefs: android.content.SharedPreferences,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    var checked by remember { mutableStateOf(prefs.getBoolean(key, key == "history" || key == "auto_sort")) }
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Muted, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(title, color = Paper, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = checked, onCheckedChange = {
                checked = it
                prefs.edit().putBoolean(key, it).apply()
            })
        }
    }
}
