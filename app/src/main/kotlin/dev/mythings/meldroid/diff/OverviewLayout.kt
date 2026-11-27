package dev.mythings.meldroid.diff

/**
 * Turns logical diff rows into visual rows for the Overview mode.
 *
 * Both sides are wrapped at the same fixed column count. The taller side
 * determines how many visual rows the pair needs; the shorter side gets blank
 * continuation rows so the panes stay aligned. Line numbers appear only on the
 * first visual row of each logical line.
 */
object OverviewLayout {
    const val DEFAULT_COLUMNS = 120

    fun wrap(rows: List<DiffRow>, columns: Int = DEFAULT_COLUMNS): List<DiffRow> {
        if (columns <= 0) return rows
        val result = ArrayList<DiffRow>(rows.size)
        for (row in rows) {
            val leftChunks = if (row.leftPresent) wrapText(row.left, columns) else emptyList()
            val rightChunks = if (row.rightPresent) wrapText(row.right, columns) else emptyList()
            val count = maxOf(leftChunks.size, rightChunks.size, 1)

            for (index in 0 until count) {
                val hasLeft = index < leftChunks.size
                val hasRight = index < rightChunks.size
                result += DiffRow(
                    left = if (hasLeft) leftChunks[index] else "",
                    right = if (hasRight) rightChunks[index] else "",
                    leftLineNumber = if (index == 0) row.leftLineNumber else null,
                    rightLineNumber = if (index == 0) row.rightLineNumber else null,
                    kind = row.kind,
                    leftSegments = emptyList(),
                    rightSegments = emptyList(),
                    leftPresent = hasLeft,
                    rightPresent = hasRight,
                )
            }
        }
        return result
    }

    private fun wrapText(text: String, columns: Int): List<String> {
        if (text.length <= columns) return listOf(text)
        val chunks = ArrayList<String>(text.length / columns + 1)
        var start = 0
        while (start < text.length) {
            var end = minOf(start + columns, text.length)
            if (end < text.length) {
                val space = text.lastIndexOf(' ', end - 1)
                if (space > start + columns / 2) {
                    end = space + 1
                }
            }
            chunks += text.substring(start, end)
            start = end
        }
        return chunks
    }
}
