package com.smartfocusai.app

/** A per-request teaching preference. It changes instructions, not provider credentials or history. */
internal enum class GuruStudyMode(val label: String, val instruction: String) {
    NORMAL("Normal", ""),
    HINT_FIRST("Hint First", "Guide the student with a short Socratic hint and a question first. Do not reveal the complete answer unless requested."),
    EXAM("Exam 5-Mark", "Give an exam-ready five-mark answer with the key points, steps and a concise conclusion. Do not invent a marking scheme."),
    FEYNMAN("Feynman Simple", "Explain the concept in simple language using a clear example and check the student's understanding."),
    FORMULAS("Formula Sheet", "Prepare a concise formula sheet. Explain symbols, units and when to use each formula."),
    SKETCH_NOTES("Sketch Notes", "Create well-structured visual revision notes using short Markdown headings and bullets, key terms, formulas and examples."),
    STEP_BY_STEP("Step-by-Step", "Show each meaningful step, including the reason for it, and check the final result."),
    MISTAKE_CHECK("Mistake Check", "Check the student's work carefully, identify specific mistakes, explain why and show a correction. Do not invent missing work.")
}
