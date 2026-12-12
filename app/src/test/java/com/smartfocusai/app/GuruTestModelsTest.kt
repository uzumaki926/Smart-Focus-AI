package com.smartfocusai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuruTestModelsTest {

    @Test
    fun parsesGeneratedMcqQuestionsAndSkipsInvalidEntries() {
        val raw = """
            Here you go:
            [
              {"q": "2 + 2 = ?", "options": ["3", "4", "5", "6"], "correct": 1, "marks": 1},
              {"q": "Broken item with no correct index", "options": ["A", "B"], "correct": 9},
              {"q": "Only one option", "options": ["A"], "correct": 0}
            ]
            Thanks!
        """.trimIndent()
        val questions = GuruTestJsonParser.parseGeneratedQuestions(raw, GuruTestType.MCQ)
        assertEquals(1, questions?.size)
        assertEquals("2 + 2 = ?", questions!![0].text)
        assertEquals(listOf("3", "4", "5", "6"), questions[0].options)
        assertEquals(1, questions[0].correctOptionIndex)
        assertEquals(1, questions[0].marks)
    }

    @Test
    fun parsesGeneratedDescriptiveQuestionsWithReferenceAnswer() {
        val raw = """[{"q": "Explain photosynthesis.", "answer": "Plants convert light energy into chemical energy.", "marks": 5}]"""
        val questions = GuruTestJsonParser.parseGeneratedQuestions(raw, GuruTestType.LONG)
        assertEquals(1, questions?.size)
        assertEquals("Plants convert light energy into chemical energy.", questions!![0].referenceAnswer)
        assertEquals(5, questions[0].marks)
    }

    @Test
    fun returnsNullWhenNoValidQuestionsParsed() {
        assertNull(GuruTestJsonParser.parseGeneratedQuestions("not json at all", GuruTestType.MCQ))
        assertNull(GuruTestJsonParser.parseGeneratedQuestions("[]", GuruTestType.MCQ))
    }

    @Test
    fun parsesChapterStringArrayIgnoringSurroundingText() {
        val raw = "Sure, here are the chapters:\n[\"Light\", \"Sound\", \"\", \"Electricity\"]\nHope that helps."
        val chapters = GuruTestJsonParser.parseStringArray(raw)
        assertEquals(listOf("Light", "Sound", "Electricity"), chapters)
    }

    @Test
    fun parsesGradingResponseAndClampsMarksToMax() {
        val q1 = GuruTestQuestion(id = "q1", text = "Define inertia.", referenceAnswer = "Resistance to change in motion.", marks = 2)
        val q2 = GuruTestQuestion(id = "q2", text = "State Newton's second law.", referenceAnswer = "F = ma", marks = 3)
        val attempted = listOf(q1 to "It resists motion change", q2 to "Force equals mass times acceleration")
        val raw = """
            [
              {"index": 0, "marksAwarded": 2, "remark": "Correct."},
              {"index": 1, "marksAwarded": 50, "remark": "Over-awarded on purpose to test clamping."}
            ]
        """.trimIndent()
        val results = GuruTestJsonParser.parseGradingResponse(raw, attempted)
        assertEquals(2, results?.size)
        assertEquals(2, results!![0].marksAwarded)
        assertEquals("correct", results[0].status)
        // marksAwarded must never exceed the question's own max marks, even if the AI over-awards.
        assertEquals(3, results[1].marksAwarded)
        assertEquals(3, results[1].marksTotal)
    }

    @Test
    fun curriculumPicksNumericalOnlyForApplicableSubjects() {
        assertTrue(GuruTestCurriculum.typesFor("Physics").contains(GuruTestType.NUMERICAL))
        assertTrue(GuruTestCurriculum.typesFor("Mathematics").contains(GuruTestType.NUMERICAL))
        assertEquals(false, GuruTestCurriculum.typesFor("English").contains(GuruTestType.NUMERICAL))
    }

    @Test
    fun curriculumPicksStreamAwareSubjectsForClass11And12() {
        val commerceSubjects = GuruTestCurriculum.subjectsFor("11", "Commerce")
        assertTrue(commerceSubjects.contains("Accountancy"))
        val scienceSubjects = GuruTestCurriculum.subjectsFor("12", "Science")
        assertTrue(scienceSubjects.contains("Physics"))
        val class8Subjects = GuruTestCurriculum.subjectsFor("8", null)
        assertTrue(class8Subjects.contains("Science"))
    }

    @Test
    fun hindiStaysOfferedInEveryStreamThroughClass12() {
        assertTrue(GuruTestCurriculum.subjectsFor("11", "Commerce").contains("Hindi"))
        assertTrue(GuruTestCurriculum.subjectsFor("12", "Arts").contains("Hindi"))
        assertTrue(GuruTestCurriculum.subjectsFor("12", "Science").contains("Hindi"))
        assertTrue(GuruTestCurriculum.subjectsFor("12", null).contains("Hindi"))
    }

    @Test
    fun englishAndHindiAreTheOnlyLanguageSubjectsWithAGrammarSection() {
        assertTrue(GuruTestCurriculum.isLanguageSubject("English"))
        assertTrue(GuruTestCurriculum.isLanguageSubject("Hindi"))
        assertEquals(false, GuruTestCurriculum.isLanguageSubject("Mathematics"))
    }

    @Test
    fun chapterListPromptKeepsGrammarSeparateFromLiteratureForLanguageSubjects() {
        val englishPrompt = GuruTestPrompts.buildChapterListPrompt("English", "CBSE", "10")
        assertTrue(englishPrompt.contains("do NOT include Grammar topics"))
        val mathsPrompt = GuruTestPrompts.buildChapterListPrompt("Mathematics", "CBSE", "10")
        assertEquals(false, mathsPrompt.contains("do NOT include Grammar topics"))
    }

    @Test
    fun grammarTopicListPromptMentionsTheSubjectAndBoard() {
        val prompt = GuruTestPrompts.buildGrammarTopicListPrompt("Hindi", "UP Board", "12")
        assertTrue(prompt.contains("Hindi Grammar topics"))
        assertTrue(prompt.contains("UP Board"))
    }

    @Test
    fun fromIdFallsBackToMcqForUnknownIds() {
        assertEquals(GuruTestType.MCQ, GuruTestType.fromId("does-not-exist"))
        assertEquals(GuruTestType.NUMERICAL, GuruTestType.fromId("numerical"))
    }

    @Test
    fun onlyMcqAndNumericalNeedATypedAnswerBox() {
        assertTrue(GuruTestCurriculum.needsTypedSubmission(GuruTestType.MCQ))
        assertTrue(GuruTestCurriculum.needsTypedSubmission(GuruTestType.NUMERICAL))
        assertEquals(false, GuruTestCurriculum.needsTypedSubmission(GuruTestType.VERY_SHORT))
        assertEquals(false, GuruTestCurriculum.needsTypedSubmission(GuruTestType.SHORT))
        assertEquals(false, GuruTestCurriculum.needsTypedSubmission(GuruTestType.LONG))
    }

    @Test
    fun resultEligibleTypesExcludeDescriptiveAnswerTypes() {
        val eligible = GuruTestCurriculum.resultEligibleTypesFor("Mathematics")
        assertTrue(eligible.contains(GuruTestType.MCQ))
        assertTrue(eligible.contains(GuruTestType.NUMERICAL))
        assertEquals(false, eligible.contains(GuruTestType.VERY_SHORT))
        assertEquals(false, eligible.contains(GuruTestType.SHORT))
        assertEquals(false, eligible.contains(GuruTestType.LONG))
    }
}
