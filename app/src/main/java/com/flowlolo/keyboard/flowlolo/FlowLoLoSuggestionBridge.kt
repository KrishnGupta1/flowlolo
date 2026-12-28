package com.flowlolo.keyboard.flowlolo

import com.flowlolo.keyboard.latin.InputStyle
import com.flowlolo.keyboard.latin.NgramContext
import com.flowlolo.keyboard.latin.dictionary.Dictionary
import com.flowlolo.keyboard.latin.settings.SettingsValues
import com.flowlolo.keyboard.latin.suggestions.SuggestedWordInfo
import com.flowlolo.keyboard.latin.suggestions.SuggestedWords

/**
 * Android-layer adapter connecting HeliBoard's [Suggest], [LatinIME], and [InputLogic]
 * to [FlowLoLoSmartPredictor].
 */
object FlowLoLoSuggestionBridge {

    @JvmStatic
    fun buildNeutralOrStarterSuggestions(
        settings: SettingsValues,
        ngramContext: NgramContext?
    ): SuggestedWords {
        if (!settings.mSuggestionsEnabled ||
            !settings.needsToLookupSuggestions() ||
            settings.mInputAttributes.mIsPasswordField ||
            !settings.mBigramPredictionEnabled
        ) {
            return if (settings.mSuggestPunctuation) settings.mPunctuationSuggestions else SuggestedWords.emptyInstance
        }

        val prevWord = ngramContext?.getNthPrevWord(1)?.toString()?.takeIf { it.isNotBlank() }
        val isStart = ngramContext?.isBeginningOfSentenceContext ?: (prevWord == null)
        val candidates = FlowLoLoSmartPredictor.predict(
            typedWord = "",
            prevWord = prevWord,
            isBeginningOfSentence = isStart,
            maxResults = 6
        )
        if (candidates.isEmpty()) {
            return if (settings.mSuggestPunctuation) settings.mPunctuationSuggestions else SuggestedWords.emptyInstance
        }

        val wordInfos = candidates.mapTo(ArrayList(candidates.size)) { cand ->
            SuggestedWordInfo(
                cand.word,
                prevWord ?: "",
                cand.score,
                SuggestedWordInfo.KIND_PREDICTION,
                Dictionary.DICTIONARY_HARDCODED,
                SuggestedWordInfo.NOT_AN_INDEX,
                SuggestedWordInfo.NOT_A_CONFIDENCE
            )
        }

        return SuggestedWords(
            wordInfos,
            null,
            null,
            false,
            false,
            false,
            if (isStart) InputStyle.BEGINNING_OF_SENTENCE_PREDICTION else InputStyle.PREDICTION,
            SuggestedWords.NOT_A_SEQUENCE_NUMBER
        )
    }

