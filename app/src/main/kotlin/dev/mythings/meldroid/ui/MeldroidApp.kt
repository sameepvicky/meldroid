package dev.mythings.meldroid.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import dev.mythings.meldroid.diff.DiffEngine
import dev.mythings.meldroid.diff.LoadedText
import dev.mythings.meldroid.diff.TextLoader
import dev.mythings.meldroid.folder.FolderCompareResult
import dev.mythings.meldroid.folder.FolderKind
import dev.mythings.meldroid.folder.FolderRow
import dev.mythings.meldroid.folder.FolderScanner
import dev.mythings.meldroid.folder.FolderStats
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class FileDoc(
    val name: String,
    val uri: Uri?,
    val loaded: LoadedText,
)

enum class CompareMode {
    FILES,
    FOLDERS,
}

data class CompareRequest(
    val left: Uri,
    val right: Uri,
    val leftLabel: String? = null,
    val rightLabel: String? = null,
    val mode: CompareMode = CompareMode.FILES,
)

private const val MAX_FILE_BYTES = 20 * 1024 * 1024

@Composable
fun MeldroidApp(
    initialRequest: CompareRequest? = null,
    allFilesAccess: Boolean = false,
    onGrantAllFiles: () -> Unit = {},
    onRequestConsumed: (CompareRequest) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var left by remember { mutableStateOf<FileDoc?>(null) }
    var right by remember { mutableStateOf<FileDoc?>(null) }
    var session by remember { mutableStateOf<DiffSession?>(null) }
    var saveStatus by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    var folderMode by remember { mutableStateOf(false) }
    var leftFolder by remember { mutableStateOf<FolderSelection?>(null) }
    var rightFolder by remember { mutableStateOf<FolderSelection?>(null) }
    var folderResult by remember { mutableStateOf<FolderCompareResult?>(null) }
    var folderBusy by remember { mutableStateOf(false) }
    var folderError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(initialRequest) {
        val request = initialRequest ?: return@LaunchedEffect
        if (request.mode == CompareMode.FOLDERS) {
            folderMode = true
            folderBusy = true
            folderError = null
            try {
                leftFolder = FolderSelection(
                    uri = request.left,
                    name = request.leftLabel ?: folderName(context, request.left),
                )
                rightFolder = FolderSelection(
                    uri = request.right,
                    name = request.rightLabel ?: folderName(context, request.right),
                )
                folderResult = if (
                    request.left.scheme == "file" &&
                    request.right.scheme == "file"
                ) {
                    if (!Environment.isExternalStorageManager()) {
                        throw IOException(
                            "All files access is not granted. Tap “Grant all files access” on the home screen.",
                        )
                    }
                    FolderScanner.compareFiles(
                        leftDir = File(requireNotNull(request.left.path)),
                        rightDir = File(requireNotNull(request.right.path)),
                    )
                } else {
                    FolderScanner.compare(
                        context = context,
                        leftTree = request.left,
                        rightTree = request.right,
                    )
                }
            } catch (t: Throwable) {
                folderError = "Could not open the supplied folders: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                if (coroutineContext.isActive) {
                    folderBusy = false
                    onRequestConsumed(request)
                }
            }
            return@LaunchedEffect
        }

        busy = true
        error = null
        try {
            val leftDoc = withContext(Dispatchers.IO) {
                readRequestedFile(context, request.left, request.leftLabel)
            }
            val rightDoc = withContext(Dispatchers.IO) {
                readRequestedFile(context, request.right, request.rightLabel)
            }
            if (leftDoc.loaded.binary || rightDoc.loaded.binary) {
                error = "One of the selected files is binary; text comparison needs text files."
            } else {
                val result = withContext(Dispatchers.Default) {
                    DiffEngine.compare(leftDoc.loaded, rightDoc.loaded)
                }
                left = leftDoc
                right = rightDoc
                session = DiffSession(
                    leftName = leftDoc.name,
                    rightName = rightDoc.name,
                    result = result,
                    leftDoc = leftDoc,
                    rightDoc = rightDoc,
                )
            }
        } catch (t: Throwable) {
            error = "Could not open the supplied files: ${t.message ?: t.javaClass.simpleName}"
        } finally {
            if (coroutineContext.isActive) {
                busy = false
                onRequestConsumed(request)
            }
        }
    }

    fun loadDocument(uri: Uri, onLoaded: (FileDoc) -> Unit) {
        busy = true
        error = null
        scope.launch {
            try {
                val doc = withContext(Dispatchers.IO) { readDocument(context, uri) }
                if (doc.loaded.binary) {
                    error = "${doc.name} looks like a binary file. Text comparison needs a text file."
                } else {
                    try {
                        context.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                    } catch (_: SecurityException) {
                        // Some providers do not offer persistable grants; the current read is enough.
                    }
                    onLoaded(doc)
                }
            } catch (t: Throwable) {
                error = "Could not open the file: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                busy = false
            }
        }
    }

    val leftPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let { loadDocument(it) { doc -> left = doc } }
    }

    val rightPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let { loadDocument(it) { doc -> right = doc } }
    }

    fun loadFolder(uri: Uri, onLoaded: (FolderSelection) -> Unit) {
        val name = runCatching {
            DocumentFile.fromTreeUri(context, uri)?.name
        }.getOrNull() ?: uri.lastPathSegment ?: "folder"
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (_: SecurityException) {
            // The tree grant may only last for this process.
        }
        onLoaded(FolderSelection(uri, name))
        folderResult = null
        folderError = null
    }

    val leftFolderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        uri?.let { loadFolder(it) { selection -> leftFolder = selection } }
    }

    val rightFolderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        uri?.let { loadFolder(it) { selection -> rightFolder = selection } }
    }

    fun compare() {
        val leftDoc = left ?: return
        val rightDoc = right ?: return
        busy = true
        error = null
        scope.launch {
            try {
                val result = withContext(Dispatchers.Default) {
                    DiffEngine.compare(leftDoc.loaded, rightDoc.loaded)
                }
                session = DiffSession(
                    leftName = leftDoc.name,
                    rightName = rightDoc.name,
                    result = result,
                    leftDoc = leftDoc,
                    rightDoc = rightDoc,
                )
            } catch (t: Throwable) {
                error = "Comparison failed: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                busy = false
            }
        }
    }

    fun loadSample() {
        left = FileDoc(
            name = "greet-left.kt",
            uri = null,
            loaded = TextLoader.fromBytes(sampleLeft.toByteArray()),
        )
        right = FileDoc(
            name = "greet-right.kt",
            uri = null,
            loaded = TextLoader.fromBytes(sampleRight.toByteArray()),
        )
        error = null
    }

    fun loadSampleFolders() {
        folderMode = true
        folderResult = sampleFolderResult
        folderError = null
        leftFolder = null
        rightFolder = null
    }

    fun compareFolders() {
        val leftSelection = leftFolder ?: return
        val rightSelection = rightFolder ?: return
        folderBusy = true
        folderError = null
        folderResult = null
        scope.launch {
            try {
                folderResult = FolderScanner.compare(
                    context = context,
                    leftTree = leftSelection.uri,
                    rightTree = rightSelection.uri,
                )
            } catch (t: Throwable) {
                folderError = "Folder comparison failed: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                folderBusy = false
            }
        }
    }

    fun openFolderRow(row: FolderRow) {
        if (row.kind == FolderKind.IDENTICAL) return
        folderBusy = true
        folderError = null
        scope.launch {
            try {
                val samplePair = if (row.leftUri == null && row.rightUri == null) {
                    sampleFolderDiffs[row.path]
                } else {
                    null
                }
                val leftUri = row.leftUri?.let(Uri::parse)
                val rightUri = row.rightUri?.let(Uri::parse)
                val leftDoc = when {
                    samplePair != null -> FileDoc(
                        name = row.path,
                        uri = null,
                        loaded = TextLoader.fromBytes(samplePair.first.toByteArray()),
                    )
                    leftUri != null -> withContext(Dispatchers.IO) {
                        readDocument(context, leftUri)
                    }
                    else -> emptyDoc("(missing) ${row.path}")
                }
                val rightDoc = when {
                    samplePair != null -> FileDoc(
                        name = row.path,
                        uri = null,
                        loaded = TextLoader.fromBytes(samplePair.second.toByteArray()),
                    )
                    rightUri != null -> withContext(Dispatchers.IO) {
                        readDocument(context, rightUri)
                    }
                    else -> emptyDoc("(missing) ${row.path}")
                }

                if (leftDoc.loaded.binary || rightDoc.loaded.binary) {
                    folderError = "One side of ${row.path} is binary; text comparison needs text files."
                } else {
                    val result = withContext(Dispatchers.Default) {
                        DiffEngine.compare(leftDoc.loaded, rightDoc.loaded)
                    }
                    session = DiffSession(
                        leftName = if (leftUri != null) row.path else "(missing) ${row.path}",
                        rightName = if (rightUri != null) row.path else "(missing) ${row.path}",
                        result = result,
                        leftDoc = leftDoc,
                        rightDoc = rightDoc,
                    )
                }
            } catch (t: Throwable) {
                folderError = "Could not open ${row.path}: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                folderBusy = false
            }
        }
    }

    fun reloadSession(current: DiffSession) {
        scope.launch {
            try {
                val leftDoc = withContext(Dispatchers.IO) {
                    current.leftDoc?.let { doc ->
                        doc.uri?.let { readDocument(context, it) } ?: doc
                    }
                } ?: throw IOException("The left side is not a file")
                val rightDoc = withContext(Dispatchers.IO) {
                    current.rightDoc?.let { doc ->
                        doc.uri?.let { readDocument(context, it) } ?: doc
                    }
                } ?: throw IOException("The right side is not a file")
                val result = withContext(Dispatchers.Default) {
                    DiffEngine.compare(leftDoc.loaded, rightDoc.loaded)
                }
                session = current.copy(
                    leftDoc = leftDoc,
                    rightDoc = rightDoc,
                    originalLeftDoc = leftDoc,
                    originalRightDoc = rightDoc,
                    result = result,
                )
                saveStatus = "Reloaded both files"
            } catch (t: Throwable) {
                saveStatus = "Reload failed: ${t.message ?: t.javaClass.simpleName}"
            }
        }
    }

    fun saveDocs(leftDoc: FileDoc, rightDoc: FileDoc) {
        scope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    var count = 0
                    if (writeDocument(context, leftDoc)) count++
                    if (writeDocument(context, rightDoc)) count++
                    count
                }
                if (saved == 0) throw IOException("This comparison has no writable file")
                saveStatus = "Saved $saved file${if (saved == 1) "" else "s"}"
            } catch (t: Throwable) {
                saveStatus = "Save failed: ${t.message ?: t.javaClass.simpleName}"
            }
        }
    }

    val currentSession = session
    when {
        currentSession != null -> DiffScreen(
            session = currentSession,
            onBack = { session = null },
            onSessionChanged = { updated ->
                session = updated
                updated.leftDoc?.let { left = it }
                updated.rightDoc?.let { right = it }
            },
            onSaveDocs = ::saveDocs,
            onReload = ::reloadSession,
            saveStatus = saveStatus,
        )

        folderMode -> FolderScreen(
            left = leftFolder,
            right = rightFolder,
            result = folderResult,
            busy = folderBusy,
            error = folderError,
            onPickLeft = { leftFolderPicker.launch(null) },
            onPickRight = { rightFolderPicker.launch(null) },
            onCompare = ::compareFolders,
            onBack = { folderMode = false },
            onReset = { folderResult = null },
            onOpenRow = ::openFolderRow,
            onSample = ::loadSampleFolders,
        )

        else -> HomeScreen(
            left = left,
            right = right,
            busy = busy,
            error = error,
            onPickLeft = { leftPicker.launch(arrayOf("*/*")) },
            onPickRight = { rightPicker.launch(arrayOf("*/*")) },
            onCompare = ::compare,
            onFolders = { folderMode = true },
            onSample = ::loadSample,
            allFilesAccess = allFilesAccess,
            onGrantAllFiles = onGrantAllFiles,
        )
    }
}

