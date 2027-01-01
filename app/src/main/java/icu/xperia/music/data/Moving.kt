package icu.xperia.music.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import icu.xperia.music.App
import icu.xperia.music.AppIcon
import icu.xperia.music.BuildConfig
import icu.xperia.music.MainActivity
import icu.xperia.music.player.PlaybackService
import icu.xperia.music.player.Playback
import icu.xperia.music.tg.Accounts
import icu.xperia.music.tg.human
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Полный перенос: входы в аккаунты, настройки, плагины, статистика, плейлисты и тексты одним файлом под паролем.
 * Скачанная музыка и обложки не едут, они докачаются.
 */
object Moving {
    sealed interface Stage {
        data object Idle : Stage
        data class Working(val text: String) : Stage
        /** Файл сохранён. Теперь человек решает, переезжает он или это копия про запас. */
        data object Saved : Stage
        /** Переехали: эта копия к Telegram больше не подключается. */
        data object Left : Stage
        data class Failed(val text: String) : Stage
    }

    val stage = MutableStateFlow<Stage>(Stage.Idle)

    private val app get() = App.instance
    private val home get() = app.dataDir
    private val incoming get() = File(app.noBackupFilesDir, "incoming")
    private val ready get() = File(app.noBackupFilesDir, "incoming.ready")
    private val moving get() = File(app.noBackupFilesDir, "incoming.moving")
    private val left get() = File(app.noBackupFilesDir, "left")
    private const val META = "about.json"
    private val ROOTS = setOf("files", "databases", "shared_prefs")

    /** Папку Python Android собирает сам из APK, остальное временное. */
    private fun keep(name: String) = !name.startsWith("files/chaquopy/") && !name.endsWith(".tmp") && name != "files/crash.txt" && name != "files/profileInstalled" &&
        !Regex("files/tdlib_\\d+/files/.*").matches(name) && !name.endsWith("-shm")

    fun save(to: Uri, password: String) {
        if (stage.value != Stage.Idle) return
        stage.value = Stage.Working("Закрываю соединение с Telegram")
        App.scope.launch {
            var written = false
            try {
                withContext(Dispatchers.Main) { Playback.hush() }
                delay(700) // последние записи статистики и очереди
                Accounts.sleep()
                stage.value = Stage.Working("Собираю и шифрую")
                withContext(Dispatchers.IO) {
                    File(home, "shared_prefs").list().orEmpty().filter { it.endsWith(".xml") }.forEach {
                        app.getSharedPreferences(it.removeSuffix(".xml"), Context.MODE_PRIVATE).edit().putLong("saved_at", System.currentTimeMillis()).commit()
                    }
                    val about = File(home, META)
                    about.writeText(JSONObject().put("package", app.packageName).put("version", BuildConfig.VERSION_CODE).put("icon", AppIcon.current.value.key).toString())
                    try {
                        val names = ROOTS.flatMap { root -> File(home, root).walkTopDown().filter { it.isFile }.map { it.relativeTo(home).path }.toList() }.filter(::keep)
                        app.contentResolver.openOutputStream(to, "wt")!!.use { Sealed.pack(home, listOf(META) + names, password, it) }
                    } finally { about.delete() }
                }
                written = true
                stage.value = Stage.Saved
            } catch (e: Exception) {
                stage.value = Stage.Failed(e.human())
            } finally { if (!written) Accounts.wake() }
        }
    }

    /** Файл был копией про запас, или после переезда решили вернуться. */
    fun stay() {
        left.delete()
        Accounts.backToSettings = true
        Accounts.wake()
        stage.value = Stage.Idle
    }

    fun leave() { left.createNewFile(); stage.value = Stage.Left }

    /** Проверяет файл целиком и только потом перезапускает приложение: данные подменятся при запуске, пока их никто не открыл. */
    fun load(from: Uri, password: String) {
        if (stage.value != Stage.Idle) return
        stage.value = Stage.Working("Расшифровываю и проверяю")
        App.scope.launch(Dispatchers.IO) {
            try {
                ready.delete(); incoming.deleteRecursively(); incoming.mkdirs()
                app.contentResolver.openInputStream(from)!!.buffered().use { Sealed.unpack(it, password, incoming, ROOTS + META) }
                val about = JSONObject(File(incoming, META).readText())
                require(about.getInt("version") <= BuildConfig.VERSION_CODE) { "Файл из более новой версии. Сначала обнови это приложение" }
                ready.createNewFile()
                stage.value = Stage.Working("Перезапускаюсь")
                withContext(Dispatchers.Main) { Playback.hush(); app.stopService(Intent(app, PlaybackService::class.java)) }
                Accounts.sleep()
                app.startActivity(Intent.makeRestartActivityTask(Intent(app, MainActivity::class.java).component))
                delay(300)
                Runtime.getRuntime().exit(0)
            } catch (e: Exception) {
                ready.delete(); incoming.deleteRecursively()
                stage.value = Stage.Failed(e.human())
                Accounts.wake()
            }
        }
    }

    /** Самое первое при запуске, раньше настроек и баз. Если прервут посередине, в следующий раз продолжит. */
    fun finish() {
        if (ready.exists()) {
            File(home, "databases").deleteRecursively()
            File(home, "shared_prefs").listFiles()?.forEach { it.delete() }
            app.filesDir.listFiles()?.filter { it.name != "chaquopy" }?.forEach { it.deleteRecursively() }
            left.delete()
            if (!ready.renameTo(moving)) return
        }
        if (moving.exists()) {
            ROOTS.forEach { root ->
                File(incoming, root).listFiles()?.forEach { f ->
                    val to = File(File(home, root).apply { mkdirs() }, f.name)
                    to.deleteRecursively()
                    check(f.renameTo(to)) { "Не перенёсся ${f.name}" }
                }
            }
            // Номера виджетов прошлой установки здесь ничего не значат
            app.getSharedPreferences("widgets", Context.MODE_PRIVATE).let { p -> p.edit().apply { p.all.keys.filter { it.startsWith("id/") }.forEach(::remove) }.commit() }
            runCatching { AppIcon.find(JSONObject(File(incoming, META).readText()).getString("icon"))?.let { if (it != AppIcon.current.value) AppIcon.choose(app, it) } }
            incoming.deleteRecursively()
            moving.delete()
        }
        if (left.exists()) { Accounts.asleep = true; stage.value = Stage.Left }
    }
}
