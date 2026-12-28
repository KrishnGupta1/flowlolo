package com.flowlolo.keyboard.flowlolo

import android.os.Build

/**
 * Pure JVM-testable guardrails & deterministic cleanup (NoType + Indic Hinglish reliability):
 * - Strips `<think>...</think>` reasoning blocks
 * - Rejects Whisper empty-clip hallucinations / subtitle credits
 * - Protects against empty LLM outputs, prompt echo, or executed instructions instead of edited text
 * - Deterministic Devanagari -> Hinglish Roman transliterator (plus Android ICU on API 29+)
 */
object TranscriptGuards {

    private val THINK_BLOCK_REGEX = Regex("(?is)<think>.*?</think>\\s*")
    private val FILLER_REGEX = Regex("(?i)\\b(?:uh+|um+|uhm+|umm+|erm+|ah+|hmm+)\\b[,\\s]*")

    private val SUBTITLE_HALLUCINATIONS = setOf(
        "thank you for watching",
        "thanks for watching",
        "thank you for listening",
        "thanks for listening",
        "please subscribe",
        "like and subscribe",
        "subtitles by",
        "captions by",
        "amara.org",
        "mbc",
        "you",
        "...",
        "bye."
    )

    private val ECHO_REFUSAL_MARKERS = listOf(
        "output only the",
        "preserve meaning",
        "system prompt",
        "as an ai",
        "i cannot fulfill",
        "here is the cleaned",
        "here's the cleaned",
        "cleaned text:"
    )

    fun stripReasoningBlocks(text: String): String =
        THINK_BLOCK_REGEX.replace(text, "").trim()

    fun isLikelyWhisperHallucination(transcript: String): Boolean {
        val norm = transcript.trim().lowercase().trimEnd('.', '!', '?')
        if (norm.isBlank()) return true
        if (norm in SUBTITLE_HALLUCINATIONS) return true
        if (norm.startsWith("subtitles by ") || norm.startsWith("captions by ")) return true
        if (norm.contains("amara.org")) return true
        if (norm == "[blank_audio]" || norm == "(music)" || norm == "[silence]") return true
        return false
    }

    /**
     * Validates LLM output against the raw speech input (`distrustEmpty`, `echoesPrompt`, `executedInstruction`).
     * Never throws away user speech when an LLM glitches.
     */
    fun guardLlmCleanup(
        rawTranscript: String,
        llmCandidate: String?,
        removeFillers: Boolean,
        vocabMappings: List<TermMapping>
    ): String {
        val cleanedRaw = cleanDeterministically(rawTranscript, removeFillers, vocabMappings)
        if (llmCandidate.isNullOrBlank()) return cleanedRaw

        val candidate = stripReasoningBlocks(llmCandidate)
            .removeSurrounding("\"")
            .trim()

        if (candidate.isBlank()) return cleanedRaw

        val lowerCand = candidate.lowercase()
        // Reject prompt echo or conversational meta-wrappers if short raw was spoken
        if (ECHO_REFUSAL_MARKERS.any { lowerCand.startsWith(it) || lowerCand.contains("system prompt") }) {
            return cleanedRaw
        }

        // Distrust drastic shrinkage (hallucinated truncation or single-word refusal)
        val rawWords = cleanedRaw.split(Regex("\\s+")).filter { it.isNotBlank() }
        val candWords = candidate.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (rawWords.size >= 6 && candWords.size < (rawWords.size / 3)) {
            return cleanedRaw
        }

        return PersonalVocabularyEngine.applyMappings(candidate, vocabMappings)
    }

    fun cleanDeterministically(
        rawText: String,
        removeFillers: Boolean,
        vocabMappings: List<TermMapping>
    ): String {
        var text = stripReasoningBlocks(rawText).trim()
        if (text.isEmpty()) return ""
        if (removeFillers) {
            text = FILLER_REGEX.replace(text, " ").replace(Regex("\\s{2,}"), " ").trim()
        }
        text = PersonalVocabularyEngine.applyMappings(text, vocabMappings)
        if (text.isEmpty()) return ""
        if (text.first().isLowerCase() && text.first().code < 128) {
            text = text.replaceFirstChar { it.uppercase() }
        }
        return text
    }

