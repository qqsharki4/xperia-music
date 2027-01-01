package icu.xperia.music.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.edit
import icu.xperia.music.App
import icu.xperia.music.MainActivity
import icu.xperia.music.R
import icu.xperia.music.data.Artists
import icu.xperia.music.data.History
import icu.xperia.music.data.Numbers
import icu.xperia.music.data.Shelf
import icu.xperia.music.data.Track
import icu.xperia.music.player.Playback
import icu.xperia.music.tg.Library
import icu.xperia.music.ui.CARD
import icu.xperia.music.ui.Look
import icu.xperia.music.ui.SMALL
import icu.xperia.music.ui.Seed
import icu.xperia.music.ui.black
import icu.xperia.music.ui.coverSeed
import icu.xperia.music.ui.hours
import icu.xperia.music.ui.loadCover
import icu.xperia.music.ui.ownSeed
import icu.xperia.music.ui.scheme
import icu.xperia.music.ui.seedOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Виджеты на рабочем столе: у каждого свой вид, картинку рисует WidgetArt, а сверху лежат прозрачные кнопки. */
object Widgets {
    private val prefs get() = App.instance.getSharedPreferences("widgets", Context.MODE_PRIVATE)
    private val manager: AppWidgetManager get() = AppWidgetManager.getInstance(App.instance)
    private val work = Mutex()
    private val again = MutableStateFlow(0)

    /** Растёт, когда виджет добавили, убрали или перенастроили. */
    val changes = MutableStateFlow(0)

    private class Drawn(val size: SizeF, val art: WidgetArt)
    private val drawn = HashMap<Int, List<Drawn>>()

    private val SLOTS = intArrayOf(R.id.s0, R.id.s1, R.id.s2, R.id.s3, R.id.s4, R.id.s5, R.id.s6, R.id.s7, R.id.s8, R.id.s9, R.id.s10, R.id.s11, R.id.s12, R.id.s13, R.id.s14, R.id.s15)
    private val TOUCH = intArrayOf(R.id.t0, R.id.t1, R.id.t2, R.id.t3, R.id.t4, R.id.t5, R.id.t6, R.id.t7, R.id.t8, R.id.t9, R.id.t10, R.id.t11, R.id.t12, R.id.t13, R.id.t14, R.id.t15)

    // ---------- Настройки ----------

    fun start(kind: WidgetKind) = when (kind) {
        WidgetKind.Cover -> WidgetLook(shape = 2, button = 1)
        else -> WidgetLook()
    }

    /** Вид, который настроили в приложении. С него начинает каждый новый виджет. */
    fun draft(kind: WidgetKind) = WidgetLook.read(prefs.getString("draft/${kind.name}", null)) ?: start(kind)
    fun keepDraft(kind: WidgetKind, look: WidgetLook) = prefs.edit { putString("draft/${kind.name}", look.write()) }

    fun look(id: Int, kind: WidgetKind) = WidgetLook.read(prefs.getString("id/$id", null)) ?: draft(kind).also { prefs.edit { putString("id/$id", it.write()) } }
    fun setLook(id: Int, look: WidgetLook) { prefs.edit { putString("id/$id", look.write()) }; changes.update { it + 1 }; refresh() }
    fun forget(ids: IntArray) { prefs.edit { ids.forEach { remove("id/$it") } }; changes.update { it + 1 } }

    private fun provider(kind: WidgetKind): Class<*> = when (kind) {
        WidgetKind.Player -> PlayerWidget::class.java
        WidgetKind.Cover -> CoverWidget::class.java
        WidgetKind.Stats -> StatsWidget::class.java
        WidgetKind.Mixes -> MixesWidget::class.java
    }

    fun placed(): List<Pair<Int, WidgetKind>> = runCatching {
        WidgetKind.entries.flatMap { k -> manager.getAppWidgetIds(ComponentName(App.instance, provider(k))).map { it to k } }
    }.getOrDefault(emptyList())

    fun kind(id: Int): WidgetKind? = placed().find { it.first == id }?.second

    /** Просит лаунчер поставить виджет. false: этот лаунчер так не умеет. */
    fun pin(kind: WidgetKind, look: WidgetLook): Boolean {
        keepDraft(kind, look)
        if (!manager.isRequestPinAppWidgetSupported) return false
        // Номер виджета впишет система, поэтому намерение должно быть изменяемым. Получатель указан явно
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val done = PendingIntent.getBroadcast(App.instance, 0, Intent(App.instance, WidgetActions::class.java).setAction(WidgetActions.PLACED).putExtra("look", look.write()), flags)
        return manager.requestPinAppWidget(ComponentName(App.instance, provider(kind)), null, done)
    }

    // ---------- Размеры ----------

