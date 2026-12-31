package com.flowlolo.keyboard.flowlolo

import android.icu.text.BreakIterator
import android.os.Build
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.core.view.inputmethod.EditorInfoCompat

enum class EditorCategory(val label: String) {
    MESSAGING("Chat / Messaging"),
    EMAIL_WORK("Email / Work"),
    BROWSER_SEARCH("Browser / Search"),
    NOTES_DOCS("Notes / Writing"),
    GENERAL("General App")
}

data class EditorClassification(
    val packageName: String,
    val isPasswordOrRestricted: Boolean,
    val isIncognito: Boolean,
    val noMicAllowed: Boolean,
    val isWebViewOrBrowser: Boolean,
    val category: EditorCategory,
    val appContextHint: String,
    val isNumericOrPhoneField: Boolean = false
)

/**
 * Pure JVM-testable EditorInfo analyzer + Safe InputConnection helper for universal cross-app reliability.
 */
object EditorClassifier {

    private val CHAT_PACKAGES = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "com.instagram.android",
        "com.facebook.orca", "com.discord", "com.snapchat.android", "com.google.android.apps.messaging",
        "com.viber.voip", "jp.naver.line.android", "org.thoughtcrime.securesms"
    )
    private val EMAIL_PACKAGES = setOf(
        "com.google.android.gm", "com.microsoft.office.outlook", "com.Slack", "com.microsoft.teams",
        "us.zoom.videomeetings", "com.linkedin.android", "com.yahoo.mobile.client.android.mail"
    )
    private val BROWSER_PACKAGES = setOf(
        "com.android.chrome", "org.mozilla.firefox", "com.brave.browser", "com.microsoft.emmx",
        "com.sec.android.app.sbrowser", "com.opera.browser", "com.google.android.googlequicksearchbox"
    )
    private val NOTES_PACKAGES = setOf(
        "com.google.android.keep", "notion.id", "md.obsidian", "com.google.android.apps.docs",
        "com.microsoft.office.word", "com.flowlolo.keyboard"
    )

    fun classify(
        packageName: String?,
        inputType: Int,
        imeOptions: Int,
        privateImeOptions: String?,
        globalIncognito: Boolean
    ): EditorClassification {
        val pkg = packageName.orEmpty().trim()
        val inputClass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION

        val isMaskedPassword = when (inputClass) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }

        val isNumericOrPhone = inputClass == InputType.TYPE_CLASS_NUMBER ||
            inputClass == InputType.TYPE_CLASS_PHONE ||
            inputClass == InputType.TYPE_CLASS_DATETIME

        val noMicAllowed = isMaskedPassword

        val noLearningFlag = (imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0
        val isIncognito = globalIncognito || noLearningFlag || isMaskedPassword

        val isSearchLike = (imeOptions and EditorInfo.IME_MASK_ACTION) == EditorInfo.IME_ACTION_SEARCH ||
            variation == InputType.TYPE_TEXT_VARIATION_FILTER ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD

        val category = when {
            pkg in CHAT_PACKAGES -> EditorCategory.MESSAGING
            pkg in EMAIL_PACKAGES || variation == InputType.TYPE_TEXT_VARIATION_EMAIL_SUBJECT ||
                variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS -> EditorCategory.EMAIL_WORK
            pkg in BROWSER_PACKAGES || isSearchLike || variation == InputType.TYPE_TEXT_VARIATION_URI -> EditorCategory.BROWSER_SEARCH
            pkg in NOTES_PACKAGES -> EditorCategory.NOTES_DOCS
            else -> EditorCategory.GENERAL
        }

        val isWebView = pkg in BROWSER_PACKAGES || variation == InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
        val hint = "${category.label}${if (pkg.isNotEmpty()) " ($pkg)" else ""}"

        return EditorClassification(
            packageName = pkg,
            isPasswordOrRestricted = isMaskedPassword,
            isIncognito = isIncognito,
            noMicAllowed = noMicAllowed,
            isWebViewOrBrowser = isWebView,
            category = category,
            appContextHint = hint,
            isNumericOrPhoneField = isNumericOrPhone
        )
    }

    fun fromEditorInfo(info: EditorInfo?, globalIncognito: Boolean): EditorClassification {
        if (info == null) {
            return EditorClassification(
                packageName = "",
                isPasswordOrRestricted = false,
                isIncognito = globalIncognito,
                noMicAllowed = false,
                isWebViewOrBrowser = false,
                category = EditorCategory.GENERAL,
                appContextHint = EditorCategory.GENERAL.label
            )
        }
        return classify(
            packageName = info.packageName,
            inputType = info.inputType,
            imeOptions = info.imeOptions,
            privateImeOptions = info.privateImeOptions,
            globalIncognito = globalIncognito
        )
    }
}

