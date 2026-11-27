package dev.mythings.meldroid.folder

enum class FolderKind {
    IDENTICAL,
    MODIFIED,
    ADDED,
    DELETED,
}

data class FolderRow(
    val path: String,
    val kind: FolderKind,
    val leftUri: String?,
    val rightUri: String?,
    val leftSize: Long?,
    val rightSize: Long?,
)

data class FolderStats(
    val identical: Int,
    val modified: Int,
    val added: Int,
    val deleted: Int,
) {
    val changed: Int get() = modified + added + deleted
}

data class FolderCompareResult(
    val rows: List<FolderRow>,
    val stats: FolderStats,
)
