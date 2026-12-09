package com.smartfocusai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiTutorStorageTest {

    @Test
    fun roundTripsChatsWithDocumentsAndImages() {
        val original = listOf(
            GuruChat(
                id = "chat-1",
                title = "Physics Notes",
                updatedAt = 1_700_000_000_000L,
                messages = listOf(
                    GuruChatMessage(
                        text = "Summarize chapter 1",
                        isUser = true,
                        imagePath = "/tmp/diagram.jpg",
                        imageMimeType = "image/jpeg",
                        documentName = "chapter1.pdf",
                        documentText = "Newton's first law of inertia."
                    ),
                    GuruChatMessage(
                        text = "Objects keep their state of motion unless acted upon.",
                        isUser = false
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
        assertEquals("Newton's first law of inertia.", restored[0].messages[0].documentText)
        assertEquals("/tmp/diagram.jpg", restored[0].messages[0].imagePath)
        assertEquals("image/jpeg", restored[0].messages[0].imageMimeType)
        assertEquals("Objects keep their state of motion unless acted upon.", restored[0].messages[1].text)
    }

    @Test
    fun sortsChatsByMostRecentlyUpdated() {
        val older = GuruChat(id = "old", title = "Old", updatedAt = 100L, messages = emptyList())
        val newer = GuruChat(id = "new", title = "New", updatedAt = 500L, messages = emptyList())
        val restored = AiTutorStorage.parseChatsJson(AiTutorStorage.serializeChatsJson(listOf(older, newer)))
        assertEquals(listOf("new", "old"), restored.map { it.id })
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
