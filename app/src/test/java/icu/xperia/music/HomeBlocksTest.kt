package icu.xperia.music

import icu.xperia.music.data.BlockKind
import icu.xperia.music.data.HomeBlock
import icu.xperia.music.data.Play
import icu.xperia.music.data.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeBlocksTest {
    private val day = 86_400_000L
    private val now = 100 * day
    private fun track(name: String) = Track(0, 1, name.hashCode().toLong(), name, "Кто", 100, "", "u$name", "", "", 0, 0)
    private val all = listOf("A", "B", "C", "D").map(::track)
    private fun play(name: String, daysAgo: Int) = Play(0, name, "кто", 100, now - daysAgo * day, 90_000, true, true, "")
    private val plays = listOf(play("A", 60), play("B", 5), play("b", 4), play("C", 3), play("Чужой", 1))
    private fun names(kind: BlockKind) = HomeBlock.tracks(kind, all, plays, listOf(all[0], all[3]), now, 1).map { it.title }

    @Test fun picks() {
        assertEquals(listOf("A", "B", "C", "D"), names(BlockKind.Recent))
        assertEquals(listOf("C", "B", "A"), names(BlockKind.Last))
        assertEquals(listOf("B", "C"), names(BlockKind.Often))
        assertEquals(setOf("A", "D"), names(BlockKind.Forgotten).toSet())
        assertEquals(listOf("A", "D"), names(BlockKind.Liked))
    }

    @Test fun survivesSaving() {
        val mine = listOf(HomeBlock(BlockKind.Often, true, 2), HomeBlock(BlockKind.Recent, false, 1))
        val back = HomeBlock.read(HomeBlock.write(mine))
        assertEquals(mine, back.take(2))
        assertEquals(BlockKind.entries.toSet(), back.map { it.kind }.toSet())
        assertTrue(back.drop(2).none { it.on })
    }

    @Test fun garbageMeansDefault() {
        assertEquals(HomeBlock.start, HomeBlock.read(""))
        assertEquals(HomeBlock.start, HomeBlock.read("что-то:1:0,recent"))
    }
}
