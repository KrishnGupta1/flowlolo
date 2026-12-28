package com.flowlolo.keyboard.flowlolo

import android.content.Context
import androidx.core.os.UserManagerCompat
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

/**
 * Result candidate returned by [FlowLoLoSmartPredictor] before conversion to HeliBoard's [SuggestedWordInfo].
 */
data class SmartPredictionCandidate(
    val word: String,
    val score: Int,
    val isCompletion: Boolean = false,
    val isNextWordPrediction: Boolean = false,
    val isCorrection: Boolean = false
)

@Serializable
internal data class LearnedNgramSnapshot(
    val wordFreq: Map<String, Int> = emptyMap(),
    val bigrams: Map<String, Map<String, Int>> = emptyMap(),
    val starters: List<String> = emptyList(),
    val displayCase: Map<String, String> = emptyMap()
)

/**
 * Lightweight, zero-latency bilingual (English + Hinglish Roman Hindi) & personal prediction engine.
 *
 * Bridges the gaps in HeliBoard's stock `main_en-US.dict`:
 * - Always provides smart starter chips at empty cursor / beginning-of-sentence (`You`, `I`, `RK`, `Hi`, ...)
 * - Predicts everyday Hinglish (Roman Hindi) words (`kya`, `hai`, `kaise`, `haan`, `nahi`, `theek`, `acha`, `bhai`, `aaj`, ...)
 * - Predicts common multi-word conversational phrases (`How to`, `How are you`, `Good morning`, `Thank you`, `Kaise ho`, ...)
 * - Learns user's own typed words, dictated phrases, and personal boost vocabulary (`PersonalVocabularyStore`)
 * - Pure Kotlin for JVM unit testing, with optional persistent snapshot in app storage
 */
object FlowLoLoSmartPredictor {

    private const val MAX_LEARNED_WORDS = 450
    private const val MAX_BIGRAM_PARENTS = 350
    private const val MAX_BIGRAM_CHILDREN = 16
    private const val PREF_FILE_NAME = "flowlolo_ngrams.json"

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var runtimeEnabled = false

    @Volatile
    private var loadedFromDisk = false

    @Volatile
    private var personalBoostWords: List<String> = emptyList()

    private val learnedWordFreq = ConcurrentHashMap<String, Int>()
    private val learnedBigrams = ConcurrentHashMap<String, ConcurrentHashMap<String, Int>>()
    private val learnedDisplayCase = ConcurrentHashMap<String, String>()
    private val recentStarters = ArrayList<String>()

    @Volatile
    private var dirtyCount = 0

    // Proper-case tokens whose casing should be preserved
    private val properNouns: Map<String, String> = mapOf(
        "i" to "I",
        "i'm" to "I'm",
        "i'll" to "I'll",
        "i've" to "I've",
        "rk" to "RK",
        "flowlolo" to "FlowLoLo",
        "gemini" to "Gemini",
        "groq" to "Groq",
        "openrouter" to "OpenRouter",
        "android" to "Android",
        "whatsapp" to "WhatsApp",
        "youtube" to "YouTube",
        "gmail" to "Gmail",
        "india" to "India",
        "monday" to "Monday",
        "tuesday" to "Tuesday",
        "wednesday" to "Wednesday",
        "thursday" to "Thursday",
        "friday" to "Friday",
        "saturday" to "Saturday",
        "sunday" to "Sunday"
    )

    // Curated core starter suggestions when editor is empty or at start of sentence
    private val coreStarters: List<String> = listOf(
        "You", "I", "Hi", "Hello", "Hey", "Thanks", "Yes", "Ok", "Please",
        "How", "What", "Good", "Kya", "Kaise", "Haan", "Aaj", "Bhai", "Theek"
    )