    fun sizes(id: Int, kind: WidgetKind): List<SizeF> {
        val o = manager.getAppWidgetOptions(id)
        if (Build.VERSION.SDK_INT >= 31) {
            @Suppress("DEPRECATION") val exact = o.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
            if (!exact.isNullOrEmpty()) return exact.distinct().take(3)
        }
        val tall = SizeF(o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).toFloat(), o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).toFloat())
        val wide = SizeF(o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH).toFloat(), o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT).toFloat())
        return listOf(tall, wide).filter { it.width > 0 && it.height > 0 }.distinct().ifEmpty { listOf(SizeF(kind.width, kind.height)) }
    }

    // ---------- Данные ----------

    /** Картинка за отведённое время: лучшая из тех, что успели найтись. */
    private suspend fun picture(t: Track, artwork: ByteArray?, size: Int, patience: Long): Bitmap? {
        var best: Bitmap? = null
        withTimeoutOrNull(patience) { runCatching { loadCover(t, artwork, size) { best = it.asAndroidBitmap() } } }
        return best
    }

    suspend fun gather(kind: WidgetKind, look: WidgetLook, patience: Long): WidgetData {
        val s = Playback.state.value
        val t = s.track
        val (fraction, next) = withContext(Dispatchers.Main) {
            val length = (t?.durationSec ?: 0) * 1000f
            (if (length > 0) Playback.position / length else 0f) to if (kind == WidgetKind.Player && look.queue) Playback.upcoming(5) else emptyList()
        }
        return WidgetData(
            t?.title ?: "Ничего не играет", t?.artist ?: "Нажми, чтобы включить", t?.let { picture(it, s.artwork, CARD, patience) }, s.active, s.shuffle, s.repeat,
            t != null && Shelf.playlists.value.find { it.id == Shelf.FAVORITES }?.tracks.orEmpty().any { it.uniqueId == t.uniqueId },
            next.map { (i, n) -> WidgetData.Next(i, n.title, n.artist, picture(n, null, SMALL, patience)) }, fraction,
            if (kind == WidgetKind.Stats) stats(look.period) else null, if (kind == WidgetKind.Mixes) mixes(look.items, patience) else emptyList(),
        )
    }

    private suspend fun stats(period: Int) = withContext(Dispatchers.IO) {
        val zone = ZoneId.systemDefault(); val today = LocalDate.now()
        val who = Library.artists.value
        val n = Numbers.of(History.since(0), today.minusDays(if (period == 2) 29 else 6), today, zone, System.currentTimeMillis())
        val byDay = n.plays.groupBy { Numbers.day(it, zone) }.mapValues { (_, v) -> v.sumOf { it.listenedMs } }
        val days = (if (period == 2) 29L else 6L).downTo(0L).map { today.minusDays(it) }
        val best = n.plays.filter { it.counted && (period != 0 || Numbers.day(it, zone) == today) }.flatMap { who.of(it.artist, it.title) }.groupBy { Artists.same(it) }.maxByOrNull { it.value.size }?.value?.first()
        WidgetData.Stats(
            hours(if (period == 0) byDay[today] ?: 0 else n.totalMs), days.map { byDay[it] ?: 0 },
            if (period == 2) emptyList() else days.map { it.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale("ru")) }, n.streak, best.orEmpty(),
        )
    }

    private suspend fun mixes(items: List<String>, patience: Long): List<WidgetData.Mix> = items.mapNotNull { a ->
        if (a == "shuffle" || a == "search" || a == "stats") return@mapNotNull WidgetData.Mix(a, mixName(a), null)
        val list = Shelf.playlists.value.find { "list/${it.id}" == a } ?: return@mapNotNull null
        WidgetData.Mix(a, list.name, if (list.id == Shelf.FAVORITES) null else list.tracks.firstOrNull()?.let { picture(it, null, SMALL, patience) })
    }

    fun mixName(action: String) = when (action) { "shuffle" -> "Вперемешку"; "search" -> "Поиск"; "stats" -> "Статистика"; else -> "" }

    // ---------- Цвета ----------

    fun colors(look: WidgetLook, cover: Bitmap?): ColorScheme {
        fun wallpaper() = if (Build.VERSION.SDK_INT >= 31) seedOf(Color(App.instance.getColor(android.R.color.system_accent1_500))) else ownSeed(284)
        fun fromCover(): Seed = cover?.let { seedOf(it.asImageBitmap()) } ?: coverSeed.value
        val seed = when (look.source) {
            0 -> fromCover()
            1 -> wallpaper()
            2 -> when (Look.source) { 0 -> fromCover(); 1 -> wallpaper(); else -> ownSeed(Look.hue) }
            else -> ownSeed(look.hue)
        }
        val theme = if (look.theme == 0 && look.source == 2) Look.theme else look.theme
        val night = App.instance.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val s = scheme(seed, when (theme) { 0 -> night; 1 -> false; else -> true })
        return if (theme == 3) black(s) else s
    }

    // ---------- Обновление ----------

    fun refresh() { again.update { it + 1 } }

    private data class Now(val track: Track?, val active: Boolean, val shuffle: Boolean, val repeat: Int, val queue: List<Track>, val index: Int, val artwork: ByteArray?) {
        override fun equals(other: Any?) = other is Now && track == other.track && active == other.active && shuffle == other.shuffle && repeat == other.repeat && queue === other.queue && index == other.index && artwork === other.artwork
        override fun hashCode() = track.hashCode()
    }

    fun init() {
        App.scope.launch {
            val playing = Playback.state.map { Now(it.track, it.active, it.shuffle, it.repeat, it.queue, it.index, it.artwork) }.distinctUntilChanged()
            combine(playing, Shelf.playlists, History.changes, Library.artists, again) { now, _, _, _, _ -> now.active }.collectLatest { active ->
                if (placed().isEmpty()) return@collectLatest
                delay(60) // события плеера приходят пачкой
                Playback.ready() // пока очередь не вернулась с диска, показывать пустоту рано
                paint(500)
                paint(8_000) // хорошая обложка могла ещё качаться
                while (active) { delay(4_000); tick() }
            }
        }
    }

    private suspend fun paint(patience: Long) = work.withLock {
        for ((id, kind) in placed()) runCatching {
            val look = look(id, kind)
            val data = gather(kind, look, patience)
            val colors = colors(look, data.cover)
            val sizes = sizes(id, kind)
            for (again in 2 downTo 0) {
                val drawnNow = sizes.map { Drawn(it, WidgetArt(kind, look, data, colors, it.width, it.height, scale(sizes))) }
                drawn[id] = drawnNow
                try { show(id, drawnNow, data.fraction); break } catch (e: IllegalArgumentException) {
                    // «exceeds maximum bitmap memory usage (used: N, max: M)»: предел считается от родного экрана, а он бывает меньше того, что видим мы
                    if (again == 0 || "bitmap memory" !in e.message.orEmpty()) throw e
                    val (used, max) = Regex("used: (\\d+), max: (\\d+)").find(e.message!!)?.destructured?.let { (u, m) -> u.toDouble() to m.toDouble() } ?: (2.0 to 1.0)
                    shrink *= sqrt(max / used * 0.9).toFloat()
                }
            }
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it else android.util.Log.w("Widgets", "Не нарисовался $id", it) }
    }

    /** Сдвигает ползунок. Сама картинка остаётся прежней. */
    private suspend fun tick() = work.withLock {
        if (!App.instance.getSystemService(PowerManager::class.java).isInteractive) return@withLock
        val t = Playback.state.value.track ?: return@withLock
        if (t.durationSec <= 0) return@withLock
        val fraction = withContext(Dispatchers.Main) { Playback.position } / (t.durationSec * 1000f)
        val there = placed().map { it.first }.toSet()
        drawn.keys.retainAll(there)
        drawn.forEach { (id, list) -> if (list.any { it.art.bar != null }) runCatching { show(id, list, fraction) } }
    }

    /** Во сколько раз мельче рисовать, если Android счёл картинки слишком тяжёлыми. */
    @Volatile private var shrink = 1f

    /** Точек в одном dp. Android ограничивает вес картинок виджета полутора экранами, поэтому огромные рисуем чуть мельче. */
    private fun scale(sizes: List<SizeF>): Float {
        val m = App.instance.resources.displayMetrics
        val asked = sizes.sumOf { (it.width * it.height).toDouble() } * m.density * m.density
        return m.density * sqrt((m.widthPixels * m.heightPixels * 1.1 / asked).coerceAtMost(1.0)).toFloat() * shrink
    }

    private fun show(id: Int, list: List<Drawn>, fraction: Float) {
        val views = list.map { views(it, fraction) }
        val all = when {
            views.size == 1 -> views[0]
            Build.VERSION.SDK_INT >= 31 -> RemoteViews(list.indices.associate { list[it].size to views[it] })
            else -> RemoteViews(views.last(), views.first())
        }
        manager.updateAppWidget(id, all)
    }

    private fun views(d: Drawn, fraction: Float): RemoteViews {
        val v = RemoteViews(App.instance.packageName, R.layout.widget)
        val density = App.instance.resources.displayMetrics.density
        fun px(dp: Float) = (dp * density).roundToInt().coerceAtLeast(0)
        fun place(view: Int, box: android.graphics.RectF) = v.setViewPadding(view, px(box.left), px(box.top), px(d.size.width - box.right), px(d.size.height - box.bottom))
        v.setImageViewBitmap(R.id.art, d.art.bitmap)
        val bar = d.art.bar
        v.setViewVisibility(R.id.bar, if (bar == null) View.GONE else View.VISIBLE)
        if (bar != null) { place(R.id.bar, bar); v.setImageViewBitmap(R.id.line, d.art.slider(fraction)) }
        SLOTS.forEachIndexed { i, slot ->
            val spot = d.art.spots.getOrNull(i)
            v.setViewVisibility(slot, if (spot == null) View.GONE else View.VISIBLE)
            if (spot == null) return@forEachIndexed
            place(slot, spot.box)
            v.setContentDescription(TOUCH[i], spot.label)
            v.setOnClickPendingIntent(TOUCH[i], intent(spot.action))
        }
        return v
    }

    /** Экраны открываются напрямую, остальное делает WidgetActions, не показывая приложение. */
    private fun intent(action: String): PendingIntent {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val door = if (action.startsWith("open/")) action.removePrefix("open/") else action.removePrefix("mix/").takeIf { action.startsWith("mix/") && (it == "search" || it == "stats") }
        val uri = Uri.parse("xmusic://widget/$action") // чтобы Android отличал кнопки друг от друга
        return if (door != null) PendingIntent.getActivity(App.instance, 0, Intent(App.instance, MainActivity::class.java).setData(uri).putExtra(MainActivity.DOOR, door).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags)
        else PendingIntent.getBroadcast(App.instance, 0, Intent(App.instance, WidgetActions::class.java).setAction(WidgetActions.PRESS).setData(uri).putExtra("do", action).addFlags(Intent.FLAG_RECEIVER_FOREGROUND), flags)
    }
}

