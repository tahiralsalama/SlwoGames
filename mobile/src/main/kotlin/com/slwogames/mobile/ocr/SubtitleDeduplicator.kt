package com.slwogames.mobile.ocr

import kotlin.math.max
import kotlin.math.min

class SubtitleDeduplicator(private val threshold: Double = 0.84) {
    private var lastNorm = ""
    private var lastTime = 0L

    fun shouldEmit(raw: String, now: Long = System.currentTimeMillis()): Boolean {
        val cleaned = raw.lowercase()
            .replace(Regex("[^a-z0-9\\s']"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.length < 3 || cleaned.count { it in 'a'..'z' } < 3) return false
        if (lastNorm.isNotEmpty() && similarity(cleaned, lastNorm) >= threshold && (now - lastTime) < 10_000L) {
            return false
        }
        lastNorm = cleaned
        lastTime = now
        return true
    }

    fun reset() { lastNorm = ""; lastTime = 0L }

    private fun similarity(a: String, b: String): Double {
        if (a == b) return 1.0
        val m = max(a.length, b.length)
        return if (m == 0) 1.0 else 1.0 - (levenshtein(a, b).toDouble() / m.toDouble())
    }

    private fun levenshtein(s: String, t: String): Int {
        var prev = IntArray(t.length + 1) { it }
        var curr = IntArray(t.length + 1)
        for (i in 1..s.length) {
            curr[0] = i
            for (j in 1..t.length) {
                val cost = if (s[i - 1] == t[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            val tmp = prev; prev = curr; curr = tmp
        }
        return prev[t.length]
    }
}
