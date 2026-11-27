package dev.mythings.meldroid.diff

import com.github.difflib.DiffUtils
import com.github.difflib.patch.DeltaType

object DiffEngine {
    fun compare(
        left: LoadedText,
        right: LoadedText,
        options: DiffOptions = DiffOptions(),
    ): DiffResult {
        val leftKeys = left.lines.map { key(it, options) }
        val rightKeys = right.lines.map { key(it, options) }
        val patch = DiffUtils.diff(leftKeys, rightKeys)

        val rows = ArrayList<DiffRow>()
        var leftIndex = 0
        var rightIndex = 0

        // java-diff-utils reports changed chunks, not the equal runs between
        // them. Walk the chunk positions so every unchanged line becomes a row.
        fun addEqualRun(untilLeft: Int, untilRight: Int) {
            while (leftIndex < untilLeft && rightIndex < untilRight) {
                rows += DiffRow(
                    left = left.lines[leftIndex],
                    right = right.lines[rightIndex],
                    leftLineNumber = leftIndex + 1,
                    rightLineNumber = rightIndex + 1,
                    kind = RowKind.EQUAL,
                )
                leftIndex++
                rightIndex++
            }
        }

        for (delta in patch.deltas) {
            val source = delta.source.lines
            val target = delta.target.lines

            addEqualRun(delta.source.position, delta.target.position)

            when (delta.type) {
                DeltaType.EQUAL -> {
                    addEqualRun(
                        delta.source.position + source.size,
                        delta.target.position + target.size,
                    )
                }

                DeltaType.DELETE -> {
                    source.forEach { _ ->
                        rows += DiffRow(
                            left = left.lines[leftIndex],
                            right = "",
                            leftLineNumber = leftIndex + 1,
                            rightLineNumber = null,
                            kind = RowKind.DELETED,
                        )
                        leftIndex++
                    }
                }

                DeltaType.INSERT -> {
                    target.forEach { _ ->
                        rows += DiffRow(
                            left = "",
                            right = right.lines[rightIndex],
                            leftLineNumber = null,
                            rightLineNumber = rightIndex + 1,
                            kind = RowKind.ADDED,
                        )
                        rightIndex++
                    }
                }

                DeltaType.CHANGE -> {
                    val count = maxOf(source.size, target.size)
                    for (index in 0 until count) {
                        val hasLeft = index < source.size
                        val hasRight = index < target.size

                        when {
                            hasLeft && hasRight -> {
                                val leftText = left.lines[leftIndex]
                                val rightText = right.lines[rightIndex]
                                val segments = if (options.wordLevel) {
                                    WordDiff.changedRanges(leftText, rightText)
                                } else {
                                    emptyList<TextSegment>() to emptyList()
                                }
                                rows += DiffRow(
                                    left = leftText,
                                    right = rightText,
                                    leftLineNumber = leftIndex + 1,
                                    rightLineNumber = rightIndex + 1,
                                    kind = RowKind.CHANGED,
                                    leftSegments = segments.first,
                                    rightSegments = segments.second,
                                )
                                leftIndex++
                                rightIndex++
                            }

                            hasLeft -> {
                                rows += DiffRow(
                                    left = left.lines[leftIndex],
                                    right = "",
                                    leftLineNumber = leftIndex + 1,
                                    rightLineNumber = null,
                                    kind = RowKind.DELETED,
                                )
                                leftIndex++
                            }

                            else -> {
                                rows += DiffRow(
                                    left = "",
                                    right = right.lines[rightIndex],
                                    leftLineNumber = null,
                                    rightLineNumber = rightIndex + 1,
                                    kind = RowKind.ADDED,
                                )
                                rightIndex++
                            }
                        }
                    }
                }
            }
        }

        addEqualRun(left.lines.size, right.lines.size)
        while (leftIndex < left.lines.size) {
            rows += DiffRow(
                left = left.lines[leftIndex],
                right = "",
                leftLineNumber = leftIndex + 1,
                rightLineNumber = null,
                kind = RowKind.DELETED,
            )
            leftIndex++
        }
        while (rightIndex < right.lines.size) {
            rows += DiffRow(
                left = "",
                right = right.lines[rightIndex],
                leftLineNumber = null,
                rightLineNumber = rightIndex + 1,
                kind = RowKind.ADDED,
            )
            rightIndex++
        }

        val blocks = changeBlocks(rows)
        val stats = DiffStats(
            added = rows.count { it.kind == RowKind.ADDED },
            deleted = rows.count { it.kind == RowKind.DELETED },
            changed = rows.count { it.kind == RowKind.CHANGED },
        )

        return DiffResult(
            rows = rows,
            blocks = blocks,
            stats = stats,
            leftLineCount = left.lines.size,
            rightLineCount = right.lines.size,
            maxLeftLineLength = rows.maxOfOrNull { it.left.length } ?: 0,
            maxRightLineLength = rows.maxOfOrNull { it.right.length } ?: 0,
        )
    }

    private fun key(line: String, options: DiffOptions): String {
        var value = line
        if (options.ignoreWhitespace) {
            value = value.trim().replace(Regex("\\s+"), " ")
        }
        if (options.ignoreCase) {
            value = value.lowercase()
        }
        return value
    }

    fun changeBlocks(rows: List<DiffRow>): List<ChangeBlock> {
        val blocks = mutableListOf<ChangeBlock>()
        var start = -1

        rows.forEachIndexed { index, row ->
            if (row.kind != RowKind.EQUAL) {
                if (start == -1) start = index
            } else if (start != -1) {
                blocks += ChangeBlock(start, index - 1)
                start = -1
            }
        }
        if (start != -1) blocks += ChangeBlock(start, rows.lastIndex)
        return blocks
    }
}