    @JvmStatic
    fun enhanceSuggestedWords(
        baseWords: SuggestedWords,
        typedWord: String,
        ngramContext: NgramContext,
        sequenceNumber: Int
    ): SuggestedWords {
        if (!FlowLoLoSmartPredictor.isRuntimeEnabled()) return baseWords
        val prevWord = ngramContext.getNthPrevWord(1)?.toString()?.takeIf { it.isNotBlank() }
        val isStart = ngramContext.isBeginningOfSentenceContext || prevWord == null

        // Case 1: Empty typed word -> Next-word / Starter predictions
        if (typedWord.isEmpty()) {
            if (baseWords.suggestedWordInfoList.size >= 3) return baseWords
            val merged = ArrayList<SuggestedWordInfo>(SuggestedWords.MAX_SUGGESTIONS)
            val seen = HashSet<String>()

            // Native user-history predictions first if available
            for (info in baseWords.suggestedWordInfoList) {
                val key = info.word.lowercase()
                if (seen.add(key)) {
                    merged.add(info)
                }
            }

            // Fill / enrich with FlowLoLo smart bigram + starter predictions (`You | I | RK`)
            val smart = FlowLoLoSmartPredictor.predict(
                typedWord = "",
                prevWord = prevWord,
                isBeginningOfSentence = isStart,
                maxResults = 6
            )
            for (cand in smart) {
                if (merged.size >= SuggestedWords.MAX_SUGGESTIONS) break
                val key = cand.word.lowercase()
                if (seen.add(key)) {
                    merged.add(
                        SuggestedWordInfo(
                            cand.word,
                            prevWord ?: "",
                            cand.score,
                            SuggestedWordInfo.KIND_PREDICTION,
                            Dictionary.DICTIONARY_HARDCODED,
                            SuggestedWordInfo.NOT_AN_INDEX,
                            SuggestedWordInfo.NOT_A_CONFIDENCE
                        )
                    )
                }
            }

            if (merged.isEmpty()) return baseWords
            return SuggestedWords(
                merged,
                null,
                null,
                false,
                false,
                false,
                if (isStart) InputStyle.BEGINNING_OF_SENTENCE_PREDICTION else InputStyle.PREDICTION,
                sequenceNumber
            )
        }

        // Case 2: Actively typing a word -> blend Hinglish, shortcuts, personal vocabulary & multi-word phrases
        val smart = FlowLoLoSmartPredictor.predict(
            typedWord = typedWord,
            prevWord = prevWord,
            isBeginningOfSentence = isStart,
            maxResults = 8
        )
        if (smart.isEmpty()) return baseWords

        val typedInfo = baseWords.typedWordInfo ?: SuggestedWordInfo(
            typedWord,
            prevWord ?: "",
            SuggestedWordInfo.MAX_SCORE,
            SuggestedWordInfo.KIND_TYPED,
            Dictionary.DICTIONARY_USER_TYPED,
            SuggestedWordInfo.NOT_AN_INDEX,
            SuggestedWordInfo.NOT_A_CONFIDENCE
        )

        val smartHasShortcutCorrection = smart.any { it.isCorrection }
        val smartRecognizesTypedWord = !smartHasShortcutCorrection && smart.any {
            !it.isCorrection && it.word.equals(typedWord, ignoreCase = true) && it.score >= 1500
        }

        // Native results excluding index 0 (typedWordInfo)
        val nativeAlternatives = baseWords.suggestedWordInfoList
            .drop(if (baseWords.size > 0 && baseWords.getInfo(0).kind == SuggestedWordInfo.KIND_TYPED) 1 else 0)
            .filterNot { info ->
                // Avoid overriding valid Hinglish/personal words with bogus English autocorrection
                smartRecognizesTypedWord && !baseWords.typedWordValid && info.word.lowercase() != typedWord.lowercase()
            }

        val combined = ArrayList<SuggestedWordInfo>(SuggestedWords.MAX_SUGGESTIONS)
        val seen = HashSet<String>()
        combined.add(typedInfo) // Index 0 = typed word (omitted visually when TYPING mode)

        fun smartToInfo(cand: SmartPredictionCandidate, kind: Int = SuggestedWordInfo.KIND_COMPLETION): SuggestedWordInfo =
            SuggestedWordInfo(
                cand.word,
                prevWord ?: "",
                cand.score,
                kind,
                Dictionary.DICTIONARY_HARDCODED,
                SuggestedWordInfo.NOT_AN_INDEX,
                SuggestedWordInfo.NOT_A_CONFIDENCE
            )

        fun addAlternative(info: SuggestedWordInfo) {
            if (combined.size >= SuggestedWords.MAX_SUGGESTIONS) return
            val key = info.word.lowercase()
            if (key == typedWord.lowercase() && !info.word.contains(' ')) return
            if (seen.add(key)) {
                combined.add(info)
            }
        }

        val preferSmartFirst = smartHasShortcutCorrection ||
            (smartRecognizesTypedWord && !baseWords.typedWordValid) ||
            FlowLoLoSmartPredictor.hasCuratedPrefix(typedWord)

        if (!preferSmartFirst && baseWords.size >= 4) {
            return baseWords
        }

        val effectiveTypedValid = baseWords.typedWordValid || smartRecognizesTypedWord
        var effectiveWillAutoCorrect = baseWords.willAutoCorrect && !smartRecognizesTypedWord

        if (preferSmartFirst) {
            if (!smartHasShortcutCorrection && (effectiveTypedValid || !effectiveWillAutoCorrect)) {
                // Center slot = exact valid typed word (`Hi`, `kya`, `RK`)
                seen.add(typedWord.lowercase())
                combined.add(
                    SuggestedWordInfo(
                        typedWord,
                        prevWord ?: "",
                        1800,
                        SuggestedWordInfo.KIND_COMPLETION,
                        Dictionary.DICTIONARY_HARDCODED,
                        SuggestedWordInfo.NOT_AN_INDEX,
                        SuggestedWordInfo.NOT_A_CONFIDENCE
                    )
                )
            }
            for ((idx, cand) in smart.withIndex()) {
                val kind = if (idx == 0 && cand.isCorrection) {
                    SuggestedWordInfo.KIND_CORRECTION
                } else {
                    SuggestedWordInfo.KIND_COMPLETION
                }
                if (combined.size == 1 && smartHasShortcutCorrection) {
                    if (seen.add(cand.word.lowercase())) combined.add(smartToInfo(cand, kind))
                } else {
                    addAlternative(smartToInfo(cand, kind))
                }
            }
            for (info in nativeAlternatives) {
                addAlternative(info)
            }
            if (smartHasShortcutCorrection && combined.size > 1 && !baseWords.typedWordValid) {
                effectiveWillAutoCorrect = false
            }
        } else {
            for (info in nativeAlternatives) {
                if (combined.size == 1) {
                    seen.add(info.word.lowercase())
                    combined.add(info)
                } else {
                    addAlternative(info)
                }
            }
            for (cand in smart) {
                addAlternative(smartToInfo(cand))
            }
        }

        // Guarantee 3 visible strip items (index 1, 2, 3) when typing short prefixes
        if (combined.size in 2..3) {
            for (cand in smart) {
                if (combined.size >= 4) break
                addAlternative(smartToInfo(cand))
            }
        }

        return SuggestedWords(
            combined,
            baseWords.rawSuggestions,
            typedInfo,
            effectiveTypedValid,
            effectiveWillAutoCorrect,
            baseWords.isObsoleteSuggestions,
            baseWords.inputStyle,
            sequenceNumber
        )
    }
}
