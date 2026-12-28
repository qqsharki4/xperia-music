package icu.xperia.music.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import icu.xperia.music.AppIcon
import icu.xperia.music.IconShape
import icu.xperia.music.IconStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Выбор иконки: сверху рисунок, ниже раскраски этого рисунка. */
@Composable
fun IconScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val toast = LocalToast.current
    val now by AppIcon.current.collectAsState()
    fun choose(icon: AppIcon) { if (icon != now) { AppIcon.choose(context, icon); toast("Иконка сменится через пару секунд") } }
    LazyVerticalGrid(
        GridCells.Fixed(3), Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = LocalBottom.current + 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Box(Modifier.offset(x = (-16).dp)) { Header("Иконка приложения", onBack) } // у заголовка уже есть свой отступ
                Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
                    IconShape.entries.forEach { shape ->
                        IconTile(AppIcon(shape, now.style), shape.label, shape == now.shape, 88.dp, MaterialTheme.typography.titleMedium, Modifier.weight(1f)) { choose(AppIcon(shape, now.style)) }
                    }
                }
                Text("Стиль", Modifier.padding(start = 4.dp, top = 20.dp, bottom = 2.dp), style = MaterialTheme.typography.titleLarge)
            }
        }
        items(IconStyle.entries) { style ->
            IconTile(AppIcon(now.shape, style), style.label, style == now.style, 68.dp, MaterialTheme.typography.labelLarge) { choose(AppIcon(now.shape, style)) }
        }
    }
}

@Composable
private fun IconTile(icon: AppIcon, label: String, on: Boolean, size: Dp, text: TextStyle, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val corner by animateDpAsState(rounded(if (on) 36 else 24), label = "corner")
    val back by animateColorAsState(if (on) c.primaryContainer else c.surfaceContainer, label = "back")
    Column(
        modifier.fillMaxWidth().semantics { selected = on }.bouncy(RoundedCornerShape(corner), onClick = onClick).background(back).padding(horizontal = 6.dp, vertical = 14.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally,
    ) {
        IconPicture(icon, size)
        Text(label, color = if (on) c.onPrimaryContainer else c.onSurface, style = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Рисуется в фоне: картинок много, и список открывался бы рывком. */
@Composable
fun IconPicture(icon: AppIcon, size: Dp) {
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(null, icon) { value = withContext(Dispatchers.IO) { icon.picture(context).asImageBitmap() } }
    Box(Modifier.size(size).clip(RoundedCornerShape(28)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        image?.let { Image(it, null, Modifier.fillMaxSize()) }
    }
}
