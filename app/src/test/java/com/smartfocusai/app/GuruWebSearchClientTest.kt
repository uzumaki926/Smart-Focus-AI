package com.smartfocusai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuruWebSearchClientTest {

    @Test
    fun parsesTavilyJsonAndHttpErrors() {
        assertEquals("Invalid API key", parseTavilyError("""{"detail":{"error":"Invalid API key"}}""", 401))
        assertEquals("Rate limited", parseTavilyError("""{"detail":"Rate limited"}""", 429))
        assertEquals("Bad query", parseTavilyError("""{"error":"Bad query"}""", 400))
        assertTrue(parseTavilyError("non-json gateway timeout", 504).contains("504"))
    }

    @Test
    fun filtersUnsafeSchemesFromTavilyResults() {
        val body = """
            {
              "results": [
                {"title": "Bad", "url": "javascript:alert(1)", "content": "Nope"},
                {"title": "Good", "url": "https://example.org/guide", "content": "Study guide"}
              ]
            }
        """.trimIndent()
        val parsed = parseTavilyResults(body)
        assertEquals(1, parsed.sources.size)
        assertEquals("https://example.org/guide", parsed.sources[0].url)
    }

    @Test
    fun parsesDuckDuckGoAbstractAndRelatedTopics() {
        val body = """
            {
              "Heading": "Pomodoro Technique",
              "AbstractText": "A time management method using 25-minute intervals.",
              "AbstractURL": "https://en.wikipedia.org/wiki/Pomodoro_Technique",
              "RelatedTopics": [
                {
                  "Text": "Timeblocking - Scheduling tasks into fixed blocks.",
                  "FirstURL": "https://duckduckgo.com/Timeblocking"
                },
                {
                  "Name": "Productivity",
                  "Topics": [
                    {
                      "Text": "Deep Work - Focused distraction-free work.",
                      "FirstURL": "https://duckduckgo.com/Deep_Work"
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val result = parseDuckDuckGoResponse(body, "pomodoro", maxResults = 5)
        assertEquals("DuckDuckGo Instant Answers", result.providerLabel)
        assertEquals(3, result.sources.size)
        assertEquals("Pomodoro Technique", result.sources[0].title)
        assertTrue(result.contextText.contains("[1] Pomodoro Technique"))
        assertTrue(result.contextText.contains("[2]"))
        assertTrue(result.contextText.contains("[3]"))
        assertFalse(result.sources.any { !isSafeExternalWebUrl(it.url) })
    }
}
