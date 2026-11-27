package dev.mythings.meldroid.diff

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverviewLayoutTest {
    @Test
    fun `long lines wrap into visual rows with line number only on first`() {
        val text = "x".repeat(25)
        val row = DiffRow(
            left = text,
            right = text,
            leftLineNumber = 7,
            rightLineNumber = 7,
            kind = RowKind.EQUAL,
        )

        val wrapped = OverviewLayout.wrap(listOf(row), columns = 10)

        assertEquals(3, wrapped.size)
        assertEquals(7, wrapped.first().leftLineNumber)
        assertNull(wrapped[1].leftLineNumber)
        assertNull(wrapped[2].leftLineNumber)
        assertTrue(wrapped.all { it.leftPresent && it.rightPresent })
        assertEquals(text, wrapped.joinToString("") { it.left })
    }

    @Test
    fun `shorter side gets blank continuation rows`() {
        val row = DiffRow(
            left = "left side is long enough to wrap",
            right = "short",
            leftLineNumber = 2,
            rightLineNumber = 2,
            kind = RowKind.CHANGED,
        )

        val wrapped = OverviewLayout.wrap(listOf(row), columns = 10)

        assertEquals(4, wrapped.size)
        assertTrue(wrapped.first().rightPresent)
        assertTrue(wrapped.drop(1).none { it.rightPresent })
        assertTrue(wrapped.drop(1).all { it.leftPresent })
    }

    @Test
    fun `missing side stays a filler`() {
        val row = DiffRow(
            left = "",
            right = "added line",
            leftLineNumber = null,
            rightLineNumber = 3,
            kind = RowKind.ADDED,
        )

        val wrapped = OverviewLayout.wrap(listOf(row), columns = 40)

        assertEquals(1, wrapped.size)
        assertFalse(wrapped.single().leftPresent)
        assertTrue(wrapped.single().rightPresent)
        assertEquals(3, wrapped.single().rightLineNumber)
    }

    @Test
    fun `empty line still produces one visual row`() {
        val row = DiffRow(
            left = "",
            right = "",
            leftLineNumber = 1,
            rightLineNumber = 1,
            kind = RowKind.EQUAL,
        )

        assertEquals(1, OverviewLayout.wrap(listOf(row), columns = 120).size)
    }
}
