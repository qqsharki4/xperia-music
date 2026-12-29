package icu.xperia.music

import android.Manifest
import android.annotation.SuppressLint
import android.os.Build
import android.os.Bundle
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import icu.xperia.music.plugins.PluginBridge
import icu.xperia.music.ui.AppTheme
import icu.xperia.music.ui.Root
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        PluginBridge.attach(this)
        if (Build.VERSION.SDK_INT >= 33 && savedInstanceState == null) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent { AppTheme { Root() } }
        if (Demo.screen == "back") demoBack()
    }

    /** Для проверки на эмуляторе: те же сигналы, что Android шлёт при жесте от края, с остановкой посередине. */
    @SuppressLint("VisibleForTests")
    private fun demoBack() = lifecycleScope.launch {
        delay(3000)
        fun event(progress: Float) = BackEventCompat(progress * 400, 900f, progress, BackEventCompat.EDGE_LEFT)
        onBackPressedDispatcher.dispatchOnBackStarted(event(0f))
        for (i in 1..8) { onBackPressedDispatcher.dispatchOnBackProgressed(event(i / 10f)); delay(16) }
        delay(6000)
        onBackPressedDispatcher.onBackPressed()
    }
}
