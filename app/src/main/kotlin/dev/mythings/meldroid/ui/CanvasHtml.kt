package dev.mythings.meldroid.ui

import dev.mythings.meldroid.diff.DiffResult
import dev.mythings.meldroid.diff.DiffRow
import dev.mythings.meldroid.diff.OverviewLayout
import dev.mythings.meldroid.diff.RowKind

data class CanvasHtml(
    val html: String,
    val blockRows: List<Int>,
    val columns: Int,
)

/**
 * Builds the read-only Canvas page. The page is deliberately a single HTML
 * document with two fixed-width columns: WebView then owns scrolling, pinch
 * zoom and text selection, which is what makes the Canvas feel like a
 * native viewer rather than a Compose text relayout.
 */
object CanvasHtmlBuilder {
    fun build(
        result: DiffResult,
        dark: Boolean,
        columns: Int = OverviewLayout.DEFAULT_COLUMNS,
    ): CanvasHtml {
        val visual = ArrayList<DiffRow>()
        val blockRows = ArrayList<Int>(result.blocks.size)
        val blockStarts = result.blocks.map { it.startRow }.toSet()
        result.rows.forEachIndexed { index, row ->
            if (index in blockStarts) blockRows += visual.size
            visual += OverviewLayout.wrap(listOf(row), columns)
        }

        val digits = maxOf(result.leftLineCount, result.rightLineCount)
            .toString()
            .length
            .coerceAtLeast(1)
        val numWidth = digits + 1
        val bg = if (dark) "#121212" else "#fafafa"
        val fg = if (dark) "#e6e6e6" else "#1b1b1b"
        val ln = if (dark) "#9e9e9e" else "#6b6b6b"
        val divider = if (dark) "#3a3a3a" else "#d0d0d0"
        val changed = if (dark) "rgba(255,179,0,.22)" else "rgba(249,168,37,.20)"
        val added = if (dark) "rgba(76,175,80,.22)" else "rgba(67,160,71,.18)"
        val deleted = if (dark) "rgba(239,83,80,.22)" else "rgba(229,57,53,.18)"

        val html = buildString {
            append("<!doctype html><html><head>")
            append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, maximum-scale=10, user-scalable=yes\">")
            append("<style>")
            append("html,body{margin:0;padding:0;background:").append(bg).append(";color:").append(fg).append(";}")
            append("body{-webkit-user-select:text;user-select:text;touch-action:manipulation;}")
            append(".canvas{display:inline-block;min-width:100%;padding-left:4px;}")
            append(".row{display:grid;grid-template-columns:")
                .append(numWidth).append("ch ")
                .append(columns).append("ch 1px ")
                .append(numWidth).append("ch ")
                .append(columns).append("ch;")
                .append("font:13px/1.25 ui-monospace,SFMono-Regular,Menlo,Consolas,monospace;")
                .append("white-space:pre;min-height:1.25em;}")
            append(".cell.left,.cell.right{overflow:hidden;}")
            append(".ln{text-align:right;padding-right:6px;color:").append(ln).append(";}")
            append(".divider{background:").append(divider).append(";}")
            append(".row.changed .cell.left,.row.changed .cell.right{background:").append(changed).append(";}")
            append(".row.deleted .cell.left{background:").append(deleted).append(";}")
            append(".row.added .cell.right{background:").append(added).append(";}")
            append("</style></head><body><div class=\"canvas\">")

            visual.forEachIndexed { index, row ->
                val kindClass = when (row.kind) {
                    RowKind.EQUAL -> "equal"
                    RowKind.ADDED -> "added"
                    RowKind.DELETED -> "deleted"
                    RowKind.CHANGED -> "changed"
                }
                append("<div class=\"row ").append(kindClass).append("\" id=\"r").append(index).append("\">")
                appendCell("ln left", row.leftLineNumber?.toString().orEmpty())
                appendCell("code left", if (row.leftPresent) escape(row.left) else "")
                append("<span class=\"divider\"></span>")
                appendCell("ln right", row.rightLineNumber?.toString().orEmpty())
                appendCell("code right", if (row.rightPresent) escape(row.right) else "")
                append("</div>")
            }

            append("</div>")
            append("<script>")
            append("(function(){var last=0,multi=false;")
            append("function toggle(){if(window.MeldroidHost){MeldroidHost.toggleToolbar();}}")
            append("document.addEventListener('touchstart',function(e){")
            append("if(e.touches.length>1){multi=true;last=0;}},true);")
            append("document.addEventListener('touchend',function(e){")
            append("if(e.touches.length>0){return;}")
            append("if(multi){multi=false;last=0;return;}")
            append("var n=Date.now();if(n-last<320){last=0;toggle();}else{last=n;}},true);")
            append("})();")
            append("</script></body></html>")
        }

        return CanvasHtml(html = html, blockRows = blockRows, columns = columns)
    }

    private fun StringBuilder.appendCell(cls: String, value: String) {
        append("<span class=\"cell ").append(cls).append("\">")
        append(value)
        append("</span>")
    }

    private fun escape(value: String): String = buildString(value.length) {
        value.forEach { ch ->
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }
}
