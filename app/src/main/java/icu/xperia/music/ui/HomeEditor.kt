package icu.xperia.music.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import icu.xperia.music.data.BlockKind
import icu.xperia.music.data.HomeBlock
import icu.xperia.music.data.Prefs
import kotlinx.coroutines.launch

/** Из чего собрать главную: блоки включаются, меняют вид и перетаскиваются за ручку. */
@Composable
fun HomeEditor(onBack: () -> Unit) {
    val blocks by Prefs.home.collectAsState()
    val c = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var held by remember { mutableStateOf<BlockKind?>(null) }
    var pulled by remember { mutableFloatStateOf(0f) } // на сколько палец увёл блок от его места
    val heights = remember { HashMap<BlockKind, Int>() }
    val shifts = remember { BlockKind.entries.associateWith { Animatable(0f) } } // соседи доезжают, а не прыгают
    val gap = with(LocalDensity.current) { 8.dp.toPx() }

    fun change(kind: BlockKind, to: (HomeBlock) -> HomeBlock) = Prefs.setHome(Prefs.home.value.map { if (it.kind == kind) to(it) else it })
    fun drag(kind: BlockKind, by: Float) {
        pulled += by
        while (true) {
            val now = Prefs.home.value
            val at = now.indexOfFirst { it.kind == kind }
            val next = now.getOrNull(if (pulled > 0) at + 1 else at - 1) ?: break
            val step = (heights[next.kind] ?: return) + gap
            if (kotlin.math.abs(pulled) < step / 2) break
            val way = if (pulled > 0) 1 else -1
            Prefs.setHome(now.toMutableList().apply { removeAt(at); add(at + way, now[at]) })
            pulled -= way * step
            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
            val own = (heights[kind] ?: 0) + gap
            scope.launch { shifts.getValue(next.kind).run { snapTo(way * own); animateTo(0f, spring(0.8f, 500f)) } }
        }
    }
    fun drop(kind: BlockKind) {
        val from = pulled
        held = null; pulled = 0f
        scope.launch { shifts.getValue(kind).run { snapTo(from); animateTo(0f, spring(0.7f, 500f)) } }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = LocalBottom.current + 24.dp)) {
        Header("Главная", onBack)
        Text("Блоки стоят над списком всех треков. Потяни за ручку, чтобы поменять их местами.", Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp), c.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            blocks.forEach { b ->
                key(b.kind) {
                    val up = held == b.kind
                    val lift by animateFloatAsState(if (up) 1f else 0f, spring(0.6f, 700f), label = "lift")
                    Column(
                        Modifier.zIndex(if (up) 1f else 0f).onSizeChanged { heights[b.kind] = it.height }.graphicsLayer {
                            translationY = if (held == b.kind) pulled else shifts.getValue(b.kind).value
                            scaleX = 1 + 0.02f * lift; scaleY = scaleX
                            shadowElevation = 10.dp.toPx() * lift.coerceIn(0f, 1f); shape = card(26); clip = false
                        }.clip(card(26)).background(tint(b.on, c.surfaceContainerHigh, c.surfaceContainer)).padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(48.dp).pointerInput(b.kind) {
                                detectDragGestures({ held = b.kind; pulled = 0f; haptic.performHapticFeedback(HapticFeedbackType.LongPress) }, { drop(b.kind) }, { drop(b.kind) }) { e, by -> e.consume(); drag(b.kind, by.y) }
                            }, Alignment.Center) { Icon(Icons.Rounded.DragHandle, "Переставить: ${b.kind.title}", tint = if (up) c.primary else c.onSurfaceVariant) }
                            Column(Modifier.weight(1f).padding(horizontal = 4.dp, vertical = 6.dp)) {
                                Text(b.kind.title, color = c.onSurface, style = MaterialTheme.typography.titleMedium)
                                Text(b.kind.about, color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                            }
                            Switch(b.on, { on -> change(b.kind) { it.copy(on = on) } })
                        }
                        if (b.kind != BlockKind.Buttons) AnimatedVisibility(b.on) {
                            Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 4.dp, bottom = 8.dp), Arrangement.spacedBy(6.dp)) {
                                listOf("Крупно", "Мелко", "Плитками").forEachIndexed { i, name -> Pill(name, b.style == i) { change(b.kind) { it.copy(style = i) } } }
                            }
                        }
                    }
                }
            }
        }
        if (blocks != HomeBlock.start) TextButton({ Prefs.setHome(HomeBlock.start) }, Modifier.padding(start = 8.dp, top = 16.dp)) { Text("Вернуть как было") }
    }
}
