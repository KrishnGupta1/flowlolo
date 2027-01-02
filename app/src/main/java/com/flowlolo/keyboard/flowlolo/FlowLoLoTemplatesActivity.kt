package com.flowlolo.keyboard.flowlolo

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * Custom Folders & Voice Templates Manager + Active AI Mode Selector.
 * Supports CRUD for folders (with AI tone & system rules) and templates (with voice trigger phrases),
 * Copy (never Share / never auto-send), and 1-tap Active AI Mode injection across Fix/Translate/Ask AI/Voice AI.
 */
class FlowLoLoTemplatesActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        runCatching { enableEdgeToEdge() }
        super.onCreate(savedInstanceState)
        val runtime = FlowLoLoEngineRuntime.getInstance(this)
        setContent {
            val settings by FlowLoLoPrefs.snapshot.collectAsState()
            LaunchedEffect(Unit) {
                FlowLoLoPrefs.current(this@FlowLoLoTemplatesActivity)
                runtime.templatesRepo.reload()
            }
            val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val darkTheme = when (settings.themePreset) {
                FlowLoLoConfig.KeyboardThemePreset.MINT_GLASS -> false
                FlowLoLoConfig.KeyboardThemePreset.DEEP_INDIGO -> true
                FlowLoLoConfig.KeyboardThemePreset.AUTO -> systemDark
            }
            FlowLoLoTheme(darkTheme = darkTheme) {
                TemplatesScreen(
                    templatesRepo = runtime.templatesRepo,
                    settings = settings,
                    onBack = { finish() }
                )
            }
        }
    }
}

private val ActiveChipViolet = Color(0xFF7C3AED)
private val DarkChipSurface = Color(0xFF1E2438)
private val DarkChipText = Color(0xFFCBD5E1)
private val DarkChipBorder = Color(0xFF334155)
private val LightChipSurface = Color(0xFFEEF2F6)
private val LightChipText = Color(0xFF334155)
private val LightChipBorder = Color(0xFFCBD5E1)

