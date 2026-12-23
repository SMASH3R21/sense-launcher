package com.senselauncher.intelligence

import com.senselauncher.data.apps.AppInfo
import kotlin.math.round

/**
 * Intelligent search ranking:
 *  - Exact prefix, word prefix, acronym (e.g. "gm" -> "Google Maps"), and fuzzy subsequence matching
 *  - Weighted by PredictionEngine usage score so your preferred app floats to the top
 *  - Lightweight inline arithmetic evaluator (e.g. "24*7" -> "168")
 */
object SmartSearch {

    fun searchApps(
        query: String,
        apps: List<AppInfo>,
        predictionScores: Map<String, Double>
    ): List<AppInfo> {
        val clean = query.trim().lowercase()
        if (clean.isEmpty()) return apps

        return apps.mapNotNull { app ->
            val matchScore = computeMatchScore(clean, app.label.lowercase(), app.packageName.lowercase())
            if (matchScore <= 0.0) return@mapNotNull null

            val usageBoost = (predictionScores[app.packageName] ?: 0.0) * 1.4
            app to (matchScore + usageBoost)
        }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    private fun computeMatchScore(query: String, label: String, pkg: String): Double {
        if (label == query) return 10.0
        if (label.startsWith(query)) return 7.5 + (query.length.toDouble() / label.length.coerceAtLeast(1))

        val words = label.split(" ", "-", "_").filter { it.isNotBlank() }
        if (words.any { it.startsWith(query) }) return 6.0

        // Acronym match: "gm" -> "Google Maps"
        val acronym = words.mapNotNull { it.firstOrNull() }.joinToString("")
        if (acronym.startsWith(query) && query.length >= 2) return 5.5

        if (label.contains(query)) return 4.0
        if (pkg.contains(query)) return 2.2

        // Fuzzy subsequence match for typos / shortcuts
        if (isSubsequence(query, label)) return 1.5

        return 0.0
    }

    private fun isSubsequence(needle: String, haystack: String): Boolean {
        var ni = 0
        var hi = 0
        while (ni < needle.length && hi < haystack.length) {
            if (needle[ni] == haystack[hi]) ni++
            hi++
        }
        return ni == needle.length
    }

    /**
     * Evaluates simple math expressions like "12+5", "24*7", "100/4", "(10+5)*2".
     * Returns formatted result string or null if not a math expression.
     */
    fun evaluateMath(raw: String): String? {
        val expr = raw.replace(" ", "")
        if (expr.length < 3) return null
        if (!expr.any { it in "+-*/" }) return null
        if (!expr.all { it.isDigit() || it in "+-*/.()" }) return null

        return runCatching {
            val value = MathParser(expr).parse()
            if (value.isNaN() || value.isInfinite()) return null
            val rounded = round(value)
            if (kotlin.math.abs(value - rounded) < 1e-9) {
                rounded.toLong().toString()
            } else {
                String.format("%.4f", value).trimEnd('0').trimEnd('.')
            }
        }.getOrNull()
    }

    private class MathParser(private val s: String) {
        private var pos = -1
        private var ch = 0

        fun parse(): Double {
            nextChar()
            val x = parseExpression()
            if (pos < s.length) error("Unexpected char")
            return x
        }

        private fun nextChar() {
            ch = if (++pos < s.length) s[pos].code else -1
        }

        private fun eat(charToEat: Int): Boolean {
            while (ch == ' '.code) nextChar()
            if (ch == charToEat) {
                nextChar()
                return true
            }
            return false
        }

        private fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                when {
                    eat('+'.code) -> x += parseTerm()
                    eat('-'.code) -> x -= parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (true) {
                when {
                    eat('*'.code) -> x *= parseFactor()
                    eat('/'.code) -> x /= parseFactor()
                    else -> return x
                }
            }
        }

        private fun parseFactor(): Double {
            if (eat('+'.code)) return parseFactor()
            if (eat('-'.code)) return -parseFactor()
            var x: Double
            val startPos = pos
            when {
                eat('('.code) -> {
                    x = parseExpression()
                    eat(')'.code)
                }
                (ch in '0'.code..'9'.code) || ch == '.'.code -> {
                    while ((ch in '0'.code..'9'.code) || ch == '.'.code) nextChar()
                    x = s.substring(startPos, pos).toDouble()
                }
                else -> error("Unexpected factor")
            }
            return x
        }
    }
}
