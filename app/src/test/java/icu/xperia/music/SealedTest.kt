package icu.xperia.music

import icu.xperia.music.data.Sealed
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.random.Random

class SealedTest {
    @get:Rule val tmp = TemporaryFolder()
    private val big = Random(1).nextBytes(3_500_000)
    private lateinit var sealed: ByteArray

    @Before fun pack() {
        val from = tmp.newFolder("from")
        File(from, "files/a").mkdirs()
        File(from, "files/a/big").writeBytes(big); File(from, "shared_prefs").mkdirs(); File(from, "shared_prefs/пусто.xml").writeText("")
        sealed = ByteArrayOutputStream().also { Sealed.pack(from, listOf("files/a/big", "shared_prefs/пусто.xml"), "пароль 123", it) }.toByteArray()
    }

    private fun open(data: ByteArray, password: String = "пароль 123", allowed: Set<String> = setOf("files", "shared_prefs")) =
        File(tmp.root, "to${Random.nextInt()}").also { it.mkdirs(); Sealed.unpack(data.inputStream(), password, it, allowed) }

    @Test fun thereAndBack() {
        val to = open(sealed)
        assertArrayEquals(big, File(to, "files/a/big").readBytes())
        assert(File(to, "shared_prefs/пусто.xml").length() == 0L)
    }

    @Test fun wrongPassword() { assertThrows(Sealed.WrongPassword::class.java) { open(sealed, "не тот") } }

    @Test fun changedOrCut() {
        assertThrows(Sealed.WrongPassword::class.java) { open(sealed.clone().also { it[2_000_000] = (it[2_000_000] + 1).toByte() }) }
        assertThrows(IOException::class.java) { open(sealed.copyOf(sealed.size - 10)) }
        assertThrows(IOException::class.java) { open(sealed.copyOf(24 + (1 shl 20) + 21)) } // обрезан ровно по куску
    }

    @Test fun strangers() {
        assertThrows(Sealed.NotOurs::class.java) { open("просто текст, и довольно длинный".encodeToByteArray()) }
        assertThrows(IOException::class.java) { open(sealed, allowed = setOf("shared_prefs")) }
    }
}
