package icu.xperia.music.data

/** Достаёт альбом из начала аудиофайла: mp3 (ID3), flac/ogg/opus (Vorbis), m4a. Целый файл для этого не нужен. */
object TagReader {
    data class Tag(val album: String, val albumArtist: String, val number: Int)

    /** Сколько байт от начала занимают теги mp3, 0 если это не ID3. */
    fun id3Size(b: ByteArray): Int = if (b.size > 10 && b[0] == 'I'.code.toByte() && b[1] == 'D'.code.toByte() && b[2] == '3'.code.toByte()) 10 + synchsafe(b, 6) else 0

    fun read(b: ByteArray): Tag? = when {
        id3Size(b) > 0 -> id3(b)
        b.size > 12 && String(b, 4, 4, Charsets.ISO_8859_1) == "ftyp" -> mp4(b)
        else -> vorbis(b)
    }

    private fun u(b: ByteArray, i: Int) = b[i].toInt() and 0xFF
    private fun synchsafe(b: ByteArray, i: Int) = (u(b, i) and 127 shl 21) or (u(b, i + 1) and 127 shl 14) or (u(b, i + 2) and 127 shl 7) or (u(b, i + 3) and 127)
    private fun int32(b: ByteArray, i: Int) = (u(b, i) shl 24) or (u(b, i + 1) shl 16) or (u(b, i + 2) shl 8) or u(b, i + 3)

    private fun id3(b: ByteArray): Tag? {
        val version = u(b, 3)
        val end = minOf(id3Size(b), b.size)
        val idLength = if (version == 2) 3 else 4
        val header = if (version == 2) 6 else 10
        var i = 10
        if (version >= 3 && u(b, 5) and 0x40 != 0 && b.size > 14) i += if (version == 4) synchsafe(b, 10) else int32(b, 10) + 4
        var album = ""; var artist = ""; var number = 0
        if (i !in 0..MAX) return null
        while (i + header <= end && b[i].toInt() != 0) {
            val id = String(b, i, idLength, Charsets.ISO_8859_1)
            val size = when (version) {
                2 -> (u(b, i + 3) shl 16) or (u(b, i + 4) shl 8) or u(b, i + 5)
                3 -> int32(b, i + 4)
                else -> synchsafe(b, i + 4)
            }
            // В битом файле размер может быть любым, даже отрицательным
            if (size !in 1..MAX) break
            val from = i + header
            if (id in TEXT && from + size <= end) {
                val text = text(b, from, size)
                when (id) {
                    "TALB", "TAL" -> album = text
                    "TPE2", "TP2" -> artist = text
                    else -> number = text.substringBefore('/').trim().toIntOrNull() ?: 0
                }
            }
            i = from + size
        }
        return if (album.isBlank()) null else Tag(album, artist, number)
    }

    private const val MAX = 1 shl 28
    private val TEXT = setOf("TALB", "TAL", "TPE2", "TP2", "TRCK", "TRK")

    private fun text(b: ByteArray, from: Int, size: Int): String {
        val raw = b.copyOfRange(from + 1, from + size)
        val s = when (u(b, from)) {
            1 -> String(raw, Charsets.UTF_16)
            2 -> String(raw, Charsets.UTF_16BE)
            3 -> String(raw, Charsets.UTF_8)
            // В старых русских mp3 под видом Latin-1 лежит Windows-1251
            else -> if (raw.count { it < 0 } > raw.size / 3) String(raw, charset("windows-1251")) else String(raw, Charsets.ISO_8859_1)
        }
        return s.substringBefore('\u0000').trim()
    }

    /** Запись вида «длина (4 байта, little-endian), КЛЮЧ=значение». */
    private fun vorbis(b: ByteArray): Tag? {
        fun find(key: String): String {
            val k = "$key=".toByteArray()
            for (i in 4 until b.size - k.size) {
                if (!k.indices.all { b[i + it].toInt().toChar().uppercaseChar() == k[it].toInt().toChar() }) continue
                val size = u(b, i - 4) or (u(b, i - 3) shl 8) or (u(b, i - 2) shl 16) or (u(b, i - 1) shl 24)
                if (size in k.size..2000 && i + size <= b.size) return String(b, i + k.size, size - k.size, Charsets.UTF_8).trim()
            }
            return ""
        }
        val album = find("ALBUM")
        return if (album.isBlank()) null else Tag(album, find("ALBUMARTIST"), find("TRACKNUMBER").substringBefore('/').toIntOrNull() ?: 0)
    }

    /** Атом «©alb», внутри которого лежит атом «data» с текстом. */
    private fun mp4(b: ByteArray): Tag? {
        fun find(a: Int, name: String): String {
            for (i in 0 until b.size - 24) {
                if (u(b, i) != a || String(b, i + 1, 3, Charsets.ISO_8859_1) != name || String(b, i + 8, 4, Charsets.ISO_8859_1) != "data") continue
                val size = int32(b, i + 4) - 16
                if (size in 1..2000 && i + 20 + size <= b.size) return String(b, i + 20, size, Charsets.UTF_8).trim()
            }
            return ""
        }
        val album = find(0xA9, "alb")
        return if (album.isBlank()) null else Tag(album, find('a'.code, "ART"), 0)
    }
}
