package com.flowlolo.keyboard.flowlolo

import android.content.Context
import androidx.core.os.UserManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * RK Influventa Media — 10 voice templates (from templates_rk.md).
 * [Brackets] are spoken/typed fill-ins. NEVER auto-send — user edits then sends.
 * Bodies shown in the RK Templates screen (companion app) and used by voice fill in Phase 3+.
 */
data class RkTemplate(
    val id: String,
    val number: Int,
    val title: String,
    val trigger: String,
    val body: String
)

object RkTemplatesData {

    val ALL: List<RkTemplate> = listOf(
        RkTemplate(
            "brand_outreach", 1, "Brand Outreach", "\"brand outreach bolo\"",
            """Hi [Brand Name] team, I'm Krishn from RK Influventa Media. We match AI/tech brands with Instagram micro-creators who can demo your product in Hindi/Hinglish/English.
We handle sourcing, approvals and reporting — one written brief, no post before your written approval.
Can I share a short brief format to understand your audience and deliverables? No commitment needed.
— Team RK Influventa Media"""
        ),
        RkTemplate(
            "creator_outreach_dm", 2, "Creator Outreach DM", "\"creator DM likho\"",
            """Hi [Creator Name], I saw your [topic] videos — especially [specific post]. We work with AI/tech brands looking for creators like you.
We check fit first (audience, median views, language) and put terms in writing before you say yes. You're free to decline any brief.
Interested to hear what kind of brands you'd like to work with?
— RK Influventa Media"""
        ),
        RkTemplate(
            "follow_up", 3, "Follow-up", "\"follow-up banao\"",
            """Hi [Name], just following up on my note about [brief/topic]. Happy to share the brief details or pause outreach if timing isn't right.
Let me know what works for you.
— Team RK Influventa Media"""
        ),
        RkTemplate(
            "proposal_cover_note", 4, "Proposal Cover Note", "\"proposal likho\"",
            """Thanks for considering RK Influventa Media. We source Instagram micro-creators for AI/tech brands, manage approvals and report delivery with live links.
Included: creator shortlist with reasons, one written brief, approvals trail, delivery report.
Not included: scripting/production/paid ads. We don't promise views or sales.
Fees depend on scope, usage rights and timing — shared in writing before work starts.
— Krishn Gupta, Founder & CEO"""
        ),
        RkTemplate(
            "campaign_brief", 5, "Campaign Brief", "\"brief banao\"",
            """Campaign brief — [Brand/Product]
Audience: [who] | Language: [Hindi/Hinglish/English] | Deliverables: [Reel/Story/Post + count]
Use case to demo: [one feature] | Timeline: [dates] | Usage rights: [ ] | Exclusivity: [ ]
Approval: written final approval required before publish. Ad disclosure required.
Please confirm rates and payment milestones in writing."""
        ),
        RkTemplate(
            "deliverables_checklist", 6, "Deliverables Checklist", "\"checklist do\"",
            """Deliverables checklist:
[ ] Creator confirmed in writing   [ ] Brief signed   [ ] Draft reviewed
[ ] Written final brand approval   [ ] Sponsorship label checked   [ ] Live link captured
[ ] Delivery report shared   [ ] Payment settled as agreed"""
        ),
        RkTemplate(
            "payment_reminder", 7, "Payment Reminder", "\"payment reminder bhejo\"",
            """Hi [Name], gentle reminder on payment for [campaign/deliverable] as per our written terms ([amount/milestone]).
Sharing details again: [ ]. Please let me know if you need anything from our side.
Thank you for working with us.
— Team RK Influventa Media"""
        ),
        RkTemplate(
            "caption_hashtags", 8, "Caption + Hashtags", "\"caption aur hashtags do\"",
            """[One-line hook in Hindi/Hinglish/English]
[What the creator shows in 15 sec]
#AITools #[Niche] #HindiTech #[BrandHashtag] #RKInfluventaMedia
[Ad disclosure line if paid/incentivised]"""
        ),
        RkTemplate(
            "polite_decline", 9, "Polite Decline", "\"polite decline likho\"",
            """Thank you for thinking of us. At this stage we can't take this on — [reason: timing/scope/fit].
Happy to stay in touch for future briefs that match.
Wishing you a great launch.
— Team RK Influventa Media"""
        ),
        RkTemplate(
            "negotiation_reply", 10, "Negotiation Reply", "\"negotiation reply do\"",
            """Thanks for sharing. Our rates depend on scope, usage rights and timing, and we confirm everything in writing before work starts.
Could you share [deliverables, usage period, exclusivity, timeline]? Then I'll confirm what we can do fairly for both sides.
— Krishn Gupta, RK Influventa Media"""
        )
    )

