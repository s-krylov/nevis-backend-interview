package com.nevis.search.component

import com.nevis.search.component.SnippetGenerator
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.util.stream.Stream

class SnippetGeneratorTest {
    private val generator = SnippetGenerator()

    @ParameterizedTest
    @MethodSource("normalizationCases")
    fun `content is trimmed and whitespace is collapsed`(content: String, expected: String) {
        assertEquals(expected, generator.generate(content, "anything", maxLength = 240))
    }

    @ParameterizedTest
    @MethodSource("truncationCases")
    fun `long content without a match is truncated from the start`(content: String, maxLength: Int, expected: String) {
        assertEquals(expected, generator.generate(content, "zzz-no-match", maxLength))
    }

    @ParameterizedTest
    @MethodSource("windowingCases")
    fun `match is kept inside the snippet and length stays bounded`(content: String, query: String, maxLength: Int) {
        val snippet = generator.generate(content, query, maxLength)

        assertTrue(snippet.lowercase().contains(query.lowercase()), "snippet should contain the query")
        assertTrue(snippet.length <= maxLength + 2, "snippet should not exceed maxLength plus ellipsis chars")
    }

    companion object {
        @JvmStatic
        fun normalizationCases(): Stream<Arguments> = Stream.of(
            Arguments.of("hello world", "hello world"),
            Arguments.of("  hello   world  ", "hello world"),
            Arguments.of("line1\nline2", "line1 line2"),
            Arguments.of("\ttabs\tand\nbreaks ", "tabs and breaks"),
            Arguments.of("", ""),
        )

        @JvmStatic
        fun truncationCases(): Stream<Arguments> = Stream.of(
            Arguments.of("a".repeat(300), 240, "a".repeat(240) + "…"),
            Arguments.of("x".repeat(241), 240, "x".repeat(240) + "…"),
            Arguments.of("y".repeat(240), 240, "y".repeat(240)),
        )

        @JvmStatic
        fun windowingCases(): Stream<Arguments> = Stream.of(
            Arguments.of(buildContent(100, "TARGET", 200), "TARGET", 50),
            Arguments.of(buildContent(10, "TOKEN", 300), "TOKEN", 40),
            Arguments.of(("word ").repeat(80).trim(), "word", 30),
            Arguments.of(buildContent(0, "START", 200), "START", 25),
            Arguments.of(buildContent(200, "END", 0), "END", 25),
        )

        private fun buildContent(prefix: Int, word: String, suffix: Int): String =
            "a".repeat(prefix) + word + "b".repeat(suffix)
    }
}