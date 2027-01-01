package icu.xperia.music

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Process
import java.io.File

/**
 * Перезапускает приложение. Живёт в отдельном процессе: закрывает основной и открывает его заново.
 * Самому себе этого не сделать, новый экран успевает открыться в старом процессе и исчезает вместе с ним.
 */
class RestartActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Process.killProcess(intent.getIntExtra(PID, 0).also { if (it <= 0) return finish() })
        startActivity(Intent.makeRestartActivityTask(Intent(this, MainActivity::class.java).component))
        finish()
        Runtime.getRuntime().exit(0)
    }

    companion object {
        private const val PID = "pid"

        fun go(app: Application) = app.startActivity(Intent(app, RestartActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(PID, Process.myPid()))

        /** Мы в этом маленьком процессе: музыку, базы и Telegram в нём трогать нельзя. */
        fun here(): Boolean = (if (Build.VERSION.SDK_INT >= 28) Application.getProcessName() else File("/proc/self/cmdline").readText().trim('\u0000')).endsWith(":again")
    }
}
