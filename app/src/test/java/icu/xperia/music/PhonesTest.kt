package icu.xperia.music

import icu.xperia.music.data.Phones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PhonesTest {
    private val phones = Phones(File("src/main/assets/countries.txt").readText())

    @Test fun mainCountryOfSharedCode() {
        assertEquals("RU", phones.byCode("7")?.iso); assertEquals("US", phones.byCode("1")?.iso); assertEquals("GB", phones.byCode("44")?.iso)
    }
    @Test fun split() {
        fun s(d: String) = phones.split(d)?.let { it.first.iso to it.second }
        assertEquals("RU" to "9161234567", s("79161234567"))
        assertEquals("KZ" to "7011234567", s("77011234567"))
        assertEquals("UZ" to "901234567", s("998901234567"))
        assertNull(s("0"))
    }
    @Test fun longerCodes() { assertFalse(phones.longer("7")); assertTrue(phones.longer("99")); assertFalse(phones.longer("998")) }
    @Test fun format() {
        assertEquals("916 123 45 67", Phones.format("9161234567", "### ### ## ##"))
        assertEquals("916", Phones.format("916", "### ### ## ##"))
        assertEquals("916 1", Phones.format("9161", "### ### ## ##"))
        assertEquals("916 123 45 6789", Phones.format("916123456789", "### ### ## ##"))
        assertEquals("12", Phones.format("12", ""))
    }
    @Test fun rest() {
        assertEquals("### ### ## ##", Phones.rest(0, "### ### ## ##"))
        assertEquals(" ### ## ##", Phones.rest(3, "### ### ## ##"))
        assertEquals("", Phones.rest(12, "### ### ## ##"))
    }
    @Test fun names() { assertEquals("Россия", phones.byIso("RU")?.name); assertEquals("🇷🇺", phones.byIso("RU")?.flag) }
}
