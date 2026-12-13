package com.music.bitchord.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopScrollbarsTest {

    @Test
    fun `initialCharOf folds diacritics, skips punctuation, and buckets numbers to hash`() {
        assertEquals('A', DesktopAlphabetIndex.initialCharOf("arctic monkeys"))
        assertEquals('E', DesktopAlphabetIndex.initialCharOf("Élan"))
        assertEquals('R', DesktopAlphabetIndex.initialCharOf("'Round Midnight"))
        assertEquals('H', DesktopAlphabetIndex.initialCharOf(" \"Heroes\""))
        assertEquals('#', DesktopAlphabetIndex.initialCharOf("1989"))
        assertEquals('#', DesktopAlphabetIndex.initialCharOf("21"))
        assertEquals('#', DesktopAlphabetIndex.initialCharOf("..."))
        assertEquals('#', DesktopAlphabetIndex.initialCharOf("   "))
    }

    @Test
    fun `buildIndex maps first occurrences with offset in ascending and descending order`() {
        val albums = listOf(
            "21",
            "Abbey Road",
            "Achtung Baby",
            "Currents",
            "Discovery",
        )
        val asc = DesktopAlphabetIndex.buildIndex(albums, indexOffset = 2, descending = false)
        assertEquals(listOf('A', 'C', 'D', '#'), asc.map { it.letter })
        assertEquals(listOf(3, 5, 6, 2), asc.map { it.firstItemIndex })
        assertEquals("Abbey Road", asc.first { it.letter == 'A' }.firstTitle)

        val desc = DesktopAlphabetIndex.buildIndex(albums.reversed(), indexOffset = 1, descending = true)
        assertEquals(listOf('#', 'D', 'C', 'A'), desc.map { it.letter })
        assertEquals(listOf(5, 1, 2, 3), desc.map { it.firstItemIndex })
    }

    @Test
    fun `nearestEntry resolves exact bucket or nearest neighbor in scrub order`() {
        val entries = DesktopAlphabetIndex.buildIndex(
            listOf("1989", "Born to Die", "Currents", "Melodrama"),
            descending = false,
        )
        assertEquals('B', DesktopAlphabetIndex.nearestEntry(entries, 'A')?.letter)
        assertEquals('C', DesktopAlphabetIndex.nearestEntry(entries, 'C')?.letter)
        assertEquals('M', DesktopAlphabetIndex.nearestEntry(entries, 'H')?.letter)
        assertEquals('#', DesktopAlphabetIndex.nearestEntry(entries, 'Z')?.letter)

        val empty = DesktopAlphabetIndex.nearestEntry(emptyList(), 'A')
        assertNull(empty)
    }

    @Test
    fun `activeLetterForVisibleIndex tracks header and scrolled sections`() {
        val entries = DesktopAlphabetIndex.buildIndex(
            listOf("Alpha", "Beta", "Delta", "Echo", "Zeta"),
            indexOffset = 4,
        )
        // While scrolled inside leading headers (< offset), highlights first bucket
        assertEquals('A', DesktopAlphabetIndex.activeLetterForVisibleIndex(entries, 0))
        assertEquals('A', DesktopAlphabetIndex.activeLetterForVisibleIndex(entries, 4))
        assertEquals('B', DesktopAlphabetIndex.activeLetterForVisibleIndex(entries, 5))
        // Letter 'C' missing -> stays on 'B' until 'D' (index 6)
        assertEquals('E', DesktopAlphabetIndex.activeLetterForVisibleIndex(entries, 7))
        assertEquals('Z', DesktopAlphabetIndex.activeLetterForVisibleIndex(entries, 12))
    }

    @Test
    fun `eligibility and alphabetical ordering checks guard scrubber visibility`() {
        val tooFew = List(8) { idx -> ('A' + idx).toString() + " Album" }
        assertFalse(DesktopAlphabetIndex.isEligibleForScrubber(tooFew))

        val singleLetter = List(15) { idx -> "Album $idx" }
        assertFalse(DesktopAlphabetIndex.isEligibleForScrubber(singleLetter))

        val validAsc = ('A'..'N').map { "$it Album" }
        assertTrue(DesktopAlphabetIndex.isEligibleForScrubber(validAsc))
        assertTrue(DesktopAlphabetIndex.isAlphabeticallyOrdered(validAsc, descending = false))
        assertFalse(DesktopAlphabetIndex.isAlphabeticallyOrdered(validAsc, descending = true))

        val validDesc = validAsc.reversed()
        assertTrue(DesktopAlphabetIndex.isAlphabeticallyOrdered(validDesc, descending = true))
        assertFalse(DesktopAlphabetIndex.isAlphabeticallyOrdered(validDesc, descending = false))

        val randomOrder = listOf(
            "Zebra", "Apple", "Mango", "Banana", "Yacht", "Cat",
            "Xylophone", "Dog", "Whale", "Elephant", "Violet", "Fox",
        )
        assertFalse(DesktopAlphabetIndex.isAlphabeticallyOrdered(randomOrder, descending = false))
    }

    @Test
    fun `descending nearestEntry walks backwards toward lower letters`() {
        val descEntries = DesktopAlphabetIndex.buildIndex(
            listOf("Zeta", "Melodrama", "Currents", "1989"),
            descending = true,
        )
        val jump = assertNotNull(DesktopAlphabetIndex.nearestEntry(descEntries, 'R', descending = true))
        assertEquals('M', jump.letter)
    }
}
