package com.nevis.search.repository

fun FloatArray.toVectorLiteral(): String {
    require(all { it.isFinite() }) { "Embedding contains a non-finite value" }
    return joinToString(prefix = "[", postfix = "]") { it.toString() }
}

object LikePatterns {
    fun contains(value: String): String = "%${escape(value)}%"

    private fun escape(value: String): String = buildString {
        value.forEach { character ->
            if (character == '\\' || character == '%' || character == '_') {
                append('\\')
            }
            append(character)
        }
    }
}
