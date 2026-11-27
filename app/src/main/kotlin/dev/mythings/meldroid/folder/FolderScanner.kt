package dev.mythings.meldroid.folder

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object FolderScanner {
    private const val BUFFER_BYTES = 64 * 1024

    suspend fun compare(
        context: Context,
        leftTree: Uri,
        rightTree: Uri,
    ): FolderCompareResult = withContext(Dispatchers.IO) {
        val leftRoot = DocumentFile.fromTreeUri(context, leftTree)
            ?: error("Could not open the left folder")
        val rightRoot = DocumentFile.fromTreeUri(context, rightTree)
            ?: error("Could not open the right folder")

        val left = scan(context, leftRoot)
        val right = scan(context, rightRoot)
        val paths = (left.keys + right.keys).sortedWith(String.CASE_INSENSITIVE_ORDER)

        val rows = ArrayList<FolderRow>(paths.size)
        var identical = 0
        var modified = 0
        var added = 0
        var deleted = 0

        for (path in paths) {
            val leftEntry = left[path]
            val rightEntry = right[path]
            val kind = when {
                leftEntry != null && rightEntry != null -> {
                    val sameBytes = if (leftEntry.size != rightEntry.size) {
                        false
                    } else {
                        val leftHash = hash(context, leftEntry.uri)
                        val rightHash = hash(context, rightEntry.uri)
                        leftHash != null && leftHash == rightHash
                    }
                    if (sameBytes) {
                        identical++
                        FolderKind.IDENTICAL
                    } else {
                        modified++
                        FolderKind.MODIFIED
                    }
                }

                leftEntry != null -> {
                    deleted++
                    FolderKind.DELETED
                }

                else -> {
                    added++
                    FolderKind.ADDED
                }
            }

            rows += FolderRow(
                path = path,
                kind = kind,
                leftUri = leftEntry?.uri?.toString(),
                rightUri = rightEntry?.uri?.toString(),
                leftSize = leftEntry?.size,
                rightSize = rightEntry?.size,
            )
        }

        FolderCompareResult(
            rows = rows,
            stats = FolderStats(
                identical = identical,
                modified = modified,
                added = added,
                deleted = deleted,
            ),
        )
    }

    private fun scan(
        context: Context,
        root: DocumentFile,
    ): Map<String, Entry> {
        val result = LinkedHashMap<String, Entry>()

        fun walk(directory: DocumentFile, prefix: String) {
            val children = runCatching { directory.listFiles() }
                .getOrElse { error("Could not read ${directory.uri}: ${it.message}") }
            for (child in children) {
                val name = child.name ?: continue
                val path = if (prefix.isEmpty()) name else "$prefix/$name"
                when {
                    child.isDirectory -> walk(child, path)
                    child.isFile -> result[path] = Entry(
                        uri = child.uri,
                        size = runCatching { child.length() }.getOrDefault(0L),
                    )
                }
            }
        }

        walk(root, "")
        return result
    }

    private fun hash(context: Context, uri: Uri): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        } ?: return@runCatching null
        digest.digest().joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
    }.getOrNull()

    suspend fun compareFiles(
        leftDir: File,
        rightDir: File,
    ): FolderCompareResult = withContext(Dispatchers.IO) {
        val left = scanFiles(leftDir)
        val right = scanFiles(rightDir)
        val paths = (left.keys + right.keys).sortedWith(String.CASE_INSENSITIVE_ORDER)
        val rows = ArrayList<FolderRow>(paths.size)
        var identical = 0
        var modified = 0
        var added = 0
        var deleted = 0

        for (path in paths) {
            val leftEntry = left[path]
            val rightEntry = right[path]
            val kind = when {
                leftEntry != null && rightEntry != null -> {
                    val sameBytes = if (leftEntry.size != rightEntry.size) {
                        false
                    } else {
                        val leftHash = hashFile(leftEntry.file)
                        val rightHash = hashFile(rightEntry.file)
                        leftHash != null && leftHash == rightHash
                    }
                    if (sameBytes) {
                        identical++
                        FolderKind.IDENTICAL
                    } else {
                        modified++
                        FolderKind.MODIFIED
                    }
                }
                leftEntry != null -> {
                    deleted++
                    FolderKind.DELETED
                }
                else -> {
                    added++
                    FolderKind.ADDED
                }
            }
            rows += FolderRow(
                path = path,
                kind = kind,
                leftUri = leftEntry?.file?.let { Uri.fromFile(it).toString() },
                rightUri = rightEntry?.file?.let { Uri.fromFile(it).toString() },
                leftSize = leftEntry?.size,
                rightSize = rightEntry?.size,
            )
        }

        FolderCompareResult(
            rows = rows,
            stats = FolderStats(identical, modified, added, deleted),
        )
    }

    private fun scanFiles(root: File): Map<String, FileEntry> {
        if (!root.isDirectory) error("Not a directory: $root")
        val result = LinkedHashMap<String, FileEntry>()
        root.walkTopDown()
            .onEnter { it == root || it.isDirectory }
            .forEach { file ->
                if (file.isFile) {
                    val relative = file.relativeTo(root).invariantSeparatorsPath
                    result[relative] = FileEntry(file, file.length())
                }
            }
        return result
    }

    private fun hashFile(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
    }.getOrNull()

    private data class Entry(
        val uri: Uri,
        val size: Long,
    )

    private data class FileEntry(
        val file: File,
        val size: Long,
    )
}