object SafeInputConnection {

    fun readSelectedText(ic: InputConnection?): String? {
        if (ic == null) return null
        return runCatching {
            ic.getSelectedText(0)?.toString()?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    fun readContextSnippet(ic: InputConnection?, editorInfo: EditorInfo?, maxChars: Int = 500): String {
        if (ic == null) return ""
        val selected = readSelectedText(ic)
        if (!selected.isNullOrBlank()) return selected
        return runCatching {
            val before = ic.getTextBeforeCursor(maxChars, 0)?.toString().orEmpty()
            val after = ic.getTextAfterCursor(120, 0)?.toString().orEmpty()
            if (before.isNotBlank() && after.isBlank()) {
                return@runCatching before.trim()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && editorInfo != null) {
                val sur = ic.getSurroundingText(maxChars, 120, 0)
                if (sur != null) return@runCatching sur.text.toString().trim()
            }
            (before + after).trim()
        }.getOrDefault("")
    }

    fun commitDictatedText(ic: InputConnection?, text: String) {
        commitDictatedTextWithResult(ic, text)
    }

    fun commitDictatedTextWithResult(ic: InputConnection?, text: String): Boolean {
        if (ic == null || text.isBlank()) return false
        return runCatching {
            ic.beginBatchEdit()
            ic.finishComposingText()
            val before = ic.getTextBeforeCursor(4, 0)?.toString().orEmpty()
            val clean = text.trim()
            val firstChar = clean.firstOrNull()
            val needsLeadingSpace = before.isNotEmpty() &&
                !before.last().isWhitespace() &&
                before.last() !in charArrayOf('(', '[', '{', '"', '\'', '\n') &&
                (firstChar != null && firstChar !in charArrayOf('.', ',', '!', '?', ':', ';', ')', ']', '}'))
            val payload = if (needsLeadingSpace) " $clean" else clean
            val ok = ic.commitText(payload, 1)
            ic.endBatchEdit()
            ok
        }.getOrDefault(false)
    }

    fun replaceSelectionOrBeforeCursor(
        ic: InputConnection?,
        targetOriginal: String,
        replacement: String
    ): Boolean {
        if (ic == null || replacement.isBlank()) return false
        return runCatching {
            ic.beginBatchEdit()
            ic.finishComposingText()
            val selected = ic.getSelectedText(0)?.toString()
            if (!selected.isNullOrEmpty()) {
                ic.commitText(replacement, 1)
            } else {
                val lookupLen = targetOriginal.length.coerceAtLeast(1) + 120
                val before = ic.getTextBeforeCursor(lookupLen, 0)?.toString().orEmpty()
                val idx = before.lastIndexOf(targetOriginal)
                if (idx >= 0) {
                    val tailChars = before.length - idx
                    ic.deleteSurroundingText(tailChars, 0)
                    ic.commitText(replacement, 1)
                } else {
                    val after = ic.getTextAfterCursor(160, 0)?.toString().orEmpty()
                    val combined = before + after
                    val combinedIdx = combined.lastIndexOf(targetOriginal)
                    if (combinedIdx >= 0) {
                        val endInCombined = combinedIdx + targetOriginal.length
                        val beforeDelete = (before.length - combinedIdx).coerceAtLeast(0)
                        val afterDelete = (endInCombined - before.length).coerceAtLeast(0)
                        if (beforeDelete > 0 || afterDelete > 0) {
                            ic.deleteSurroundingText(beforeDelete, afterDelete)
                        }
                    }
                    ic.commitText(replacement, 1)
                }
            }
            ic.endBatchEdit()
            true
        }.getOrDefault(false)
    }

    fun deleteOneGraphemeBeforeCursor(ic: InputConnection?) {
        if (ic == null) return
        runCatching {
            val before = ic.getTextBeforeCursor(16, 0)?.toString().orEmpty()
            if (before.isEmpty()) return@runCatching
            val bi = BreakIterator.getCharacterInstance()
            bi.setText(before)
            val end = bi.last()
            val start = bi.previous()
            val count = if (start != BreakIterator.DONE) (end - start).coerceAtLeast(1) else 1
            ic.deleteSurroundingText(count, 0)
        }
    }
}
