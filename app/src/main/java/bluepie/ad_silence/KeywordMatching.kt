package bluepie.ad_silence

internal fun matchesEmptyKeyword(keyword: String, title: String, text: String, subText: String): Boolean =
    keyword.equals("allow-keyword-empty", ignoreCase = true) &&
        title.isEmpty() && text.isEmpty() && subText.isEmpty()

internal fun matchSpotify(
    keywords: List<String>, title: String, text: String, subText: String, expanded: String
): String? {
    val fields = listOf(title, text, subText, expanded)
    return keywords.firstOrNull { keyword ->
        when {
            keyword.isBlank() -> false
            keyword.equals("allow-keyword-empty", true) -> matchesEmptyKeyword(keyword, title, text, subText)
            // Avoid treating "Spotify Singles" and "Listening on Spotify" as ads.
            keyword.equals("Spotify", true) -> fields.any { it.trim().equals(keyword, true) }
            else -> fields.any { it.contains(keyword, ignoreCase = true) }
        }
    }
}