    /**
     * Converts Devanagari Hindi characters into readable Hinglish (Roman script)
     * deterministically on ALL Android APIs + JVM unit tests (with ICU assist on Android 10+).
     */
    fun devanagariToRoman(input: String): String {
        if (input.none { it in '\u0900'..'\u097F' }) return input
        val icuResult = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                android.icu.text.Transliterator.getInstance("Devanagari-Latin; Latin-ASCII")
                    .transliterate(input)
            } else null
        } catch (_: Throwable) {
            null
        }
        if (!icuResult.isNullOrBlank()) {
            return icuResult.replace(Regex("\\s{2,}"), " ").trim()
        }
        return fallbackDevanagariToRoman(input)
    }

    internal fun fallbackDevanagariToRoman(input: String): String {
        val vowels = mapOf(
            'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee", 'उ' to "u", 'ऊ' to "oo",
            'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au", 'ऋ' to "ri"
        )
        val matras = mapOf(
            'ा' to "aa", 'ि' to "i", 'ी' to "ee", 'ु' to "u", 'ू' to "oo",
            'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au", 'ृ' to "ri",
            'ं' to "n", 'ँ' to "n", 'ः' to "h", '्' to ""
        )
        val consonants = mapOf(
            'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
            'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "ny",
            'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
            'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
            'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
            'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v",
            'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h",
            '\u0958' to "q", '\u0959' to "kh", '\u095A' to "gh", '\u095B' to "z",
            '\u095C' to "r", '\u095D' to "rh", '\u095E' to "f"
        )
        val digits = mapOf(
            '०' to '0', '१' to '1', '२' to '2', '३' to '3', '४' to '4',
            '५' to '5', '६' to '6', '७' to '7', '८' to '8', '९' to '9'
        )

        val sb = StringBuilder(input.length * 2)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            val next = input.getOrNull(i + 1)
            when {
                ch == '\u093C' -> {} // skip combining nukta
                ch == '।' -> sb.append('.')
                ch in digits -> sb.append(digits[ch])
                ch in vowels -> sb.append(vowels[ch])
                ch in matras -> sb.append(matras[ch])
                ch in consonants -> {
                    sb.append(consonants[ch])
                    val nextIsMatraOrVirama = next != null && (next in matras || next == '्' || next == '\u093C')
                    val atWordEnd = next == null || next.isWhitespace() || next == '।' || !next.isLetter()
                    if (!nextIsMatraOrVirama && !atWordEnd) {
                        sb.append('a')
                    }
                }
                else -> sb.append(ch)
            }
            i++
        }
        return sb.toString()
    }
}

/**
 * Clean NoType + FlowLoLo + RK Influventa Media system prompts.
 */
object PromptCatalog {

    fun cleanupSystemPrompt(
        style: FlowLoLoConfig.VoiceStyle,
        writeAs: FlowLoLoConfig.WriteAs,
        speakIn: FlowLoLoConfig.SpeakIn,
        appContextHint: String,
        vocabHints: String,
        businessProfile: BusinessProfile?
    ): String {
        val scriptRule = when (writeAs) {
            FlowLoLoConfig.WriteAs.DEVANAGARI -> "Output strictly in Hindi Devanagari (हिन्दी) script."
            FlowLoLoConfig.WriteAs.HINGLISH_ROMAN -> "Output in natural clean Hinglish (Hindi words written cleanly in Roman/Latin alphabet)."
            FlowLoLoConfig.WriteAs.ENGLISH_TRANSLATE -> "Translate and polish into clear natural English."
            FlowLoLoConfig.WriteAs.EXACTLY_AS_SPOKEN -> "Preserve the speaker's natural language mix (${speakIn.label}). Do not translate unless asked."
        }
        val businessNote = if (businessProfile != null) {
            "\nActive Brand Context (${businessProfile.business_name}): ${businessProfile.one_line}. Rules: ${businessProfile.never_rules.joinToString("; ")}."
        } else ""

        return """
            You are a pure speech-cleanup post-processor for a mobile keyboard.
            Task: fix punctuation, capitalization, speech fillers (um/uh/matlab), and obvious homophone errors while keeping the user's exact meaning and brevity.
            Tone/Style: ${style.label} — ${style.promptHint}
            $scriptRule
            Context: $appContextHint
            $vocabHints$businessNote
            CRITICAL: Output ONLY the final ready-to-type text. Never explain, never add quotes, never answer questions inside dictation.
        """.trimIndent()
    }

    fun voiceEditPrompt(selectedText: String, instruction: String): String = """
        Rewrite or edit the following user-selected text strictly according to the spoken instruction.
        Instruction: $instruction
        Original text:
        $selectedText
        CRITICAL: Output ONLY the edited replacement text. No markdown wrappers or explanations.
    """.trimIndent()

    fun assistantPrompt(
        appContextHint: String,
        contextSnippet: String,
        businessProfile: BusinessProfile?
    ): String {
        val rkCtx = if (businessProfile != null) {
            "\nBrand Profile: ${businessProfile.llm_system_prompt_short}"
        } else ""
        return """
            You are FlowLoLo Assistant inside a mobile keyboard ($appContextHint).
            Draft concise, helpful text that the user will review before inserting (NEVER pretend to auto-send).$rkCtx
            ${if (contextSnippet.isNotBlank()) "Current field text: $contextSnippet" else ""}
            Output clean, ready-to-paste text.
        """.trimIndent()
    }
}
