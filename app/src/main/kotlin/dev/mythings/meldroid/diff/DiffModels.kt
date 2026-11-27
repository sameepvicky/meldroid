package dev.mythings.meldroid.diff

/** A highlighted range inside a line, with [start] inclusive and [end] exclusive. */
data class TextSegment(val start: Int, val end: Int)

enum class RowKind {
    EQUAL,
    ADDED,
    DELETED,
    CHANGED,
}

/**
 * One display row. Both sides always exist as strings; the side that has no
 * corresponding source line uses an empty string. A null line number is the
 * reliable signal that the side is a filler.
 */
data class DiffRow(
    val left: String,
    val right: String,
    val leftLineNumber: Int?,
    val rightLineNumber: Int?,
    val kind: RowKind,
    val leftSegments: List<TextSegment> = emptyList(),
    val rightSegments: List<TextSegment> = emptyList(),
    /**
     * Whether the side has a real line to draw. A continuation row created by
     * Overview wrapping has text but no line number, while a filler side has
     * neither.
     */
    val leftPresent: Boolean = leftLineNumber != null,
    val rightPresent: Boolean = rightLineNumber != null,
)

/** Inclusive row range that contains a contiguous run of non-equal rows. */
data class ChangeBlock(val startRow: Int, val endRow: Int)

data class DiffStats(
    val added: Int,
    val deleted: Int,
    val changed: Int,
) {
    val total: Int get() = added + deleted + changed
}

data class DiffResult(
    val rows: List<DiffRow>,
    val blocks: List<ChangeBlock>,
    val stats: DiffStats,
    val leftLineCount: Int,
    val rightLineCount: Int,
    val maxLeftLineLength: Int,
    val maxRightLineLength: Int,
)

data class DiffOptions(
    val ignoreWhitespace: Boolean = false,
    val ignoreCase: Boolean = false,
    val wordLevel: Boolean = true,
)

data class LoadedText(
    val lines: List<String>,
    val encoding: String,
    val hadTrailingNewline: Boolean,
    val binary: Boolean,
)