    // High-frequency English + Hinglish vocabulary with base weights
    private val coreLexicon: Map<String, Int> = buildMap {
        fun addAll(weight: Int, vararg words: String) {
            words.forEachIndexed { idx, w ->
                val lower = w.lowercase(Locale.ROOT)
                put(lower, maxOf(get(lower) ?: 0, weight - idx))
            }
        }
        // Top English conversational / work words
        addAll(
            950,
            "i", "you", "hi", "hello", "hey", "how", "what", "the", "is", "are", "this", "that",
            "we", "they", "it", "for", "and", "to", "in", "on", "of", "with", "my", "your",
            "yes", "no", "ok", "okay", "thanks", "thank", "please", "sorry", "sure", "good",
            "great", "nice", "fine", "done", "wait", "now", "today", "tomorrow", "soon", "later",
            "here", "there", "can", "could", "will", "would", "should", "have", "has", "had",
            "need", "want", "know", "think", "like", "love", "make", "work", "time", "help",
            "check", "send", "sent", "share", "call", "text", "message", "reply", "update",
            "meeting", "project", "client", "team", "group", "video", "photo", "link", "app",
            "keyboard", "voice", "morning", "afternoon", "evening", "night", "happy", "birthday",
            "congratulations", "welcome", "about", "because", "before", "after", "when", "where",
            "why", "who", "which", "much", "many", "more", "most", "some", "all", "everything",
            "anything", "nothing", "something", "always", "never", "maybe", "really", "actually",
            "already", "still", "again", "right", "left", "next", "last", "first", "best",
            "better", "important", "ready", "free", "available", "looking", "forward", "trying",
            "working", "going", "coming", "getting", "taking", "making", "doing", "saying",
            "telling", "asking", "waiting", "building", "fixing", "testing", "running",
            "flowlolo", "rk", "gemini", "groq", "android", "whatsapp", "youtube", "gmail"
        )
        // Top everyday Hinglish (Roman Hindi) words used daily in Indian chats
        addAll(
            935,
            "kya", "hai", "hain", "ho", "hun", "hoon", "kaise", "kaisa", "kaisi", "haan", "han",
            "nahi", "nhi", "na", "theek", "thik", "acha", "achha", "accha", "bahut", "badiya",
            "badhiya", "mast", "sahi", "bhai", "yaar", "dost", "sir", "aaj", "kal", "abhi",
            "baad", "subah", "sham", "raat", "ghar", "kaam", "kar", "karo", "karna", "karta",
            "karti", "kiya", "hoga", "hogi", "honge", "hua", "hui", "chalo", "chahiye", "milega",
            "milte", "bhej", "bhejo", "bheja", "dekh", "dekho", "dekha", "sun", "suno", "bolo",
            "bol", "baat", "samajh", "samjha", "pata", "sab", "kuch", "koi", "tum", "aap",
            "main", "hum", "woh", "yeh", "mera", "meri", "mere", "tera", "teri", "tere",
            "apna", "apni", "apne", "isliye", "kyunki", "lekin", "agar", "phir", "fir", "bhi",
            "toh", "aur", "par", "se", "ko", "ka", "ki", "ke", "mein", "me", "pe", "tak",
            "liye", "wala", "wali", "wale", "namaste", "shukriya", "dhanyawad", "jaldi",
            "aao", "jao", "ruko", "batao", "batana", "bataya", "likho", "padho", "socho",
            "khush", "zaroor", "bilkul", "matlab", "shayad", "waise", "pakka", "haal",
            "chalta", "raha", "rahi", "rahe", "dunga", "dungi", "dena", "diya", "liya", "lo",
            "do", "mat", "zyada", "kam", "thoda", "thodi", "pehla", "pehle", "aage", "piche",
            "uper", "niche", "andar", "bahar", "saath", "bina", "kahan", "kab", "kaun", "kyu",
            "kyun", "kitna", "kitni", "kitne", "kisko", "jaisa", "jaise", "waisa", "waise",
            "lag", "laga", "lagi", "lage", "sakto", "sakta", "sakti", "sakte", "padega",
            "jayega", "aayega", "aaya", "aayi", "gaya", "gayi", "gaye", "paise", "paisa",
            "phone", "number", "office", "meeting", "video", "photo", "bata", "karle", "karlo"
        )
    }

    // Conversational Hinglish/SMS shortcuts & common typos -> canonical expansion/correction
    private val shortcutCorrections: Map<String, List<String>> = mapOf(
        "gm" to listOf("Good morning", "Good"),
        "gn" to listOf("Good night", "Good"),
        "ga" to listOf("Good afternoon"),
        "ge" to listOf("Good evening"),
        "ty" to listOf("Thank you", "Thanks"),
        "thx" to listOf("Thanks", "Thank you"),
        "tx" to listOf("Thanks"),
        "plz" to listOf("Please", "please"),
        "pls" to listOf("Please", "please"),
        "tmrw" to listOf("Tomorrow", "tomorrow"),
        "msg" to listOf("Message", "message"),
        "bday" to listOf("Birthday", "Happy birthday"),
        "hw" to listOf("How", "How to"),
        "wht" to listOf("What", "What is"),
        "wt" to listOf("What", "Wait"),
        "u" to listOf("you", "You"),
        "r" to listOf("are", "RK"),
        "ur" to listOf("your", "Your"),
        "hv" to listOf("have", "Have"),
        "cn" to listOf("can", "Can"),
        "kese" to listOf("kaise", "Kaise ho"),
        "kesa" to listOf("kaisa", "kaise"),
        "kesi" to listOf("kaisi", "kaise"),
        "thik" to listOf("theek", "Theek hai"),
        "nhi" to listOf("nahi", "Nahi hai"),
        "hn" to listOf("haan", "Haan ji"),
        "ky" to listOf("kya", "Kya haal"),
        "kyu" to listOf("kyun", "kya"),
        "bht" to listOf("bahut", "Bahut badiya"),
        "bdiya" to listOf("badhiya", "badiya"),
        "accha" to listOf("acha", "Acha theek hai"),
        "achha" to listOf("acha", "Acha hai"),
        "jldi" to listOf("jaldi", "Jaldi aao"),
        "btao" to listOf("batao", "Batao kya"),
        "kr" to listOf("kar", "karo"),
        "kro" to listOf("karo", "Karo jaldi"),
        "krna" to listOf("karna", "Karna hai"),
        "rk" to listOf("RK", "RK Influventa", "RK Influventa Media")
    )

