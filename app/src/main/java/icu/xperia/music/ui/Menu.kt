package icu.xperia.music.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import icu.xperia.music.data.Track

/** Меню из отдельных округлых групп, как в Material 3 Expressive. Внутрь кладутся [MenuGroup]. */
@Composable
fun Menu(open: Boolean, onClose: () -> Unit, width: Dp = 256.dp, content: @Composable () -> Unit) = DropdownMenu(
    open, onClose, offset = DpOffset(8.dp, 0.dp), shape = RoundedCornerShape(28.dp), containerColor = Color.Transparent, tonalElevation = 0.dp, shadowElevation = 0.dp,
) {
    // Поля по бокам нужны теням групп
    Column(Modifier.width(width + 16.dp).padding(horizontal = 8.dp)) { content() }
}

/** Группа пунктов. Пустая не занимает места. */
@Composable
fun MenuGroup(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.layout { child, limits ->
            val p = child.measure(limits)
            if (p.height <= 8.dp.roundToPx()) layout(p.width, 0) {}
            else layout(p.width, p.height + 4.dp.roundToPx()) { p.place(0, 0) }
        }.fillMaxWidth().shadow(3.dp, shape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(4.dp),
    ) { content() }
}

/** Пункт меню. Под пальцем скругляется сильнее, выбранный залит цветом. */
@Composable
fun Item(text: String, icon: ImageVector? = null, selected: Boolean = false, danger: Boolean = false, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 24.dp else 16.dp, label = "corner")
    val back by animateColorAsState(if (selected) c.tertiaryContainer else Color.Transparent, label = "back")
    val ink = when { danger -> c.error; selected -> c.onTertiaryContainer; else -> c.onSurface }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(corner)).background(back).clickable(source, ripple(), onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 6.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(22.dp), if (danger || selected) ink else c.onSurfaceVariant)
        Text(text, Modifier.weight(1f), ink, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (selected) Icon(Icons.Rounded.Check, "Выбрано", Modifier.size(20.dp), ink)
    }
}

/** Шапка меню: видно, какой трек зажали. */
@Composable
fun MenuTrack(t: Track) = MenuGroup {
    Row(Modifier.fillMaxWidth().padding(8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Cover(t, RoundedCornerShape(12.dp), Modifier.size(44.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.artist, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
