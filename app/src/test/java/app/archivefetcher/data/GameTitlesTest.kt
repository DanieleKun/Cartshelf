package app.archivefetcher.data

import app.archivefetcher.ui.ConsoleLabels
import org.junit.Assert.assertEquals
import org.junit.Test

class GameTitlesTest {
    @Test
    fun `the title loses its extension and every tag`() {
        assertEquals("007 Shitou - The Duel", GameTitles.displayTitle("007 Shitou - The Duel (Japan) (En).7z"))
        assertEquals("Sonic the Hedgehog 2", GameTitles.displayTitle("Sonic the Hedgehog 2 (Europe) (Rev 1).zip"))
        assertEquals("16t", GameTitles.displayTitle("16t (Japan) (Game no Kanzume Vol. 2) [b].7z"))
    }

    @Test
    fun `a name made only of tags stays readable`() {
        assertEquals("(Beta)", GameTitles.displayTitle("(Beta).zip"))
    }

    @Test
    fun `the tags that tell versions apart are kept, region language and disc are not`() {
        assertEquals(listOf("Rev 1"), GameTitles.extraTags("Sonic the Hedgehog 2 (Europe) (Rev 1).zip"))
        assertEquals(listOf("Game no Kanzume Vol. 2", "b"), GameTitles.extraTags("16t (Japan) (Game no Kanzume Vol. 2) [b].7z"))
        assertEquals(emptyList<String>(), GameTitles.extraTags("Final Fantasy VII (Europe) (En,Fr,De) (Disc 2).chd"))
    }

    @Test
    fun `consoles get the short name players use, and lose their maker on a shelf`() {
        assertEquals("SNES", ConsoleLabels.label("nintendo-snes", "Nintendo - Super Nintendo Entertainment System"))
        assertEquals("MCS", ConsoleLabels.label("custom-console", "Sega - Mega CD / Sega CD"))
        assertEquals("Mega Drive / Genesis", ConsoleLabels.shortName("Sega - Mega Drive / Genesis"))
        assertEquals("DOS", ConsoleLabels.shortName("DOS"))
    }
}
