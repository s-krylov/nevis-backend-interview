package com.nevis.search.repository

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class JdbcValuesTest {
    @Test
    fun `float array is converted to pgvector literal`() {
        assertEquals("[1.0, -2.5, 0.25]", floatArrayOf(1.0f, -2.5f, 0.25f).toVectorLiteral())
    }

    @ParameterizedTest
    @ValueSource(strings = ["NaN", "Infinity", "-Infinity"])
    fun `non-finite embedding values are rejected`(value: String) {
        assertThrows(IllegalArgumentException::class.java) {
            floatArrayOf(value.toFloat()).toVectorLiteral()
        }
    }

    @Test
    fun `like wildcards are escaped`() {
        assertEquals("%100\\%\\_\\\\%", LikePatterns.contains("100%_\\"))
    }
}