    // Related contextual/phrase completions when typing short high-frequency prefixes
    private val relatedPrefixSuggestions: Map<String, List<String>> = mapOf(
        "hi" to listOf("How", "How to", "Hello", "Hey"),
        "he" to listOf("Hello", "Hey", "Here", "Help"),
        "ho" to listOf("How", "How to", "How are you", "Hope"),
        "how" to listOf("How to", "How are you", "How much"),
        "ha" to listOf("Have", "Haan", "Happy", "Hai"),
        "go" to listOf("Good", "Good morning", "Going", "Good night"),
        "good" to listOf("Good morning", "Good night", "Good evening"),
        "th" to listOf("Thanks", "Thank you", "Theek", "That", "This"),
        "tha" to listOf("Thanks", "Thank you", "That"),
        "thank" to listOf("Thank you", "Thanks", "Thanks a lot"),
        "pl" to listOf("Please", "Please check", "Please send"),
        "ple" to listOf("Please", "Please check", "Please send"),
        "se" to listOf("See you", "Send", "See"),
        "see" to listOf("See you", "See you soon"),
        "le" to listOf("Let me", "Let us", "Let"),
        "let" to listOf("Let me", "Let me know", "Let us"),
        "ok" to listOf("Okay", "Ok", "Ok bhai"),
        "ye" to listOf("Yes", "Yeh", "Yesterday"),
        "wh" to listOf("What", "When", "Where", "Why"),
        "ka" to listOf("Kaise", "Kaise ho", "Kal", "Kaam", "Karo"),
        "kai" to listOf("Kaise", "Kaise ho", "Kaise hain"),
        "ky" to listOf("Kya", "Kya haal", "Kya hua", "Kyun"),
        "kya" to listOf("Kya haal", "Kya hua", "Kya kar"),
        "aa" to listOf("Aaj", "Aaj sham", "Aap", "Aao"),
        "aaj" to listOf("Aaj sham", "Aaj kal", "Aaj subah"),
        "bh" to listOf("Bhai", "Bhejo", "Bhi"),
        "bha" to listOf("Bhai", "Bhai kya", "Bhai kaise"),
        "bhe" to listOf("Bhejo", "Bhej do", "Bheja"),
        "the" to listOf("Theek", "Theek hai", "There", "They"),
        "thee" to listOf("Theek", "Theek hai", "Theek hoon"),
        "na" to listOf("Nahi", "Nahi hai", "Namaste"),
        "nah" to listOf("Nahi", "Nahi hai", "Nahi hua"),
        "ac" to listOf("Acha", "Acha hai", "Actually"),
        "ma" to listOf("Main", "Make", "Mast", "Matlab"),
        "me" to listOf("Me", "Message", "Meeting", "Mera"),
        "rk" to listOf("RK", "RK Influventa", "RK Influventa Media"),
        "fl" to listOf("FlowLoLo", "Flow")
    )

