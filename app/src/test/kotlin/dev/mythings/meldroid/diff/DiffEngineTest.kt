package dev.mythings.meldroid.diff

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiffEngineTest {
    @Test
    fun `equal files produce equal rows and no blocks`() {
        val result = compare("a\nb\n", "a\nb\n")

        assertEquals(2, result.rows.size)
        assertTrue(result.rows.all { it.kind == RowKind.EQUAL })
        assertTrue(result.blocks.isEmpty())
        assertEquals(DiffStats(added = 0, deleted = 0, changed = 0), result.stats)
    }

    @Test
    fun `inserted line is aligned against a filler`() {
        val result = compare("a\nc\n", "a\nb\nc\n")

        assertEquals(
            listOf(RowKind.EQUAL, RowKind.ADDED, RowKind.EQUAL),
            result.rows.map { it.kind },
        )
        assertEquals(null, result.rows[1].leftLineNumber)
        assertEquals(2, result.rows[1].rightLineNumber)
        assertEquals("b", result.rows[1].right)
    }

    @Test
    fun `deleted line is aligned against a filler`() {
        val result = compare("a\nb\nc\n", "a\nc\n")

        assertEquals(
            listOf(RowKind.EQUAL, RowKind.DELETED, RowKind.EQUAL),
            result.rows.map { it.kind },
        )
        assertEquals(2, result.rows[1].leftLineNumber)
        assertEquals(null, result.rows[1].rightLineNumber)
    }

    @Test
    fun `changed line gets word segments`() {
        val result = compare("val x = 1\n", "val x = 2\n")

        assertEquals(RowKind.CHANGED, result.rows.single().kind)
        assertTrue(result.rows.single().leftSegments.isNotEmpty())
        assertTrue(result.rows.single().rightSegments.isNotEmpty())
    }

    @Test
    fun `ignore whitespace keeps lines equal`() {
        val result = compare(
            left = "a  b\n",
            right = "a b\n",
            options = DiffOptions(ignoreWhitespace = true, wordLevel = false),
        )

        assertEquals(RowKind.EQUAL, result.rows.single().kind)
    }

    @Test
    fun `blocks cover contiguous changes`() {
        val result = compare("a\nb\nc\nd\n", "a\nB\nC\nd\n")

        assertEquals(1, result.blocks.size)
        assertEquals(1, result.blocks.single().startRow)
        assertEquals(2, result.blocks.single().endRow)
        assertEquals(2, result.stats.changed)
    }

    @Test
    fun `empty versus non-empty is all added`() {
        val result = compare("", "one\ntwo\n")

        assertEquals(2, result.stats.added)
        assertEquals(0, result.stats.deleted)
    }

    @Test
    fun `binary input is rejected by the loader`() {
        val loaded = TextLoader.fromBytes(byteArrayOf(0, 1, 2, 3))

        assertTrue(loaded.binary)
        assertTrue(loaded.lines.isEmpty())
    }

    @Test
    fun `crlf and lf compare equal`() {
        val left = TextLoader.fromBytes("a\r\nb\r\n".toByteArray())
        val right = TextLoader.fromBytes("a\nb\n".toByteArray())

        assertFalse(left.binary)
        assertEquals(left.lines, right.lines)
    }

    @Test
    fun `trailing newline is not an extra line`() {
        val loaded = TextLoader.fromBytes("a\nb\n".toByteArray())

        assertEquals(listOf("a", "b"), loaded.lines)
        assertTrue(loaded.hadTrailingNewline)
    }

    private fun compare(
        left: String,
        right: String,
        options: DiffOptions = DiffOptions(),
    ): DiffResult = DiffEngine.compare(
        left = TextLoader.fromBytes(left.toByteArray()),
        right = TextLoader.fromBytes(right.toByteArray()),
        options = options,
    )
}
