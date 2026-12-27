package icu.xperia.music.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow

/** Одно прослушивание. Источник данных для статистики. */
data class Play(
    val id: Long,
    val title: String,
    val artist: String,
    val durationSec: Int,
    val startedAt: Long,
    val listenedMs: Long,
    val counted: Boolean,
    /** false: пришло из плагина, известен только день, а время суток нет. */
    val timed: Boolean = true,
    /** Откуда играл: плейлист, альбом, исполнитель или чат. Пусто: вся музыка или неизвестно. */
    val origin: String = "",
)

object History {
    private lateinit var helper: Helper

    /** Растёт, когда история поменялась целиком. */
    val changes = MutableStateFlow(0)

    fun init(context: Context) { helper = Helper(context) }

    private class Helper(context: Context) : SQLiteOpenHelper(context, "history.db", null, 3) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """CREATE TABLE plays(
                    id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, artist TEXT NOT NULL,
                    duration INTEGER NOT NULL, started_at INTEGER NOT NULL, listened_ms INTEGER NOT NULL,
                    counted INTEGER NOT NULL, timed INTEGER NOT NULL DEFAULT 1, origin TEXT NOT NULL DEFAULT '')"""
            )
            db.execSQL("CREATE INDEX plays_started ON plays(started_at)")
        }

        override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
            if (old < 2) db.execSQL("ALTER TABLE plays ADD COLUMN timed INTEGER NOT NULL DEFAULT 1")
            if (old < 3) db.execSQL("ALTER TABLE plays ADD COLUMN origin TEXT NOT NULL DEFAULT ''")
        }
    }

    fun insert(track: Track, startedAt: Long, listenedMs: Long, counted: Boolean, origin: String): Long =
        helper.writableDatabase.insert("plays", null, ContentValues().apply {
            put("title", track.title); put("artist", track.artist); put("duration", track.durationSec)
            put("started_at", startedAt); put("listened_ms", listenedMs); put("counted", if (counted) 1 else 0); put("origin", origin)
        })

    fun update(id: Long, listenedMs: Long, counted: Boolean) {
        helper.writableDatabase.update("plays", ContentValues().apply {
            put("listened_ms", listenedMs); put("counted", if (counted) 1 else 0)
        }, "id=?", arrayOf(id.toString()))
    }

    /** Загружает перенесённую статистику: либо всё сразу, либо ничего. */
    fun apply(change: Backup.Change) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            change.remove.forEach { db.delete("plays", "id=?", arrayOf(it.toString())) }
            change.add.forEach { p ->
                db.insertOrThrow("plays", null, ContentValues().apply {
                    put("title", p.title); put("artist", p.artist); put("duration", p.durationSec); put("started_at", p.startedAt)
                    put("listened_ms", p.listenedMs); put("counted", if (p.counted) 1 else 0); put("timed", if (p.timed) 1 else 0); put("origin", p.origin)
                })
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        changes.value++
    }

    fun since(from: Long): List<Play> =
        helper.readableDatabase.rawQuery(
            "SELECT id,title,artist,duration,started_at,listened_ms,counted,timed,origin FROM plays WHERE started_at>=? ORDER BY started_at",
            arrayOf(from.toString())
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(
                    Play(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3), c.getLong(4), c.getLong(5), c.getInt(6) != 0, c.getInt(7) != 0, c.getString(8))
                )
            }
        }
}
