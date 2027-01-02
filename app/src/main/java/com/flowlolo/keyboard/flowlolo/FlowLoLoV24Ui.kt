package com.flowlolo.keyboard.flowlolo

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backspace
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Keyboard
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flowlolo.keyboard.keyboard.emoji.RecentEmojis
import com.flowlolo.keyboard.latin.settings.Settings
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Repeats an action on press-and-hold with progressive acceleration (380ms initial hold,
 * then 62ms ticks speeding up to 32ms ticks) and cancels immediately on finger lift.
 */
fun Modifier.repeatOnPress(
    enabled: Boolean = true,
    onStep: (repeatCount: Int) -> Unit
): Modifier = composed {
    val latestOnStep by rememberUpdatedState(onStep)
    val scope = rememberCoroutineScope()
    if (!enabled) {
        this
    } else {
        pointerInput(Unit) {
            detectTapGestures(
                onPress = {
                    var job: Job? = null
                    try {
                        latestOnStep(0)
                        job = scope.launch {
                            delay(380L)
                            var repeat = 1
                            while (true) {
                                latestOnStep(repeat)
                                val stepDelayMs = if (repeat >= 12) 32L else 62L
                                repeat++
                                delay(stepDelayMs)
                            }
                        }
                        tryAwaitRelease()
                    } finally {
                        job?.cancel()
                    }
                }
            )
        }
    }
}