    fun byId(id: String): RkTemplate? = ALL.firstOrNull { it.id == id }

    /** Template for a spoken trigger, e.g. "payment reminder bhejo" -> payment_reminder. */
    fun forSpokenText(spoken: String): RkTemplate? =
        RkTemplates.matchTrigger(spoken)?.let { byId(it) }
}

@Serializable
data class TemplateItem(
    val id: String,
    val title: String,
    val trigger: String,
    val body: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class TemplateFolder(
    val id: String,
    val name: String,
    val toneRule: String = "",
    val systemRules: List<String> = emptyList(),
    val templates: List<TemplateItem> = emptyList(),
    val isBuiltIn: Boolean = false
)

@Serializable
data class CustomTemplatesData(
    val folders: List<TemplateFolder> = emptyList(),
    val activeFolderId: String? = null
)

/**
 * Local-only repository for user-editable template folders, custom templates, and Active AI Mode folder context.
 * Stored strictly inside Credential-Encrypted `filesDir/flowlolo_custom_templates.json`.
 */
class TemplatesRepository(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()

    private val _state = MutableStateFlow(CustomTemplatesData(folders = listOf(defaultRkFolder()), activeFolderId = null))
    val state: StateFlow<CustomTemplatesData> = _state.asStateFlow()

    init {
        reload()
    }

    fun reload() {
        if (!UserManagerCompat.isUserUnlocked(appContext)) return
        synchronized(lock) {
            val file = storageFile() ?: return
            if (!file.exists()) {
                val seeded = CustomTemplatesData(folders = listOf(defaultRkFolder()), activeFolderId = null)
                _state.value = seeded
                persistLocked(seeded)
                return
            }
            val parsed = runCatching {
                json.decodeFromString<CustomTemplatesData>(file.readText())
            }.getOrNull()
            if (parsed == null) {
                val seeded = CustomTemplatesData(folders = listOf(defaultRkFolder()), activeFolderId = null)
                _state.value = seeded
                persistLocked(seeded)
            } else {
                val validActiveId = parsed.activeFolderId?.takeIf { id ->
                    parsed.folders.any { it.id == id }
                }
                val normalized = if (validActiveId != parsed.activeFolderId) {
                    parsed.copy(activeFolderId = validActiveId).also { persistLocked(it) }
                } else {
                    parsed
                }
                _state.value = normalized
            }
        }
    }

    fun createFolder(
        name: String,
        toneRule: String = "",
        systemRules: List<String> = emptyList()
    ): TemplateFolder? {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return null
        val cleanTone = toneRule.trim()
        val cleanRules = systemRules.map { it.trim() }.filter { it.isNotEmpty() }
        val slug = cleanName.lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(24)
            .ifEmpty { "folder" }

        return synchronized(lock) {
            val existingIds = _state.value.folders.map { it.id }.toSet()
            var candidateId = "${slug}_${UUID.randomUUID().toString().take(6)}"
            while (candidateId in existingIds || candidateId == RK_FOLDER_ID) {
                candidateId = "${slug}_${UUID.randomUUID().toString().take(8)}"
            }
            val created = TemplateFolder(
                id = candidateId,
                name = cleanName,
                toneRule = cleanTone,
                systemRules = cleanRules,
                templates = emptyList(),
                isBuiltIn = false
            )
            val next = _state.value.copy(folders = _state.value.folders + created)
            _state.value = next
            persistLocked(next)
            created
        }
    }

    fun updateFolder(
        id: String,
        name: String,
        toneRule: String = "",
        systemRules: List<String> = emptyList()
    ): Boolean {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return false
        val cleanTone = toneRule.trim()
        val cleanRules = systemRules.map { it.trim() }.filter { it.isNotEmpty() }

        return synchronized(lock) {
            val folders = _state.value.folders
            if (folders.none { it.id == id }) return@synchronized false
            val updated = folders.map { folder ->
                if (folder.id == id) {
                    folder.copy(
                        name = cleanName,
                        toneRule = cleanTone,
                        systemRules = cleanRules
                    )
                } else folder
            }
            val next = _state.value.copy(folders = updated)
            _state.value = next
            persistLocked(next)
            true
        }
    }

    fun deleteFolder(id: String): Boolean {
        return synchronized(lock) {
            val current = _state.value
            if (current.folders.none { it.id == id }) return@synchronized false
            val remaining = current.folders.filterNot { it.id == id }
            val nextActive = if (current.activeFolderId == id) null else current.activeFolderId
            val next = current.copy(folders = remaining, activeFolderId = nextActive)
            _state.value = next
            persistLocked(next)
            true
        }
    }

    fun restoreDefaultRkFolder(): TemplateFolder {
        val seed = defaultRkFolder()
        return synchronized(lock) {
            val current = _state.value
            val hasRk = current.folders.any { it.id == RK_FOLDER_ID }
            val updatedFolders = if (hasRk) {
                current.folders.map { if (it.id == RK_FOLDER_ID) seed else it }
            } else {
                listOf(seed) + current.folders
            }
            val next = current.copy(folders = updatedFolders)
            _state.value = next
            persistLocked(next)
            seed
        }
    }

    fun addTemplate(
        folderId: String,
        title: String,
        trigger: String = "",
        body: String
    ): TemplateItem? {
        val cleanTitle = title.trim()
        val cleanTrigger = trigger.trim()
        val cleanBody = body.trim()
        if (cleanTitle.isEmpty() || cleanBody.isEmpty()) return null

        return synchronized(lock) {
            val folders = _state.value.folders
            if (folders.none { it.id == folderId }) return@synchronized null
            val item = TemplateItem(
                id = "tpl_${UUID.randomUUID().toString().replace("-", "").take(12)}",
                title = cleanTitle,
                trigger = cleanTrigger,
                body = cleanBody
            )
            val updated = folders.map { folder ->
                if (folder.id == folderId) folder.copy(templates = folder.templates + item) else folder
            }
            val next = _state.value.copy(folders = updated)
            _state.value = next
            persistLocked(next)
            item
        }
    }

    fun updateTemplate(
        folderId: String,
        templateId: String,
        title: String,
        trigger: String = "",
        body: String
    ): Boolean {
        val cleanTitle = title.trim()
        val cleanTrigger = trigger.trim()
        val cleanBody = body.trim()
        if (cleanTitle.isEmpty() || cleanBody.isEmpty()) return false

        return synchronized(lock) {
            val folder = _state.value.folders.firstOrNull { it.id == folderId } ?: return@synchronized false
            if (folder.templates.none { it.id == templateId }) return@synchronized false
            val updatedFolders = _state.value.folders.map { f ->
                if (f.id != folderId) f
                else f.copy(
                    templates = f.templates.map { item ->
                        if (item.id == templateId) {
                            item.copy(
                                title = cleanTitle,
                                trigger = cleanTrigger,
                                body = cleanBody
                            )
                        } else item
                    }
                )
            }
            val next = _state.value.copy(folders = updatedFolders)
            _state.value = next
            persistLocked(next)
            true
        }
    }

    fun deleteTemplate(folderId: String, templateId: String): Boolean {
        return synchronized(lock) {
            val folder = _state.value.folders.firstOrNull { it.id == folderId } ?: return@synchronized false
            if (folder.templates.none { it.id == templateId }) return@synchronized false
            val updatedFolders = _state.value.folders.map { f ->
                if (f.id != folderId) f
                else f.copy(templates = f.templates.filterNot { it.id == templateId })
            }
            val next = _state.value.copy(folders = updatedFolders)
            _state.value = next
            persistLocked(next)
            true
        }
    }

    fun setActiveFolder(folderId: String?) {
        synchronized(lock) {
            val targetId = folderId?.trim()?.takeIf { it.isNotEmpty() }
            val resolved = if (targetId != null && _state.value.folders.any { it.id == targetId }) {
                targetId
            } else null
            if (_state.value.activeFolderId != resolved) {
                val next = _state.value.copy(activeFolderId = resolved)
                _state.value = next
                persistLocked(next)
            }
        }
    }

    fun getActiveFolder(): TemplateFolder? {
        val snapshot = _state.value
        val activeId = snapshot.activeFolderId ?: return null
        return snapshot.folders.firstOrNull { it.id == activeId }
    }

    fun getFolderById(folderId: String?): TemplateFolder? {
        if (folderId.isNullOrBlank()) return null
        return _state.value.folders.firstOrNull { it.id == folderId }
    }

    fun matchSpokenTrigger(
        spoken: String,
        preferredFolderId: String? = null
    ): Pair<TemplateFolder, TemplateItem>? {
        val normSpoken = normalizeText(spoken)
        if (normSpoken.isBlank()) return null
        val normSpokenNoHyphen = normSpoken.replace('-', ' ').replace(Regex("\\s+"), " ")

        val snapshot = _state.value
        val orderedFolders = buildList {
            val seen = HashSet<String>()
            if (!preferredFolderId.isNullOrBlank()) {
                snapshot.folders.firstOrNull { it.id == preferredFolderId }?.let {
                    if (seen.add(it.id)) add(it)
                }
            }
            snapshot.activeFolderId?.let { activeId ->
                snapshot.folders.firstOrNull { it.id == activeId }?.let {
                    if (seen.add(it.id)) add(it)
                }
            }
            snapshot.folders.forEach { folder ->
                if (seen.add(folder.id)) add(folder)
            }
        }

        for (folder in orderedFolders) {
            val sortedItems = folder.templates.sortedByDescending { normalizeTrigger(it.trigger).length }
            for (item in sortedItems) {
                if (matchesTriggerPhrase(normSpoken, normSpokenNoHyphen, item.trigger)) {
                    return folder to item
                }
                val defaultQuotedTrigger = RkTemplatesData.byId(item.id)?.trigger
                if (defaultQuotedTrigger != null &&
                    normalizeTrigger(item.trigger) == normalizeTrigger(defaultQuotedTrigger)
                ) {
                    val rkPhrase = RkTemplates.triggerPhraseForId(item.id)
                    if (rkPhrase != null && matchesTriggerPhrase(normSpoken, normSpokenNoHyphen, rkPhrase)) {
                        return folder to item
                    }
                }
            }
        }
        return null
    }

    fun buildPromptContextForFolder(folder: TemplateFolder?): String =
        Companion.buildPromptContextForFolder(folder)

    private fun persistLocked(data: CustomTemplatesData) {
        val file = storageFile() ?: return
        runCatching {
            file.parentFile?.mkdirs()
            val payload = json.encodeToString(data)
            val tmp = File(file.parentFile, "$FILE_NAME.tmp")
            tmp.writeText(payload)
            if (!tmp.renameTo(file)) {
                file.writeText(payload)
                tmp.delete()
            }
        }
    }

    private fun storageFile(): File? {
        if (!UserManagerCompat.isUserUnlocked(appContext)) return null
        return File(appContext.filesDir, FILE_NAME)
    }

    companion object {
        const val RK_FOLDER_ID = "rk_influventa"
        private const val FILE_NAME = "flowlolo_custom_templates.json"

        fun defaultRkFolder(): TemplateFolder {
            val rk = BusinessProfile.defaultRk()
            val items = RkTemplatesData.ALL.map { tpl ->
                val shortTrigger = RkTemplates.triggerPhraseForId(tpl.id)
                    ?: tpl.trigger.trim().trim('"', '\'', '“', '”')
                TemplateItem(
                    id = tpl.id,
                    title = tpl.title,
                    trigger = shortTrigger,
                    body = tpl.body
                )
            }
            return TemplateFolder(
                id = RK_FOLDER_ID,
                name = "RK Influventa Agency",
                toneRule = rk.tone,
                systemRules = rk.never_rules,
                templates = items,
                isBuiltIn = true
            )
        }

        fun buildPromptContextForFolder(folder: TemplateFolder?): String {
            if (folder == null) return ""
            val parts = mutableListOf<String>()
            parts += "Active Folder / Persona: ${folder.name.trim()}"
            val tone = folder.toneRule.trim()
            if (tone.isNotEmpty()) {
                parts += "Folder Tone Instruction: $tone"
            }
            val rules = folder.systemRules.map { it.trim() }.filter { it.isNotEmpty() }
            if (rules.isNotEmpty()) {
                parts += "Folder Rules:\n${rules.joinToString("\n") { "- $it" }}"
            }
            return parts.joinToString("\n")
        }

        private fun normalizeText(raw: String): String =
            raw.trim().replace(Regex("\\s+"), " ").lowercase()

        private fun normalizeTrigger(raw: String): String =
            raw.trim()
                .trim('"', '\'', '“', '”', '`')
                .replace(Regex("\\s+"), " ")
                .lowercase()

        private fun matchesTriggerPhrase(
            normSpoken: String,
            normSpokenNoHyphen: String,
            rawTrigger: String
        ): Boolean {
            val t = normalizeTrigger(rawTrigger)
            if (t.length < 2) return false
            val boundaryStart = t.first().isLetterOrDigit()
            val boundaryEnd = t.last().isLetterOrDigit()
            val prefix = if (boundaryStart) "(?<![\\p{L}\\p{N}])" else ""
            val suffix = if (boundaryEnd) "(?![\\p{L}\\p{N}])" else ""
            val exactRegex = Regex("$prefix${Regex.escape(t)}$suffix")
            if (exactRegex.containsMatchIn(normSpoken)) return true
            if (t.contains('-')) {
                val spaced = t.replace('-', ' ').replace(Regex("\\s+"), " ")
                val spacedRegex = Regex("$prefix${Regex.escape(spaced)}$suffix")
                if (spacedRegex.containsMatchIn(normSpokenNoHyphen)) return true
            }
            return false
        }
    }
}
