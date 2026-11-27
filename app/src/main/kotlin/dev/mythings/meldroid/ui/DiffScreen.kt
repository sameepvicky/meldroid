package dev.mythings.meldroid.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import dev.mythings.meldroid.diff.ChangeBlock
import dev.mythings.meldroid.diff.DiffEngine
import dev.mythings.meldroid.diff.DiffResult
import dev.mythings.meldroid.diff.DiffRow
import dev.mythings.meldroid.diff.MergeDirection
import dev.mythings.meldroid.diff.MergeEngine
import dev.mythings.meldroid.diff.OverviewLayout
import dev.mythings.meldroid.diff.RowKind
import dev.mythings.meldroid.diff.TextSegment
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class DiffDisplayMode {
    CANVAS,
    OVERVIEW,
    READING,
}

data class DiffSession(
    val leftName: String,
    val rightName: String,
    val result: DiffResult,
    val leftDoc: FileDoc? = null,
    val rightDoc: FileDoc? = null,
    val originalLeftDoc: FileDoc? = leftDoc,
    val originalRightDoc: FileDoc? = rightDoc,
)

private val MAX_CONTENT_WIDTH = 20_000.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiffScreen(
    session: DiffSession,
    onBack: () -> Unit,
    onSessionChanged: (DiffSession) -> Unit,
    onSaveDocs: (FileDoc, FileDoc) -> Unit,
    onReload: (DiffSession) -> Unit,
    saveStatus: String? = null,
) {
    val result = session.result
    var mode by remember { mutableStateOf(DiffDisplayMode.CANVAS) }
    var wrapColumns by remember(result) { mutableStateOf(suggestWrapColumns(result)) }
    val toolbarPrefs = LocalContext.current.getSharedPreferences(
        "meldroid.toolbar",
        android.content.Context.MODE_PRIVATE,
    )
    var showMergeLR by remember { mutableStateOf(toolbarPrefs.getBoolean("mergeLR", true)) }
    var showMergeRL by remember { mutableStateOf(toolbarPrefs.getBoolean("mergeRL", true)) }
    var showUndo by remember { mutableStateOf(toolbarPrefs.getBoolean("undo", true)) }
    var showSave by remember { mutableStateOf(toolbarPrefs.getBoolean("save", true)) }
    var showReset by remember { mutableStateOf(toolbarPrefs.getBoolean("reset", true)) }
    var showReload by remember { mutableStateOf(toolbarPrefs.getBoolean("reload", false)) }
    var showWrap by remember { mutableStateOf(toolbarPrefs.getBoolean("wrap", true)) }
    var hideToolbarOnLaunch by remember {
        mutableStateOf(toolbarPrefs.getBoolean("hideOnLaunch", true))
    }
    var toolbarVisible by remember { mutableStateOf(!hideToolbarOnLaunch) }
    var showToolbarSettings by remember { mutableStateOf(false) }
    var showPaths by remember { mutableStateOf(false) }

    fun setToolbarPref(key: String, value: Boolean) {
        toolbarPrefs.edit().putBoolean(key, value).apply()
    }
    val canvas = mode == DiffDisplayMode.CANVAS
    val overview = mode == DiffDisplayMode.OVERVIEW
    val wrapped = mode != DiffDisplayMode.READING
    val rows = remember(result, mode, wrapColumns) {
        if (wrapped) OverviewLayout.wrap(result.rows, wrapColumns) else result.rows
    }
    val blocks = remember(rows) { DiffEngine.changeBlocks(rows) }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val zoom = remember { mutableFloatStateOf(1f) }
    val leftPan = remember { mutableFloatStateOf(0f) }
    val rightPan = remember { mutableFloatStateOf(0f) }
    val sharedPan = remember { mutableFloatStateOf(0f) }
    val diffWidth = remember { mutableFloatStateOf(0f) }

    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val paneWidth = (configuration.screenWidthDp.dp / 2) - 24.dp
    val fitOverviewZoom = remember(paneWidth) {
        ((paneWidth - 10.dp).value /
            (OverviewLayout.DEFAULT_COLUMNS * 13f * 0.62f))
            .coerceIn(0.12f, 0.5f)
    }
    // Canvas opens with the left pane fully visible and roughly one third of
    // the right pane, rather than fitting the complete two-pane page.
    val canvasLaunchZoom = remember(configuration.screenWidthDp, wrapColumns) {
        ((configuration.screenWidthDp.dp * 0.75f - 12.dp).value /
            ((wrapColumns + 5) * 13f * 0.62f))
            .coerceIn(0.16f, 0.6f)
    }
    val launchZoom = if (canvas) canvasLaunchZoom else fitOverviewZoom

    LaunchedEffect(mode, session, paneWidth) {
        zoom.floatValue = if (wrapped) launchZoom else 1f
        leftPan.floatValue = 0f
        rightPan.floatValue = 0f
        sharedPan.floatValue = 0f
        listState.scrollToItem(0)
    }


    val fontSize = (13f * zoom.floatValue).sp
    val lineHeightRatio = if (wrapped) 1.05f else 1.35f
    val lineHeight = fontSize * lineHeightRatio
    val rowHeight = with(density) { fontSize.toDp() * lineHeightRatio }
    val charWidth = with(density) { fontSize.toDp() * 0.62f }
    val lineNumberDigits = maxOf(result.leftLineCount, result.rightLineCount)
        .toString()
        .length
        .coerceAtLeast(1)
    val gutterMin = if (wrapped) 8.dp else 26.dp
    val gutterPadding = if (wrapped) 4.dp else 12.dp
    val gutterGap = if (wrapped) 2.dp else 4.dp
    val gutterWidth = with(density) {
        (fontSize.toDp() * (lineNumberDigits * 0.68f) + gutterPadding)
            .coerceIn(gutterMin, 96.dp)
    }
    val codeViewport = (paneWidth - gutterWidth).coerceAtLeast(1.dp)
    val canvasLineWidth = remember(charWidth, lineNumberDigits, wrapColumns) {
        (charWidth * (wrapColumns + lineNumberDigits + 2) + 16.dp)
            .coerceAtMost(MAX_CONTENT_WIDTH)
    }
    val canvasPaneWidth = canvasLineWidth
    val canvasWidth = canvasPaneWidth * 2f + 1.dp

    val overviewContentWidth = remember(charWidth, codeViewport, wrapColumns) {
        (charWidth * wrapColumns + 16.dp)
            .coerceIn(codeViewport, MAX_CONTENT_WIDTH)
    }
    val readingLeftContentWidth = remember(result.maxLeftLineLength, charWidth, codeViewport) {
        (charWidth * result.maxLeftLineLength.toFloat() + 16.dp)
            .coerceIn(codeViewport, MAX_CONTENT_WIDTH)
    }
    val readingRightContentWidth = remember(result.maxRightLineLength, charWidth, codeViewport) {
        (charWidth * result.maxRightLineLength.toFloat() + 16.dp)
            .coerceIn(codeViewport, MAX_CONTENT_WIDTH)
    }
    val leftContentWidth = when {
        canvas -> canvasLineWidth
        overview -> overviewContentWidth
        else -> readingLeftContentWidth
    }
    val rightContentWidth = when {
        canvas -> canvasLineWidth
        overview -> overviewContentWidth
        else -> readingRightContentWidth
    }
    val overviewMaxPan = with(density) {
        (overviewContentWidth - codeViewport).coerceAtLeast(0.dp).toPx()
    }
    val canvasMaxPan = with(density) {
        (canvasWidth - configuration.screenWidthDp.dp).coerceAtLeast(0.dp).toPx()
    }
    val leftMaxPan = when {
        canvas -> 0f
        overview -> overviewMaxPan
        else -> with(density) {
            (leftContentWidth - codeViewport).coerceAtLeast(0.dp).toPx()
        }
    }
    val rightMaxPan = when {
        canvas -> 0f
        overview -> overviewMaxPan
        else -> with(density) {
            (rightContentWidth - codeViewport).coerceAtLeast(0.dp).toPx()
        }
    }
    val sharedMaxPan = if (canvas) canvasMaxPan else overviewMaxPan
    val leftMaxPanState = rememberUpdatedState(leftMaxPan)
    val rightMaxPanState = rememberUpdatedState(rightMaxPan)
    val sharedMaxPanState = rememberUpdatedState(sharedMaxPan)
    val gutterAndGapPxState = rememberUpdatedState(
        with(density) { (gutterWidth + gutterGap).toPx() },
    )

    LaunchedEffect(leftMaxPan, rightMaxPan, sharedMaxPan, mode) {
        leftPan.floatValue = leftPan.floatValue.coerceIn(0f, leftMaxPan)
        rightPan.floatValue = rightPan.floatValue.coerceIn(0f, rightMaxPan)
        sharedPan.floatValue = sharedPan.floatValue.coerceIn(0f, sharedMaxPan)
    }

    val sharedDrag = rememberDraggableState { delta ->
        sharedPan.floatValue = (sharedPan.floatValue - delta)
            .coerceIn(0f, sharedMaxPanState.value)
    }
    val readingLeftDrag = rememberDraggableState { delta ->
        leftPan.floatValue = (leftPan.floatValue - delta)
            .coerceIn(0f, leftMaxPanState.value)
    }
    val readingRightDrag = rememberDraggableState { delta ->
        rightPan.floatValue = (rightPan.floatValue - delta)
            .coerceIn(0f, rightMaxPanState.value)
    }
    val leftDrag = when {
        canvas -> sharedDrag
        overview -> sharedDrag
        else -> readingLeftDrag
    }
    val rightDrag = when {
        canvas -> sharedDrag
        overview -> sharedDrag
        else -> readingRightDrag
    }
    val leftPanProvider: () -> Float = when {
        canvas -> { { 0f } }
        overview -> { { sharedPan.floatValue } }
        else -> { { leftPan.floatValue } }
    }
    val rightPanProvider: () -> Float = when {
        canvas -> { { 0f } }
        overview -> { { sharedPan.floatValue } }
        else -> { { rightPan.floatValue } }
    }

    val currentBlockIndex by remember(blocks) {
        derivedStateOf {
            if (blocks.isEmpty()) {
                0
            } else {
                blocks.indexOfLast { it.startRow <= listState.firstVisibleItemIndex }
                    .coerceAtLeast(0)
            }
        }
    }
    var canvasBlockIndex by remember { mutableStateOf(0) }
    var canvasTargetRow by remember { mutableStateOf<Int?>(null) }
    var canvasTopRequest by remember { mutableStateOf(0) }
    var canvasBottomRequest by remember { mutableStateOf(0) }
    val activeBlockIndex = if (canvas) canvasBlockIndex else currentBlockIndex

    val dark = isSystemInDarkTheme()
    val canvasPage = remember(result, dark, wrapColumns) {
        CanvasHtmlBuilder.build(result, dark, wrapColumns)
    }
    val leftPath = session.leftName
    val rightPath = session.rightName

    var undoStack by remember { mutableStateOf<List<DiffSession>>(emptyList()) }
    var mergeError by remember { mutableStateOf<String?>(null) }
    val canMerge = session.leftDoc != null &&
        session.rightDoc != null &&
        result.blocks.isNotEmpty()
    val canSave = session.leftDoc?.uri != null || session.rightDoc?.uri != null

    fun merge(direction: MergeDirection) {
        val leftDoc = session.leftDoc
        val rightDoc = session.rightDoc
        val block = result.blocks.getOrNull(activeBlockIndex)
        if (leftDoc == null || rightDoc == null || block == null) {
            mergeError = "No block to merge"
            return
        }
        scope.launch {
            try {
                val merged = withContext(Dispatchers.Default) {
                    MergeEngine.apply(
                        rows = result.rows,
                        block = block,
                        direction = direction,
                        left = leftDoc.loaded,
                        right = rightDoc.loaded,
                    )
                }
                undoStack = undoStack + session
                mergeError = null
                onSessionChanged(
                    session.copy(
                        leftDoc = leftDoc.copy(loaded = merged.left),
                        rightDoc = rightDoc.copy(loaded = merged.right),
                        result = merged.diff,
                    ),
                )
            } catch (t: Throwable) {
                mergeError = "Merge failed: ${t.message ?: t.javaClass.simpleName}"
            }
        }
    }

    fun reset() {
        val leftDoc = session.originalLeftDoc
        val rightDoc = session.originalRightDoc
        if (leftDoc == null || rightDoc == null) {
            mergeError = "Nothing to reset"
            return
        }
        scope.launch {
            val result = withContext(Dispatchers.Default) {
                DiffEngine.compare(leftDoc.loaded, rightDoc.loaded)
            }
            mergeError = null
            onSessionChanged(
                session.copy(
                    leftDoc = leftDoc,
                    rightDoc = rightDoc,
                    result = result,
                ),
            )
        }
    }

    LaunchedEffect(session.leftDoc?.uri, session.rightDoc?.uri) {
        undoStack = emptyList()
        mergeError = null
    }
    val deletedBackground = if (dark) Color(0x33EF5350) else Color(0x1FE53935)
    val addedBackground = if (dark) Color(0x334CAF50) else Color(0x1F43A047)
    val changedBackground = if (dark) Color(0x33FFB300) else Color(0x1FF9A825)
    val deletedWord = if (dark) Color(0x66EF5350) else Color(0x55E53935)
    val addedWord = if (dark) Color(0x664CAF50) else Color(0x5543A047)
    val changedWord = if (dark) Color(0x88FFB300) else Color(0x66FFB300)

    Scaffold(
        topBar = {
            if (toolbarVisible) {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Text("‹", style = MaterialTheme.typography.headlineMedium)
                    }
                },
                title = {
                    Column(modifier = Modifier.clickable { showPaths = true }) {
                        Text(
                            text = "L  $leftPath",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "R  $rightPath",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    TextButton(onClick = { showToolbarSettings = true }) {
                        Text("⚙")
                    }
                    TextButton(
                        onClick = {
                            mode = when (mode) {
                                DiffDisplayMode.CANVAS -> DiffDisplayMode.OVERVIEW
                                DiffDisplayMode.OVERVIEW -> DiffDisplayMode.READING
                                DiffDisplayMode.READING -> DiffDisplayMode.CANVAS
                            }
                        },
                    ) {
                        Text(
                            when (mode) {
                                DiffDisplayMode.CANVAS -> "Canvas"
                                DiffDisplayMode.OVERVIEW -> "Overview"
                                DiffDisplayMode.READING -> "Reading"
                            },
                        )
                    }
                },
            )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize(),
        ) {
            if (toolbarVisible) {
            Surface(
                modifier = Modifier.zIndex(1f),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (result.stats.total == 0) {
                        Text(
                            text = "✓ identical",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFF4CAF50),
                            fontFamily = FontFamily.Monospace,
                        )
                    } else {
                        Text(
                            text = "+${result.stats.added}  −${result.stats.deleted}  ~${result.stats.changed}",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    if (blocks.isNotEmpty()) {
                        Text(
                            text = "${activeBlockIndex + 1}/${blocks.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = "no changes",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = {
                            val target = (activeBlockIndex - 1).coerceAtLeast(0)
                            if (canvas) {
                                canvasBlockIndex = target
                                canvasTargetRow = canvasPage.blockRows.getOrNull(target)
                            } else {
                                scope.launch {
                                    listState.animateScrollToItem(blocks[target].startRow)
                                }
                            }
                        },
                        enabled = blocks.isNotEmpty() && activeBlockIndex > 0,
                    ) {
                        Text("Prev")
                    }
                    TextButton(
                        onClick = {
                            val target = (activeBlockIndex + 1).coerceAtMost(blocks.lastIndex)
                            if (canvas) {
                                canvasBlockIndex = target
                                canvasTargetRow = canvasPage.blockRows.getOrNull(target)
                            } else {
                                scope.launch {
                                    listState.animateScrollToItem(blocks[target].startRow)
                                }
                            }
                        },
                        enabled = blocks.isNotEmpty() && activeBlockIndex < blocks.lastIndex,
                    ) {
                        Text("Next")
                    }
                    TextButton(
                        onClick = {
                            if (canvas) {
                                canvasTopRequest++
                            } else {
                                scope.launch { listState.animateScrollToItem(0) }
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowUp,
                            contentDescription = "Top",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    TextButton(
                        onClick = {
                            if (canvas) {
                                canvasBottomRequest++
                            } else if (rows.isNotEmpty()) {
                                scope.launch {
                                    listState.animateScrollToItem(rows.lastIndex)
                                }
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowDown,
                            contentDescription = "Bottom",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    if (!canvas) {
                        TextButton(
                            onClick = {
                                zoom.floatValue = if (wrapped) launchZoom else 1f
                                leftPan.floatValue = 0f
                                rightPan.floatValue = 0f
                                sharedPan.floatValue = 0f
                            },
                        ) {
                            Text("${(zoom.floatValue * 100).roundToInt()}%")
                        }
                    }
                }
            }

            Surface(
                modifier = Modifier.zIndex(1f),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Merge",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (showMergeLR) {
                        TextButton(
                            onClick = { merge(MergeDirection.LEFT_TO_RIGHT) },
                            enabled = canMerge,
                        ) {
                            Text("L ➔ R", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (showMergeRL) {
                        TextButton(
                            onClick = { merge(MergeDirection.RIGHT_TO_LEFT) },
                            enabled = canMerge,
                        ) {
                            Text("R ➔ L", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (showUndo) {
                        TextButton(
                            onClick = {
                                val previous = undoStack.lastOrNull()
                                if (previous != null) {
                                    undoStack = undoStack.dropLast(1)
                                    onSessionChanged(previous)
                                }
                            },
                            enabled = undoStack.isNotEmpty(),
                        ) {
                            Text("Undo", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (showSave) {
                        TextButton(
                            onClick = {
                                val leftDoc = session.leftDoc
                                val rightDoc = session.rightDoc
                                if (leftDoc != null && rightDoc != null) {
                                    onSaveDocs(leftDoc, rightDoc)
                                } else {
                                    mergeError = "Nothing writable to save"
                                }
                            },
                            enabled = canSave,
                        ) {
                            Text("Save", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (showReset) {
                        TextButton(
                            onClick = ::reset,
                            enabled = session.originalLeftDoc != null &&
                                session.originalRightDoc != null,
                        ) {
                            Text("Reset", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (showReload) {
                        TextButton(
                            onClick = { onReload(session) },
                            enabled = session.leftDoc?.uri != null ||
                                session.rightDoc?.uri != null,
                        ) {
                            Text("Reload", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            if (showWrap) {
                Surface(
                modifier = Modifier.zIndex(1f),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Wrap $wrapColumns",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Slider(
                            value = wrapColumns.toFloat(),
                            onValueChange = {
                                wrapColumns = ((it / 10f).roundToInt() * 10)
                                    .coerceIn(40, 120)
                            },
                            valueRange = 40f..120f,
                            steps = 7,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 8.dp),
                        )
                    }
                }
            }

            (mergeError ?: saveStatus)?.let {
                Text(
                    text = it,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                    color = if (mergeError != null) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            }

            if (canvas) {
                CanvasWebView(
                    page = canvasPage,
                    targetRow = canvasTargetRow,
                    scrollToTop = canvasTopRequest,
                    scrollToBottom = canvasBottomRequest,
                    dark = dark,
                    onToggleToolbar = { toolbarVisible = !toolbarVisible },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            } else {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged { diffWidth.floatValue = it.width.toFloat() }
                    .pointerInput(toolbarVisible) {
                        detectTapGestures(
                            onDoubleTap = { toolbarVisible = !toolbarVisible },
                        )
                    }
                    .pointerInput(mode) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            while (true) {
                                // Initial pass: consume a two-finger gesture before
                                // the pane-level horizontal draggable sees it. A tiny
                                // pinch drift must not turn into a horizontal pan.
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.changes.count { it.pressed } >= 2) {
                                    val zoomChange = event.calculateZoom()
                                    if (
                                        zoomChange.isFinite() &&
                                        zoomChange > 0f &&
                                        abs(zoomChange - 1f) > 0.001f
                                    ) {
                                        val oldZoom = zoom.floatValue
                                        // Keep a single gesture event from jumping
                                        // across the whole zoom range.
                                        val boundedChange = zoomChange.coerceIn(0.8f, 1.25f)
                                        val newZoom = (oldZoom * boundedChange).coerceIn(
                                            if (wrapped) 0.16f else 0.7f,
                                            2.5f,
                                        )
                                        // Zoom must not move the canvas horizontally.
                                        // Anchoring the pinch focal point here caused
                                        // the gutters to drift off the left edge and
                                        // made the text look detached from the numbers.
                                        // Re-centre only after the gesture settles.
                                        zoom.floatValue = newZoom
                                    }
                                    event.changes.forEach { change ->
                                        if (change.pressed) change.consume()
                                    }
                                }
                                if (event.changes.none { it.pressed }) break
                            }
                        }
                    },
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(
                        count = rows.size,
                        key = { index -> index },
                    ) { index ->
                        val row = rows[index]
                        DiffRowView(
                            row = row,
                            rowModifier = Modifier.fillMaxWidth(),
                            fixedPaneWidth = null,
                            canvasMode = false,
                            fontSize = fontSize,
                            lineHeight = lineHeight,
                            rowHeight = rowHeight,
                            gutterWidth = gutterWidth,
                            gutterGap = gutterGap,
                            lineNumberDigits = lineNumberDigits,
                            leftContentWidth = leftContentWidth,
                            rightContentWidth = rightContentWidth,
                            leftPan = leftPanProvider,
                            rightPan = rightPanProvider,
                            leftDrag = leftDrag,
                            rightDrag = rightDrag,
                            deletedBackground = deletedBackground,
                            addedBackground = addedBackground,
                            changedBackground = changedBackground,
                            deletedWord = deletedWord,
                            addedWord = addedWord,
                            changedWord = changedWord,
                        )
                    }
                }
            }
            }
        }
    }

    if (showToolbarSettings) {
        AlertDialog(
            onDismissRequest = { showToolbarSettings = false },
            title = { Text("Toolbar items") },
            text = {
                Column {
                    ToolbarToggle("Merge L ➔ R", showMergeLR) {
                        showMergeLR = it
                        setToolbarPref("mergeLR", it)
                    }
                    ToolbarToggle("Merge R ➔ L", showMergeRL) {
                        showMergeRL = it
                        setToolbarPref("mergeRL", it)
                    }
                    ToolbarToggle("Undo", showUndo) {
                        showUndo = it
                        setToolbarPref("undo", it)
                    }
                    ToolbarToggle("Save", showSave) {
                        showSave = it
                        setToolbarPref("save", it)
                    }
                    ToolbarToggle("Reset", showReset) {
                        showReset = it
                        setToolbarPref("reset", it)
                    }
                    ToolbarToggle("Reload", showReload) {
                        showReload = it
                        setToolbarPref("reload", it)
                    }
                    ToolbarToggle("Wrap slider", showWrap) {
                        showWrap = it
                        setToolbarPref("wrap", it)
                    }
                    ToolbarToggle("Hide toolbar on launch", hideToolbarOnLaunch) {
                        hideToolbarOnLaunch = it
                        setToolbarPref("hideOnLaunch", it)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showToolbarSettings = false }) {
                    Text("Close")
                }
            },
        )
    }

    if (showPaths) {
        AlertDialog(
            onDismissRequest = { showPaths = false },
            title = { Text("Paths") },
            text = {
                SelectionContainer {
                    Column {
                        Text("Left — compact", style = MaterialTheme.typography.labelSmall)
                        Text(
                            displayPath(session.leftDoc?.uri, session.leftName, false),
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "Left — full",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        Text(
                            displayPath(session.leftDoc?.uri, session.leftName, true),
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "Right — compact",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        Text(
                            displayPath(session.rightDoc?.uri, session.rightName, false),
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "Right — full",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        Text(
                            displayPath(session.rightDoc?.uri, session.rightName, true),
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPaths = false }) {
                    Text("Close")
                }
            },
        )
    }
}

@Composable
private fun ToolbarToggle(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label)
    }
}

@Composable
private fun DiffRowView(
    row: DiffRow,
    rowModifier: Modifier,
    fixedPaneWidth: Dp?,
    canvasMode: Boolean,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    rowHeight: Dp,
    gutterWidth: Dp,
    gutterGap: Dp,
    lineNumberDigits: Int,
    leftContentWidth: Dp,
    rightContentWidth: Dp,
    leftPan: () -> Float,
    rightPan: () -> Float,
    leftDrag: androidx.compose.foundation.gestures.DraggableState,
    rightDrag: androidx.compose.foundation.gestures.DraggableState,
    deletedBackground: Color,
    addedBackground: Color,
    changedBackground: Color,
    deletedWord: Color,
    addedWord: Color,
    changedWord: Color,
) {
    val leftBackground = when (row.kind) {
        RowKind.DELETED -> deletedBackground
        RowKind.CHANGED -> changedBackground
        else -> Color.Transparent
    }
    val rightBackground = when (row.kind) {
        RowKind.ADDED -> addedBackground
        RowKind.CHANGED -> changedBackground
        else -> Color.Transparent
    }
    val leftWordColor = when (row.kind) {
        RowKind.DELETED -> deletedWord
        RowKind.CHANGED -> changedWord
        else -> Color.Transparent
    }
    val rightWordColor = when (row.kind) {
        RowKind.ADDED -> addedWord
        RowKind.CHANGED -> changedWord
        else -> Color.Transparent
    }

    Row(
        modifier = rowModifier.heightIn(min = rowHeight),
    ) {
        if (canvasMode) {
            CanvasDiffPane(
                text = row.left,
                lineNumber = row.leftLineNumber,
                present = row.leftPresent,
                background = leftBackground,
                fontSize = fontSize,
                lineHeight = lineHeight,
                lineNumberDigits = lineNumberDigits,
                contentWidth = leftContentWidth,
                paneWidth = fixedPaneWidth ?: Dp.Unspecified,
                modifier = Modifier.weight(1f),
            )
        } else {
            DiffPane(
                text = row.left,
                lineNumber = row.leftLineNumber,
                present = row.leftPresent,
                segments = row.leftSegments,
                background = leftBackground,
                wordColor = leftWordColor,
                pan = leftPan,
                contentWidth = leftContentWidth,
                dragState = leftDrag,
                fontSize = fontSize,
                lineHeight = lineHeight,
                gutterWidth = gutterWidth,
                gutterGap = gutterGap,
                modifier = if (fixedPaneWidth != null) {
                    Modifier.width(fixedPaneWidth)
                } else {
                    Modifier.weight(1f)
                },
            )
        }
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
        if (canvasMode) {
            CanvasDiffPane(
                text = row.right,
                lineNumber = row.rightLineNumber,
                present = row.rightPresent,
                background = rightBackground,
                fontSize = fontSize,
                lineHeight = lineHeight,
                lineNumberDigits = lineNumberDigits,
                contentWidth = rightContentWidth,
                paneWidth = fixedPaneWidth ?: Dp.Unspecified,
                modifier = Modifier.weight(1f),
            )
        } else {
            DiffPane(
                text = row.right,
                lineNumber = row.rightLineNumber,
                present = row.rightPresent,
                segments = row.rightSegments,
                background = rightBackground,
                wordColor = rightWordColor,
                pan = rightPan,
                contentWidth = rightContentWidth,
                dragState = rightDrag,
                fontSize = fontSize,
                lineHeight = lineHeight,
                gutterWidth = gutterWidth,
                gutterGap = gutterGap,
                modifier = if (fixedPaneWidth != null) {
                    Modifier.width(fixedPaneWidth)
                } else {
                    Modifier.weight(1f)
                },
            )
        }
    }
}

@Composable
private fun CanvasDiffPane(
    text: String,
    lineNumber: Int?,
    present: Boolean,
    background: Color,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    lineNumberDigits: Int,
    contentWidth: Dp,
    paneWidth: Dp,
    modifier: Modifier = Modifier,
) {
    val prefix = lineNumber
        ?.toString()
        ?.padStart(lineNumberDigits)
        ?: " ".repeat(lineNumberDigits)
    val rendered = buildAnnotatedString {
        withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) {
            append(prefix)
        }
        append(" ")
        if (present) append(text)
    }

    // A single Text: the line number, gap, and code cannot move independently.
    Text(
        text = rendered,
        modifier = modifier
            .width(paneWidth)
            .fillMaxHeight()
            .background(background)
            .clipToBounds()
            .requiredWidth(contentWidth),
        color = MaterialTheme.colorScheme.onSurface,
        fontFamily = FontFamily.Monospace,
        fontSize = fontSize,
        lineHeight = lineHeight,
        softWrap = false,
        maxLines = 1,
        overflow = TextOverflow.Clip,
    )
}

@Composable
private fun DiffPane(
    text: String,
    lineNumber: Int?,
    present: Boolean,
    segments: List<TextSegment>,
    background: Color,
    wordColor: Color,
    pan: () -> Float,
    contentWidth: Dp,
    dragState: androidx.compose.foundation.gestures.DraggableState,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    gutterWidth: Dp,
    gutterGap: Dp,
    modifier: Modifier = Modifier,
) {
    val gutterBackground = if (background.alpha == 0f) {
        MaterialTheme.colorScheme.surface
    } else {
        background
    }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .background(background),
    ) {
        // The code viewport starts after the gutter and is clipped at its own
        // left edge. Panning therefore cannot slide glyphs under the numbers.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = gutterWidth + gutterGap)
                .clipToBounds()
                .draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                ),
        ) {
            if (present) {
                Text(
                    text = annotatedLine(text, segments, wordColor),
                    modifier = Modifier
                        .requiredWidth(contentWidth)
                        .graphicsLayer { translationX = -pan() },
                    color = MaterialTheme.colorScheme.onSurface,
                    fontFamily = FontFamily.Monospace,
                    fontSize = fontSize,
                    lineHeight = lineHeight,
                    softWrap = false,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
            }
        }

        // Drawn last: an opaque gutter stays above any stray layer content.
        Box(
            modifier = Modifier
                .width(gutterWidth)
                .fillMaxHeight()
                .background(gutterBackground)
                .clipToBounds()
                .zIndex(1f),
        ) {
            Text(
                text = lineNumber?.toString().orEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = 4.dp,
                        end = if (gutterWidth < 20.dp) 2.dp else 6.dp,
                    ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = FontFamily.Monospace,
                fontSize = fontSize,
                lineHeight = lineHeight,
                textAlign = TextAlign.End,
                softWrap = false,
                maxLines = 1,
                overflow = TextOverflow.Clip,
            )
        }
    }
}

private fun displayPath(uri: Uri?, fallback: String, absolute: Boolean): String {
    if (uri == null) return fallback
    if (uri.scheme != "file") {
        return if (absolute) {
            uri.toString()
        } else {
            "SAF/${uri.lastPathSegment ?: fallback}"
        }
    }
    val path = uri.path ?: fallback
    if (absolute) return path
    return when {
        path == "/data/data/com.termux/files/home" -> "~"
        path.startsWith("/data/data/com.termux/files/home/") ->
            "~" + path.removePrefix("/data/data/com.termux/files/home")
        path == "/storage/emulated/0" -> "INT"
        path.startsWith("/storage/emulated/0/") ->
            "INT" + path.removePrefix("/storage/emulated/0")
        path.startsWith("/storage/") -> {
            val remainder = path.removePrefix("/storage/")
            val volume = remainder.substringBefore('/')
            "SD" + remainder.removePrefix(volume)
        }
        else -> path
    }
}

private fun suggestWrapColumns(result: DiffResult): Int {
    val lengths = result.rows
        .flatMap { listOf(it.left.length, it.right.length) }
        .filter { it > 0 }
        .sorted()
    if (lengths.isEmpty()) return 80
    val p90 = lengths[((lengths.size - 1) * 0.9f).roundToInt()]
    return ((p90 + 5) / 10 * 10).coerceIn(40, 120)
}

private fun annotatedLine(
    text: String,
    segments: List<TextSegment>,
    wordColor: Color,
): AnnotatedString = buildAnnotatedString {
    append(text)
    if (wordColor == Color.Transparent) return@buildAnnotatedString
    segments.forEach { segment ->
        val start = segment.start.coerceIn(0, text.length)
        val end = segment.end.coerceIn(start, text.length)
        if (start < end) {
            addStyle(SpanStyle(background = wordColor), start, end)
        }
    }
}
