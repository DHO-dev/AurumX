package com.example.data.repository

import com.example.model.RawNewsItem
import java.util.Locale

/**
 * Deduplicates near-identical breaking news headlines coming from multiple wires
 * (Yahoo, CNBC, FXStreet, Investing) to keep the feed crisp and reduce Gemini AI quota & data.
 */
object NewsDeduplicator {
    private val stopWords = setOf(
        "the", "and", "for", "with", "from", "that", "this", "are", "was", "were", "will", "over",
        "amid", "after", "before", "into", "onto", "says", "said", "more", "than", "about", "what",
        "gold", "xau", "xauusd", "price", "prices", "market", "markets", "news",
        "les", "des", "une", "sur", "pour", "par", "dans", "avec", "est", "sont"
    )

    fun deduplicate(items: List<RawNewsItem>): List<RawNewsItem> {
        if (items.size <= 1) return items
        val sorted = items.sortedByDescending { it.publishedAtEpochMs }
        val kept = mutableListOf<RawNewsItem>()
        val keptTokens = mutableListOf<Set<String>>()

        for (candidate in sorted) {
            val tokens = tokenize(candidate.title)
            val isDuplicate = tokens.size >= 3 && keptTokens.any { existing ->
                jaccard(tokens, existing) >= 0.58
            }
            if (!isDuplicate) {
                kept.add(candidate)
                keptTokens.add(tokens)
            }
        }
        return kept
    }

    private fun tokenize(title: String): Set<String> {
        return title.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 3 && it !in stopWords }
            .toSet()
    }

    private fun jaccard(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val inter = a.count { it in b }
        val union = a.size + b.size - inter
        return if (union == 0) 0.0 else inter.toDouble() / union.toDouble()
    }
}
