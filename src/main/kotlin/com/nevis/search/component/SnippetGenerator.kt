package com.nevis.search.component

import org.springframework.stereotype.Component

@Component
class SnippetGenerator {
    fun generate(content: String, query: String, maxLength: Int = 240): String {
        val normalized = content.trim().replace(Regex("\\s+"), " ")
        if (normalized.length <= maxLength) return normalized

        val matchIndex = normalized.indexOf(query, ignoreCase = true)
        val start = if (matchIndex >= 0) {
            (matchIndex - maxLength / 3).coerceIn(0, normalized.length - maxLength)
        } else {
            0
        }
        val end = start + maxLength
        return buildString {
            if (start > 0) append('…')
            append(normalized.substring(start, end).trim())
            if (end < normalized.length) append('…')
        }
    }
}
