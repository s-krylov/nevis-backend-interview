package com.nevis.search.model

data class SocialLinkSearchParts(
    val searchText: String,
    val host: String?,
    val path: String?,
)

fun normalizeSocialLinkSearchText(value: String): String = value
    .trim()
    .lowercase()
    .removePrefix("https://")
    .removePrefix("http://")
    .removePrefix("www.")
    .trimEnd('/')

fun socialLinkSearchParts(value: String): SocialLinkSearchParts {
    val searchText = normalizeSocialLinkSearchText(value)
    val possibleHost = searchText.substringBefore('/')
    if ('.' !in possibleHost) {
        return SocialLinkSearchParts(searchText, host = null, path = null)
    }
    return SocialLinkSearchParts(
        searchText = searchText,
        host = possibleHost,
        path = searchText.substringAfter('/', missingDelimiterValue = ""),
    )
}
