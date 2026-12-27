package icu.xperia.music.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import icu.xperia.music.data.Backup
import icu.xperia.music.data.History
import icu.xperia.music.tg.SavedFiles
import icu.xperia.music.tg.human
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.File
import java.io.InputStream
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Перенос статистики: файл понимает и плагин Max Music Stats, и наша прога на другом телефоне. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TransferScreen(onBack: () -> Unit) {
    val td = LocalTd.current
    val toast = LocalToast.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<List<SavedFiles.Found>?>(null) }
    var change by remember { mutableStateOf<Backup.Change?>(null) }
    val c = MaterialTheme.colorScheme

    fun act(block: suspend () -> Unit) {
        if (busy) return
        busy = true; error = null
        scope.launch {
            try { block() } catch (e: CancellationException) { throw e }
            catch (_: JSONException) { error = "Это не файл статистики" }
            catch (e: Exception) { error = e.human() }
            finally { busy = false }
        }
    }
    fun name() = "music_stats_${LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))}.ms_backup"
    suspend fun export() = withContext(Dispatchers.IO) { Backup.write(History.since(0), ZoneId.systemDefault()) }
    suspend fun load(open: () -> InputStream) {
        change = withContext(Dispatchers.IO) {
            val bytes = open().use { it.readBytes() }
            require(bytes.size < 60_000_000) { "Файл слишком большой" }
            Backup.merge(History.since(0), Backup.read(bytes.decodeToString(), ZoneId.systemDefault()), ZoneId.systemDefault())
        }
    }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        if (uri != null) act {
            val text = export()
            withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.encodeToByteArray()) } }
            toast("Статистика сохранена")
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) act { load { context.contentResolver.openInputStream(uri)!! } }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = LocalBottom.current + 24.dp)) {
        Header("Перенос статистики", onBack)
        Text("Файл подходит и для нашей проги на другом телефоне, и для плагина Max Music Stats.", Modifier.padding(horizontal = 20.dp),
            style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant)
        if (busy) LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp))
        error?.let { Text(it, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = c.error) }

        Heading("Сохранить")
        GroupRow(0, 2, "Отправить в «Избранное»", "Файл придёт тебе в Telegram", leading = { Badge(Icons.Rounded.Bookmark) }, onClick = {
            act {
                val text = export()
                val file = withContext(Dispatchers.IO) {
                    val dir = File(context.cacheDir, "stats").apply { deleteRecursively(); mkdirs() }
                    File(dir, name()).apply { writeText(text) }
                }
                SavedFiles.send(td, file)
                toast("Отправлено в «Избранное»")
            }
        })
        GroupRow(1, 2, "Сохранить на телефон", "Выбрать папку", leading = { Badge(Icons.Rounded.Save) }, onClick = { save.launch(name()) })

        Heading("Загрузить")
        val files = found
        val rows = 2 + (files?.size ?: 0)
        GroupRow(0, rows, "Найти в «Избранном»", if (files != null && files.isEmpty()) "Файлов статистики там нет" else "Последние файлы .ms_backup", leading = { Badge(Icons.Rounded.Search) },
            onClick = { act { found = SavedFiles.find(td) } })
        files?.forEachIndexed { i, f ->
            val at = Instant.ofEpochSecond(f.date.toLong()).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d.MM.yyyy, HH:mm"))
            GroupRow(i + 1, rows, at, f.name, leading = { Badge(Icons.Rounded.Description, color = c.tertiaryContainer, tint = c.onTertiaryContainer) }, onClick = {
                act {
                    val path = td.download(f.file) ?: throw IllegalStateException("Не удалось скачать файл")
                    load { File(path).inputStream() }
                }
            })
        }
        GroupRow(rows - 1, rows, "Выбрать файл", "С телефона", leading = { Badge(Icons.Rounded.FolderOpen) }, onClick = { pick.launch(arrayOf("*/*")) })

        Heading("Как перенести")
        Step("1", "Из проги в плагин: отправь файл в «Избранное», открой его в exteraGram и подтверди импорт.")
        Step("2", "Из плагина в прогу: в настройках плагина нажми экспорт в «Избранное», потом здесь «Найти в „Избранном“».")
        Step("3", "Ничего не сотрётся, а повторная загрузка того же файла не посчитает всё дважды.")
    }

    change?.let { ch ->
        if (ch.add.isEmpty()) Confirm("Всё уже есть", "В этом файле нет ничего нового.", "Понятно", { change = null }) {}
        else Confirm("Загрузить статистику?", "Добавится: ${plural(ch.plays.coerceAtLeast(0), "прослушивание", "прослушивания", "прослушиваний")}, ${hours(ch.ms.coerceAtLeast(0))}. То, что уже есть, останется.", "Загрузить", { change = null }) {
            act { withContext(Dispatchers.IO) { History.apply(ch) }; toast("Статистика загружена") }
        }
    }
}

/** Пронумерованный шаг инструкции. */
@Composable
internal fun Step(number: String, text: String) = Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 7.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    val c = MaterialTheme.colorScheme
    Bubble(number)
    Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
}

/** Заголовок экрана с кнопкой «назад». */
@Composable
internal fun Header(title: String, onBack: (() -> Unit)?) = Row(Modifier.padding(16.dp, 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    if (onBack != null) Round(Icons.AutoMirrored.Rounded.ArrowBack, "Назад", false, onBack)
    Text(title, style = MaterialTheme.typography.headlineMedium)
}
