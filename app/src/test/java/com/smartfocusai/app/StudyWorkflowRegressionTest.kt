package com.smartfocusai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyWorkflowRegressionTest {
    @Test
    fun screenLockAndRetiredPerAppBlockingAreIndependent() {
        val prefs = InMemorySharedPreferences()
        val wall = 1_700_000_000_000L
        val realtime = 50_000L
        FocusSessionStore.startSession(
            prefs = prefs, durationMinutes = 10,
            blockingEnabled = false, screenLockEnabled = true,
            nowWallMs = wall, nowRealtimeMs = realtime
        )
        assertFalse(FocusSessionStore.shouldBlockAppsNow(prefs, wall + 1_000, realtime + 1_000))
        assertTrue(FocusSessionStore.isFocusScreenLocked(prefs, wall + 1_000, realtime + 1_000))
        FocusSessionStore.pauseSession(prefs, wall + 2_000, realtime + 2_000)
        assertFalse(FocusSessionStore.isFocusScreenLocked(prefs, wall + 3_000, realtime + 3_000))
        FocusSessionStore.resumeSession(prefs, wall + 4_000, realtime + 4_000)
        assertTrue(FocusSessionStore.isFocusScreenLocked(prefs, wall + 5_000, realtime + 5_000))
        FocusSessionStore.cancelSession(prefs, wall + 6_000, realtime + 6_000)
        assertFalse(FocusSessionStore.isFocusScreenLocked(prefs, wall + 7_000, realtime + 7_000))
    }

    @Test
    fun mistakeNotebookRecordsOnlyKnownWrongAnswersAndSupportsReviewAndDelete() {
        val prefs = InMemorySharedPreferences()
        val mcq = GuruMcqItem("2 + 2?", listOf("3", "4", "5"), 1, "Add two pairs")
        val now = 1_700_000_000_000L
        assertFalse(GuruMistakeNotebook.recordWrong(prefs, "Math", mcq, 1, now))
        assertFalse(GuruMistakeNotebook.recordWrong(prefs, "Math", mcq.copy(correctIndex = -1), 0, now))
        assertTrue(GuruMistakeNotebook.recordWrong(prefs, "Math", mcq, 0, now))
        assertTrue(GuruMistakeNotebook.recordWrong(prefs, " math ", mcq, 2, now + 1))
        val first = GuruMistakeNotebook.load(prefs).single()
        assertEquals(2, first.missedCount)
        assertEquals(2, first.selectedIndex)
        assertTrue(GuruMistakeNotebook.recordWrong(prefs, "Other", mcq, 0, now))
        assertEquals(2, GuruMistakeNotebook.load(prefs).size)
        GuruMistakeNotebook.markReviewed(prefs, first.id, now)
        val reviewed = GuruMistakeNotebook.load(prefs).first { it.id == first.id }
        assertEquals(1, reviewed.reviewCount)
        assertEquals(now + 24L * 60 * 60 * 1000, reviewed.nextReviewAt)
        GuruMistakeNotebook.setMastered(prefs, first.id, true)
        assertTrue(GuruMistakeNotebook.load(prefs).first { it.id == first.id }.mastered)
        GuruMistakeNotebook.delete(prefs, first.id)
        assertEquals(1, GuruMistakeNotebook.load(prefs).size)
        assertTrue(SmartFocusDataReset.ALL_PREFS_NAMES.contains(GuruMistakeNotebook.PREFS_NAME))
    }

    @Test
    fun notebookRejectsOptionsItCannotPersist() {
        val prefs = InMemorySharedPreferences()
        val mcq = GuruMcqItem("Q?", (0..8).map { "Choice $it" }, correctIndex = 8)
        assertFalse(GuruMistakeNotebook.recordWrong(prefs, "Topic", mcq, 0))
        assertTrue(GuruMistakeNotebook.load(prefs).isEmpty())
    }

    @Test
    fun notesParseHeadingsBulletsAndIgnoreFencedCode() {
        val doc = GuruSketchnoteParser.parse(
            """# Photosynthesis
               |## Inputs
               |- **Light** and water
               |- Carbon dioxide
               |```python
               |should_not_be_a_note()
               |```
               |## Output
               |- Glucose
            """.trimMargin(), "fallback"
        )
        assertEquals("Photosynthesis", doc.title)
        assertEquals(listOf("Inputs", "Output"), doc.sections.map { it.title })
        assertEquals(listOf("Light and water", "Carbon dioxide"), doc.sections[0].points)
        assertEquals(listOf("Glucose"), doc.sections[1].points)
        val fallback = GuruSketchnoteParser.parse("- First idea", "Revision")
        assertEquals("Revision", fallback.title)
        assertEquals("First idea", fallback.sections.single().points.single())
    }

    @Test
    fun inequalitiesKeepCorrectDirectionAndImplicitRelations() {
        val first = MathExprParser.extractEquations("plot y < x^2").single() as ParsedMathEquation.ExplicitY
        assertEquals(GraphInequality.LT, first.inequality)
        assertTrue(first.inequality.isStrict)
        val reversed = MathExprParser.extractEquations("plot 2x + 1 < y").single() as ParsedMathEquation.ExplicitY
        assertEquals(GraphInequality.GT, reversed.inequality)
        val linear = MathExprParser.extractEquations("plot 2x - y >= 1").single() as ParsedMathEquation.ExplicitY
        assertEquals(GraphInequality.LTE, linear.inequality)
        assertEquals(3.0, MathExprParser.eval(linear.expr, x = 2.0), 1e-6)
        val circle = MathExprParser.extractEquations("graph x^2 + y^2 <= 9").single() as ParsedMathEquation.ImplicitXY
        assertEquals(GraphInequality.LTE, circle.inequality)
    }

    @Test
    fun nonlinearRelationsAndCoincidentCurvesAreNotMisreported() {
        val nonlinear = MathExprParser.extractEquations("plot y = x^3 - x + y^3 - y").single()
        assertTrue(nonlinear is ParsedMathEquation.ImplicitXY)
        assertTrue(MathExprParser.findIntersections("x + 1", "1 + x", -5.0, 5.0).isEmpty())
        val crossing = MathExprParser.findIntersections("x", "-x + 2", -5.0, 5.0).single()
        assertEquals(1.0, crossing.first, 1e-3)
        assertEquals(1.0, crossing.second, 1e-3)
    }

    @Test
    fun graphBlockAndFollowUpPreferActualLatestUserEquations() {
        val block = MathExprParser.parseGraphCodeBlock("""title: Quadratics
            |style: sketch
            |xmin: -5
            |xmax: 5
            |y = x^2
            |y = 2x + 1
        """.trimMargin())
        assertEquals("Quadratics", block.title)
        assertTrue(block.sketchStyle)
        assertEquals(-5.0, block.xMin!!, 1e-6)
        assertEquals(2, block.equations.size)
        val history = listOf(
            GuruChatMessage("```graph\ny = x + 100\n```", false),
            GuruChatMessage("Solve y = x^2 - 4", true)
        )
        val followUp = MathExprParser.extractEquationsWithHistory("iska graph banao", history).single() as ParsedMathEquation.ExplicitY
        assertEquals(-4.0, MathExprParser.eval(followUp.expr, 0.0), 1e-6)
        val direct = MathExprParser.extractEquationsWithHistory("plot y = x + 3", history).single() as ParsedMathEquation.ExplicitY
        assertEquals(3.0, MathExprParser.eval(direct.expr, 0.0), 1e-6)
        assertEquals(-4.0, MathExprParser.eval("-2^2"), 1e-6)
        assertEquals(512.0, MathExprParser.eval("2^3^2"), 1e-6)
    }

    @Test
    fun graphsAndSketchNotesAvoidUnrelatedStockImages() {
        assertTrue(GuruIntentRouter.isGraphDrawRequest("iska graph banao"))
        assertTrue(GuruIntentRouter.isGraphDrawRequest("graph y = x^2"))
        assertFalse(GuruIntentRouter.isGraphDrawRequest("What is a graph in computer science?"))
        assertFalse(GuruIntentRouter.shouldAttachRealWebImages("graph y = x^2"))
        assertFalse(GuruIntentRouter.shouldAttachRealWebImages("Make sketch notes on photosynthesis"))
        assertTrue(GuruIntentRouter.shouldAttachRealWebImages("show me a diagram of human heart"))
        val heart = GuruWebImage("https://example.com/human-heart.png", "Human heart diagram")
        val brain = GuruWebImage("https://example.com/human-brain.png", "Human brain diagram")
        assertTrue(GuruIntentRouter.isRelevantStudyImage("human heart diagram", heart))
        assertFalse(GuruIntentRouter.isRelevantStudyImage("human heart diagram", brain))
        assertTrue(GuruIntentRouter.isRelevantStudyImageQuery("photosynthesis diagram", "photosynthesis light reactions"))
        assertFalse(GuruIntentRouter.isRelevantStudyImageQuery("photosynthesis diagram", "human brain anatomy"))
    }

    @Test
    fun binaryPhotosAreScopedToTheCurrentQuestion() {
        val history = listOf(
            GuruChatMessage("", true, imagePath = "/private/old.jpg"),
            GuruChatMessage("Answer", false),
            GuruChatMessage("What is in this picture?", true, imagePaths = listOf("/private/new.jpg", "/private/second.jpg"))
        )
        val selected = retainSelectedImagePaths(history, setOf("/private/new.jpg", "/private/second.jpg"))
        assertTrue(selected.first().allImagePaths.isEmpty())
        assertTrue(selected.first().text.contains("Attached photo"))
        assertEquals(listOf("/private/new.jpg", "/private/second.jpg"), selected.last().allImagePaths)
        assertEquals("/private/old.jpg", history.first().imagePath)
        assertTrue(retainSelectedImagePaths(history, emptySet()).all { it.allImagePaths.isEmpty() })
    }

    @Test
    fun providerPayloadUsesTheEncodedPhotoMimeType() {
        val png = java.io.File.createTempFile("guru_png", ".png")
        val jpeg = java.io.File.createTempFile("guru_jpeg", ".jpg")
        try {
            png.writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
            jpeg.writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()))
            val messages = listOf(GuruChatMessage("Look", true, imagePaths = listOf(png.path, jpeg.path), imageMimeType = "image/png"))
            val openAi = buildOpenAiRequest("model", "Tutor", messages, emptyMap())
                .getJSONArray("messages").getJSONObject(1).getJSONArray("content")
            assertTrue(openAi.getJSONObject(1).getJSONObject("image_url").getString("url").startsWith("data:image/png;base64,"))
            assertTrue(openAi.getJSONObject(2).getJSONObject("image_url").getString("url").startsWith("data:image/jpeg;base64,"))
            val gemini = buildGeminiRequest("Tutor", messages, emptyMap()).getJSONArray("contents")
                .getJSONObject(0).getJSONArray("parts")
            assertEquals("image/png", gemini.getJSONObject(1).getJSONObject("inlineData").getString("mimeType"))
            assertEquals("image/jpeg", gemini.getJSONObject(2).getJSONObject("inlineData").getString("mimeType"))
        } finally {
            png.delete()
            jpeg.delete()
        }
    }

    @Test
    fun cancelledGenerationCleansOnlyItsOwnUnclaimedFiles() {
        val abandoned = java.io.File.createTempFile("guru_abandoned", ".png")
        val referenced = java.io.File.createTempFile("guru_referenced", ".pdf")
        val otherChat = java.io.File.createTempFile("guru_other", ".png")
        try {
            val owner = TutorGenerationArtifacts()
            owner.track(abandoned.absolutePath)
            owner.track(referenced.absolutePath)
            owner.deleteUnreferenced(setOf(referenced.absolutePath))
            assertFalse(abandoned.exists())
            assertTrue(referenced.exists())
            assertTrue(otherChat.exists())
        } finally {
            abandoned.delete()
            referenced.delete()
            otherChat.delete()
        }
    }

    @Test
    fun generatedNotesPagesSurviveChatStorageRoundTrip() {
        val paths = (1..12).map { "/private/notes_$it.png" }
        val msg = GuruChatMessage("Visual revision", false, imagePath = paths.first(), imagePaths = paths,
            isGeneratedImage = true, imageEngineLabel = "On-device sketch notes")
        val original = listOf(GuruChat("c", "Topic", 1L, listOf(msg)))
        val restored = AiTutorStorage.parseChatsJson(AiTutorStorage.serializeChatsJson(original)).single().messages.single()
        assertEquals(paths, restored.allImagePaths)
        assertEquals("On-device sketch notes", restored.imageEngineLabel)
    }
}
