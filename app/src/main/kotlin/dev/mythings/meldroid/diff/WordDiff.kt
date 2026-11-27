package dev.mythings.meldroid.diff

/**
 * Small, dependency-free token diff used for intra-line highlighting.
 * It is intentionally bounded: very long line pairs fall back to a
 * common-prefix/common-suffix span instead of allocating a large DP table.
 */
object WordDiff {
    private val tokenRegex = Regex("""\s+|[\p{L}\p{N}_]+|[^\s\p{L}\p{N}_]""")
    private const val MAX_DP_CELLS = 120_000

    fun changedRanges(left: String, right: String): Pair<List<TextSegment>, List<TextSegment>> {
        if (left == right) return emptyList<TextSegment>() to emptyList()

        val leftTokens = tokenize(left)
        val rightTokens = tokenize(right)

        if (leftTokens.size.toLong() * rightTokens.size.toLong() > MAX_DP_CELLS) {
            return prefixSuffixRanges(left, right)
        }

        val matches = lcsMatches(leftTokens, rightTokens)
        val leftRanges = unmatchedRanges(leftTokens, matches.first, left.length)
        val rightRanges = unmatchedRanges(rightTokens, matches.second, right.length)

        return when {
            leftRanges.isEmpty() && rightRanges.isEmpty() ->
                listOf(TextSegment(0, left.length)) to listOf(TextSegment(0, right.length))
            else -> leftRanges to rightRanges
        }
    }

    private data class Token(val text: String, val start: Int, val end: Int)

    private fun tokenize(value: String): List<Token> =
        tokenRegex.findAll(value).map { match ->
            Token(match.value, match.range.first, match.range.last + 1)
        }.toList()

    private fun lcsMatches(
        left: List<Token>,
        right: List<Token>,
    ): Pair<BooleanArray, BooleanArray> {
        val n = left.size
        val m = right.size
        val dp = Array(n + 1) { IntArray(m + 1) }

        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                dp[i][j] = if (left[i].text == right[j].text) {
                    dp[i + 1][j + 1] + 1
                } else {
                    maxOf(dp[i + 1][j], dp[i][j + 1])
                }
            }
        }

        val leftMatch = BooleanArray(n)
        val rightMatch = BooleanArray(m)
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                left[i].text == right[j].text -> {
                    leftMatch[i] = true
                    rightMatch[j] = true
                    i++
                    j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> i++
                else -> j++
            }
        }
        return leftMatch to rightMatch
    }

    private fun unmatchedRanges(
        tokens: List<Token>,
        matches: BooleanArray,
        textLength: Int,
    ): List<TextSegment> {
        val ranges = mutableListOf<TextSegment>()
        var index = 0
        while (index < tokens.size) {
            if (matches[index]) {
                index++
                continue
            }
            var end = index
            while (end + 1 < tokens.size && !matches[end + 1]) end++
            val startOffset = tokens[index].start
            val endOffset = tokens[end].end
            if (startOffset < endOffset) {
                ranges += TextSegment(startOffset, minOf(endOffset, textLength))
            }
            index = end + 1
        }
        return ranges
    }

    private fun prefixSuffixRanges(
        left: String,
        right: String,
    ): Pair<List<TextSegment>, List<TextSegment>> {
        val minLength = minOf(left.length, right.length)
        var prefix = 0
        while (prefix < minLength && left[prefix] == right[prefix]) prefix++

        var suffix = 0
        while (
            suffix < minLength - prefix &&
            left[left.length - 1 - suffix] == right[right.length - 1 - suffix]
        ) {
            suffix++
        }

        val leftEnd = left.length - suffix
        val rightEnd = right.length - suffix
        val leftRanges = if (prefix < leftEnd) listOf(TextSegment(prefix, leftEnd)) else emptyList()
        val rightRanges = if (prefix < rightEnd) listOf(TextSegment(prefix, rightEnd)) else emptyList()
        return leftRanges to rightRanges
    }
}