    // Bigram transition table (previous lower-cased word -> ordered next word candidates)
    private val coreBigrams: Map<String, List<String>> = mapOf(
        "i" to listOf("am", "will", "have", "think", "need", "can", "love", "know"),
        "i'm" to listOf("good", "fine", "working", "here", "ready", "coming"),
        "you" to listOf("are", "can", "have", "know", "need", "want", "will"),
        "we" to listOf("are", "will", "can", "have", "need", "should"),
        "they" to listOf("are", "will", "have", "can", "said"),
        "it" to listOf("is", "was", "will", "looks", "works"),
        "it's" to listOf("good", "fine", "ready", "working", "done"),
        "this" to listOf("is", "will", "one", "time", "week"),
        "that" to listOf("is", "was", "will", "sounds", "works"),
        "how" to listOf("are", "to", "much", "was", "many", "is", "about"),
        "what" to listOf("is", "are", "do", "happened", "time", "about"),
        "where" to listOf("are", "is", "did", "can", "to"),
        "when" to listOf("are", "will", "did", "you", "is"),
        "why" to listOf("are", "is", "did", "not", "do"),
        "who" to listOf("is", "are", "was", "will"),
        "are" to listOf("you", "we", "they", "going", "free"),
        "is" to listOf("it", "this", "that", "there", "not", "good"),
        "can" to listOf("you", "i", "we", "we", "check", "send"),
        "could" to listOf("you", "we", "be", "check"),
        "would" to listOf("you", "be", "like", "have"),
        "will" to listOf("be", "send", "check", "do", "call", "share"),
        "thank" to listOf("you", "you so much", "god"),
        "thanks" to listOf("a lot", "for", "bhai", "bro", "so much"),
        "good" to listOf("morning", "night", "evening", "afternoon", "job", "luck"),
        "happy" to listOf("birthday", "to", "new", "day"),
        "see" to listOf("you", "soon", "the", "tomorrow"),
        "let" to listOf("me", "us", "him", "them"),
        "me" to listOf("know", "send", "check", "call", "the"),
        "please" to listOf("check", "send", "share", "let", "help", "call"),
        "hi" to listOf("how", "bhai", "there", "everyone", "team"),
        "hello" to listOf("everyone", "how", "bhai", "sir", "friends"),
        "hey" to listOf("how", "there", "bhai", "what's", "everyone"),
        "check" to listOf("this", "the", "it", "now", "out"),
        "send" to listOf("me", "it", "the", "this", "kar"),
        "call" to listOf("me", "kar", "karo", "you", "now"),
        "looking" to listOf("forward", "good", "for", "great"),
        "rk" to listOf("Influventa", "Media", "team", "bhai"),
        // Hinglish natural next-word transitions
        "kya" to listOf("haal", "kar", "hua", "baat", "hai", "chahiye", "lagta"),
        "haal" to listOf("hai", "chal", "bhai"),
        "kaise" to listOf("ho", "hain", "hai", "kare", "lag", "batao"),
        "ho" to listOf("bhai", "gaya", "gayi", "sakta", "aap", "tum"),
        "theek" to listOf("hai", "hoon", "hun", "se", "tha", "ho"),
        "thik" to listOf("hai", "hoon", "hun", "se"),
        "acha" to listOf("hai", "lag", "theek", "bhai", "ji"),
        "accha" to listOf("hai", "lag", "theek", "bhai"),
        "achha" to listOf("hai", "theek", "bhai"),
        "aaj" to listOf("sham", "kal", "subah", "raat", "ka", "toh", "kya"),
        "kal" to listOf("subah", "sham", "milte", "baat", "kar", "tak"),
        "abhi" to listOf("kar", "bhej", "nahi", "busy", "aa", "tak"),
        "bhai" to listOf("kya", "kaise", "please", "bhej", "sun", "kal", "theek"),
        "yaar" to listOf("kya", "kaise", "abhi", "batao", "sahi"),
        "main" to listOf("theek", "abhi", "ghar", "kaam", "bhej", "kal"),
        "hum" to listOf("sab", "log", "milte", "kal", "abhi"),
        "tum" to listOf("kya", "kaise", "abhi", "kahan", "kab"),
        "aap" to listOf("kaise", "kya", "abhi", "kahan", "kab"),
        "nahi" to listOf("hai", "hua", "mila", "kar", "pata", "ho"),
        "nhi" to listOf("hai", "hua", "mila", "pata"),
        "haan" to listOf("bhai", "bilkul", "theek", "sahi", "bol", "ji"),
        "han" to listOf("bhai", "bilkul", "theek", "ji"),
        "bhej" to listOf("do", "diya", "dunga", "dena", "raha"),
        "kar" to listOf("do", "liya", "raha", "rahi", "sakte", "lo"),
        "karo" to listOf("jaldi", "bhai", "please", "yaar"),
        "batao" to listOf("kya", "kaise", "bhai", "sab"),
        "sab" to listOf("theek", "badiya", "log", "kuch", "sahi"),
        "bahut" to listOf("badiya", "acha", "badhiya", "mast", "jaldi"),
        "kaam" to listOf("hai", "kar", "ho", "chal", "khatam"),
        "milte" to listOf("hain", "hai", "kal", "sham"),
        "ghar" to listOf("pe", "par", "mein", "ja", "aa"),
        "subah" to listOf("tak", "mein", "kal", "baat"),
        "sham" to listOf("ko", "tak", "mein", "milte"),
        "raat" to listOf("ko", "mein", "tak"),
        "jaldi" to listOf("aao", "bhejo", "karo", "se", "aa"),
        "chalo" to listOf("theek", "phir", "abhi", "milte"),
        "bilkul" to listOf("sahi", "theek", "bhai")
    )

