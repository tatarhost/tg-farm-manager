package `fun`.tatarhost.tgfarmmanager

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipInputStream

private data class LocalPlugin(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val author: String,
    val permissions: List<String>,
    val folder: File
)

private fun installedPlugins(context: Context): List<LocalPlugin> {
    val root = File(context.filesDir, "plugins")
    return root.listFiles()?.filter { it.isDirectory }?.mapNotNull { folder ->
        runCatching {
            val manifestFile = File(folder, "manifest.json")
            if (!manifestFile.isFile) return@runCatching null
            val json = JSONObject(manifestFile.readText())
            val id = json.getString("id")
            if (!id.matches(Regex("[a-zA-Z0-9.-]{3,80}"))) return@runCatching null
            val perms = json.optJSONArray("permissions")
            LocalPlugin(
                id = id,
                name = json.optString("name", id),
                version = json.optString("version", "0.0.0"),
                description = json.optString("description", "Без описания"),
                author = json.optString("author", "Неизвестен"),
                permissions = (0 until (perms?.length() ?: 0)).map { perms!!.optString(it) },
                folder = folder
            )
        }.getOrNull()
    }?.sortedBy { it.name.lowercase() } ?: emptyList()
}

private fun importPluginZip(context: Context, uri: Uri): String {
    val root = File(context.filesDir, "plugins").apply { mkdirs() }
    val staging = File(root, ".installing-${System.nanoTime()}").apply { mkdirs() }
    try {
        var total = 0L
        context.contentResolver.openInputStream(uri).use { raw ->
            requireNotNull(raw) { "Не удалось открыть ZIP" }
            ZipInputStream(raw).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name.replace('\\\\', '/')
                    require(!name.startsWith("/") && name.split('/').none { it == ".." }) { "Недопустимый путь в архиве" }
                    if (!entry.isDirectory) {
                        total += entry.size.coerceAtLeast(0)
                        require(total <= 2L * 1024 * 1024) { "Пакет больше 2 МБ" }
                        val out = File(staging, name).canonicalFile
                        require(out.path.startsWith(staging.canonicalPath + File.separator)) { "Недопустимый путь" }
                        out.parentFile?.mkdirs()
                        out.outputStream().use { output ->
                            val buffer = ByteArray(8192)
                            while (true) {
                                val count = zip.read(buffer)
                                if (count < 0) break
                                total += count
                                require(total <= 2L * 1024 * 1024) { "Пакет больше 2 МБ" }
                                output.write(buffer, 0, count)
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }
        }
        val manifest = File(staging, "manifest.json")
        require(manifest.isFile) { "В ZIP нет manifest.json в корне" }
        val json = JSONObject(manifest.readText())
        val id = json.getString("id")
        require(id.matches(Regex("[a-zA-Z0-9.-]{3,80}"))) { "Некорректный ID плагина" }
        require(json.optString("name").isNotBlank()) { "Не указано название" }
        require(json.optString("entry", "index.js") == "index.js") { "Поддерживается только entry: index.js" }
        require(File(staging, "index.js").isFile) { "В ZIP нет index.js" }
        val iconName = json.optString("icon", "icon.png")
        require(iconName in listOf("icon.png", "icon.webp")) { "Иконка должна называться icon.png или icon.webp" }
        require(File(staging, iconName).isFile) { "В ZIP нет файла иконки $iconName" }
        val permissions = json.optJSONArray("permissions")
        val allowed = setOf("chats.read", "messages.read", "chats.archive", "chats.mute", "messages.send", "ui.notify", "storage.local")
        for (i in 0 until (permissions?.length() ?: 0)) {
            require(permissions!!.optString(i) in allowed) { "Неизвестное разрешение: ${permissions.optString(i)}" }
        }
        val destination = File(root, id)
        if (destination.exists()) destination.deleteRecursively()
        require(staging.renameTo(destination)) { "Не удалось сохранить пакет" }
        return "Добавлен пакет «${json.optString("name")}». Код сохранён для проверки, но пока не исполняется."
    } catch (e: Exception) {
        staging.deleteRecursively()
        throw e
    }
}

@Composable
fun PluginManagerScreen() {
    val context = LocalContext.current
    var plugins by remember { mutableStateOf(installedPlugins(context)) }
    var message by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<LocalPlugin?>(null) }
    val prefs = remember { context.getSharedPreferences("plugin_settings", Context.MODE_PRIVATE) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            message = runCatching { importPluginZip(context, uri) }
                .getOrElse { "Ошибка установки: ${it.message ?: "неизвестная ошибка"}" }
            plugins = installedPlugins(context)
        }
    }

    Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("Плагины", style = MaterialTheme.typography.headlineLarge)
                Text("Расширения и управление доступом", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FilledTonalButton(onClick = { picker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }) {
                Icon(Icons.Default.Add, null)
                Spacer(Modifier.width(6.dp))
                Text("Импорт")
            }
        }
        Card {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row {
                    Icon(Icons.Default.Extension, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("Онлайн-каталог", style = MaterialTheme.typography.titleMedium)
                }
                Text("Каталог публикаций подключим следующим этапом. Сейчас можно импортировать ZIP-пакет и проверить его manifest и запрашиваемые разрешения.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (message.isNotBlank()) {
            AssistChip(onClick = { message = "" }, label = { Text(message, maxLines = 2) })
        }
        Text("Установлено: ${plugins.size}", style = MaterialTheme.typography.titleMedium)
        if (plugins.isEmpty()) {
            Card {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Пока нет плагинов", style = MaterialTheme.typography.titleMedium)
                    Text("Импортируй ZIP с manifest.json, index.js и иконкой. Перед установкой проверяй автора и исходный код.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(plugins, key = { it.id }) { plugin ->
                val enabled = prefs.getBoolean("enabled_${plugin.id}", false)
                Card {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(plugin.name, style = MaterialTheme.typography.titleMedium)
                                Text("v${plugin.version} • ${plugin.author}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("Импортирован", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Text(plugin.description, style = MaterialTheme.typography.bodySmall)
                        Text("Разрешения: ${plugin.permissions.joinToString().ifBlank { "не запрошены" }}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { selected = plugin }) { Text("Подробнее") }
                            TextButton(onClick = {
                                plugin.folder.deleteRecursively()
                                plugins = installedPlugins(context)
                                message = "Плагин удалён"
                            }) {
                                Icon(Icons.Default.Delete, null)
                                Text("Удалить")
                            }
                        }
                    }
                }
            }
        }
    }
    selected?.let { plugin ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(plugin.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(plugin.description)
                    Text("Автор: ${plugin.author}")
                    Text("Версия: ${plugin.version}")
                    Text("Запрошенные разрешения:")
                    plugin.permissions.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                    Text("Код пока не исполняется. Это безопасное хранилище пакета для проверки исходников; подключение sandbox и Plugin API — следующий этап.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { selected = null }) { Text("Закрыть") } }
        )
    }
}
