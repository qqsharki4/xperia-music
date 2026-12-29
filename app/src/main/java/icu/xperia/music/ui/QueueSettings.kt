package icu.xperia.music.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import icu.xperia.music.data.Prefs
import icu.xperia.music.data.QueueRules

/** Что происходит с очередью, когда трек ставят следующим. Под каждым выбором сказано, что получится. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSettings(onClose: () -> Unit) = ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    val r by Prefs.queue.collectAsState()
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 20.dp), Arrangement.spacedBy(20.dp)) {
        Text("Очередь", style = MaterialTheme.typography.titleLarge)
        Choice("После «Играть следующим»", listOf("Вернуться", "Дальше от него", "Спрашивать"), r.after, when (r.after) {
            QueueRules.ONWARD -> "Очередь перепрыгнет к этому треку и пойдёт дальше с того места, где он стоит"
            QueueRules.ASK -> "В меню трека будут оба варианта"
            else -> "Сыграет этот трек, а потом то, что и так шло дальше"
        }) { Prefs.setQueue(r.copy(after = it)) }
        if (r.after != QueueRules.BACK) Choice("Перепрыгнутые треки", listOf("Пропустить", "Сыграть в конце"), if (r.later) 1 else 0,
            if (r.later) "Встанут в самый конец очереди" else "Останутся выше, будто уже сыграли. К ним можно вернуться кнопкой «назад»") { Prefs.setQueue(r.copy(later = it == 1)) }
        if (r.after != QueueRules.ONWARD) Choice("Поставил следующими несколько", listOf("Новый первым", "По порядку"), if (r.inTurn) 1 else 0,
            if (r.inTurn) "Сыграют в том порядке, в каком ты их добавлял" else "Первым сыграет тот, что добавлен последним") { Prefs.setQueue(r.copy(inTurn = it == 1)) }
        Choice("Трек уже есть в очереди", listOf("Переставить", "Сыграть дважды"), if (r.twice) 1 else 0,
            if (r.twice) "Сыграет сейчас и ещё раз на своём месте. Прыжка к треку это не касается" else "Переедет и второй раз не повторится") { Prefs.setQueue(r.copy(twice = it == 1)) }
    }
}

@Composable
private fun Choice(title: String, names: List<String>, picked: Int, about: String, onPick: (Int) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { names.forEachIndexed { i, name -> Pill(name, picked == i) { onPick(i) } } }
    Text(about, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}