    // Curated phrase catalog for multi-word completions
    private val corePhrases: List<String> = listOf(
        "How to", "How are you", "How much", "How was your day",
        "Good morning", "Good afternoon", "Good evening", "Good night",
        "Thank you", "Thank you so much", "Thanks a lot",
        "See you", "See you soon", "See you tomorrow",
        "Let me know", "Let me check", "Let us",
        "Please check", "Please send", "Please share",
        "What is", "What happened", "When are you", "Where are you",
        "I am", "I will", "You are", "No problem", "On my way",
        "Kaise ho", "Kya haal", "Kya hua", "Kya kar rahe ho",
        "Theek hai", "Theek hoon", "Acha theek hai",
        "Aaj sham", "Kal subah", "Jaldi aao", "Bhej do", "Kar do",
        "RK Influventa", "RK Influventa Media"
    )

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        runtimeEnabled = true
        ensureLoadedFromDisk(ctx)
    }

    fun isRuntimeEnabled(): Boolean = runtimeEnabled

    fun enableForTest(enabled: Boolean = true) {
        runtimeEnabled = enabled
    }

    fun hasCuratedPrefix(typedWord: String): Boolean {
        val lower = typedWord.trim().lowercase(Locale.ROOT)
        return relatedPrefixSuggestions.containsKey(lower) || shortcutCorrections.containsKey(lower)
    }

    fun syncPersonalVocabulary(data: PersonalVocabularyData) {
        val tokens = mutableListOf<String>()
        for (raw in data.boostWords) {
            val clean = raw.trim()
            if (clean.isEmpty()) continue
            tokens.add(clean)
            // Extract concise memorable lead token (e.g., "RK" from "RK Influventa Media")
            val firstToken = clean.split(Regex("\\s+")).firstOrNull()?.trim().orEmpty()
            if (firstToken.length in 2..14 && !tokens.any { it.equals(firstToken, ignoreCase = true) }) {
                tokens.add(firstToken)
            }
        }
        for (mapping in data.mappings) {
            val pref = mapping.preferred.trim()
            if (pref.isNotEmpty() && !tokens.any { it.equals(pref, ignoreCase = true) }) {
                tokens.add(pref)
            }
        }
        personalBoostWords = tokens.distinct()
    }

    fun resetForTest() {
        synchronized(lock) {
            learnedWordFreq.clear()
            learnedBigrams.clear()
            learnedDisplayCase.clear()
            recentStarters.clear()
            personalBoostWords = emptyList()
            loadedFromDisk = false
            runtimeEnabled = false
            dirtyCount = 0
        }
    }

    /**
     * Generates ranked smart predictions for empty/starter state, after space (next-word), or while typing.
     */
    fun predict(
        typedWord: String,
        prevWord: String?,
        isBeginningOfSentence: Boolean = false,
        personalWordsOverride: List<String>? = null,
        maxResults: Int = 6
    ): List<SmartPredictionCandidate> {
        val appCtx = appContext
        if (appCtx != null && !loadedFromDisk) {
            ensureLoadedFromDisk(appCtx)
        }

        val cleanTyped = typedWord.trim()
        val cleanPrev = prevWord?.trim()?.takeIf { it.isNotEmpty() }
        val activePersonal = personalWordsOverride ?: personalBoostWords

        return if (cleanTyped.isEmpty()) {
            predictNextOrStarter(cleanPrev, isBeginningOfSentence, activePersonal, maxResults)
        } else {
            predictPrefixAndPhrase(cleanTyped, cleanPrev, isBeginningOfSentence, activePersonal, maxResults)
        }
    }

    /**
     * Learns unigrams, bigrams, and sentence starters from committed user text or dictation.
     * Caller MUST skip incognito & password editors!
     */
    fun learnSentence(text: String, isIncognito: Boolean = false) {
        if (isIncognito || text.isBlank()) return
        val tokens = text.trim()
            .split(Regex("\\s+"))
            .map { it.trim(',', '.', '!', '?', ';', ':', '"', '\'', '(', ')') }
            .filter { it.length in 1..28 && it.any { ch -> ch.isLetter() } }
        if (tokens.isEmpty()) return

        synchronized(lock) {
            tokens.forEachIndexed { idx, token ->
                val lower = token.lowercase(Locale.ROOT)
                learnedWordFreq[lower] = min((learnedWordFreq[lower] ?: 0) + 1, 5000)
                if (token.any { it.isUpperCase() } && !learnedDisplayCase.containsKey(lower)) {
                    learnedDisplayCase[lower] = token
                }
                if (idx == 0 && token.length in 2..16) {
                    recentStarters.removeAll { it.equals(token, ignoreCase = true) }
                    recentStarters.add(0, token)
                    if (recentStarters.size > 24) recentStarters.removeAt(recentStarters.lastIndex)
                }
                if (idx > 0) {
                    val prevLower = tokens[idx - 1].lowercase(Locale.ROOT)
                    val children = learnedBigrams.getOrPut(prevLower) { ConcurrentHashMap() }
                    children[lower] = min((children[lower] ?: 0) + 1, 2000)
                    pruneBigramsIfNeeded(children)
                }
            }
            pruneVocabularyIfNeeded()
            dirtyCount++
            if (dirtyCount >= 4) {
                persistToDiskLocked()
            }
        }
    }

    fun learnWord(word: String, prevWord: String? = null, isBeginningOfSentence: Boolean = false, isIncognito: Boolean = false) {
        if (isIncognito) return
        val clean = word.trim(',', '.', '!', '?', ';', ':', ' ')
        if (clean.isEmpty() || clean.length > 32 || !clean.any { it.isLetter() }) return
        synchronized(lock) {
            val lower = clean.lowercase(Locale.ROOT)
            learnedWordFreq[lower] = min((learnedWordFreq[lower] ?: 0) + 2, 5000)
            if (clean.any { it.isUpperCase() }) {
                learnedDisplayCase[lower] = clean
            }
            if (isBeginningOfSentence && clean.length in 2..16) {
                recentStarters.removeAll { it.equals(clean, ignoreCase = true) }
                recentStarters.add(0, clean)
                if (recentStarters.size > 24) recentStarters.removeAt(recentStarters.lastIndex)
            }
            val cleanPrev = prevWord?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanPrev != null) {
                val prevLower = cleanPrev.lowercase(Locale.ROOT)
                val children = learnedBigrams.getOrPut(prevLower) { ConcurrentHashMap() }
                children[lower] = min((children[lower] ?: 0) + 2, 2000)
                pruneBigramsIfNeeded(children)
            }
            pruneVocabularyIfNeeded()
            dirtyCount++
            if (dirtyCount >= 3) {
                persistToDiskLocked()
            }
        }
    }

    fun flushToDisk() {
        synchronized(lock) {
            if (dirtyCount > 0) persistToDiskLocked()
        }
    }

    private fun predictNextOrStarter(
        prevWord: String?,
        isBeginningOfSentence: Boolean,
        personalWords: List<String>,
        maxResults: Int
    ): List<SmartPredictionCandidate> {
        val scored = linkedMapOf<String, Pair<String, Int>>() // lower -> (display, score)

        fun offer(display: String, score: Int, capStart: Boolean = isBeginningOfSentence) {
            val trimmed = display.trim()
            if (trimmed.isEmpty()) return
            val formatted = formatCasing(trimmed, template = null, isStart = capStart)
            val key = formatted.lowercase(Locale.ROOT)
            val existing = scored[key]
            if (existing == null || score > existing.second) {
                scored[key] = formatted to score
            }
        }

        val prevLower = prevWord?.lowercase(Locale.ROOT)
        if (prevLower != null) {
            // 1. Learned bigrams first (user's own speech/typing style!)
            learnedBigrams[prevLower]?.entries
                ?.sortedByDescending { it.value }
                ?.take(maxResults)
                ?.forEachIndexed { idx, entry ->
                    val display = learnedDisplayCase[entry.key] ?: properNouns[entry.key] ?: entry.key
                    offer(display, 1800 + entry.value * 40 - idx * 15, capStart = isBeginningOfSentence)
                }

            // 2. Curated English + Hinglish bigrams
            coreBigrams[prevLower]?.forEachIndexed { idx, next ->
                offer(next, 1550 - idx * 35, capStart = isBeginningOfSentence)
            }
        }

        // 3. If beginning of sentence or no strong bigram, surface personal + core starters (`You | I | RK`)
        if (prevLower == null || isBeginningOfSentence || scored.size < maxResults) {
            val startBias = if (prevLower == null || isBeginningOfSentence) 1700 else 900

            // Anchor starters (`I` center, `You` left, personal/greeting right -> `You | I | RK`)
            offer("I", startBias + 125, capStart = true)
            offer("You", startBias + 120, capStart = true)

            // Promote concise personal vocabulary tokens (e.g., `RK`, `FlowLoLo`, `Krishn`) right into slot 3!
            personalWords
                .filter { it.length in 2..14 && !it.contains(' ') }
                .take(3)
                .forEachIndexed { idx, token ->
                    offer(token, startBias + 105 - idx * 12, capStart = true)
                }

            // Recent sentence starters learned from user
            synchronized(lock) {
                recentStarters.take(3).forEachIndexed { idx, starter ->
                    offer(starter, startBias + 90 - idx * 10, capStart = true)
                }
            }

            // Remaining core English + Hinglish starters
            coreStarters.forEachIndexed { idx, word ->
                offer(word, startBias + 80 - idx * 8, capStart = true)
            }
        }

        return scored.values
            .sortedByDescending { it.second }
            .take(maxResults)
            .map { (word, score) ->
                SmartPredictionCandidate(
                    word = word,
                    score = score,
                    isNextWordPrediction = true
                )
            }
    }

    private fun predictPrefixAndPhrase(
        typedWord: String,
        prevWord: String?,
        isBeginningOfSentence: Boolean,
        personalWords: List<String>,
        maxResults: Int
    ): List<SmartPredictionCandidate> {
        val lowerPrefix = typedWord.lowercase(Locale.ROOT)
        val scored = linkedMapOf<String, SmartPredictionCandidate>()

        fun offer(word: String, score: Int, completion: Boolean = false, correction: Boolean = false) {
            val formatted = formatCasing(word, template = typedWord, isStart = isBeginningOfSentence)
            val key = formatted.lowercase(Locale.ROOT)
            val prev = scored[key]
            if (prev == null || score > prev.score) {
                scored[key] = SmartPredictionCandidate(
                    word = formatted,
                    score = score,
                    isCompletion = completion,
                    isCorrection = correction
                )
            }
        }

        // Exact typed word always present as safety candidate
        val isKnownExact = coreLexicon.containsKey(lowerPrefix) ||
            learnedWordFreq.containsKey(lowerPrefix) ||
            personalWords.any { it.equals(typedWord, ignoreCase = true) }
        offer(
            typedWord,
            score = if (isKnownExact) 1650 else 1150,
            completion = false
        )

        // 1. Shortcut / Hinglish variant corrections (`kese` -> `kaise`, `thik` -> `theek`, `gm` -> `Good morning`)
        shortcutCorrections[lowerPrefix]?.forEachIndexed { idx, alt ->
            offer(alt, 1750 - idx * 45, completion = true, correction = idx == 0 && !isKnownExact)
        }

        // 2. Context-aware bigram boost matching prefix
        val prevLower = prevWord?.lowercase(Locale.ROOT)
        if (prevLower != null) {
            coreBigrams[prevLower]
                ?.filter { it.lowercase(Locale.ROOT).startsWith(lowerPrefix) }
                ?.forEachIndexed { idx, next ->
                    offer(next, 1850 - idx * 30, completion = next.length > typedWord.length)
                }
            learnedBigrams[prevLower]?.entries
                ?.filter { it.key.startsWith(lowerPrefix) }
                ?.sortedByDescending { it.value }
                ?.take(3)
                ?.forEachIndexed { idx, entry ->
                    val display = learnedDisplayCase[entry.key] ?: properNouns[entry.key] ?: entry.key
                    offer(display, 1900 + entry.value * 25 - idx * 20, completion = display.length > typedWord.length)
                }
        }

        // 3. Curated related & phrase suggestions (`Hi` -> `How`, `How to`)
        relatedPrefixSuggestions[lowerPrefix]?.forEachIndexed { idx, candidate ->
            offer(candidate, 1720 - idx * 35, completion = true)
        }

        // 4. Personal vocabulary matches (brand names, contacts, custom boosts)
        personalWords
            .filter { it.lowercase(Locale.ROOT).startsWith(lowerPrefix) }
            .take(4)
            .forEachIndexed { idx, personal ->
                offer(personal, 1780 - idx * 25, completion = personal.length > typedWord.length)
            }

        // 5. Multi-word phrase completions starting with prefix
        corePhrases
            .filter { it.lowercase(Locale.ROOT).startsWith(lowerPrefix) }
            .take(4)
            .forEachIndexed { idx, phrase ->
                offer(phrase, 1600 - idx * 35, completion = true)
            }

        // 6. Learned user vocabulary matching prefix
        learnedWordFreq.entries
            .asSequence()
            .filter { it.key.startsWith(lowerPrefix) && it.key != lowerPrefix }
            .sortedByDescending { it.value }
            .take(4)
            .forEachIndexed { idx, entry ->
                val display = learnedDisplayCase[entry.key] ?: properNouns[entry.key] ?: entry.key
                offer(display, 1620 + min(entry.value * 20, 200) - idx * 20, completion = true)
            }

        // 7. Core English + Hinglish prefix completions
        coreLexicon.entries
            .asSequence()
            .filter { it.key.startsWith(lowerPrefix) && it.key != lowerPrefix }
            .sortedByDescending { it.value - (it.key.length - lowerPrefix.length) * 8 }
            .take(maxResults + 2)
            .forEach { entry ->
                val display = properNouns[entry.key] ?: entry.key
                val lengthPenalty = (entry.key.length - lowerPrefix.length) * 6
                offer(display, entry.value + 550 - lengthPenalty, completion = true)
            }

        return scored.values
            .sortedByDescending { it.score }
            .take(maxResults)
    }

    private fun formatCasing(candidate: String, template: String?, isStart: Boolean): String {
        val lower = candidate.lowercase(Locale.ROOT)
        // Proper nouns (`RK`, `FlowLoLo`, `I`, `Android`, `RK Influventa Media`) preserve canonical casing
        properNouns[lower]?.let { proper ->
            return if (template != null && template.length >= 2 && template.all { it.isUpperCase() }) {
                proper.uppercase(Locale.ROOT)
            } else {
                proper
            }
        }
        learnedDisplayCase[lower]?.let { learnedProper ->
            return learnedProper
        }
        if (personalBoostWords.any { it.equals(candidate, ignoreCase = true) }) {
            return personalBoostWords.first { it.equals(candidate, ignoreCase = true) }
        }
        // Multi-word phrases preserve intentional title case when sentence-start or template-capitalized
        if (candidate.contains(' ')) {
            val firstWordCap = (template?.firstOrNull()?.isUpperCase() == true) || isStart
            return if (firstWordCap) {
                candidate.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
            } else if (candidate.first().isUpperCase() && !properNouns.containsKey(candidate.substringBefore(' ').lowercase(Locale.ROOT))) {
                candidate.replaceFirstChar { it.lowercase(Locale.ROOT) }
            } else {
                candidate
            }
        }

        if (template != null && template.isNotEmpty()) {
            if (template.length >= 2 && template.all { it.isUpperCase() }) {
                return candidate.uppercase(Locale.ROOT)
            }
            if (template.first().isUpperCase() || isStart) {
                return candidate.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
            }
        }
        return if (isStart) {
            candidate.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
        } else {
            candidate
        }
    }

    private fun ensureLoadedFromDisk(context: Context) {
        if (loadedFromDisk || !UserManagerCompat.isUserUnlocked(context)) return
        synchronized(lock) {
            if (loadedFromDisk) return
            loadedFromDisk = true
            val file = File(context.filesDir, PREF_FILE_NAME)
            if (!file.exists()) return
            runCatching {
                val snap = json.decodeFromString(LearnedNgramSnapshot.serializer(), file.readText())
                learnedWordFreq.putAll(snap.wordFreq)
                snap.bigrams.forEach { (prev, map) ->
                    learnedBigrams[prev] = ConcurrentHashMap(map)
                }
                learnedDisplayCase.putAll(snap.displayCase)
                recentStarters.clear()
                recentStarters.addAll(snap.starters.take(24))
            }
        }
    }

    private fun persistToDiskLocked() {
        val ctx = appContext ?: return
        if (!UserManagerCompat.isUserUnlocked(ctx)) return
        dirtyCount = 0
        runCatching {
            val snap = LearnedNgramSnapshot(
                wordFreq = HashMap(learnedWordFreq),
                bigrams = learnedBigrams.mapValues { HashMap(it.value) },
                starters = ArrayList(recentStarters),
                displayCase = HashMap(learnedDisplayCase)
            )
            File(ctx.filesDir, PREF_FILE_NAME).writeText(json.encodeToString(LearnedNgramSnapshot.serializer(), snap))
        }
    }

    private fun pruneVocabularyIfNeeded() {
        if (learnedWordFreq.size <= MAX_LEARNED_WORDS) return
        val toRemove = learnedWordFreq.entries
            .sortedBy { it.value }
            .take(learnedWordFreq.size - MAX_LEARNED_WORDS)
        toRemove.forEach { learnedWordFreq.remove(it.key) }
    }

    private fun pruneBigramsIfNeeded(children: ConcurrentHashMap<String, Int>) {
        if (children.size > MAX_BIGRAM_CHILDREN) {
            children.entries.sortedBy { it.value }
                .take(children.size - MAX_BIGRAM_CHILDREN)
                .forEach { children.remove(it.key) }
        }
        if (learnedBigrams.size > MAX_BIGRAM_PARENTS) {
            learnedBigrams.entries
                .sortedBy { it.value.values.sum() }
                .take(learnedBigrams.size - MAX_BIGRAM_PARENTS)
                .forEach { learnedBigrams.remove(it.key) }
        }
    }
}
