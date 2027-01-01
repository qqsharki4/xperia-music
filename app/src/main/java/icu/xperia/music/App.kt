package icu.xperia.music

import android.app.Application
import icu.xperia.music.data.History
import icu.xperia.music.data.Prefs
import icu.xperia.music.data.Shelf
import icu.xperia.music.plugins.PluginHost
import icu.xperia.music.tg.Accounts
import icu.xperia.music.tg.Library
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        if (RestartActivity.here()) return
        installCrashLog()
        icu.xperia.music.data.Moving.finish()
        Prefs.init(this)
        icu.xperia.music.ui.Look.init(this)
        History.init(this)
        Shelf.init(this)
        Accounts.init()
        Library.init()
        PluginHost.init()
        Demo.init()
        icu.xperia.music.widget.Widgets.init()
    }

    /** Сменилась тема или размер шрифта: виджеты рисуем заново. */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (RestartActivity.here()) return
        icu.xperia.music.widget.Widgets.refresh()
    }

    /** Падения пишем в файл: на телефоне без компьютера иначе не узнать, что сломалось. */
    private fun installCrashLog() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                crashFile.writeText("Xperia Music ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}), " +
                    "Android ${android.os.Build.VERSION.RELEASE}, ${android.os.Build.MODEL}\n" + error.stackTraceToString())
            }
            previous?.uncaughtException(thread, error)
        }
    }

    companion object {
        lateinit var instance: App
            private set
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val crashFile: File get() = File(instance.filesDir, "crash.txt")
    }
}