@Composable
fun InKeyboardSearchBar(
    searchState: FlowLoLoEngineRuntime.InKeyboardSearchState,
    query: String,
    isCapturingTyping: Boolean,
    isDarkSurface: Boolean,
    onToggleCapture: (Boolean) -> Unit,
    onBackspaceQuery: () -> Unit,
    onClearQuery: () -> Unit,
    onPasteQuery: () -> Unit,
    onAskAi: (String) -> Unit,
    onInsertText: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current

    val cardBg = if (isDarkSurface) Color(0xFF1A1F2B) else Color(0xFFF3F6FA)
    val fieldBg = if (isDarkSurface) Color(0xFF252B3B) else Color.White
    val borderColor = if (isDarkSurface) Color(0xFF343C50) else Color(0xFFDCE3ED)
    val fgColor = if (isDarkSurface) Color(0xFFF1F5F9) else Color(0xFF111827)
    val mutedColor = if (isDarkSurface) Color(0xFF94A3B8) else Color(0xFF64748B)
    val accent = Color(0xFF7C3AED)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(cardBg)
            .border(0.75.dp, borderColor, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(fieldBg)
                    .border(
                        width = if (isCapturingTyping) 1.5.dp else 0.75.dp,
                        color = if (isCapturingTyping) accent else borderColor,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable { onToggleCapture(!isCapturingTyping) }
                    .padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Search",
                    tint = accent,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = when {
                        query.isNotEmpty() -> if (isCapturingTyping) "$query|" else query
                        isCapturingTyping -> "Type below to search..."
                        else -> "Tap here to type query..."
                    },
                    fontSize = 12.sp,
                    fontWeight = if (query.isNotEmpty()) FontWeight.Medium else FontWeight.Normal,
                    color = if (query.isNotEmpty()) fgColor else mutedColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Rounded.ContentPaste,
                    contentDescription = "Paste to search",
                    tint = mutedColor,
                    modifier = Modifier
                        .size(15.dp)
                        .clickable { onPasteQuery() }
                )
                if (query.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Backspace,
                        contentDescription = "Backspace",
                        tint = mutedColor,
                        modifier = Modifier
                            .size(18.dp)
                            .repeatOnPress { onBackspaceQuery() }
                    )
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear",
                        tint = mutedColor,
                        modifier = Modifier
                            .size(15.dp)
                            .clickable { onClearQuery() }
                    )
                }
            }
            SearchActionChip(
                label = if (isCapturingTyping) "App" else "Search",
                bgColor = if (isCapturingTyping) accent.copy(alpha = 0.14f) else fieldBg,
                textColor = if (isCapturingTyping) accent else fgColor,
                borderColor = borderColor,
                onClick = { onToggleCapture(!isCapturingTyping) }
            )
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(fieldBg)
                    .clickable { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close Search",
                    tint = mutedColor,
                    modifier = Modifier.size(15.dp)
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
                onClick = { onAskAi(query.trim().ifBlank { searchState.seedQuery }) }
            )
            SearchActionChip(
                label = "Bing Search",
                bgColor = fieldBg,
                textColor = fgColor,
                borderColor = borderColor,
                onClick = {
                    val q = query.trim().ifBlank { searchState.seedQuery }
                    launchExternalSearch(
                        context = context,
                        url = "https://www.bing.com/search?q=${Uri.encode(q)}"
                    )
                }
            )
            SearchActionChip(
                label = "Google",
                bgColor = fieldBg,
                textColor = fgColor,
                borderColor = borderColor,
                onClick = {
                    val q = query.trim().ifBlank { searchState.seedQuery }
                    launchExternalSearch(
                        context = context,
                        url = "https://www.google.com/search?q=${Uri.encode(q)}"
                    )
                }
            )
            SearchActionChip(
                label = "YouTube",
                bgColor = fieldBg,
                textColor = fgColor,
                borderColor = borderColor,
                onClick = {
                    val q = query.trim().ifBlank { searchState.seedQuery }
                    launchExternalSearch(
                        context = context,
                        url = "https://m.youtube.com/results?search_query=${Uri.encode(q)}"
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
            .padding(horizontal = 10.dp, vertical = 4.dp),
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

private val KAOMOJI_SUB_TABS = listOf("All", "Happy", "Love", "Shrug", "Angry", "Cute", "Sad")
private val ART_SUB_TABS = listOf("All", "Vibes", "Wishes", "Love", "Borders")
private val STICKER_SUB_TABS = listOf("All", "Indian", "Reactions", "Wishes", "Work", "Gen-Z")
private val GIF_SUB_TABS = listOf("All", "Reactions", "Desi", "Love", "Celebrate", "Memes", "Work")
private val VIBES_SUB_TABS = listOf("All", "Love", "Energy", "Desi", "Celebrate")

@Composable
fun UpgradedEmojiDrawer(
    query: String,
    isCapturingTyping: Boolean,
    isShowingNativeEmojiPanel: Boolean = false,
    isDarkSurface: Boolean,
    onToggleCapture: (Boolean) -> Unit,
    onClearQuery: () -> Unit,
    onBackspaceQuery: () -> Unit,
    onPasteQuery: () -> Unit,
    onDeleteInApp: () -> Unit,
    onInsertEmoji: (String) -> Unit,
    onInsertGifUri: (Uri, String) -> Unit,
    onOpenFullEmojiKeyboard: () -> Unit,
    onSwitchToQwerty: () -> Unit = onOpenFullEmojiKeyboard,
    onClose: () -> Unit,
    onInsertStickerUri: ((Uri, String) -> Unit)? = null,
    onInsertStickerContent: ((Uri, String, String) -> Unit)? = null,
    onInsertGifContent: ((Uri, String, String) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isLandscapeShort = LocalConfiguration.current.screenHeightDp < 460

    var selectedTab by remember { mutableStateOf(RichMediaTab.EMOJI) }
    var searchExpanded by remember { mutableStateOf(false) }

    var recentsVersion by remember { mutableIntStateOf(0) }
    val initialRecents = remember {
        runCatching { RecentEmojis.get().toList() }.getOrDefault(emptyList())
    }
    var selectedEmojiCat by remember {
        mutableStateOf(
            if (initialRecents.isNotEmpty()) EmojiCategoryTab.RECENTS else EmojiCategoryTab.SMILEYS
        )
    }
    var kaomojiSubTab by remember { mutableStateOf("All") }
    var artSubTab by remember { mutableStateOf("All") }
    var stickerSubTab by remember { mutableStateOf("All") }
    var gifSubTab by remember { mutableStateOf("All") }
    var vibesSubTab by remember { mutableStateOf("All") }

    val loadedAssetEmojis = remember { mutableStateMapOf<EmojiCategoryTab, List<String>>() }
    LaunchedEffect(selectedTab, selectedEmojiCat) {
        val targetCat = when {
            selectedTab == RichMediaTab.EMOJI && selectedEmojiCat != EmojiCategoryTab.RECENTS -> selectedEmojiCat
            selectedTab == RichMediaTab.VIBES -> EmojiCategoryTab.HEART_VIBES
            else -> null
        }
        if (targetCat != null && !loadedAssetEmojis.containsKey(targetCat)) {
            val loaded = FlowLoLoMediaCatalog.loadCategoryEmojis(context, targetCat)
            loadedAssetEmojis[targetCat] = loaded
        }
    }

    val hasKlipyKey = remember { KlipyGifClient.hasKlipyKey(context) }
    var klipyGifs by remember { mutableStateOf<List<AnimatedGifItem>>(emptyList()) }
    var isLoadingKlipy by remember { mutableStateOf(false) }

    val searchOpen = searchExpanded || isCapturingTyping || query.isNotEmpty()
    LaunchedEffect(selectedTab, query, gifSubTab, searchOpen, hasKlipyKey) {
        if (!hasKlipyKey || (selectedTab != RichMediaTab.GIF && !(searchOpen && query.isNotBlank()))) {
            if (!hasKlipyKey) klipyGifs = emptyList()
            isLoadingKlipy = false
            return@LaunchedEffect
        }
        if (query.isNotBlank()) delay(280L)
        isLoadingKlipy = true
        klipyGifs = runCatching {
            KlipyGifClient.searchOrTrending(context, query, gifSubTab)
        }.getOrDefault(emptyList())
        isLoadingKlipy = false
    }

    // Refresh recents when entering RECENTS or after inserting an emoji from other categories
    val recentEmojis = remember(selectedEmojiCat, recentsVersion) {
        runCatching { RecentEmojis.get().filter { it.isNotEmpty() }.distinct() }.getOrDefault(emptyList())
    }

    val recordAndInsertEmoji: (String) -> Unit = { glyph ->
        val isIncognito = runCatching { Settings.getValues().mIncognitoModeEnabled }.getOrDefault(false)
        if (!isIncognito) {
            runCatching { RecentEmojis.add(glyph) }
            if (selectedEmojiCat != EmojiCategoryTab.RECENTS) {
                recentsVersion++
            }
        }
        onInsertEmoji(glyph)
    }

    val sendSticker: (StickerItem, Uri, String) -> Unit = { item, uri, mime ->
        val isIncognito = runCatching { Settings.getValues().mIncognitoModeEnabled }.getOrDefault(false)
        if (!isIncognito) {
            runCatching { RecentEmojis.addRecentSticker(item.id) }
        }
        val fallback = "${item.emoji} ${item.caption}"
        when {
            onInsertStickerContent != null -> onInsertStickerContent(uri, mime, fallback)
            onInsertStickerUri != null -> onInsertStickerUri(uri, fallback)
            else -> onInsertEmoji(fallback)
        }
    }

    val sendGif: (AnimatedGifItem, Uri, String) -> Unit = { item, uri, mime ->
        val fallback = if (item.isKlipy && !item.remoteGifUrl.isNullOrBlank()) {
            item.remoteGifUrl
        } else {
            item.emoji
        }
        if (onInsertGifContent != null) {
            onInsertGifContent(uri, mime, fallback)
        } else {
            onInsertGifUri(uri, fallback)
        }
    }

    val cardBg = if (isDarkSurface) Color(0xFF1A1F2B) else Color(0xFFF3F6FA)
    val fieldBg = if (isDarkSurface) Color(0xFF252B3B) else Color.White
    val borderColor = if (isDarkSurface) Color(0xFF343C50) else Color(0xFFDCE3ED)
    val fgColor = if (isDarkSurface) Color(0xFFF1F5F9) else Color(0xFF111827)
    val mutedColor = if (isDarkSurface) Color(0xFF94A3B8) else Color(0xFF64748B)
    val accent = Color(0xFF7C3AED)

    val bodyHeight = when {
        isLandscapeShort -> 124.dp
        searchOpen -> 170.dp
        else -> 204.dp
    }

    val allLoadedEmojiPool = remember(loadedAssetEmojis.size) {
        loadedAssetEmojis.values.flatten().filter { it.isNotEmpty() }.distinct()
    }
    val currentEmojiList = remember(selectedEmojiCat, recentEmojis, loadedAssetEmojis[selectedEmojiCat]) {
        if (selectedEmojiCat == EmojiCategoryTab.RECENTS) {
            recentEmojis
        } else {
            FlowLoLoMediaCatalog.filterEmojis(
                query = "",
                category = selectedEmojiCat,
                loadedCategoryEmojis = loadedAssetEmojis[selectedEmojiCat]
            ).filter { it.isNotEmpty() }.distinct()
        }
    }
    val vibesEmojis = remember(loadedAssetEmojis[EmojiCategoryTab.HEART_VIBES]) {
        FlowLoLoMediaCatalog.filterEmojis(
            query = "",
            category = EmojiCategoryTab.HEART_VIBES,
            loadedCategoryEmojis = loadedAssetEmojis[EmojiCategoryTab.HEART_VIBES]
        ).filter { it.isNotEmpty() }.distinct()
    }

    val searchEmojis = remember(query, allLoadedEmojiPool) {
        if (query.isBlank()) emptyList()
        else FlowLoLoMediaCatalog.filterEmojis(query, null, allLoadedEmojiPool)
            .filter { it.isNotEmpty() }
            .distinct()
    }
    val searchKaomoji = remember(query, kaomojiSubTab) {
        FlowLoLoMediaCatalog.filterKaomoji(query, kaomojiSubTab)
    }
    val searchArt = remember(query, artSubTab) {
        FlowLoLoMediaCatalog.filterEmojiArt(query, artSubTab)
    }
    val searchStickers = remember(query, stickerSubTab) {
        FlowLoLoMediaCatalog.filterStickers(query, stickerSubTab)
    }
    val searchVibes = remember(query, vibesSubTab) {
        FlowLoLoMediaCatalog.filterVibes(query, vibesSubTab)
    }
    val localGifs = remember(query, gifSubTab) {
        FlowLoLoMediaCatalog.filterGifs(query, gifSubTab)
    }
    val searchGifs = remember(klipyGifs, localGifs) {
        if (klipyGifs.isEmpty()) localGifs
        else (klipyGifs + localGifs).distinctBy { it.gifUrl }.distinctBy { it.hexCode }
    }

    // FIX 7: When QWERTY capture is active, collapse completely into ONE 44dp horizontal strip
    // positioned DIRECTLY ABOVE the compact search bar (zero 118dp bloat covering 75% of screen!).
    if (isCapturingTyping) {
        val quickStarterEmojis = remember(recentEmojis) {
            (recentEmojis + FlowLoLoMediaCatalog.curatedEmojisForCategory(EmojiCategoryTab.SMILEYS) +
                FlowLoLoMediaCatalog.curatedEmojisForCategory(EmojiCategoryTab.HEART_VIBES))
                .filter { it.isNotEmpty() }
                .distinct()
                .take(24)
        }
        val totalMatches = searchEmojis.size + searchKaomoji.size + searchArt.size +
            searchStickers.size + searchGifs.size + searchVibes.size
        val orderedStripTabs = remember(selectedTab) {
            listOf(selectedTab) + RichMediaTab.entries.filter { it != selectedTab }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(cardBg)
                .border(0.75.dp, borderColor, RoundedCornerShape(14.dp))
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Strictly 44dp 1-row horizontal scrollable results strip directly above Search bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                when {
                    query.isBlank() -> {
                        LazyRow(
                            modifier = Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            contentPadding = PaddingValues(horizontal = 2.dp)
                        ) {
                            rowItems(quickStarterEmojis, key = { "qs_$it" }) { glyph ->
                                EmojiGridCell(
                                    glyph = glyph,
                                    onClick = { recordAndInsertEmoji(glyph) }
                                )
                            }
                        }
                    }
                    totalMatches == 0 && isLoadingKlipy -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = accent
                            )
                            Text(
                                text = "Searching GIFs...",
                                fontSize = 12.sp,
                                color = mutedColor,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    totalMatches == 0 -> {
                        Text(
                            text = "No matching emojis — keep typing",
                            fontSize = 12.sp,
                            color = mutedColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp)
                        )
                    }
                    else -> {
                        LazyRow(
                            modifier = Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            contentPadding = PaddingValues(horizontal = 2.dp)
                        ) {
                            orderedStripTabs.forEach { tab ->
                                when (tab) {
                                    RichMediaTab.EMOJI -> rowItems(searchEmojis.take(24), key = { "re_$it" }) { glyph ->
                                        EmojiGridCell(glyph = glyph, onClick = { recordAndInsertEmoji(glyph) })
                                    }
                                    RichMediaTab.VIBES -> rowItems(searchVibes.take(6), key = { "rv_${it.id}" }) { vibe ->
                                        CompactStripChip(
                                            label = "${vibe.combo} ${vibe.title}",
                                            fieldBg = fieldBg,
                                            borderColor = borderColor,
                                            fgColor = fgColor,
                                            onClick = { onInsertEmoji(vibe.combo) }
                                        )
                                    }
                                    RichMediaTab.STICKERS -> rowItems(searchStickers.take(6), key = { "rs_${it.id}" }) { item ->
                                        CompactStickerStripChip(
                                            item = item,
                                            fieldBg = fieldBg,
                                            borderColor = borderColor,
                                            fgColor = fgColor,
                                            onClick = {
                                                scope.launch {
                                                    val preferWebp = onInsertStickerContent != null
                                                    val uri = FlowLoLoMediaCatalog.ensureStickerContentUri(context, item, preferWebp)
                                                    val mime = FlowLoLoMediaCatalog.stickerMimeType(preferWebp)
                                                    if (uri != null) {
                                                        sendSticker(item, uri, mime)
                                                    } else {
                                                        onInsertEmoji("${item.emoji} ${item.caption}")
                                                    }
                                                }
                                            }
                                        )
                                    }
                                    RichMediaTab.KAOMOJI -> rowItems(searchKaomoji.take(6), key = { "rk_${it.glyph}" }) { item ->
                                        CompactStripChip(
                                            label = item.glyph,
                                            fieldBg = fieldBg,
                                            borderColor = borderColor,
                                            fgColor = fgColor,
                                            onClick = { onInsertEmoji(item.glyph) }
                                        )
                                    }
                                    RichMediaTab.ART -> rowItems(searchArt.take(4), key = { "ra_${it.title}" }) { item ->
                                        CompactStripChip(
                                            label = item.title,
                                            fieldBg = fieldBg,
                                            borderColor = borderColor,
                                            fgColor = fgColor,
                                            onClick = { onInsertEmoji(item.art) }
                                        )
                                    }
                                    RichMediaTab.GIF -> rowItems(searchGifs.take(8), key = { "rg_${it.hexCode}" }) { item ->
                                        CompactStripChip(
                                            label = "${item.emoji} ${item.title}",
                                            badge = if (item.isKlipy) "KLIPY" else "GIF",
                                            isDarkSurface = isDarkSurface,
                                            fieldBg = fieldBg,
                                            borderColor = accent.copy(alpha = 0.4f),
                                            fgColor = fgColor,
                                            onClick = {
                                                scope.launch {
                                                    val result = FlowLoLoMediaCatalog.ensureGifContentWithMime(context, item)
                                                    if (result != null) {
                                                        sendGif(item, result.first, result.second)
                                                    } else {
                                                        onInsertEmoji(item.emoji)
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Compact 34dp Search emojis bar directly above QWERTY with ← back and → expand buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(fieldBg)
                    .border(1.5.dp, accent, RoundedCornerShape(10.dp))
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            searchExpanded = false
                            onToggleCapture(false)
                            onClearQuery()
                            if (!isShowingNativeEmojiPanel) {
                                onOpenFullEmojiKeyboard()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to emojis",
                        tint = fgColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Icon(Icons.Rounded.Search, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                Text(
                    text = when {
                        query.isNotEmpty() -> "$query|"
                        selectedTab == RichMediaTab.GIF && hasKlipyKey -> "Search KLIPY GIFs..."
                        else -> "Search emojis"
                    },
                    fontSize = 11.sp,
                    color = if (query.isNotEmpty()) fgColor else mutedColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Rounded.ContentPaste,
                    contentDescription = "Paste query",
                    tint = mutedColor,
                    modifier = Modifier
                        .size(16.dp)
                        .clickable { onPasteQuery() }
                )
                if (query.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Backspace,
                        contentDescription = "Backspace query",
                        tint = mutedColor,
                        modifier = Modifier
                            .size(16.dp)
                            .repeatOnPress { onBackspaceQuery() }
                    )
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        tint = mutedColor,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { onClearQuery() }
                    )
                }
                // Right-side → expand button (replaces "Browse" pill) -> expands matches into full grid
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(chipContainerColor(true, isDarkSurface))
                        .clickable {
                            onToggleCapture(false)
                            searchExpanded = query.isNotBlank()
                            if (!isShowingNativeEmojiPanel) {
                                onOpenFullEmojiKeyboard()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "Expand results",
                        tint = chipTextColor(true, isDarkSurface),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cardBg)
            .border(0.75.dp, borderColor, RoundedCornerShape(14.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // 1) Strictly 40dp Top Bar: [ <- | Emoji | :-) | Art | Stickers | GIF | Vibes | Search ]
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(fieldBg)
                    .border(0.75.dp, borderColor, RoundedCornerShape(10.dp))
                    .clickable {
                        if (searchOpen) {
                            searchExpanded = false
                            onToggleCapture(false)
                            onClearQuery()
                        } else {
                            searchExpanded = false
                            onClose()
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = if (searchOpen) "Back to browsing" else "Back to ABC",
                    tint = fgColor,
                    modifier = Modifier.size(16.dp)
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RichMediaTab.entries.forEach { tab ->
                    val isSelected = selectedTab == tab
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(chipContainerColor(isSelected, isDarkSurface))
                            .border(
                                width = 1.dp,
                                color = chipBorderColor(isSelected, isDarkSurface),
                                shape = RoundedCornerShape(15.dp)
                            )
                            .clickable { selectedTab = tab }
                            .padding(horizontal = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tab.label,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                            color = chipTextColor(isSelected, isDarkSurface),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(chipContainerColor(searchOpen, isDarkSurface))
                    .border(
                        width = 1.dp,
                        color = chipBorderColor(searchOpen, isDarkSurface),
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable {
                        if (!searchOpen) {
                            searchExpanded = true
                            onToggleCapture(true)
                        } else {
                            searchExpanded = false
                            onToggleCapture(false)
                            onClearQuery()
                            if (!isShowingNativeEmojiPanel) {
                                onOpenFullEmojiKeyboard()
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Search Media",
                    tint = chipTextColor(searchOpen, isDarkSurface),
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Expanded Search Box (tap to re-enter QWERTY capture; X clears & returns to normal browse)
        if (searchOpen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(fieldBg)
                    .border(0.75.dp, borderColor, RoundedCornerShape(10.dp))
                    .clickable { onToggleCapture(true) }
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                Text(
                    text = when {
                        query.isNotEmpty() -> query
                        selectedTab == RichMediaTab.GIF && hasKlipyKey -> "Tap to search KLIPY GIFs..."
                        else -> "Search emojis"
                    },
                    fontSize = 11.sp,
                    color = if (query.isNotEmpty()) fgColor else mutedColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Rounded.ContentPaste,
                    contentDescription = "Paste query",
                    tint = mutedColor,
                    modifier = Modifier
                        .size(16.dp)
                        .clickable { onPasteQuery() }
                )
                if (query.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Backspace,
                        contentDescription = "Backspace query",
                        tint = mutedColor,
                        modifier = Modifier
                            .size(16.dp)
                            .repeatOnPress { onBackspaceQuery() }
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Clear search",
                    tint = mutedColor,
                    modifier = Modifier
                        .size(16.dp)
                        .clickable {
                            onClearQuery()
                            searchExpanded = false
                            onToggleCapture(false)
                        }
                )
            }
        }

        // 2) Body (~204dp standard browse height)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(bodyHeight)
        ) {
            if (query.isNotBlank()) {
                val totalMatches = searchEmojis.size + searchKaomoji.size + searchArt.size +
                    searchStickers.size + searchGifs.size + searchVibes.size
                if (totalMatches == 0) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (isLoadingKlipy) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = accent)
                            Spacer(Modifier.height(6.dp))
                            Text("Searching KLIPY GIFs...", fontSize = 12.sp, color = mutedColor)
                        } else {
                            Text(
                                text = "No matches for \"${query.trim()}\"",
                                fontSize = 12.sp,
                                color = mutedColor
                            )
                            Spacer(Modifier.height(6.dp))
                            SearchActionChip(
                                label = "Clear filter",
                                bgColor = chipContainerColor(false, isDarkSurface),
                                textColor = chipTextColor(false, isDarkSurface),
                                borderColor = chipBorderColor(false, isDarkSurface),
                                onClick = {
                                    onClearQuery()
                                    searchExpanded = false
                                }
                            )
                        }
                    }
                } else {
                    // Unified 8-column grid: Emojis take 1 col (8/row), rich cards take 4 cols (2/row)
                    val orderedTabs = remember(selectedTab) {
                        listOf(selectedTab) + RichMediaTab.entries.filter { it != selectedTab }
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(8),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        orderedTabs.forEach { sectionTab ->
                            when (sectionTab) {
                                RichMediaTab.EMOJI -> if (searchEmojis.isNotEmpty()) {
                                    item(key = "hdr_emoji", span = { GridItemSpan(8) }) {
                                        MediaSectionHeader("Emoji (${searchEmojis.size})", mutedColor)
                                    }
                                    items(searchEmojis, key = { "sem_$it" }) { glyph ->
                                        EmojiGridCell(glyph = glyph, onClick = { recordAndInsertEmoji(glyph) })
                                    }
                                }
                                RichMediaTab.VIBES -> if (searchVibes.isNotEmpty()) {
                                    item(key = "hdr_vibes", span = { GridItemSpan(8) }) {
                                        MediaSectionHeader("Vibes (${searchVibes.size})", mutedColor)
                                    }
                                    items(searchVibes, key = { "svb_${it.id}" }, span = { GridItemSpan(4) }) { item ->
                                        VibeQuickInsertCard(
                                            item = item,
                                            fieldBg = fieldBg,
                                            borderColor = borderColor,
                                            fgColor = fgColor,
                                            mutedColor = mutedColor,
                                            onClick = { onInsertEmoji(item.combo) }
                                        )
                                    }
                                }
                                RichMediaTab.KAOMOJI -> if (searchKaomoji.isNotEmpty()) {
                                    item(key = "hdr_kaomoji", span = { GridItemSpan(8) }) {
                                        MediaSectionHeader("Kaomoji (${searchKaomoji.size})", mutedColor)
                                    }
                                    items(searchKaomoji, key = { "skm_${it.glyph}" }, span = { GridItemSpan(4) }) { item ->
                                        KaomojiGridCard(
                                            item = item,
                                            fieldBg = fieldBg,
                                            borderColor = borderColor,
                                            fgColor = fgColor,
                                            mutedColor = mutedColor,
                                            onClick = { onInsertEmoji(item.glyph) }
                                        )
                                    }
                                }
                                RichMediaTab.ART -> if (searchArt.isNotEmpty()) {
                                    item(key = "hdr_art", span = { GridItemSpan(8) }) {
                                        MediaSectionHeader("Emoji Art (${searchArt.size})", mutedColor)
                                    }
                                    items(searchArt, key = { "sart_${it.title}" }, span = { GridItemSpan(4) }) { item ->
                                        EmojiArtGridCard(
                                            item = item,
                                            fieldBg = fieldBg,
                                            borderColor = borderColor,
                                            fgColor = fgColor,
                                            mutedColor = mutedColor,
                                            onClick = { onInsertEmoji(item.art) }
                                        )
                                    }
                                }
                                RichMediaTab.STICKERS -> if (searchStickers.isNotEmpty()) {
                                    item(key = "hdr_stickers", span = { GridItemSpan(8) }) {
                                        MediaSectionHeader("Stickers (${searchStickers.size})", mutedColor)
                                    }
                                    items(searchStickers, key = { "sst_${it.id}" }, span = { GridItemSpan(4) }) { item ->
                                        StickerGridCard(
                                            item = item,
                                            isDarkSurface = isDarkSurface,
                                            fieldBg = fieldBg,
                                            borderColor = borderColor,
                                            fgColor = fgColor,
                                            accent = accent,
                                            onTriggerInsert = { onDone ->
                                                scope.launch {
                                                    val preferWebp = onInsertStickerContent != null
                                                    val uri = FlowLoLoMediaCatalog.ensureStickerContentUri(context, item, preferWebp)
                                                    val mime = FlowLoLoMediaCatalog.stickerMimeType(preferWebp)
                                                    onDone()
                                                    if (uri != null) {
                                                        sendSticker(item, uri, mime)
                                                    } else {
                                                        onInsertEmoji("${item.emoji} ${item.caption}")
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                                RichMediaTab.GIF -> if (searchGifs.isNotEmpty()) {
                                    item(key = "hdr_gif", span = { GridItemSpan(8) }) {
                                        val label = if (hasKlipyKey) "GIFs (${searchGifs.size}) · Powered by KLIPY" else "GIFs (${searchGifs.size})"
                                        MediaSectionHeader(label, mutedColor)
                                    }
                                    items(searchGifs, key = { "sgif_${it.hexCode}" }, span = { GridItemSpan(4) }) { item ->
                                        AnimatedGifTile(
                                            item = item,
                                            isDarkSurface = isDarkSurface,
                                            onSelectGif = { uri -> sendGif(item, uri, "image/gif") },
                                            onFallbackEmoji = { emoji -> onInsertEmoji(emoji) },
                                            onSelectGifWithMime = { uri, mime -> sendGif(item, uri, mime) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                when (selectedTab) {
                    RichMediaTab.EMOJI -> {
                        if (selectedEmojiCat == EmojiCategoryTab.RECENTS && currentEmojiList.isEmpty()) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("No recent emojis yet", fontSize = 12.sp, color = mutedColor)
                                Spacer(Modifier.height(6.dp))
                                SearchActionChip(
                                    label = "Browse Smileys 😀",
                                    bgColor = chipContainerColor(false, isDarkSurface),
                                    textColor = chipTextColor(false, isDarkSurface),
                                    borderColor = chipBorderColor(false, isDarkSurface),
                                    onClick = { selectedEmojiCat = EmojiCategoryTab.SMILEYS }
                                )
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(8),
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                items(currentEmojiList, key = { "${selectedEmojiCat.name}_$it" }) { glyph ->
                                    EmojiGridCell(glyph = glyph, onClick = { recordAndInsertEmoji(glyph) })
                                }
                            }
                        }
                    }
                    RichMediaTab.KAOMOJI -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(searchKaomoji, key = { it.glyph }) { item ->
                                KaomojiGridCard(
                                    item = item,
                                    fieldBg = fieldBg,
                                    borderColor = borderColor,
                                    fgColor = fgColor,
                                    mutedColor = mutedColor,
                                    onClick = { onInsertEmoji(item.glyph) }
                                )
                            }
                        }
                    }
                    RichMediaTab.ART -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(searchArt, key = { it.title }) { item ->
                                EmojiArtGridCard(
                                    item = item,
                                    fieldBg = fieldBg,
                                    borderColor = borderColor,
                                    fgColor = fgColor,
                                    mutedColor = mutedColor,
                                    onClick = { onInsertEmoji(item.art) }
                                )
                            }
                        }
                    }
                    RichMediaTab.STICKERS -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(searchStickers, key = { it.id }) { item ->
                                StickerGridCard(
                                    item = item,
                                    isDarkSurface = isDarkSurface,
                                    fieldBg = fieldBg,
                                    borderColor = borderColor,
                                    fgColor = fgColor,
                                    accent = accent,
                                    onTriggerInsert = { onDone ->
                                        scope.launch {
                                            val preferWebp = onInsertStickerContent != null
                                            val uri = FlowLoLoMediaCatalog.ensureStickerContentUri(context, item, preferWebp)
                                            val mime = FlowLoLoMediaCatalog.stickerMimeType(preferWebp)
                                            onDone()
                                            if (uri != null) {
                                                sendSticker(item, uri, mime)
                                            } else {
                                                onInsertEmoji("${item.emoji} ${item.caption}")
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                    RichMediaTab.GIF -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (hasKlipyKey) {
                                item(key = "klipy_attr", span = { GridItemSpan(2) }) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Powered by KLIPY",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = mutedColor,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                        if (isLoadingKlipy) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(11.dp),
                                                strokeWidth = 1.5.dp,
                                                color = accent
                                            )
                                        }
                                    }
                                }
                            }
                            items(searchGifs, key = { it.hexCode }) { item ->
                                AnimatedGifTile(
                                    item = item,
                                    isDarkSurface = isDarkSurface,
                                    onSelectGif = { uri -> sendGif(item, uri, "image/gif") },
                                    onFallbackEmoji = { emoji -> onInsertEmoji(emoji) },
                                    onSelectGifWithMime = { uri, mime -> sendGif(item, uri, mime) }
                                )
                            }
                        }
                    }
                    RichMediaTab.VIBES -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(8),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (searchVibes.isNotEmpty()) {
                                item(key = "hdr_vibes_top", span = { GridItemSpan(8) }) {
                                    MediaSectionHeader("Quick Vibes", mutedColor)
                                }
                                items(searchVibes, key = { "vb_${it.id}" }, span = { GridItemSpan(4) }) { item ->
                                    VibeQuickInsertCard(
                                        item = item,
                                        fieldBg = fieldBg,
                                        borderColor = borderColor,
                                        fgColor = fgColor,
                                        mutedColor = mutedColor,
                                        onClick = { onInsertEmoji(item.combo) }
                                    )
                                }
                            }
                            item(key = "hdr_vibes_emoji", span = { GridItemSpan(8) }) {
                                MediaSectionHeader("Love & Vibes Emojis", mutedColor)
                            }
                            items(vibesEmojis, key = { "vbe_$it" }) { glyph ->
                                EmojiGridCell(glyph = glyph, onClick = { recordAndInsertEmoji(glyph) })
                            }
                        }
                    }
                }
            }
        }

        // 3) Strictly 40dp Bottom Bar: [ ABC | contextual sub-tabs | DEL ]
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .height(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(fieldBg)
                    .border(0.75.dp, borderColor, RoundedCornerShape(10.dp))
                    .clickable {
                        searchExpanded = false
                        onClose()
                    }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "ABC",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = fgColor,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (selectedTab) {
                    RichMediaTab.EMOJI -> {
                        EmojiCategoryTab.entries.forEach { cat ->
                            val active = query.isBlank() && selectedEmojiCat == cat
                            SubCategoryPill(
                                label = "${cat.icon} ${cat.label}",
                                selected = active,
                                fieldBg = fieldBg,
                                borderColor = borderColor,
                                fgColor = fgColor,
                                accent = accent,
                                isDarkSurface = isDarkSurface,
                                onClick = {
                                    if (query.isNotBlank()) onClearQuery()
                                    selectedEmojiCat = cat
                                }
                            )
                        }
                    }
                    RichMediaTab.KAOMOJI -> {
                        KAOMOJI_SUB_TABS.forEach { sub ->
                            SubCategoryPill(
                                label = sub,
                                selected = query.isBlank() && kaomojiSubTab == sub,
                                fieldBg = fieldBg,
                                borderColor = borderColor,
                                fgColor = fgColor,
                                accent = accent,
                                isDarkSurface = isDarkSurface,
                                onClick = {
                                    if (query.isNotBlank()) onClearQuery()
                                    kaomojiSubTab = sub
                                }
                            )
                        }
                    }
                    RichMediaTab.ART -> {
                        ART_SUB_TABS.forEach { sub ->
                            SubCategoryPill(
                                label = sub,
                                selected = query.isBlank() && artSubTab == sub,
                                fieldBg = fieldBg,
                                borderColor = borderColor,
                                fgColor = fgColor,
                                accent = accent,
                                isDarkSurface = isDarkSurface,
                                onClick = {
                                    if (query.isNotBlank()) onClearQuery()
                                    artSubTab = sub
                                }
                            )
                        }
                    }
                    RichMediaTab.STICKERS -> {
                        STICKER_SUB_TABS.forEach { sub ->
                            SubCategoryPill(
                                label = sub,
                                selected = query.isBlank() && stickerSubTab == sub,
                                fieldBg = fieldBg,
                                borderColor = borderColor,
                                fgColor = fgColor,
                                accent = accent,
                                isDarkSurface = isDarkSurface,
                                onClick = {
                                    if (query.isNotBlank()) onClearQuery()
                                    stickerSubTab = sub
                                }
                            )
                        }
                    }
                    RichMediaTab.GIF -> {
                        GIF_SUB_TABS.forEach { sub ->
                            SubCategoryPill(
                                label = sub,
                                selected = query.isBlank() && gifSubTab == sub,
                                fieldBg = fieldBg,
                                borderColor = borderColor,
                                fgColor = fgColor,
                                accent = accent,
                                isDarkSurface = isDarkSurface,
                                onClick = {
                                    if (query.isNotBlank()) onClearQuery()
                                    gifSubTab = sub
                                }
                            )
                        }
                    }
                    RichMediaTab.VIBES -> {
                        VIBES_SUB_TABS.forEach { sub ->
                            SubCategoryPill(
                                label = sub,
                                selected = query.isBlank() && vibesSubTab == sub,
                                fieldBg = fieldBg,
                                borderColor = borderColor,
                                fgColor = fgColor,
                                accent = accent,
                                isDarkSurface = isDarkSurface,
                                onClick = {
                                    if (query.isNotBlank()) onClearQuery()
                                    vibesSubTab = sub
                                }
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .width(48.dp)
                    .height(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(fieldBg)
                    .border(0.75.dp, borderColor, RoundedCornerShape(10.dp))
                    .repeatOnPress { onDeleteInApp() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Backspace,
                    contentDescription = "Delete",
                    tint = fgColor,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun MediaSectionHeader(title: String, color: Color) {
    Text(
        text = title,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        color = color,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
    )
}

@Composable
private fun EmojiGridCell(glyph: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = glyph,
            fontSize = 22.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun KaomojiGridCard(
    item: KaomojiItem,
    fieldBg: Color,
    borderColor: Color,
    fgColor: Color,
    mutedColor: Color,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(fieldBg)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = item.glyph,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = fgColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = item.label,
            fontSize = 10.sp,
            color = mutedColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun EmojiArtGridCard(
    item: EmojiArtItem,
    fieldBg: Color,
    borderColor: Color,
    fgColor: Color,
    mutedColor: Color,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(fieldBg)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = item.art,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            color = fgColor,
            textAlign = TextAlign.Center,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = item.title,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = mutedColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CompactStripChip(
    label: String,
    badge: String? = null,
    isDarkSurface: Boolean = false,
    fieldBg: Color,
    borderColor: Color,
    fgColor: Color,
    onClick: () -> Unit
) {
    var lastTapMs by remember { mutableStateOf(0L) }
    val accent = Color(0xFF7C3AED)
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(fieldBg)
            .border(0.75.dp, borderColor, RoundedCornerShape(10.dp))
            .clickable {
                val now = System.currentTimeMillis()
                if (now - lastTapMs > 300L) {
                    lastTapMs = now
                    onClick()
                }
            }
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = fgColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        if (!badge.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(accent.copy(alpha = if (isDarkSurface) 0.24f else 0.14f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = badge,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDarkSurface) Color(0xFFC4B5FD) else accent,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun CompactStickerStripChip(
    item: StickerItem,
    fieldBg: Color,
    borderColor: Color,
    fgColor: Color,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var previewBmp by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item.id) {
        previewBmp = FlowLoLoMediaCatalog.loadStickerPreviewBitmap(context, item)
    }
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(fieldBg)
            .border(0.75.dp, borderColor, RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(start = 3.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .width(44.dp)
                .height(28.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Color(item.accentHex).copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center
        ) {
            val bmp = previewBmp
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = item.caption,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(item.emoji, fontSize = 15.sp)
            }
        }
        Text(
            text = item.caption,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = fgColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun VibeQuickInsertCard(
    item: VibeQuickInsertItem,
    fieldBg: Color,
    borderColor: Color,
    fgColor: Color,
    mutedColor: Color,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(fieldBg)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = item.combo,
            fontSize = 17.sp,
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = item.title,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = mutedColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StickerGridCard(
    item: StickerItem,
    isDarkSurface: Boolean,
    fieldBg: Color,
    borderColor: Color,
    fgColor: Color,
    accent: Color,
    onTriggerInsert: (onDone: () -> Unit) -> Unit
) {
    val context = LocalContext.current
    var isSending by remember { mutableStateOf(false) }
    var previewBmp by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    val badgeTint = Color(item.accentHex)

    LaunchedEffect(item.id) {
        previewBmp = FlowLoLoMediaCatalog.loadStickerPreviewBitmap(context, item)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(fieldBg)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable(enabled = !isSending) {
                isSending = true
                onTriggerInsert { isSending = false }
            }
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // Real rendered 512x320 stylized graphic sticker bitmap preview (1.6:1 ratio -> 76x48dp)
        Box(
            modifier = Modifier
                .width(76.dp)
                .height(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    Brush.linearGradient(
                        listOf(badgeTint.copy(alpha = 0.85f), badgeTint)
                    )
                )
                .border(0.75.dp, Color.White.copy(alpha = if (isDarkSurface) 0.35f else 0.7f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            val bmp = previewBmp
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = item.caption,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(text = item.emoji, fontSize = 22.sp)
            }
            if (isSending) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.32f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                }
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = item.caption,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = fgColor,
                maxLines = 2,
                lineHeight = 13.sp,
                overflow = TextOverflow.Ellipsis
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(badgeTint.copy(alpha = if (isDarkSurface) 0.25f else 0.14f))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = item.category.uppercase(),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDarkSurface) Color(0xFFF1F5F9) else badgeTint,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun SubCategoryPill(
    label: String,
    selected: Boolean,
    fieldBg: Color,
    borderColor: Color,
    fgColor: Color,
    accent: Color,
    isDarkSurface: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(chipContainerColor(selected, isDarkSurface))
            .border(
                width = 1.dp,
                color = chipBorderColor(selected, isDarkSurface),
                shape = RoundedCornerShape(14.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = chipTextColor(selected, isDarkSurface),
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun CompactOfflineModelRow(
    spec: SpeechModelSpec,
    isSelected: Boolean,
    installed: Boolean,
    isDownloading: Boolean,
    isWaitingWifi: Boolean = false,
    progressPercent: Int?,
    downloadedMb: Int,
    lowRamWarn: Boolean,
    failMessage: String?,
    onSelect: () -> Unit,
    onDeactivate: (() -> Unit)? = null,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit
) {
    val isDark = isDarkUiSurface()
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
            .clickable(enabled = installed && (!isSelected || onDeactivate != null)) {
                if (isSelected) onDeactivate?.invoke() else onSelect()
            }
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
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = "Recommended",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    softWrap = false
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
                            color = if (isDark) Color(0xFFC4B5FD) else MaterialTheme.colorScheme.primary
                        )
                        SearchActionChip(
                            label = "Pause",
                            bgColor = chipContainerColor(false, isDark),
                            textColor = chipTextColor(false, isDark),
                            borderColor = chipBorderColor(false, isDark),
                            onClick = onCancel
                        )
                    }
                } else if (installed) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = chipContainerColor(isSelected, isDark),
                            border = BorderStroke(1.dp, chipBorderColor(isSelected, isDark)),
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .clickable(enabled = !isSelected || onDeactivate != null) {
                                    if (isSelected) onDeactivate?.invoke() else onSelect()
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Tap to pause active pack",
                                        tint = chipTextColor(true, isDark),
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                                Text(
                                    text = if (isSelected) "Active" else "Use",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = chipTextColor(isSelected, isDark),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { onDelete() },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete pack",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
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
                    text = if (isWaitingWifi && downloadedMb == 0 && (progressPercent ?: 0) == 0) {
                        "Waiting for Wi-Fi connection... (${spec.sizeMb} MB)"
                    } else {
                        "$downloadedMb / ${spec.sizeMb} MB"
                    },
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
