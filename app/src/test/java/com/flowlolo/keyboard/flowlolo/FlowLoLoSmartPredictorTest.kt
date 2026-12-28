package com.flowlolo.keyboard.flowlolo

import android.content.Context
import android.view.inputmethod.EditorInfo
import androidx.test.core.app.ApplicationProvider
import com.flowlolo.keyboard.latin.InputAttributes
import com.flowlolo.keyboard.latin.InputStyle
import com.flowlolo.keyboard.latin.NgramContext
import com.flowlolo.keyboard.latin.suggestions.SuggestedWords
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FlowLoLoSmartPredictorTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        FlowLoLoSmartPredictor.resetForTest()
        context = ApplicationProvider.getApplicationContext()
        FlowLoLoSmartPredictor.enableForTest(true)
    }

    @After
    fun tearDown() {
        FlowLoLoSmartPredictor.resetForTest()
    }

    @Test
    fun starterPredictionsIncludeSwiftKeyStyleStartersAndPersonalToken() {
        FlowLoLoSmartPredictor.syncPersonalVocabulary(PersonalVocabularyData())
        val starters = FlowLoLoSmartPredictor.predict(
            typedWord = "",
            prevWord = null,
            isBeginningOfSentence = true,
            maxResults = 5
        ).map { it.word }

        // Index 0 = Center ("I"), Index 1 = Left ("You"), Index 2 = Right (personal "RK" or "FlowLoLo")
        assertTrue(starters.size >= 3)
        assertEquals("I", starters[0])
        assertEquals("You", starters[1])
        assertTrue("RK" in starters.take(4) || "FlowLoLo" in starters.take(4))
    }

    @Test
    fun typingHiProducesHowAndHowToPhraseCompletions() {
        val candidates = FlowLoLoSmartPredictor.predict(
            typedWord = "Hi",
            prevWord = null,
            isBeginningOfSentence = true,
            maxResults = 6
        ).map { it.word }

        assertTrue(candidates.any { it == "How" })
        assertTrue(candidates.any { it == "How to" })

        val bridged = FlowLoLoSuggestionBridge.enhanceSuggestedWords(
            baseWords = SuggestedWords.emptyInstance,
            typedWord = "Hi",
            ngramContext = NgramContext.BEGINNING_OF_SENTENCE,
            sequenceNumber = 1
        )
        // [0=typed("Hi"), 1=Center("Hi"), 2=Left("How"), 3=Right("How to")]
        assertTrue(bridged.size >= 4)
        assertEquals("Hi", bridged.getWord(1))
        assertEquals("How", bridged.getWord(2))
        assertEquals("How to", bridged.getWord(3))
        assertTrue(bridged.typedWordValid)
    }

    @Test
    fun hinglishWordsAndShortcutCorrectionsWorkWithoutFalseAutocorrect() {
        val kyaWords = FlowLoLoSmartPredictor.predict("kya", prevWord = null).map { it.word }
        assertTrue(kyaWords.contains("kya"))
        assertTrue(kyaWords.any { it.contains("haal", ignoreCase = true) })

        val kaisePrefix = FlowLoLoSmartPredictor.predict("kais", prevWord = null).map { it.word }
        assertTrue(kaisePrefix.any { it.equals("kaise", ignoreCase = true) })

        val shortcut = FlowLoLoSmartPredictor.predict("kese", prevWord = null)
        assertEquals("kaise", shortcut.first().word.lowercase())
        assertTrue(shortcut.first().isCorrection)

        val bridgedKya = FlowLoLoSuggestionBridge.enhanceSuggestedWords(
            baseWords = SuggestedWords.emptyInstance,
            typedWord = "kya",
            ngramContext = NgramContext.EMPTY_PREV_WORDS_INFO,
            sequenceNumber = 2
        )
        assertFalse(bridgedKya.willAutoCorrect)
        assertTrue(bridgedKya.typedWordValid)
        assertEquals("kya", bridgedKya.getWord(1))
    }

    @Test
    fun nextWordBigramsWorkInBothEnglishAndHinglish() {
        val afterHow = FlowLoLoSmartPredictor.predict("", prevWord = "How").map { it.word }
        assertTrue(afterHow.contains("are"))
        assertTrue(afterHow.contains("to"))

        val afterAaj = FlowLoLoSmartPredictor.predict("", prevWord = "aaj").map { it.word }
        assertTrue(afterAaj.contains("sham"))
        assertTrue(afterAaj.contains("kal"))
    }

    @Test
    fun personalLearningAdaptsAndRespectsIncognito() {
        FlowLoLoSmartPredictor.learnSentence("Zylox launching tomorrow morning", isIncognito = false)
        val afterZylox = FlowLoLoSmartPredictor.predict("", prevWord = "Zylox").map { it.word }
        assertTrue(afterZylox.any { it.equals("launching", ignoreCase = true) })

        FlowLoLoSmartPredictor.learnSentence("SecretOtp9988 confirmed", isIncognito = true)
        val secretCheck = FlowLoLoSmartPredictor.predict("Secret", prevWord = null).map { it.word }
        assertFalse(secretCheck.any { it.contains("SecretOtp", ignoreCase = true) })
    }

    @Test
    fun bridgeEnrichesEmptyStartersOnNonPasswordFieldsOnly() {
        val emptyStarters = FlowLoLoSuggestionBridge.enhanceSuggestedWords(
            baseWords = SuggestedWords.emptyInstance,
            typedWord = "",
            ngramContext = NgramContext.BEGINNING_OF_SENTENCE,
            sequenceNumber = 3
        )
        assertEquals(InputStyle.BEGINNING_OF_SENTENCE_PREDICTION, emptyStarters.inputStyle)
        assertTrue(emptyStarters.size >= 3)
        assertEquals("I", emptyStarters.getWord(0))
        assertEquals("You", emptyStarters.getWord(1))

        val normalEditor = EditorInfo().apply {
            inputType = EditorInfo.TYPE_CLASS_TEXT or EditorInfo.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
        }
        val pwdEditor = EditorInfo().apply {
            inputType = EditorInfo.TYPE_CLASS_TEXT or EditorInfo.TYPE_TEXT_VARIATION_PASSWORD
        }
        val numEditor = EditorInfo().apply {
            inputType = EditorInfo.TYPE_CLASS_NUMBER
        }
        val numPinEditor = EditorInfo().apply {
            inputType = EditorInfo.TYPE_CLASS_NUMBER or EditorInfo.TYPE_NUMBER_VARIATION_PASSWORD
        }
        assertFalse(InputAttributes(normalEditor, false, context.packageName).mIsPasswordField)
        assertTrue(InputAttributes(pwdEditor, false, context.packageName).mIsPasswordField)
        assertFalse(EditorClassifier.fromEditorInfo(normalEditor, false).isPasswordOrRestricted)
        assertTrue(EditorClassifier.fromEditorInfo(pwdEditor, false).isPasswordOrRestricted)
        assertFalse(EditorClassifier.fromEditorInfo(numEditor, false).noMicAllowed)
        assertTrue(EditorClassifier.fromEditorInfo(numPinEditor, false).noMicAllowed)
        assertTrue(EditorClassifier.fromEditorInfo(numPinEditor, false).isPasswordOrRestricted)

        val runtime = FlowLoLoEngineRuntime.getInstance(context)
        assertEquals(
            FlowLoLoConfig.LlmProvider.OFFLINE_PASSTHROUGH,
            runtime.resolveEffectiveLlmProvider(FlowLoLoSettings(offlineOnly = true))
        )
        assertEquals(
            FlowLoLoConfig.TtsProvider.MUTE,
            runtime.resolveEffectiveTtsProvider(FlowLoLoSettings(ttsProvider = FlowLoLoConfig.TtsProvider.MUTE))
        )
    }
}