private fun readRequestedFile(
    context: Context,
    uri: Uri,
    label: String?,
): FileDoc {
    if (uri.pathSegments.firstOrNull() == "tree") {
        val tree = DocumentFile.fromTreeUri(context, uri)
            ?: throw IOException("The folder grant could not be opened")
        val name = label
            ?: throw IOException("The file name was not supplied with the tree grant")
        val files = runCatching { tree.listFiles().filter { it.isFile } }
            .getOrDefault(emptyList())
        val wanted = name.trim()
        val file = files.firstOrNull { it.name?.trim() == wanted }
            ?: files.firstOrNull { it.name?.trim()?.equals(wanted, ignoreCase = true) == true }
            ?: files.singleOrNull()
            ?: throw IOException("$name was not found in the granted folder")
        return readDocument(context, file.uri).copy(name = name)
    }
    val doc = readDocument(context, uri)
    return doc.copy(name = label ?: doc.name)
}

private fun folderName(context: Context, uri: Uri): String = runCatching {
    DocumentFile.fromTreeUri(context, uri)?.name
}.getOrNull() ?: uri.lastPathSegment ?: "folder"

private fun emptyDoc(name: String): FileDoc = FileDoc(
    name = name,
    uri = null,
    loaded = LoadedText(
        lines = emptyList(),
        encoding = "UTF-8",
        hadTrailingNewline = false,
        binary = false,
    ),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(
    left: FileDoc?,
    right: FileDoc?,
    busy: Boolean,
    error: String?,
    onPickLeft: () -> Unit,
    onPickRight: () -> Unit,
    onCompare: () -> Unit,
    onFolders: () -> Unit,
    onSample: () -> Unit,
    allFilesAccess: Boolean,
    onGrantAllFiles: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Meldroid")
                        Text(
                            text = "Side-by-side diff",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Choose two text files. The diff stays on this device.",
                style = MaterialTheme.typography.bodyLarge,
            )

            if (!allFilesAccess) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Dired/Yazi file handoff needs All files access",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "Android only allows the file picker to grant one folder at a time. " +
                                "All files access lets the app open paths handed over by Termux.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                        )
                        Button(onClick = onGrantAllFiles) {
                            Text("Grant all files access")
                        }
                    }
                }
            }

            FileSlot(
                label = "Left file",
                doc = left,
                onPick = onPickLeft,
            )
            FileSlot(
                label = "Right file",
                doc = right,
                onPick = onPickRight,
            )

            Button(
                onClick = onCompare,
                enabled = left != null && right != null && !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (busy) "Working…" else "Compare files")
            }

            OutlinedButton(
                onClick = onFolders,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Compare folders")
            }

            if (busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            error?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            TextButton(
                onClick = onSample,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Try the sample comparison")
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Folder comparison uses content hashes. Direct Termux/Dired launch is available through scripts/open-with-meldroid.sh.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FileSlot(
    label: String,
    doc: FileDoc?,
    onPick: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = label.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = when {
                        doc == null -> "empty"
                        doc.uri == null -> "sample"
                        else -> "picked"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = doc?.name ?: "No file selected",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
            )
            OutlinedButton(onClick = onPick) {
                Text(if (doc == null) "Choose file" else "Replace file")
            }
        }
    }
}