abstract class MusicWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) { Widgets.changes.update { it + 1 }; hold { Widgets.refresh(); delay(3_000) } }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = Widgets.refresh()
    override fun onDeleted(context: Context, ids: IntArray) = Widgets.forget(ids)
}

class PlayerWidget : MusicWidget()
class CoverWidget : MusicWidget()
class StatsWidget : MusicWidget()
class MixesWidget : MusicWidget()

/** Не даёт Android усыпить приложение, пока дело не сделано. */
private fun BroadcastReceiver.hold(block: suspend () -> Unit) {
    val pending = goAsync()
    App.scope.launch(Dispatchers.Main) { try { withTimeoutOrNull(9_000) { block() } } finally { runCatching { pending?.finish() } } }
}

/** Нажатия на кнопки виджетов. Приложение к этому моменту могло быть выгружено, поэтому сперва ждём очередь с диска. */
class WidgetActions : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == PLACED) {
            val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
            WidgetLook.read(intent.getStringExtra("look"))?.let { if (id != 0) Widgets.setLook(id, it) }
            return
        }
        val what = intent.getStringExtra("do") ?: return
        hold {
            Playback.ready()
            val p = Playback.player
            when {
                what.startsWith("queue/") -> what.removePrefix("queue/").toIntOrNull()?.takeIf { it < p.mediaItemCount }?.let { p.seekToDefaultPosition(it); Playback.resume() }
                what == "mix/shuffle" -> music()?.let { Playback.shuffleAll(it) }
                what.startsWith("mix/list/") -> {
                    val id = what.removePrefix("mix/list/")
                    val list = withTimeoutOrNull(3_000) { Shelf.playlists.first { l -> l.any { it.id.toString() == id } } }?.find { it.id.toString() == id }?.tracks.orEmpty()
                    if (list.isNotEmpty()) Playback.play(list, if (p.shuffleModeEnabled) list.indices.random() else 0, "playlist/$id")
                }
                what == "shuffle" -> p.shuffleModeEnabled = !p.shuffleModeEnabled
                what == "repeat" -> Playback.cycleRepeat()
                p.mediaItemCount == 0 -> if (what == "toggle") music()?.let { Playback.shuffleAll(it) }
                what == "toggle" -> Playback.toggle()
                what == "next" -> { p.seekToNext(); Playback.resume() }
                what == "previous" -> { p.seekToPrevious(); Playback.resume() }
                what == "back10" -> p.seekTo((p.currentPosition - 10_000).coerceAtLeast(0))
                what == "forward10" -> p.seekTo(p.currentPosition + 10_000)
                what == "like" -> Playback.state.value.track?.let { t -> withContext(Dispatchers.IO) { Shelf.toggleFavorite(t) } }
            }
            Widgets.refresh()
            delay(1_500)
        }
    }

    private suspend fun music(): List<Track>? = withTimeoutOrNull(5_000) { Library.tracks.first { it.isNotEmpty() } }

    companion object {
        const val PRESS = "icu.xperia.music.WIDGET"
        const val PLACED = "icu.xperia.music.WIDGET_PLACED"
    }
}
