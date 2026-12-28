package com.flowlolo.keyboard.flowlolo

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun InKeyboardSearchBar(
    searchState: FlowLoLoEngineRuntime.InKeyboardSearchState,
    isDarkSurface: Boolean,
    onAskAi: (String) -> Unit,
    onInsertText: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var query by remember(searchState.seedQuery, searchState.visible) {
        mutableStateOf(searchState.seedQuery)
    }
    LaunchedEffect(searchState.seedQuery) {
        if (query.isBlank() && searchState.seedQuery.isNotBlank()) {
            query = searchState.seedQuery
        }
    }

    val cardBg = if (isDarkSurface) Color(0xFF1A1F2B) else Color(0xFFF3F6FA)
    val fieldBg = if (isDarkSurface) Color(0xFF252B3B) else Color.White
    val borderColor = if (isDarkSurface) Color(0xFF343C50) else Color(0xFFDCE3ED)
    val fgColor = if (isDarkSurface) Color(0xFFF1F5F9) else Color(0xFF111827)
    val mutedColor = if (isDarkSurface) Color(0xFF94A3B8) else Color(0xFF64748B)
    val accent = Color(0xFF7C3AED)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardBg)
            .border(0.75.dp, borderColor, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(fieldBg)
                    .border(0.75.dp, borderColor, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Search",
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search Bing, Google, or Ask AI...",
                            fontSize = 12.sp,
                            color = mutedColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = fgColor, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                        cursorBrush = SolidColor(accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            if (query.isNotBlank()) onAskAi(query)
                        }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear",
                        tint = mutedColor,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { query = "" }
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(fieldBg)
                    .clickable { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close Search",
                    tint = mutedColor,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SearchActionChip(
                label = "Ask AI ✨",
                bgColor = accent,
                textColor = Color.White,
                onClick = { onAskAi(query) }
            )
            SearchActionChip(
                label = "Bing Search",
                bgColor = fieldBg,
                textColor = fgColor,
                borderColor = borderColor,
                onClick = {
                    launchExternalSearch(
                        context = context,
                        url = "https://www.bing.com/search?q=${Uri.encode(query.trim())}"
                    )
                }
            )
            SearchActionChip(
                label = "Google",
                bgColor = fieldBg,
                textColor = fgColor,
                borderColor = borderColor,
                onClick = {
                    launchExternalSearch(
                        context = context,
                        url = "https://www.google.com/search?q=${Uri.encode(query.trim())}"
                    )
                }
            )
            SearchActionChip(
                label = "YouTube",
                bgColor = fieldBg,
                textColor = fgColor,
                borderColor = borderColor,
                onClick = {
                    launchExternalSearch(
                        context = context,
                        url = "https://m.youtube.com/results?search_query=${Uri.encode(query.trim())}"
                    )
                }
            )
        }

        if (searchState.isLoadingAi) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 2.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = accent)
                Text("Thinking...", fontSize = 11.sp, color = mutedColor, maxLines = 1)
            }
        } else if (!searchState.aiError.isNullOrBlank()) {
            Text(
                text = searchState.aiError,
                fontSize = 11.sp,
                color = if (isDarkSurface) Color(0xFFFCA5A5) else Color(0xFFB91C1C),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        } else if (!searchState.aiAnswer.isNullOrBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(fieldBg)
                    .border(0.75.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = searchState.aiAnswer,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = fgColor,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SearchActionChip(
                        label = "Copy",
                        bgColor = cardBg,
                        textColor = mutedColor,
                        borderColor = borderColor,
                        onClick = {
                            runCatching {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("FlowLoLo AI", searchState.aiAnswer))
                                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                    Spacer(Modifier.width(6.dp))
                    SearchActionChip(
                        label = "Insert ↵",
                        bgColor = accent,
                        textColor = Color.White,
                        onClick = { onInsertText(searchState.aiAnswer) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchActionChip(
    label: String,
    bgColor: Color,
    textColor: Color,
    borderColor: Color = Color.Transparent,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bgColor)
            .border(0.75.dp, borderColor, RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(horizontal = 11.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

private fun launchExternalSearch(context: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "Open browser to view search results", Toast.LENGTH_SHORT).show()
    }
}

private data class QuickEmojiToken(val glyph: String, val tags: String, val category: Int)

private val QUICK_EMOJI_CATALOG = listOf(
    // 0 = Popular / Reactions
    QuickEmojiToken("😂", "laugh funny lol haha comedy", 0),
    QuickEmojiToken("❤️", "love heart red pyaar", 0),
    QuickEmojiToken("🙏", "namaste please thanks namaskar", 0),
    QuickEmojiToken("🔥", "fire lit awesome mast", 0),
    QuickEmojiToken("👍", "ok yes thumbs good nice", 0),
    QuickEmojiToken("😍", "heart eyes crush wow cute", 0),
    QuickEmojiToken("😭", "cry sad tears emotional", 0),
    QuickEmojiToken("🥳", "party birthday congrats celebration", 0),
    QuickEmojiToken("✨", "sparkle magic clean shine", 0),
    QuickEmojiToken("😎", "cool swag sunglasses", 0),
    QuickEmojiToken("🤔", "think hmm question doubt", 0),
    QuickEmojiToken("🙌", "hands praise cheer hurray", 0),
    QuickEmojiToken("💯", "100 perfect agreed sach", 0),
    QuickEmojiToken("🤝", "handshake deal agree partner", 0),
    QuickEmojiToken("🎉", "confetti celebrate win", 0),
    QuickEmojiToken("🤩", "starstruck amazed wow", 0),
    QuickEmojiToken("🫶", "heart hands care support", 0),
    QuickEmojiToken("🫂", "hug comfort friend", 0),
    QuickEmojiToken("🫡", "salute yes sir respect", 0),
    QuickEmojiToken("🇮🇳", "india bharat flag tiranga", 0),
    QuickEmojiToken("🚀", "rocket launch fast grow", 0),
    QuickEmojiToken("💼", "work office business job", 0),
    QuickEmojiToken("💰", "money cash payment salary", 0),
    QuickEmojiToken("☕", "coffee chai tea break", 0),
    // 1 = Kaomoji / Emoticons
    QuickEmojiToken("¯\\_(ツ)_/¯", "shrug whatever dunno kaomoji", 1),
    QuickEmojiToken("(╯°□°)╯︵┻━┻", "table flip angry rage kaomoji", 1),
    QuickEmojiToken("┬─┬ノ(º_ºノ)", "put table back calm kaomoji", 1),
    QuickEmojiToken("(づ｡◕‿‿◕｡)づ", "hug cute love kaomoji", 1),
    QuickEmojiToken("(⌐■_■)", "cool deal sunglasses kaomoji", 1),
    QuickEmojiToken("(ﾉ◕ヮ◕)ﾉ*:･ﾟ✧", "magic happy yay kaomoji", 1),
    QuickEmojiToken("ʕ•ᴥ•ʔ", "bear cute animal kaomoji", 1),
    QuickEmojiToken("(☞ﾟヮﾟ)☞", "point finger nice kaomoji", 1),
    QuickEmojiToken("(ง •̀_•́)ง", "fight ready energy kaomoji", 1),
    QuickEmojiToken("ಠ_ಠ", "stare look disapprove kaomoji", 1),
    QuickEmojiToken("(≧◡≦)", "smile happy blush kaomoji", 1),
    QuickEmojiToken("♡(ŐωŐ人)", "love please beg cute kaomoji", 1),
    // 2 = Vibes / Status Stickers & Combos
    QuickEmojiToken("☕✨", "morning chai vibe work", 2),
    QuickEmojiToken("🔥🚀", "launch growth hustle vibe", 2),
    QuickEmojiToken("🙏❤️", "thank you gratitude dil", 2),
    QuickEmojiToken("🎂🥳", "happy birthday wishes cake", 2),
    QuickEmojiToken("✅📌", "done noted checklist ok", 2),
    QuickEmojiToken("📞💬", "call message reply whatsapp", 2),
    QuickEmojiToken("🌙✨", "good night sleep moon", 2),
    QuickEmojiToken("☀️🙏", "good morning suprabhat sun", 2),
    QuickEmojiToken("💡⚡", "idea smart fast brainstorm", 2),
    QuickEmojiToken("🏆🥇", "winner first champion", 2),
    // 3 = Symbols & Punctuation Art
    QuickEmojiToken("✓", "tick check done yes", 3),
    QuickEmojiToken("→", "arrow right next", 3),
    QuickEmojiToken("•", "bullet point list", 3),
    QuickEmojiToken("₹", "rupee inr money price", 3),
    QuickEmojiToken("★", "star favorite rating", 3),
    QuickEmojiToken("⚡", "bolt fast power instant", 3),
    QuickEmojiToken("⚠️", "warning alert careful", 3),
    QuickEmojiToken("🔒", "lock private safe security", 3),
    QuickEmojiToken("📌", "pin important save", 3),
    QuickEmojiToken("™", "trademark brand", 3)
)

@Composable
fun UpgradedEmojiDrawer(
    isDarkSurface: Boolean,
    onInsertEmoji: (String) -> Unit,
    onOpenFullEmojiKeyboard: () -> Unit,
    onClose: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedTab by remember { mutableIntStateOf(0) }

    val cardBg = if (isDarkSurface) Color(0xFF1A1F2B) else Color(0xFFF3F6FA)
    val fieldBg = if (isDarkSurface) Color(0xFF252B3B) else Color.White
    val borderColor = if (isDarkSurface) Color(0xFF343C50) else Color(0xFFDCE3ED)
    val fgColor = if (isDarkSurface) Color(0xFFF1F5F9) else Color(0xFF111827)
    val mutedColor = if (isDarkSurface) Color(0xFF94A3B8) else Color(0xFF64748B)
    val accent = Color(0xFF7C3AED)

    val filtered = remember(query, selectedTab) {
        val q = query.trim().lowercase()
        if (q.isNotEmpty()) {
            QUICK_EMOJI_CATALOG.filter { it.tags.contains(q) || it.glyph.contains(q) }
        } else {
            QUICK_EMOJI_CATALOG.filter { it.category == selectedTab }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardBg)
            .border(0.75.dp, borderColor, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(fieldBg)
                    .border(0.75.dp, borderColor, RoundedCornerShape(10.dp))
                    .padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text("Search emoji / kaomoji...", fontSize = 11.sp, color = mutedColor, maxLines = 1)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = fgColor, fontSize = 12.sp),
                        cursorBrush = SolidColor(accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            SearchActionChip(
                label = "All Emojis ⊞",
                bgColor = accent,
                textColor = Color.White,
                onClick = onOpenFullEmojiKeyboard
            )
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(fieldBg)
                    .clickable { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = mutedColor, modifier = Modifier.size(15.dp))
            }
        }

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("Popular", "Kaomoji (ツ)", "Vibes ✨", "Symbols").forEachIndexed { idx, title ->
                val active = query.isBlank() && selectedTab == idx
                SearchActionChip(
                    label = title,
                    bgColor = if (active) accent.copy(alpha = 0.16f) else fieldBg,
                    textColor = if (active) accent else fgColor,
                    borderColor = if (active) accent else borderColor,
                    onClick = {
                        query = ""
                        selectedTab = idx
                    }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (filtered.isEmpty()) {
                Text("No match — tap All Emojis ⊞", fontSize = 11.sp, color = mutedColor, modifier = Modifier.padding(vertical = 6.dp))
            } else {
                filtered.forEach { item ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(fieldBg)
                            .border(0.75.dp, borderColor, RoundedCornerShape(10.dp))
                            .clickable { onInsertEmoji(item.glyph) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = item.glyph,
                            fontSize = if (item.category == 1) 13.sp else 18.sp,
                            color = fgColor,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CompactOfflineModelRow(
    spec: SpeechModelSpec,
    isSelected: Boolean,
    installed: Boolean,
    isDownloading: Boolean,
    progressPercent: Int?,
    downloadedMb: Int,
    lowRamWarn: Boolean,
    failMessage: String?,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected && installed) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isSelected && installed) 1.25.dp else 0.75.dp,
                color = if (isSelected && installed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(enabled = installed && !isSelected) { onSelect() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = spec.displayName,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (spec.recommended) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = "Best",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    Text(
                        text = "${spec.sizeMb} MB · ${spec.languages}${if (lowRamWarn) " · Heavy RAM" else ""}",
                        fontSize = 11.sp,
                        color = if (lowRamWarn) Color(0xFFD97706) else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (isDownloading) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${progressPercent ?: 0}%",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        SearchActionChip(
                            label = "Pause",
                            bgColor = MaterialTheme.colorScheme.surfaceVariant,
                            textColor = MaterialTheme.colorScheme.onSurface,
                            onClick = onCancel
                        )
                    }
                } else if (installed) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.clickable(enabled = !isSelected) { onSelect() }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                                Text(
                                    text = if (isSelected) "Active" else "Use",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                                .clickable { onDelete() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete pack",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.clickable { onDownload() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Get",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            if (isDownloading) {
                LinearProgressIndicator(
                    progress = { ((progressPercent ?: 0).coerceIn(0, 100) / 100f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
                Text(
                    text = "$downloadedMb / ${spec.sizeMb} MB",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (!failMessage.isNullOrBlank()) {
                Text(
                    text = "Retry: $failMessage",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