private fun writeDocument(context: Context, doc: FileDoc): Boolean {
    val uri = doc.uri ?: return false
    val text = buildString {
        append(doc.loaded.lines.joinToString("\n"))
        if (doc.loaded.hadTrailingNewline && doc.loaded.lines.isNotEmpty()) append("\n")
    }
    if (uri.scheme == "file") {
        if (!Environment.isExternalStorageManager()) {
            throw IOException("All files access is not granted")
        }
        val file = File(requireNotNull(uri.path))
        file.writeText(text)
    } else {
        context.contentResolver.openOutputStream(uri, "wt")?.use { output ->
            output.write(text.toByteArray())
        } ?: throw IOException("The document provider is read-only")
    }
    return true
}

private fun readDocument(context: Context, uri: Uri): FileDoc {
    if (uri.scheme == "file") {
        if (!Environment.isExternalStorageManager()) {
            throw IOException(
                "All files access is not granted. Open Meldroid and tap “Grant all files access”.",
            )
        }
        val file = File(requireNotNull(uri.path) { "File URI has no path" })
        val bytes = file.readBytes()
        if (bytes.size > MAX_FILE_BYTES) {
            throw IOException("File is larger than 20 MB")
        }
        return FileDoc(
            name = file.name,
            uri = uri,
            loaded = TextLoader.fromBytes(bytes),
        )
    }

    val name = displayName(context, uri)
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: throw IOException("The document provider returned no data")
    if (bytes.size > MAX_FILE_BYTES) {
        throw IOException("File is larger than 20 MB")
    }
    return FileDoc(
        name = name,
        uri = uri,
        loaded = TextLoader.fromBytes(bytes),
    )
}

