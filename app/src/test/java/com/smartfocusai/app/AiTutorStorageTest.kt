package com.smartfocusai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiTutorStorageTest {

    @Test
    fun roundTripsChatsWithDocumentsImagesAndSources() {
        val original = listOf(
            GuruChat(
                id = "chat-1",
                title = "Physics Notes",
                updatedAt = 1_700_000_000_000L,
                messages = listOf(
                    GuruChatMessage(
                        id = "m-1",
                        text = "Summarize chapter 1",
                        isUser = true,
                        documentName = "chapter1.pdf",
                        documentText = "Newton's first law of inertia.",
                        imagePath = "/tmp/diagram.jpg"
                    ),
                    GuruChatMessage(
                        id = "m-2",
                        text = "Objects keep their state of motion unless acted upon.",
                        isUser = false,
                        webSources = listOf(
                            GuruWebSource(
                                title = "Newton's Laws",
                                snippet = "Classical mechanics foundation",
                                url = "https://en.wikipedia.org/wiki/Newton%27s_laws_of_motion"
                            )
                        )
                    )
                )
            )
        )

        val json = AiTutorStorage.serializeChatsJson(original)
        val restored = AiTutorStorage.parseChatsJson(json)

        assertEquals(1, restored.size)
        assertEquals("chat-1", restored[0].id)
        assertEquals("Physics Notes", restored[0].title)
        assertEquals(2, restored[0].messages.size)
        assertEquals("chapter1.pdf", restored[0].messages[0].documentName)
        assertEquals("/tmp/diagram.jpg", restored[0].messages[0].imagePath)
        assertEquals(1, restored[0].messages[1].webSources.size)
        assertEquals("Classical mechanics foundation", restored[0].messages[1].webSources[0].snippet)
    }

    @Test
    fun handlesNullBlankAndCorruptJsonSafely() {
        assertTrue(AiTutorStorage.parseChatsJson(null).isEmpty())
        assertTrue(AiTutorStorage.parseChatsJson("").isEmpty())
        assertTrue(AiTutorStorage.parseChatsJson("{not-valid-json").isEmpty())
    }

    @Test
    fun computesPowerOfTwoInSampleSize() {
        assertEquals(1, AiTutorStorage.calculateInSampleSize(800, 600, 1280))
        assertEquals(1, AiTutorStorage.calculateInSampleSize(1280, 1280, 1280))
        assertEquals(2, AiTutorStorage.calculateInSampleSize(3000, 2000, 1280))
        assertEquals(4, AiTutorStorage.calculateInSampleSize(6000, 4000, 1280))
        assertEquals(1, AiTutorStorage.calculateInSampleSize(0, 0, 1280))
    }
}
