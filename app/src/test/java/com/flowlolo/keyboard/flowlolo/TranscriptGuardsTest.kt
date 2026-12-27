package com.flowlolo.keyboard.flowlolo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptGuardsTest {

    @Test
    fun stripsReasoningThinkTags() {
        val raw = "<think>\nchecking grammar...\n</think>  Kal subah 10 baje call karte hain."
        assertEquals("Kal subah 10 baje call karte hain.", TranscriptGuards.stripReasoningBlocks(raw))
    }

    @Test
    fun filtersWhisperSubtitleHallucinations() {
        assertTrue(TranscriptGuards.isLikelyWhisperHallucination("Thank you for watching."))
        assertTrue(TranscriptGuards.isLikelyWhisperHallucination("Subtitles by amara.org"))
        assertTrue(TranscriptGuards.isLikelyWhisperHallucination("[BLANK_AUDIO]"))
        assertFalse(TranscriptGuards.isLikelyWhisperHallucination("Kal client se meeting hai."))
    }

    @Test
    fun guardLlmCleanupRejectsPromptEchoAndDrasticTruncation() {
        val spoken = "please send the brand outreach proposal to the skincare founder before five pm"
        val echoed = "Output only the final ready-to-type text."
        val fallback = TranscriptGuards.guardLlmCleanup(
            rawTranscript = spoken,
            llmCandidate = echoed,
            removeFillers = true,
            vocabMappings = listOf(TermMapping("skincare founder", "Skincare Founder"))
        )
        assertTrue(fallback.contains("brand outreach proposal", ignoreCase = true))
        assertTrue(fallback.contains("Skincare Founder"))

        val truncated = TranscriptGuards.guardLlmCleanup(
            rawTranscript = spoken,
            llmCandidate = "Done.",
            removeFillers = true,
            vocabMappings = emptyList()
        )
        assertTrue(truncated.length > 30)
    }

    @Test
    fun devanagariTransliterationProducesReadableRoman() {
        val roman = TranscriptGuards.fallbackDevanagariToRoman("नमस्ते भारत")
        assertTrue("Expected namaste/bharat transliteration, got: $roman", roman.contains("namas", ignoreCase = true))
    }

    @Test
    fun personalVocabularyAppliesWordBoundaryReplacementAndLearnsEdits() {
        val mappings = listOf(
            TermMapping("flow low low", "FlowLoLo"),
            TermMapping("krishna gupta", "Krishn Gupta")
        )
        val out = PersonalVocabularyEngine.applyMappings("try flow low low with krishna gupta today", mappings)
        assertEquals("try FlowLoLo with Krishn Gupta today", out)

        val diff = PersonalVocabularyEngine.extractSingleWordCorrection(
            "Meet Krishn at Ranka",
            "Meet Riya at Ranka"
        )
        assertEquals("Krishn" to "Riya", diff)
    }
}
