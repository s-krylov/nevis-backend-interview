package com.nevis.search.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.util.stream.Stream

class SocialLinkSearchTextTest {
    @ParameterizedTest
    @MethodSource("normalizationCases")
    fun `normalizes scheme www case and trailing slashes`(input: String, expected: String) {
        assertEquals(expected, normalizeSocialLinkSearchText(input))
    }

    @ParameterizedTest
    @MethodSource("searchPartsCases")
    fun `extracts host and path only from host-like input`(input: String, expected: SocialLinkSearchParts) {
        assertEquals(expected, socialLinkSearchParts(input))
    }

    companion object {
        @JvmStatic
        fun normalizationCases(): Stream<Arguments> = Stream.of(
            Arguments.of("  HTTPS://WWW.LinkedIn.com/in/Jane-Doe//  ", "linkedin.com/in/jane-doe"),
            Arguments.of("http://Example.com/profile/", "example.com/profile"),
            Arguments.of("LinkedIn.com/in/Jane", "linkedin.com/in/jane"),
        )

        @JvmStatic
        fun searchPartsCases(): Stream<Arguments> = Stream.of(
            Arguments.of("HTTPS://WWW.VK.com/id1/", SocialLinkSearchParts("vk.com/id1", "vk.com", "id1")),
            Arguments.of("IN/JANE", SocialLinkSearchParts("in/jane", null, null)),
        )
    }
}
