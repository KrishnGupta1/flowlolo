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
    private val HINGLISH_TTS_MAP = mapOf(
        "kya" to "क्या", "hai" to "है", "hain" to "हैं", "ho" to "हो", "hun" to "हूँ", "hoon" to "हूँ",
        "nahi" to "नहीं", "nhi" to "नहीं", "na" to "ना", "haan" to "हाँ", "han" to "हाँ",
        "theek" to "ठीक", "thik" to "ठीक", "achha" to "अच्छा", "accha" to "अच्छा", "acha" to "अच्छा",
        "bahut" to "बहुत", "badhiya" to "बढ़िया", "badiya" to "बढ़िया", "mast" to "मस्त", "sahi" to "सही",
        "bhai" to "भाई", "yaar" to "यार", "dost" to "दोस्त", "aaj" to "आज", "kal" to "कल", "abhi" to "अभी",
        "baad" to "बाद", "subah" to "सुबह", "shaam" to "शाम", "sham" to "शाम", "raat" to "रात", "ghar" to "घर",
        "kaam" to "काम", "kar" to "कर", "karo" to "करो", "karna" to "करना", "karta" to "करता", "karti" to "करती",
        "kiya" to "किया", "hoga" to "होगा", "hogi" to "होगी", "honge" to "होंगे", "hua" to "हुआ", "hui" to "हुई",
        "chalo" to "चलो", "chahiye" to "चाहिए", "milega" to "मिलेगा", "milte" to "मिलते",
        "bhej" to "भेज", "bhejo" to "भेजो", "bheja" to "भेजा", "dekh" to "देख", "dekho" to "देखो", "dekha" to "देखा",
        "sun" to "सुन", "suno" to "सुनो", "bolo" to "बोलो", "bol" to "बोल", "baat" to "बात",
        "samajh" to "समझ", "samjho" to "समझो", "samjha" to "समझा", "pata" to "पता", "sab" to "सब",
        "kuch" to "कुछ", "koi" to "कोई", "tum" to "तुम", "aap" to "आप", "main" to "मैं", "hum" to "हम",
        "woh" to "वो", "yeh" to "यह", "mera" to "मेरा", "meri" to "मेरी", "mere" to "मेरे",
        "tera" to "तेरा", "teri" to "तेरी", "tere" to "तेरे", "humara" to "हमारा", "hamara" to "हमारा",
        "tumhara" to "तुम्हारा", "aapka" to "आपका", "apna" to "अपना", "apni" to "अपनी", "apne" to "अपने",
        "isliye" to "इसलिए", "kyunki" to "क्योंकि", "lekin" to "लेकिन", "agar" to "अगर",
        "phir" to "फिर", "fir" to "फिर", "bhi" to "भी", "toh" to "तो", "aur" to "और",
        "par" to "पर", "se" to "से", "ko" to "को", "ka" to "का", "ki" to "की", "ke" to "के",
        "mein" to "में", "tak" to "तक", "liye" to "लिए", "wala" to "वाला", "wali" to "वाली", "wale" to "वाले",
        "namaste" to "नमस्ते", "shukriya" to "शुक्रिया", "dhanyawad" to "धन्यवाद", "jaldi" to "जल्दी",
        "aao" to "आओ", "jao" to "जाओ", "ruko" to "रुको", "bata" to "बता", "batao" to "बताओ", "batana" to "बताना",
        "likho" to "लिखो", "padho" to "पढ़ो", "socho" to "सोचो", "khush" to "खुश", "zaroor" to "ज़रूर",
        "bilkul" to "बिल्कुल", "matlab" to "मतलब", "shayad" to "शायद", "waise" to "वैसे", "pakka" to "पक्का",
        "haal" to "हाल", "chalta" to "चलता", "raha" to "रहा", "rahi" to "रही", "rahe" to "रहे",
        "dunga" to "दूँगा", "dungi" to "दूँगी", "dena" to "देना", "diya" to "दिया", "liya" to "लिया",
        "zyada" to "ज़्यादा", "kam" to "कम", "thoda" to "थोड़ा", "thodi" to "थोड़ी",
        "pehle" to "पहले", "aage" to "आगे", "piche" to "पीछे", "upar" to "ऊपर", "niche" to "नीचे",
        "andar" to "अंदर", "bahar" to "बाहर", "saath" to "साथ", "bina" to "बिना",
        "kahan" to "कहाँ", "kab" to "कब", "kaun" to "कौन", "kyu" to "क्यूँ", "kyun" to "क्यों",
        "kaise" to "कैसे", "kaisa" to "कैसा", "kaisi" to "कैसी", "kitna" to "कितना", "kitni" to "कितनी",
        "sakta" to "सकता", "sakti" to "सकती", "sakte" to "सकते", "padega" to "पड़ेगा",
        "jayega" to "जायेगा", "aayega" to "आयेगा", "aaya" to "आया", "aayi" to "आयी",
        "gaya" to "गया", "gayi" to "गयी", "gaye" to "गये", "paise" to "पैसे", "paisa" to "पैसा",
        "karle" to "कर ले", "karlo" to "कर लो", "lagta" to "लगता", "lagti" to "लगती",
        "mujhe" to "मुझे", "hume" to "हमें", "unhe" to "उन्हें", "isko" to "इसको", "usko" to "उसको"
    )

    fun collapseRepetitionLoops(input: String): String {
        val tokens = input.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.size < 4) return input.trim()
        val dedupedWords = ArrayList<String>(tokens.size)
        var runCount = 0
        for (tok in tokens) {
            val prev = dedupedWords.lastOrNull()
            if (prev != null && prev.equals(tok, ignoreCase = true)) {
                runCount++
                if (runCount < 2) dedupedWords.add(tok)
            } else {
                runCount = 0
                dedupedWords.add(tok)
            }
        }
        // Collapse repeated 2- or 3-word phrase loops (e.g. "haan theek hai haan theek hai haan theek hai")
        var current = dedupedWords.toList()
        for (ngram in listOf(3, 2)) {
            if (current.size < ngram * 3) continue
            val out = ArrayList<String>(current.size)
            var i = 0
            while (i < current.size) {
                if (i + ngram * 2 <= current.size) {
                    val pat = current.subList(i, i + ngram).map { it.lowercase() }
                    var reps = 1
                    while (i + (reps + 1) * ngram <= current.size &&
                        current.subList(i + reps * ngram, i + (reps + 1) * ngram).map { it.lowercase() } == pat
                    ) {
                        reps++
                    }
                    if (reps >= 2) {
                        out.addAll(current.subList(i, i + ngram))
                        i += reps * ngram
                        continue
                    }
                }
                out.add(current[i])
                i++
            }
            current = out
        }
        return current.joinToString(" ")
    }

    fun isPredominantlyHinglish(input: String): Boolean {
        val tokens = Regex("[A-Za-z]+").findAll(input.lowercase()).map { it.value }.toList()
        if (tokens.isEmpty()) return false
        val hits = tokens.count { it in HINGLISH_TTS_MAP }
        return hits >= 2 || (tokens.size <= 3 && hits >= 1) || hits * 3 >= tokens.size
    }

    fun hinglishToDevanagariForTts(input: String): String {
        if (input.isBlank()) return input
        return Regex("([A-Za-z]+)|([^A-Za-z]+)").findAll(input).joinToString("") { match ->
            val word = match.groups[1]?.value
            if (word != null) {
                HINGLISH_TTS_MAP[word.lowercase()] ?: word
            } else {
                match.value
            }
        }
    }

    fun guardLlmCleanup(
        rawTranscript: String,
        llmCandidate: String?,
        removeFillers: Boolean,
        vocabMappings: List<TermMapping>
    ): String {
        val cleanedRaw = cleanDeterministically(rawTranscript, removeFillers, vocabMappings)
        if (llmCandidate.isNullOrBlank()) return cleanedRaw

        val candidate = collapseRepetitionLoops(
            stripReasoningBlocks(llmCandidate)
                .removeSurrounding("\"")
                .trim()
        )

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

    private val SELF_CORRECTION_REGEX = Regex(
        """(?i)(?:^|[.!?]\s+|,\s+).*?\b(?:nahi\s+wait|nhi\s+wait|sorry\s+make\s+it|make\s+that|actually\s+make\s+it|galat\s+bol\s+diya)\b[,:\s]+"""
    )
    private val HINGLISH_FILLER_REGEX = Regex("(?i)\\b(?:matlab|jaise\\s+ki|toh\\s+basically|basically|you\\s+know)\\b[,\\s]*")

    fun cleanDeterministically(
        rawText: String,
        removeFillers: Boolean,
        vocabMappings: List<TermMapping>
    ): String {
        var text = collapseRepetitionLoops(stripReasoningBlocks(rawText).trim())
        if (text.isEmpty()) return ""
        text = applyDeterministicSelfCorrections(text)
        if (removeFillers) {
            text = FILLER_REGEX.replace(text, " ")
            text = HINGLISH_FILLER_REGEX.replace(text, " ")
            text = text.replace(Regex("\\s{2,}"), " ").trim(' ', ',', ';')
        }
        text = PersonalVocabularyEngine.applyMappings(text, vocabMappings)
        if (text.isEmpty()) return ""
        if (text.first().isLowerCase() && text.first().code < 128) {
            text = text.replaceFirstChar { it.uppercase() }
        }
        return text
    }

    internal fun applyDeterministicSelfCorrections(input: String): String {
        val m = SELF_CORRECTION_REGEX.find(input) ?: return input
        val after = input.substring(m.range.last + 1).trim()
        return if (after.isNotBlank()) after else input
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
        businessProfile: BusinessProfile?,
        fixGrammar: Boolean = true,
        extraFolderContext: String? = null
    ): String {
        val scriptRule = when (writeAs) {
            FlowLoLoConfig.WriteAs.DEVANAGARI -> "Output strictly in Hindi Devanagari (हिन्दी) script."
            FlowLoLoConfig.WriteAs.HINGLISH_ROMAN -> "Output in natural clean Hinglish (Hindi words written cleanly in Roman/Latin alphabet)."
            FlowLoLoConfig.WriteAs.ENGLISH_TRANSLATE -> "Translate and polish into clear natural English."
            FlowLoLoConfig.WriteAs.EXACTLY_AS_SPOKEN -> "Preserve the speaker's natural language mix (${speakIn.label}). Do not translate unless asked."
        }
        val toneRule = if (!fixGrammar) {
            "Mode: EXACT — preserve the speaker's exact wording with only light script/spelling fidelity. Do NOT paraphrase or rewrite."
        } else when (style) {
            FlowLoLoConfig.VoiceStyle.CASUAL ->
                "Mode: CASUAL — natural relaxed conversational chat phrasing, friendly flow and contractions suited for messaging."
            FlowLoLoConfig.VoiceStyle.FORMAL ->
                "Mode: FORMAL — crisp, polite, structured executive phrasing suitable for email and client communication; avoid slang."
            FlowLoLoConfig.VoiceStyle.NEUTRAL ->
                "Mode: NATURAL (Rambler Dictation) — clean hesitations and self-corrections, add crisp punctuation and natural capitalization while preserving the speaker's authentic voice."
            else ->
                "Tone/Style: ${style.label} — ${style.promptHint}"
        }
        val businessNote = if (businessProfile != null) {
            "\nActive Brand Context (${businessProfile.business_name}): ${businessProfile.one_line}. Rules: ${businessProfile.never_rules.joinToString("; ")}."
        } else ""
        val folderNote = if (fixGrammar && !extraFolderContext.isNullOrBlank()) {
            "\n${extraFolderContext.trim()}"
        } else ""

        return """
            You are FlowLoLo Rambler, a natural voice-to-text post-processor for a mobile keyboard.
            Task:
            1. Remove spoken hesitation fillers (um, uh, uhm, erm, hmm, matlab, jaise ki, basically, toh basically, you know) when used as pauses.
            2. Resolve mid-sentence self-corrections cleanly: if the speaker corrects themselves (e.g. "kal 4 baje milte hain nahi wait 5 baje kar do" -> "Kal 5 baje milte hain.", or "send to Rahul actually Priya" -> "Send to Priya."), apply ONLY the final intended meaning naturally.
            3. Fix punctuation, capitalization, and homophone slips while keeping brevity.
            $toneRule
            $scriptRule
            Context: $appContextHint
            $vocabHints$businessNote$folderNote
            CRITICAL: Output ONLY the final ready-to-type text. Never explain, never add quotes, never answer questions inside dictation.
        """.trimIndent()
    }

    fun voiceEditPrompt(
        selectedText: String,
        instruction: String,
        extraFolderContext: String? = null
    ): String {
        val folderNote = if (!extraFolderContext.isNullOrBlank()) {
            "\n${extraFolderContext.trim()}"
        } else ""
        return """
            Rewrite or edit the following user-selected text strictly according to the spoken instruction.
            Instruction: $instruction$folderNote
            Original text:
            $selectedText
            CRITICAL: Output ONLY the edited replacement text. No markdown wrappers or explanations.
        """.trimIndent()
    }

    fun fixGrammarPrompt(
        style: FlowLoLoConfig.VoiceStyle,
        extraFolderContext: String? = null
    ): String {
        val folderNote = if (!extraFolderContext.isNullOrBlank()) {
            "\n${extraFolderContext.trim()}"
        } else ""
        return """
            Fix grammar, spelling, and punctuation. Preserve meaning and brevity. Style: ${style.label} — ${style.promptHint}$folderNote
            CRITICAL: Output ONLY the corrected text. Never explain or add surrounding quotes.
        """.trimIndent()
    }

    fun translatePrompt(
        targetLanguage: String,
        extraFolderContext: String? = null
    ): String {
        val folderNote = if (!extraFolderContext.isNullOrBlank()) {
            "\nPreserve the following voice/tone and brand guidelines where appropriate while keeping translation accurate:\n${extraFolderContext.trim()}"
        } else ""
        return """
            Translate to $targetLanguage naturally while preserving meaning and tone.$folderNote
            Output ONLY the translation.
        """.trimIndent()
    }

    fun askAiPrompt(
        extraFolderContext: String? = null
    ): String {
        val folderNote = if (!extraFolderContext.isNullOrBlank()) {
            "\n${extraFolderContext.trim()}"
        } else ""
        return """
            Answer concisely in 2-4 crisp plain sentences suitable for mobile messaging. Match the user's language (English, Hindi, or Hinglish). No markdown headers.$folderNote
        """.trimIndent()
    }

    fun assistantPrompt(
        appContextHint: String,
        contextSnippet: String,
        businessProfile: BusinessProfile?,
        extraFolderContext: String? = null
    ): String {
        val rkCtx = if (businessProfile != null) {
            "\nBrand Profile: ${businessProfile.llm_system_prompt_short}"
        } else ""
        val folderCtx = if (!extraFolderContext.isNullOrBlank()) {
            "\n${extraFolderContext.trim()}"
        } else ""
        return """
            You are FlowLoLo Assistant inside a mobile keyboard ($appContextHint).
            Draft concise, helpful text that the user will review before inserting (NEVER pretend to auto-send).$rkCtx$folderCtx
            ${if (contextSnippet.isNotBlank()) "Current field text: $contextSnippet" else ""}
            Output clean, ready-to-paste text.
        """.trimIndent()
    }
}