private fun displayName(context: Context, uri: Uri): String {
    var name = uri.lastPathSegment ?: "file"
    runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) {
                name = cursor.getString(index) ?: name
            }
        }
    }
    return name
}

private val sampleLeft = """
    fun greet(name: String): String {
        val greeting = "Hello"
        return "${'$'}greeting, ${'$'}name!"
    }

    fun main() {
        println(greet("Termux"))
    }
""".trimIndent()

private val sampleRight = """
    fun greet(name: String, excited: Boolean = false): String {
        val greeting = "Hello"
        val suffix = if (excited) "!" else "."
        return "${'$'}greeting, ${'$'}name${'$'}suffix"
    }

    fun main() {
        println(greet("Meldroid", excited = true))
    }
""".trimIndent()

private val sampleFolderDiffs: Map<String, Pair<String, String>> = mapOf(
    "src/Main.kt" to (
        """
        fun main() {
            println("Hello from the left")
        }
        """.trimIndent() to
            """
            fun main() {
                println("Hello from the right")
                println("Meldroid folder compare")
            }
            """.trimIndent()
        ),
    "src/OnlyLeft.kt" to (
        """
        fun removed(): String = "left only"
        """.trimIndent() to ""
        ),
    "src/OnlyRight.kt" to (
        "" to
            """
            fun added(): String = "right only"
            """.trimIndent()
        ),
)

private val sampleFolderResult = FolderCompareResult(
    rows = listOf(
        FolderRow(
            path = "README.md",
            kind = FolderKind.IDENTICAL,
            leftUri = null,
            rightUri = null,
            leftSize = 24,
            rightSize = 24,
        ),
        FolderRow(
            path = "src/Main.kt",
            kind = FolderKind.MODIFIED,
            leftUri = null,
            rightUri = null,
            leftSize = 62,
            rightSize = 101,
        ),
        FolderRow(
            path = "src/OnlyLeft.kt",
            kind = FolderKind.DELETED,
            leftUri = null,
            rightUri = null,
            leftSize = 36,
            rightSize = null,
        ),
        FolderRow(
            path = "src/OnlyRight.kt",
            kind = FolderKind.ADDED,
            leftUri = null,
            rightUri = null,
            leftSize = null,
            rightSize = 38,
        ),
    ),
    stats = FolderStats(
        identical = 1,
        modified = 1,
        added = 1,
        deleted = 1,
    ),
)
