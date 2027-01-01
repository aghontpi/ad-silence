package bluepie.ad_silence

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeywordMatchingTest {
    @Test
    fun matchesOnlyWhenAllNotificationFieldsAreEmpty() {
        assertTrue(matchesEmptyKeyword("allow-keyword-empty", "", "", ""))
        assertFalse(matchesEmptyKeyword("allow-keyword-empty", "Song", "", ""))
        assertFalse(matchesEmptyKeyword("allow-keyword-empty", "", "Artist", ""))
        assertFalse(matchesEmptyKeyword("allow-keyword-empty", "", "", "Album"))
    }

    @Test
    fun quotedOrDifferentKeywordsDoNotActivateEmptyMatching() {
        assertTrue(matchesEmptyKeyword("ALLOW-KEYWORD-EMPTY", "", "", ""))
        assertFalse(matchesEmptyKeyword("'allow-keyword-empty'", "", "", ""))
        assertFalse(matchesEmptyKeyword("ad", "", "", ""))
    }
}

class SpotifyMatchingTest {
    private val keywords = listOf("Spotify", *bluepie.ad_silence.triggers.spotifyTrigger)

    @Test fun matchesReportedEnglishAdAndExpandedLocalizedText() {
        assertTrue(matchSpotify(keywords, "Advertisement", "", "", "") != null)
        assertTrue(matchSpotify(keywords, "", "", "", "Publicité • 30 s") != null)
        assertTrue(matchSpotify(keywords, "", "SPOTIFY", "", "") != null)
    }

    @Test fun respectsEditsAndIgnoresBrandInSongTitles() {
        assertTrue(matchSpotify(keywords, "Spotify Singles", "Artist", "", "") == null)
        assertTrue(matchSpotify(listOf("promo"), "Song", "Spotify", "", "") == null)
        assertTrue(matchSpotify(listOf("allow-keyword-empty"), "", "", "", "") != null)
        assertTrue(matchSpotify(listOf(""), "Song", "", "", "") == null)
    }
}
