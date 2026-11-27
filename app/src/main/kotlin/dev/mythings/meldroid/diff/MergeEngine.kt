package dev.mythings.meldroid.diff

enum class MergeDirection {
    LEFT_TO_RIGHT,
    RIGHT_TO_LEFT,
}

data class MergeResult(
    val left: LoadedText,
    val right: LoadedText,
    val diff: DiffResult,
)

/**
 * Applies one logical change block to the other side. The new text is
 * reconstructed from the aligned rows, so added, deleted and changed runs all
 * merge at the same position without needing a separate patch format.
 */
object MergeEngine {
    fun apply(
        rows: List<DiffRow>,
        block: ChangeBlock,
        direction: MergeDirection,
        left: LoadedText,
        right: LoadedText,
    ): MergeResult {
        val inBlock = block.startRow..block.endRow
        val newLeftLines = ArrayList<String>(left.lines.size)
        val newRightLines = ArrayList<String>(right.lines.size)

        rows.forEachIndexed { index, row ->
            val selected = index in inBlock
            if (direction == MergeDirection.LEFT_TO_RIGHT) {
                if (selected) {
                    if (row.leftPresent) newRightLines += row.left
                } else if (row.rightPresent) {
                    newRightLines += row.right
                }
            } else {
                if (selected) {
                    if (row.rightPresent) newLeftLines += row.right
                } else if (row.leftPresent) {
                    newLeftLines += row.left
                }
            }
        }

        val newLeft = left.copy(
            lines = if (direction == MergeDirection.LEFT_TO_RIGHT) left.lines else newLeftLines,
        )
        val newRight = right.copy(
            lines = if (direction == MergeDirection.LEFT_TO_RIGHT) newRightLines else right.lines,
        )
        val diff = DiffEngine.compare(newLeft, newRight)
        return MergeResult(newLeft, newRight, diff)
    }
}
