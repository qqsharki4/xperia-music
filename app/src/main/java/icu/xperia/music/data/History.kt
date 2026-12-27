package icu.xperia.music.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Одно прослушивание. Источник данных для статистики. */
data class Play(
    val id: Long,
    val title: String,
    val artist: String,
    val durationSec: Int,
    val startedAt: Long,
    val listenedMs: Long,
    val counted: Boolean,
)

object History {
    private lateinit var helper: Helper

    fun init(context: Context) { helper = Helper(context) }

    private class Helper(context: Context) : SQLiteOpenHelper(context, "history.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """CREATE TABLE plays(
                    id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, artist TEXT NOT NULL,
                    duration INTEGER NOT NULL, started_at INTEGER NOT NULL, listened_ms INTEGER NOT NULL,
                    counted INTEGER NOT NULL)"""
            )
            db.execSQL("CREATE INDEX plays_started ON plays(started_at)")
        }

        override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) = Unit
    }

    fun insert(track: Track, startedAt: Long, listenedMs: Long, counted: Boolean): Long =
        helper.writableDatabase.insert("plays", null, ContentValues().apply {
            put("title", track.title); put("artist", track.artist); put("duration", track.durationSec)
            put("started_at", startedAt); put("listened_ms", listenedMs); put("counted", if (counted) 1 else 0)
        })

    fun update(id: Long, listenedMs: Long, counted: Boolean) {
        helper.writableDatabase.update("plays", ContentValues().apply {
            put("listened_ms", listenedMs); put("counted", if (counted) 1 else 0)
        }, "id=?", arrayOf(id.toString()))
    }

    fun since(from: Long): List<Play> =
        helper.readableDatabase.rawQuery(
            "SELECT id,title,artist,duration,started_at,listened_ms,counted FROM plays WHERE started_at>=? ORDER BY started_at",
            arrayOf(from.toString())
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(
                    Play(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3), c.getLong(4), c.getLong(5), c.getInt(6) != 0)
                )
            }
        }
}