@Composable
private fun FolderFilterPill(
    label: String,
    selected: Boolean,
    isDark: Boolean,
    isAiActive: Boolean = false,
    onClick: () -> Unit
) {
    val bg = when {
        selected -> ActiveChipViolet
        isDark -> DarkChipSurface
        else -> LightChipSurface
    }
    val fg = when {
        selected -> Color.White
        isDark -> DarkChipText
        else -> LightChipText
    }
    val borderColor = when {
        selected -> Color.Transparent
        isDark -> DarkChipBorder
        else -> LightChipBorder
    }
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .heightIn(min = 36.dp)
            .clip(shape)
            .background(bg)
            .then(if (!selected) Modifier.border(1.dp, borderColor, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (isAiActive) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = "Active AI Mode",
                tint = if (selected) Color.White else ActiveChipViolet,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = label,
            color = fg,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun TemplatesScreen(
    templatesRepo: TemplatesRepository,
    settings: FlowLoLoSettings,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val data by templatesRepo.state.collectAsState()

    var viewedFolderId by remember { mutableStateOf<String?>(null) }
    var expandedCardKey by remember {
        val firstFolder = data.folders.firstOrNull()
        val firstTpl = firstFolder?.templates?.firstOrNull()
        mutableStateOf(if (firstFolder != null && firstTpl != null) "${firstFolder.id}:${firstTpl.id}" else null)
    }

    var showFolderDialog by remember { mutableStateOf(false) }
    var editingFolder by remember { mutableStateOf<TemplateFolder?>(null) }
    var deletingFolder by remember { mutableStateOf<TemplateFolder?>(null) }

    var showTemplateDialog by remember { mutableStateOf(false) }
    var newTemplateFolderId by remember { mutableStateOf<String?>(null) }
    var editingTemplatePair by remember { mutableStateOf<Pair<String, TemplateItem>?>(null) }
    var deletingTemplatePair by remember { mutableStateOf<Pair<String, TemplateItem>?>(null) }

    LaunchedEffect(data.folders) {
        if (viewedFolderId != null && data.folders.none { it.id == viewedFolderId }) {
            viewedFolderId = null
        }
    }

    val effectiveActiveFolderId = settings.activeTemplateFolderId?.takeIf { id ->
        data.folders.any { it.id == id }
    } ?: data.activeFolderId?.takeIf { id ->
        data.folders.any { it.id == id }
    } ?: if (settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.BUSINESS_RK) {
        data.folders.firstOrNull { it.id == TemplatesRepository.RK_FOLDER_ID }?.id
    } else null

    val activeAiFolder = data.folders.firstOrNull { it.id == effectiveActiveFolderId }
    val viewedFolder = data.folders.firstOrNull { it.id == viewedFolderId }

    fun syncActiveFolder(folderId: String?) {
        templatesRepo.setActiveFolder(folderId)
        scope.launch {
            FlowLoLoPrefs.update(context) { current ->
                val nextMode = if (folderId == null && current.voiceMode == FlowLoLoConfig.VoiceEngineMode.BUSINESS_RK) {
                    FlowLoLoConfig.VoiceEngineMode.VOICE_TO_TEXT
                } else {
                    current.voiceMode
                }
                current.copy(
                    activeTemplateFolderId = folderId,
                    voiceMode = nextMode
                )
            }
        }
    }

    val visibleTemplates: List<Pair<TemplateFolder, TemplateItem>> = remember(data.folders, viewedFolderId) {
        if (viewedFolder != null) {
            viewedFolder.templates.map { viewedFolder to it }
        } else {
            data.folders.flatMap { folder -> folder.templates.map { folder to it } }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(listOf(FlowLoLoColors.Violet, FlowLoLoColors.Green))),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Templates & AI Mode",
                    style = MaterialTheme.typography.titleMedium,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${data.folders.size} folder(s) · ${data.folders.sumOf { it.templates.size }} template(s)",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FilledTonalButton(
                onClick = {
                    if (data.folders.isEmpty()) {
                        editingFolder = null
                        showFolderDialog = true
                    } else {
                        editingTemplatePair = null
                        newTemplateFolderId = viewedFolderId ?: activeAiFolder?.id ?: data.folders.first().id
                        showTemplateDialog = true
                    }
                },
                modifier = Modifier.heightIn(min = 44.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("New", maxLines = 1, softWrap = false, fontSize = 12.sp)
            }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(
                onClick = onBack,
                modifier = Modifier.heightIn(min = 44.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text("Back", maxLines = 1, softWrap = false, fontSize = 12.sp)
            }
        }

        // Sleek Horizontal Folder Selector Strip (All Folders + each folder + + Folder)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FolderFilterPill(
                label = "All Folders",
                selected = viewedFolderId == null,
                isDark = isDark,
                onClick = { viewedFolderId = null }
            )
            data.folders.forEach { folder ->
                FolderFilterPill(
                    label = "${folder.name} (${folder.templates.size})",
                    selected = viewedFolderId == folder.id,
                    isDark = isDark,
                    isAiActive = activeAiFolder?.id == folder.id,
                    onClick = { viewedFolderId = folder.id }
                )
            }
            FolderFilterPill(
                label = "+ Folder",
                selected = false,
                isDark = isDark,
                onClick = {
                    editingFolder = null
                    showFolderDialog = true
                }
            )
            if (data.folders.none { it.id == TemplatesRepository.RK_FOLDER_ID }) {
                FolderFilterPill(
                    label = "Restore RK",
                    selected = false,
                    isDark = isDark,
                    onClick = {
                        val restored = templatesRepo.restoreDefaultRkFolder()
                        viewedFolderId = restored.id
                        Toast.makeText(context, "Restored RK Influventa folder", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Active AI Mode Banner / Toggle Bar
            val activeBannerBg = if (activeAiFolder != null) {
                ActiveChipViolet.copy(alpha = if (isDark) 0.18f else 0.08f)
            } else {
                MaterialTheme.colorScheme.surface
            }
            val activeBannerBorder = if (activeAiFolder != null) {
                ActiveChipViolet.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outline
            }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, activeBannerBorder, RoundedCornerShape(16.dp)),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = activeBannerBg)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (activeAiFolder != null) ActiveChipViolet
                                    else if (isDark) DarkChipSurface else LightChipSurface
                                )
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "ACTIVE AI MODE",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (activeAiFolder != null) Color.White
                                else if (isDark) DarkChipText else LightChipText,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Text(
                            text = "Fix · Translate · Ask AI · Voice AI",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = activeAiFolder?.name ?: "Standard (No Folder)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when {
                                    activeAiFolder != null && activeAiFolder.toneRule.isNotBlank() ->
                                        activeAiFolder.toneRule
                                    activeAiFolder != null ->
                                        "${activeAiFolder.systemRules.size} AI rule(s) active"
                                    else ->
                                        "Neutral AI — select a folder to inject tone & rules"
                                },
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (viewedFolder != null) {
                            val isViewingActive = activeAiFolder?.id == viewedFolder.id
                            if (isViewingActive) {
                                OutlinedButton(
                                    onClick = { syncActiveFolder(null) },
                                    modifier = Modifier.heightIn(min = 40.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Deactivate", maxLines = 1, softWrap = false, fontSize = 12.sp)
                                }
                            } else {
                                Button(
                                    onClick = { syncActiveFolder(viewedFolder.id) },
                                    modifier = Modifier.heightIn(min = 40.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ActiveChipViolet,
                                        contentColor = Color.White
                                    )
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Activate", maxLines = 1, softWrap = false, fontSize = 12.sp)
                                }
                            }
                        } else if (activeAiFolder != null) {
                            OutlinedButton(
                                onClick = { syncActiveFolder(null) },
                                modifier = Modifier.heightIn(min = 40.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Standard", maxLines = 1, softWrap = false, fontSize = 12.sp)
                            }
                        } else if (data.folders.isNotEmpty()) {
                            FilledTonalButton(
                                onClick = {
                                    val target = data.folders.firstOrNull { it.id == TemplatesRepository.RK_FOLDER_ID }
                                        ?: data.folders.first()
                                    syncActiveFolder(target.id)
                                },
                                modifier = Modifier.heightIn(min = 40.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Use AI Mode", maxLines = 1, softWrap = false, fontSize = 12.sp)
                            }
                        }
                    }

                    if (viewedFolder != null && activeAiFolder != null && activeAiFolder.id != viewedFolder.id) {
                        Text(
                            text = "Switch back to Standard (No Folder)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { syncActiveFolder(null) }
                                .padding(vertical = 2.dp)
                        )
                    }
                }
            }

            // Selected Folder Info & Controls Card
            if (viewedFolder != null) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = viewedFolder.name,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (viewedFolder.isBuiltIn) "Built-in editable folder · ${viewedFolder.templates.size} templates"
                                    else "Custom folder · ${viewedFolder.templates.size} templates",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    editingFolder = viewedFolder
                                    showFolderDialog = true
                                }
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit folder")
                            }
                            IconButton(
                                onClick = { deletingFolder = viewedFolder }
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete folder",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        if (viewedFolder.toneRule.isNotBlank()) {
                            Text(
                                text = "AI Tone: ${viewedFolder.toneRule}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (viewedFolder.systemRules.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Folder Rules:",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                viewedFolder.systemRules.forEach { rule ->
                                    Text(
                                        text = "• $rule",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    editingTemplatePair = null
                                    newTemplateFolderId = viewedFolder.id
                                    showTemplateDialog = true
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add Template", maxLines = 1, softWrap = false, fontSize = 12.sp)
                            }
                            if (viewedFolder.id == TemplatesRepository.RK_FOLDER_ID) {
                                OutlinedButton(
                                    onClick = {
                                        templatesRepo.restoreDefaultRkFolder()
                                        Toast.makeText(context, "Restored default RK templates", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.heightIn(min = 42.dp)
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Reset RK", maxLines = 1, softWrap = false, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }

            // Template Cards List (Zero Share buttons; crisp Copy + Edit + Delete)
            if (visibleTemplates.isEmpty()) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (data.folders.isEmpty()) "No folders created yet." else "No templates in this folder yet.",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "Add custom templates with optional voice trigger phrases so Voice mode drafts them safely for review.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = {
                                if (data.folders.isEmpty()) {
                                    editingFolder = null
                                    showFolderDialog = true
                                } else {
                                    editingTemplatePair = null
                                    newTemplateFolderId = viewedFolderId ?: data.folders.first().id
                                    showTemplateDialog = true
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (data.folders.isEmpty()) "Create Folder" else "Add Template")
                        }
                    }
                }
            } else {
                visibleTemplates.forEachIndexed { idx, (folder, tpl) ->
                    val cardKey = "${folder.id}:${tpl.id}"
                    key(cardKey) {
                        val open = expandedCardKey == cardKey
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    width = 1.dp,
                                    color = if (open) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                    else MaterialTheme.colorScheme.outline,
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .clickable { expandedCardKey = if (open) null else cardKey },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (open) {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.7f else 0.5f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                }
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = (idx + 1).toString(),
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 13.sp,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = tpl.title,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        val metaParts = buildList {
                                            if (viewedFolder == null) add(folder.name)
                                            if (tpl.trigger.isNotBlank()) add("Say: \"${tpl.trigger}\"")
                                        }
                                        if (metaParts.isNotEmpty()) {
                                            Text(
                                                text = metaParts.joinToString(" · "),
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Icon(
                                        imageVector = if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = if (open) "Collapse" else "Expand",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                if (open) {
                                    Text(
                                        text = tpl.body,
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("flowlolo_template", tpl.body))
                                                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 42.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ContentCopy,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text("Copy", maxLines = 1, softWrap = false)
                                        }
                                        IconButton(
                                            onClick = {
                                                editingTemplatePair = folder.id to tpl
                                                newTemplateFolderId = folder.id
                                                showTemplateDialog = true
                                            },
                                            modifier = Modifier
                                                .size(42.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(MaterialTheme.colorScheme.surface)
                                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = "Edit template",
                                                tint = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { deletingTemplatePair = folder.id to tpl },
                                            modifier = Modifier
                                                .size(42.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(MaterialTheme.colorScheme.surface)
                                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Delete template",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Safety footer
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp)),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "REVIEW BEFORE SENDING",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = readyColor()
                    )
                    Text(
                        "Spoken template triggers always open an Insert / Replace review card — FlowLoLo never auto-sends messages.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    // Create / Edit Folder Dialog
    if (showFolderDialog) {
        FolderEditorDialog(
            initial = editingFolder,
            onDismiss = {
                showFolderDialog = false
                editingFolder = null
            },
            onSave = { name, toneRule, rules ->
                val currentEditing = editingFolder
                if (currentEditing == null) {
                    val created = templatesRepo.createFolder(name, toneRule, rules)
                    if (created != null) {
                        viewedFolderId = created.id
                    }
                } else {
                    templatesRepo.updateFolder(currentEditing.id, name, toneRule, rules)
                }
                showFolderDialog = false
                editingFolder = null
            }
        )
    }

    // Delete Folder Confirmation Dialog
    deletingFolder?.let { folder ->
        AlertDialog(
            onDismissRequest = { deletingFolder = null },
            title = { Text("Delete Folder?", fontWeight = FontWeight.Bold) },
            text = {
                val extra = if (folder.isBuiltIn) "\n\nYou can restore the default RK folder anytime from the folder bar." else ""
                Text("Delete \"${folder.name}\" and its ${folder.templates.size} template(s)?$extra")
            },
            confirmButton = {
                Button(
                    onClick = {
                        val wasActive = activeAiFolder?.id == folder.id || settings.activeTemplateFolderId == folder.id
                        templatesRepo.deleteFolder(folder.id)
                        if (wasActive) {
                            syncActiveFolder(null)
                        }
                        if (viewedFolderId == folder.id) {
                            viewedFolderId = null
                        }
                        deletingFolder = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = Color.White
                    )
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingFolder = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Create / Edit Template Dialog
    if (showTemplateDialog && data.folders.isNotEmpty()) {
        val initialPair = editingTemplatePair
        val initialFolderId = initialPair?.first
            ?: newTemplateFolderId?.takeIf { id -> data.folders.any { it.id == id } }
            ?: data.folders.first().id

        TemplateEditorDialog(
            folders = data.folders,
            initialFolderId = initialFolderId,
            initialTemplate = initialPair?.second,
            isDark = isDark,
            onDismiss = {
                showTemplateDialog = false
                editingTemplatePair = null
            },
            onSave = { targetFolderId, title, trigger, body ->
                if (initialPair == null) {
                    val created = templatesRepo.addTemplate(targetFolderId, title, trigger, body)
                    if (created != null) {
                        expandedCardKey = "$targetFolderId:${created.id}"
                    }
                } else {
                    templatesRepo.updateTemplate(
                        folderId = initialPair.first,
                        templateId = initialPair.second.id,
                        title = title,
                        trigger = trigger,
                        body = body
                    )
                    expandedCardKey = "${initialPair.first}:${initialPair.second.id}"
                }
                showTemplateDialog = false
                editingTemplatePair = null
            }
        )
    }

    // Delete Template Confirmation Dialog
    deletingTemplatePair?.let { (folderId, tpl) ->
        AlertDialog(
            onDismissRequest = { deletingTemplatePair = null },
            title = { Text("Delete Template?", fontWeight = FontWeight.Bold) },
            text = { Text("Remove \"${tpl.title}\"? This cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        templatesRepo.deleteTemplate(folderId, tpl.id)
                        if (expandedCardKey == "$folderId:${tpl.id}") {
                            expandedCardKey = null
                        }
                        deletingTemplatePair = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = Color.White
                    )
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingTemplatePair = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun FolderEditorDialog(
    initial: TemplateFolder?,
    onDismiss: () -> Unit,
    onSave: (name: String, toneRule: String, systemRules: List<String>) -> Unit
) {
    var name by remember(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var toneRule by remember(initial?.id) { mutableStateOf(initial?.toneRule.orEmpty()) }
    var rulesText by remember(initial?.id) { mutableStateOf(initial?.systemRules?.joinToString("\n").orEmpty()) }
    var nameError by remember(initial?.id) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initial == null) "Create Folder" else "Edit Folder",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        if (nameError != null && it.isNotBlank()) nameError = null
                    },
                    label = { Text("Folder Name *") },
                    placeholder = { Text("e.g. Sales Outreach, Support, Personal") },
                    singleLine = true,
                    isError = nameError != null,
                    supportingText = nameError?.let { err -> @Composable { Text(err) } },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = toneRule,
                    onValueChange = { toneRule = it },
                    label = { Text("AI Tone Instruction (Optional)") },
                    placeholder = { Text("e.g. Crisp, warm, executive Hinglish/English") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = rulesText,
                    onValueChange = { rulesText = it },
                    label = { Text("System / Never Rules (one per line)") },
                    placeholder = { Text("Never promise revenue\nAlways end with clear next step") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = name.trim()
                    if (cleanName.isEmpty()) {
                        nameError = "Folder name is required"
                        return@Button
                    }
                    val rules = rulesText.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    onSave(cleanName, toneRule.trim(), rules)
                }
            ) {
                Text(if (initial == null) "Create" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun TemplateEditorDialog(
    folders: List<TemplateFolder>,
    initialFolderId: String,
    initialTemplate: TemplateItem?,
    isDark: Boolean,
    onDismiss: () -> Unit,
    onSave: (folderId: String, title: String, trigger: String, body: String) -> Unit
) {
    var selectedFolderId by remember(initialTemplate?.id, initialFolderId) { mutableStateOf(initialFolderId) }
    var title by remember(initialTemplate?.id) { mutableStateOf(initialTemplate?.title.orEmpty()) }
    var trigger by remember(initialTemplate?.id) { mutableStateOf(initialTemplate?.trigger.orEmpty()) }
    var body by remember(initialTemplate?.id) { mutableStateOf(initialTemplate?.body.orEmpty()) }
    var titleError by remember(initialTemplate?.id) { mutableStateOf<String?>(null) }
    var bodyError by remember(initialTemplate?.id) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialTemplate == null) "New Template" else "Edit Template",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (initialTemplate == null && folders.size > 1) {
                    Text(
                        text = "Folder",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        folders.forEach { folder ->
                            FolderFilterPill(
                                label = folder.name,
                                selected = selectedFolderId == folder.id,
                                isDark = isDark,
                                onClick = { selectedFolderId = folder.id }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        if (titleError != null && it.isNotBlank()) titleError = null
                    },
                    label = { Text("Template Title *") },
                    placeholder = { Text("e.g. Cold Pitch") },
                    singleLine = true,
                    isError = titleError != null,
                    supportingText = titleError?.let { err -> @Composable { Text(err) } },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = trigger,
                    onValueChange = { trigger = it },
                    label = { Text("Voice Trigger Phrase (Optional)") },
                    placeholder = { Text("e.g. cold pitch") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = {
                        body = it
                        if (bodyError != null && it.isNotBlank()) bodyError = null
                    },
                    label = { Text("Template Body *") },
                    placeholder = { Text("Hi [Name], ...") },
                    minLines = 4,
                    maxLines = 8,
                    isError = bodyError != null,
                    supportingText = bodyError?.let { err -> @Composable { Text(err) } },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanTitle = title.trim()
                    val cleanBody = body.trim()
                    var valid = true
                    if (cleanTitle.isEmpty()) {
                        titleError = "Title is required"
                        valid = false
                    }
                    if (cleanBody.isEmpty()) {
                        bodyError = "Template body is required"
                        valid = false
                    }
                    if (!valid) return@Button
                    onSave(selectedFolderId, cleanTitle, trigger.trim(), cleanBody)
                }
            ) {
                Text(if (initialTemplate == null) "Create" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
