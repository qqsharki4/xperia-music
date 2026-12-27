package icu.xperia.music

import icu.xperia.music.data.Lyrics
import icu.xperia.music.data.TagReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ParsersTest {
    private fun be(n: Int) = byteArrayOf((n shr 24).toByte(), (n shr 16).toByte(), (n shr 8).toByte(), n.toByte())
    private fun safe(n: Int) = byteArrayOf((n shr 21 and 127).toByte(), (n shr 14 and 127).toByte(), (n shr 7 and 127).toByte(), (n and 127).toByte())
    private fun frame(id: String, body: ByteArray, v4: Boolean = false) = id.toByteArray() + (if (v4) safe(body.size) else be(body.size)) + ByteArray(2) + body
    private fun id3(version: Int, frames: ByteArray) = "ID3".toByteArray() + byteArrayOf(version.toByte(), 0, 0) + safe(frames.size) + frames

    @Test fun id3v23Utf16() {
        val album = byteArrayOf(1) + "Звезда по имени Солнце".toByteArray(Charsets.UTF_16)
        val tag = TagReader.read(id3(3, frame("TIT2", byteArrayOf(0) + "x".toByteArray()) + frame("TALB", album) + frame("TRCK", byteArrayOf(0) + "3/9".toByteArray())))!!
        assertEquals("Звезда по имени Солнце", tag.album)
        assertEquals(3, tag.number)
    }

    @Test fun id3v24AfterBigCover() {
        val frames = frame("APIC", ByteArray(5000) { 7 }, true) + frame("TALB", byteArrayOf(3) + "Альбом".toByteArray(), true) + frame("TPE2", byteArrayOf(3) + "Кино".toByteArray(), true)
        val file = id3(4, frames)
        assertEquals(TagReader.Tag("Альбом", "Кино", 0), TagReader.read(file))
        assertNull(TagReader.read(file.copyOf(3000)))
        assertEquals(file.size, TagReader.id3Size(file))
    }

    @Test fun oldRussianEncoding() =
        assertEquals("Группа крови", TagReader.read(id3(3, frame("TALB", byteArrayOf(0) + "Группа крови".toByteArray(charset("windows-1251")))))!!.album)

    @Test fun flac() {
        fun le(n: Int) = be(n).reversedArray()
        fun entry(s: String) = le(s.toByteArray().size) + s.toByteArray()
        val b = "fLaC".toByteArray() + ByteArray(40) + entry("Album=Discovery") + entry("ALBUMARTIST=Daft Punk") + entry("TRACKNUMBER=4") + ByteArray(50)
        assertEquals(TagReader.Tag("Discovery", "Daft Punk", 4), TagReader.read(b))
    }

    @Test fun m4a() {
        val text = "Random Access Memories".toByteArray()
        val b = be(24) + "ftypM4A ".toByteArray() + ByteArray(30) + byteArrayOf(0xA9.toByte()) + "alb".toByteArray() + be(text.size + 16) + "data".toByteArray() + be(1) + be(0) + text + ByteArray(40)
        assertEquals("Random Access Memories", TagReader.read(b)!!.album)
    }

    @Test fun garbageDoesNotCrash() {
        val random = java.util.Random(1)
        repeat(300) { i ->
            val b = ByteArray(2000).also(random::nextBytes)
            if (i % 2 == 0) "ID3".toByteArray().copyInto(b)
            TagReader.read(b)
        }
        assertNull(TagReader.read(ByteArray(0)))
    }

    @Test fun lrc() {
        val lines = Lyrics.parseLrc("[ar:Кино]\n[00:12.5] Раз\n[00:05.25][01:02.123] Припев\nбез времени\n[00:20] ")
        assertEquals(listOf(5250L, 12500L, 20000L, 62123L), lines.map { it.atMs })
        assertEquals("Припев", lines.last().text)
    }

    @Test fun cleanTitle() {
        assertEquals("Get Lucky", Lyrics.clean("Get Lucky (feat. Pharrell Williams) [Official Audio]"))
        assertEquals("Песня", Lyrics.clean("Песня prod. кто-то"))
        assertEquals("(Скобки)", Lyrics.clean("(Скобки)"))
    }
}
