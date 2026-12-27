package icu.xperia.music.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Перенос статистики. Файл в формате плагина Max Music Stats (.ms_backup): суммы по дням и песням.
 * Для своих нужд рядом лежит точный список прослушиваний, плагин незнакомые поля пропускает.
 */
object Backup {
    private const val OWN = "xperia_plays"

    class Change(val remove: List<Long>, val add: List<Play>, val plays: Int, val ms: Long)

    private data class Song(val day: LocalDate, val artist: String, val title: String)

    private fun Play.song(zone: ZoneId) = Song(Numbers.day(this, zone), artist.trim(), title.trim())

    fun write(plays: List<Play>, zone: ZoneId): String {
        val days = JSONObject()
        var allSeconds = 0L; var allTracks = 0
        var mostSeconds = 0L; var mostSecondsDay = ""; var mostTracks = 0; var mostTracksDay = ""
        plays.groupBy { Numbers.day(it, zone) }.toSortedMap().forEach { (day, list) ->
            var seconds = 0L; var tracks = 0
            val songs = JSONArray()
            list.groupBy { it.song(zone) }.forEach { (song, same) ->
                val listened = same.sumOf { it.listenedMs } / 1000
                val count = same.count { it.counted }
                if (listened > 0 || count > 0) {
                    seconds += listened; tracks += count
                    songs.put(JSONObject().put("title", song.title).put("artist", song.artist).put("count", count)
                        .put("listen_time", listened).put("duration", listened).put("track_duration", same.maxOf { it.durationSec }))
                }
            }
            if (songs.length() > 0) days.put(day.toString(), JSONObject().put("seconds", seconds).put("tracks", tracks).put("songs", songs))
            allSeconds += seconds; allTracks += tracks
            if (seconds > mostSeconds) { mostSeconds = seconds; mostSecondsDay = day.toString() }
            if (tracks > mostTracks) { mostTracks = tracks; mostTracksDay = day.toString() }
        }
        val own = JSONArray()
        plays.forEach { own.put(JSONObject().put("t", it.title).put("a", it.artist).put("d", it.durationSec).put("s", it.startedAt).put("l", it.listenedMs).put("c", it.counted).put("e", it.timed)
            // Номера плейлистов на другом телефоне другие
            .apply { if (it.origin.isNotEmpty() && !it.origin.startsWith("playlist/")) put("o", it.origin) }) }
        return JSONObject().put("total_seconds", allSeconds).put("total_tracks", allTracks)
            .put("max_day_tracks", mostTracks).put("max_day_tracks_date", mostTracksDay)
            .put("max_day_seconds", mostSeconds).put("max_day_seconds_date", mostSecondsDay)
            .put("days", days).put("synced_play_ids", JSONArray()).put(OWN, own).toString()
    }

    /** Ошибка, если это не файл статистики. */
    fun read(text: String, zone: ZoneId): List<Play> {
        val o = JSONObject(text)
        o.optJSONArray(OWN)?.let { a ->
            return List(a.length()) { a.getJSONObject(it) }.map {
                Play(0, it.getString("t"), it.getString("a"), it.optInt("d"), it.getLong("s"), it.getLong("l").coerceAtLeast(0), it.optBoolean("c"), it.optBoolean("e", true), it.optString("o"))
            }
        }
        val days = o.optJSONObject("days") ?: throw IllegalArgumentException("Это не файл статистики")
        return days.keys().asSequence().toList().sorted().flatMap { date ->
            val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: return@flatMap emptyList()
            val songs = days.getJSONObject(date).optJSONArray("songs") ?: JSONArray()
            var place = 0
            List(songs.length()) { songs.getJSONObject(it) }.flatMap { s ->
                val seconds = s.optLong("listen_time", s.optLong("duration")).coerceIn(0, 86_400)
                loose(Song(day, s.optString("artist").trim(), s.optString("title").trim()), s.optInt("count").coerceIn(0, 5_000), seconds * 1000, s.optInt("track_duration"), place, zone)
                    .also { place += it.size }
            }
        }
    }

    /** Прослушивания, про которые известен только день. */
    private fun loose(song: Song, count: Int, ms: Long, duration: Int, place: Int, zone: ZoneId): List<Play> {
        val n = if (count == 0 && ms > 0) 1 else count
        val noon = song.day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        return List(n) { i -> Play(0, song.title, song.artist, duration, noon + place + i, ms / n + if (i == 0) ms % n else 0, i < count, false) }
    }

    /**
     * Что поменять в истории. Один и тот же файл можно загружать сколько угодно раз.
     * Точные прослушивания складываются, а у сумм за день берётся большее, как делает и сам плагин:
     * иначе наша же статистика, съездив в плагин и обратно, удвоилась бы.
     */
    fun merge(have: List<Play>, file: List<Play>, zone: ZoneId): Change {
        val mine = have.groupBy { it.song(zone) }
        val remove = ArrayList<Long>(); val add = ArrayList<Play>()
        var plays = 0; var ms = 0L
        val places = HashMap<LocalDate, Int>()
        file.groupBy { it.song(zone) }.forEach { (song, theirs) ->
            val old = mine[song].orEmpty()
            val (exact, sums) = old.partition { it.timed }
            val known = exact.mapTo(HashSet()) { it.startedAt }
            val fresh = theirs.filter { it.timed && known.add(it.startedAt) }
            val all = exact + fresh
            val count = (maxOf(old.count { it.counted }, theirs.count { it.counted }) - all.count { it.counted }).coerceAtLeast(0)
            val rest = (maxOf(old.sumOf { it.listenedMs }, theirs.sumOf { it.listenedMs }) - all.sumOf { it.listenedMs }).let { if (it < 1000) 0 else it }
            if (fresh.isEmpty() && sums.count { it.counted } >= count && sums.sumOf { it.listenedMs } >= rest) return@forEach
            val place = places[song.day] ?: 0
            val made = loose(song, count, rest, theirs.maxOf { it.durationSec }, place, zone)
            places[song.day] = place + made.size
            remove += sums.map { it.id }
            add += fresh + made
            plays += (fresh + made).count { it.counted } - sums.count { it.counted }
            ms += (fresh + made).sumOf { it.listenedMs } - sums.sumOf { it.listenedMs }
        }
        return Change(remove, add, plays, ms)
    }
}
