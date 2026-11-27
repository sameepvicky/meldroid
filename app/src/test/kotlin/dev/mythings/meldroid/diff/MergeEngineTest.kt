package dev.mythings.meldroid.diff

import org.junit.Assert.assertEquals
import org.junit.Test

class MergeEngineTest {
    @Test
    fun `changed block merges left into right`() {
        val left = loaded("a\nb\nc\n")
        val right = loaded("a\nB\nc\n")
        val diff = DiffEngine.compare(left, right)

        val merged = MergeEngine.apply(
            rows = diff.rows,
            block = diff.blocks.single(),
            direction = MergeDirection.LEFT_TO_RIGHT,
            left = left,
            right = right,
        )

        assertEquals(listOf("a", "b", "c"), merged.right.lines)
        assertEquals(listOf("a", "b", "c"), merged.left.lines)
        assertEquals(0, merged.diff.stats.total)
    }

    @Test
    fun `added block is removed when left is applied`() {
        val left = loaded("a\nc\n")
        val right = loaded("a\nb\nc\n")
        val diff = DiffEngine.compare(left, right)

        val merged = MergeEngine.apply(
            rows = diff.rows,
            block = diff.blocks.single(),
            direction = MergeDirection.LEFT_TO_RIGHT,
            left = left,
            right = right,
        )

        assertEquals(listOf("a", "c"), merged.right.lines)
        assertEquals(0, merged.diff.stats.total)
    }

    @Test
    fun `deleted block is inserted when left is applied`() {
        val left = loaded("a\nb\nc\n")
        val right = loaded("a\nc\n")
        val diff = DiffEngine.compare(left, right)

        val merged = MergeEngine.apply(
            rows = diff.rows,
            block = diff.blocks.single(),
            direction = MergeDirection.LEFT_TO_RIGHT,
            left = left,
            right = right,
        )

        assertEquals(listOf("a", "b", "c"), merged.right.lines)
        assertEquals(0, merged.diff.stats.total)
    }

    @Test
    fun `right to left applies the right side`() {
        val left = loaded("a\nb\nc\n")
        val right = loaded("a\nB\nc\n")
        val diff = DiffEngine.compare(left, right)

        val merged = MergeEngine.apply(
            rows = diff.rows,
            block = diff.blocks.single(),
            direction = MergeDirection.RIGHT_TO_LEFT,
            left = left,
            right = right,
        )

        assertEquals(listOf("a", "B", "c"), merged.left.lines)
        assertEquals(0, merged.diff.stats.total)
    }

    private fun loaded(text: String): LoadedText = TextLoader.fromBytes(text.toByteArray())
}
