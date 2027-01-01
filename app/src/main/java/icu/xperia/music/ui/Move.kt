package icu.xperia.music.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import icu.xperia.music.data.Moving
import java.time.LocalDate

/** Полный перенос. canSave == false: открыли со входа, сохранять ещё нечего. */
@Composable
fun MoveScreen(canSave: Boolean, onBack: () -> Unit) {
    val c = MaterialTheme.colorScheme
    var password by rememberSaveable { mutableStateOf("") } // пока открыт системный выбор файла, приложение могут выгрузить
    var saving by remember { mutableStateOf(false) }
    var file by remember { mutableStateOf<Uri?>(null) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri -> if (uri != null) Moving.save(uri, password) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file = it }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = LocalBottom.current + 24.dp)) {
        Header("Полный перенос", onBack)
        Text("Вход в аккаунты, прокси, настройки, плагины, статистика, плейлисты и тексты одним файлом. На новом месте не придётся ни входить, ни настраивать.",
            Modifier.padding(horizontal = 20.dp), c.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        Heading(if (canSave) "Файл" else "Загрузить")
        if (canSave) GroupRow(0, 2, "Сохранить всё в файл", "Под паролем, который придумаешь", leading = { Badge(Icons.Rounded.Save) }, onClick = { password = ""; saving = true })
        GroupRow(if (canSave) 1 else 0, if (canSave) 2 else 1, "Загрузить из файла", if (canSave) "Всё, что здесь сейчас, заменится" else "Понадобится пароль от него", leading = { Badge(Icons.Rounded.FolderOpen) }, onClick = { pick.launch(arrayOf("*/*")) })
        Heading("Важно")
        Step("1", "С этим файлом и паролем можно войти в твой Telegram. Никому их не давай и чужие файлы не открывай.")
        Step("2", "После переезда пользуйся одной копией. Если запустить обе, Telegram может сбросить вход.")
        Step("3", "Скачанная музыка и обложки не едут, они докачаются. Виджеты надо поставить заново, их вид сохранится.")
    }
    if (saving) PasswordDialog("Придумай пароль", "Без него файл не открыть, восстановить пароль нельзя.", "Дальше", 8, { saving = false }) {
        saving = false; password = it
        create.launch("xperia-music-${LocalDate.now()}.xmfull")
    }
    file?.let { uri ->
        PasswordDialog("Пароль от файла", if (canSave) "Аккаунты и настройки, которые здесь сейчас, заменятся теми, что в файле." else "Приложение перезапустится уже со всеми твоими данными.", "Загрузить", 1, { file = null }) {
            file = null; Moving.load(uri, it)
        }
    }
}

@Composable
private fun PasswordDialog(title: String, text: String, action: String, least: Int, onClose: () -> Unit, onDone: (String) -> Unit) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onClose, { TextButton({ onDone(password) }, enabled = password.length >= least) { Text(action) } }, Modifier.imePadding(), dismissButton = { TextButton(onClose) { Text("Отмена") } },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(text)
                OutlinedTextField(password, { password = it }, singleLine = true, label = { Text("Пароль") }, supportingText = if (least > 1) ({ Text("Не короче $least символов") }) else null)
            }
        },
    )
}

/** Пока данные переезжают, приложением пользоваться нельзя: экран занимает всё. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MovingCover(stage: Moving.Stage) = Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    @Composable fun words(title: String, text: String) {
        Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(text, Modifier.padding(bottom = 12.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
    val wide = Modifier.fillMaxWidth().height(56.dp)
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(28.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        when (stage) {
            is Moving.Stage.Working -> { LoadingIndicator(Modifier.size(72.dp)); words(stage.text, "Не закрывай приложение") }
            Moving.Stage.Saved -> {
                words("Файл готов", "Если переезжаешь, эта копия остановится, чтобы Telegram не сбросил вход. Открой файл в новом приложении: на экране входа меню справа сверху, «Перенести из файла».")
                Button(Moving::leave, wide) { Text("Переезжаю") }
                FilledTonalButton(Moving::stay, wide) { Text("Это копия про запас, остаюсь здесь") }
            }
            Moving.Stage.Left -> {
                words("Ты переехал", "Эта копия остановлена. Когда убедишься, что на новом месте всё работает, её можно удалить. Выходить из аккаунта здесь не надо: вход общий, он пропадёт и там.")
                FilledTonalButton(Moving::stay, wide) { Text("Вернуться сюда") }
            }
            is Moving.Stage.Failed -> { words("Не получилось", stage.text); Button({ Moving.stage.value = Moving.Stage.Idle }, wide) { Text("Понятно") } }
            Moving.Stage.Idle -> Unit
        }
    }
}
