package com.smartfocusai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartFocusComplianceHelpersTest {

    @Test
    fun aiContentFlagLogRedactsPromptAndCapsAt100() {
        val prefs = InMemorySharedPreferences()
        val secretPrompt = "My secret sk-1234567890 password OTP 999999"

        val first = AiContentFlagLog.saveFlagToPrefs(
            prefs = prefs,
            reason = AiContentFlagLog.reportReasons.first(),
            note = "Wrong quadratic root sign",
            isGeneratedDiagram = false,
            engineLabel = "Google Gemini",
            messageText = secretPrompt,
            nowMs = 1_765_000_000_000L
        )
        assertEquals("text", first.contentType)
        assertEquals(1, AiContentFlagLog.getFlagCountFromPrefs(prefs))

        val summary = AiContentFlagLog.formatRedactedSummary(first)
        assertTrue(summary.contains("Wrong quadratic root sign"))
        assertTrue(summary.contains("Google Gemini"))
        assertFalse(summary.contains("sk-1234567890"))
        assertFalse(summary.contains("999999"))

        // Verify FIFO cap at 100 stored flags.
        repeat(120) { i ->
            AiContentFlagLog.saveFlagToPrefs(
                prefs = prefs,
                reason = "Test $i",
                note = "",
                isGeneratedDiagram = (i % 2 == 0),
                engineLabel = "Groq",
                messageText = "Message $i",
                nowMs = 1_765_000_000_000L + i
            )
        }
        assertEquals(100, AiContentFlagLog.getFlagCountFromPrefs(prefs))
    }

    @Test
    fun dataResetCoversAllExpectedPrefsAndSubdirs() {
        val requiredPrefs = setOf(
            "smart_focus_ai_tutor_secure",
            "smart_focus_ai_tutor",
            "smart_focus_ai_prefs",
            "smart_focus_mode_state",
            "focus_timer_state",
            "smart_focus_usage_reports",
            "smart_focus_preferences",
            "smart_focus_theme_prefs",
            "smart_focus_a11y_lifecycle",
            AiContentFlagLog.PREFS_NAME
        )
        assertTrue(SmartFocusDataReset.ALL_PREFS_NAMES.containsAll(requiredPrefs))

        val requiredDirs = setOf(
            "guru_chats",
            "guru_images",
            "guru_ai_images",
            "camera_captures",
            "guru_exports",
            "guru_documents"
        )
        assertTrue(SmartFocusDataReset.ALL_PRIVATE_SUBDIRS.containsAll(requiredDirs))
    }
}
