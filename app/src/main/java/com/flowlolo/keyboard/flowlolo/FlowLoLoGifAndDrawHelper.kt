package com.flowlolo.keyboard.flowlolo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.widget.ImageView
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import com.flowlolo.keyboard.keyboard.emoji.SupportedEmojis
import com.flowlolo.keyboard.latin.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

enum class RichMediaTab(val label: String) {
    EMOJI("Emoji"),
    KAOMOJI(":-)"),
    ART("Art"),
    STICKERS("Stickers"),
    GIF("GIF"),
    VIBES("Vibes")
}

enum class EmojiCategoryTab(val label: String, val icon: String) {
    RECENTS("Recents", "🕒"),
    SMILEYS("Smileys", "😀"),
    HEART_VIBES("Vibes", "❤️"),
    HANDS_PEOPLE("Hands", "🙏"),
    ANIMALS_NATURE("Nature", "🌿"),
    FOOD("Food", "☕"),
    TRAVEL("Travel", "✈️"),
    OBJECTS_SYMBOLS("Objects", "✨")
}

data class EmojiCatalogItem(
    val glyph: String,
    val tags: String,
    val category: EmojiCategoryTab
)

data class KaomojiItem(
    val glyph: String,
    val label: String,
    val category: String,
    val tags: String
)

data class EmojiArtItem(
    val art: String,
    val title: String,
    val category: String,
    val tags: String
)

data class StickerItem(
    val id: String,
    val emoji: String,
    val caption: String,
    val category: String,
    val accentHex: Long,
    val tags: String
)

data class VibeQuickInsertItem(
    val id: String,
    val combo: String,
    val title: String,
    val category: String,
    val tags: String
)

data class AnimatedGifItem(
    val hexCode: String,
    val emoji: String,
    val title: String,
    val tags: String,
    val category: String = "Reactions",
    val remoteGifUrl: String? = null,
    val remotePreviewUrl: String? = null,
    val remoteWebpUrl: String? = null,
    val isKlipy: Boolean = false
) {
    val gifUrl: String
        get() = remoteGifUrl?.takeIf { it.isNotBlank() }
            ?: "https://fonts.gstatic.com/s/e/notoemoji/latest/$hexCode/512.gif"

    val webpUrl: String
        get() = remoteWebpUrl?.takeIf { it.isNotBlank() }
            ?: "https://fonts.gstatic.com/s/e/notoemoji/latest/$hexCode/512.webp"

    val previewUrl: String
        get() = remotePreviewUrl?.takeIf { it.isNotBlank() } ?: gifUrl

    val cacheKey: String
        get() = hexCode.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(64).ifBlank { "gif" }
}

/**
 * Searchable library of categorized Emojis, Kaomoji, Emoji Art, stylized graphic Sticker WEBP/PNG cards,
 * Vibes quick-inserts, optional Klipy GIF API v1 + Google Noto Animated Emoji GIF/WebP catalog
 * (`fonts.gstatic.com/s/e/notoemoji/latest/<hex>/512.gif`, CC-BY 4.0),
 * and local Draw/Signature PNG storage (strictly capped at MAX_SIGNATURES = 6).
 */
object FlowLoLoMediaCatalog {

    const val MAX_SIGNATURES = 6

    private val sigSequence = AtomicInteger(0)
    private val emojiCategoryCache = ConcurrentHashMap<EmojiCategoryTab, List<String>>()

    val EMOJI_TAG_CATALOG: List<EmojiCatalogItem> = listOf(
        // SMILEYS
        EmojiCatalogItem("😂", "laugh funny lol haha comedy tears joy hasi hasna", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("🤣", "rofl laugh rolling floor comedy hasi", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("😊", "smile blush warm cute khush pyara", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("😁", "grin teeth happy excited daant", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("😍", "heart eyes love crush wow cute khubsurat", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("🥰", "love hearts blush adore pyaar", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("😘", "kiss love flying muah pyaar", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("🤩", "starstruck star wow amazed badhiya", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("😎", "cool swag sunglasses hero boss mast", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("🥳", "party birthday celebrate celebration janamdin badhai", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("😭", "cry sad tears sob emotional rona dukhi", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("😢", "sad tear dukhi sorry", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("🥺", "pleading puppy eyes cute please pleasee", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("🥹", "emotional proud tears touched khushi", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("🤔", "think hmm doubt question wonder soch kya", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("😉", "wink flirt playful smile aankh", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("🙃", "upside down sarcasm silly ulta", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("🫠", "melting hot embarrassed garmi pighal", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("🤯", "mind blown shock omg crazy", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("😱", "scream shock omg darr", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("😡", "angry mad furious gussa rage", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("😤", "triumph huff proud frustrated gussa", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("😴", "sleep tired zzz night sone neend", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("🥱", "yawn sleepy tired boring", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("🤗", "hug warm welcome gale", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("🤭", "oops giggle secret chup", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("🤫", "shh quiet secret chup", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("🤨", "raised eyebrow suspicious doubt kya", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("🙄", "eyeroll whatever ugh", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("😅", "sweat nervous awkward smile bach gaye", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("😇", "angel innocent blessed seedha", EmojiCategoryTab.SMILEYS),
        EmojiCatalogItem("🤒", "sick fever ill bimar", EmojiCategoryTab.SMILEYS),

        // HEART / VIBES
        EmojiCatalogItem("❤️", "love red heart pyaar dil mohabbat", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("🩷", "pink heart love cute dil", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("🧡", "orange heart bhagwa warmth dil", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("💛", "yellow heart friendship dosti", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("💚", "green heart nature dil", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("🩵", "light blue heart calm", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("💜", "purple heart aesthetic flowlolo", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("🖤", "black heart dark aesthetic", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("🤍", "white heart pure shanti", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("💖", "sparkling heart love pyaar", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("💗", "growing heart heartbeat", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("💘", "cupid arrow love", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("💝", "gift heart box", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("💔", "broken heart sad toot dil", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("❤️‍🔥", "heart fire passion junoon dil", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("✨", "sparkles magic clean shine chamak", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("🔥", "fire lit mast hot awesome aag zabardast", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("💯", "100 percent perfect sach bilkul pakka", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("🎉", "party confetti celebrate win jeet khushi", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("🎊", "confetti celebration holi festival", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("🪔", "diya diwali lamp deepak festival shubh", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("🎆", "fireworks diwali patakhe celebration", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("🎇", "sparkler diwali phuljhadi", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("💥", "boom crash blast dhamaka", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("💫", "dizzy star shooting chamak", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("🎵", "music note gaana song", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("🎶", "music notes songs sangeet", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("💃", "dance nach girl party", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("🕺", "dance nach boy party", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("🏏", "cricket bat ball match ipl india", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("🏆", "trophy win winner champion jeet", EmojiCategoryTab.HEART_VIBES),
        EmojiCatalogItem("🥇", "gold medal first winner", EmojiCategoryTab.HEART_VIBES),

        // HANDS / PEOPLE
        EmojiCatalogItem("🙏", "namaste please thanks pray namaskar shukriya dhanyawad", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("👍", "thumbs up ok yes good nice haan sahi theek", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("👎", "thumbs down no bad nahi", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("👏", "clap applause bravo wah taali", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("🙌", "hands praise celebrate hurray wah", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("🤝", "handshake deal agree partner dosti milna", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("🫶", "heart hands love care support dil se", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("🫂", "hug comfort friend gale bhai yaar", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("🫡", "salute respect sir yes done ji", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("👌", "ok perfect nice mast ekdum", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("✌️", "peace victory two jeet", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("🤞", "fingers crossed luck wish ummeed", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("🫰", "finger heart snap pyaar money", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("👋", "wave hi hello bye tata", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("🤙", "call me shaka chill", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("💪", "strong muscle power gym taqat", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("👊", "fist bump punch bro bhai", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("☝️", "point up one wait ek", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("👉", "point right dekho", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("👇", "point down neeche", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("🤦", "facepalm oh no arre yaar", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("🤷", "shrug dunno pata nahi kya pata", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("🙋", "raise hand me question", EmojiCategoryTab.HANDS_PEOPLE),
        EmojiCatalogItem("👀", "eyes looking watch notice aankh", EmojiCategoryTab.HANDS_PEOPLE),

        // ANIMALS / NATURE
        EmojiCatalogItem("🪷", "lotus kamal flower india", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("🦚", "peacock mor bird india", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("🐯", "tiger sher bagh animal india", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("🐘", "elephant haathi animal", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("🐄", "cow gaay animal", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("🐶", "dog puppy kutta cute", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("🐱", "cat kitty billi cute", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("🦁", "lion sher king", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("🐒", "monkey bandar", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("🦜", "parrot tota bird", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("🦋", "butterfly titli", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("🌹", "rose gulaab flower love", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("🌸", "cherry blossom flower phool", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("🌺", "hibiscus flower phool", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("🌻", "sunflower surajmukhi flower", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("💐", "bouquet flowers gift phool", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("🌿", "herb leaf green patta nature", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("🌱", "seedling grow plant", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("☀️", "sun morning dhoop suraj", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("🌙", "moon night chaand eid", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("⭐", "star sitara tara", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("🌈", "rainbow indradhanush", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("🌧️", "rain monsoon barish cloud", EmojiCategoryTab.ANIMALS_NATURE),
        EmojiCatalogItem("⚡", "lightning bolt fast power bijli", EmojiCategoryTab.ANIMALS_NATURE),

        // FOOD
        EmojiCatalogItem("☕", "chai tea coffee morning garam", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🫖", "teapot chai pot", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🥟", "samosa momo dumpling nashta", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🍛", "curry rice thali dal khana", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🫓", "roti naan chapati paratha flatbread", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🍚", "rice biryani chawal pulao", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🥭", "mango aam fruit summer", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🥥", "coconut nariyal", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🍌", "banana kela fruit", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🍎", "apple seb fruit", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🍉", "watermelon tarbooz", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🍬", "sweet mithai candy toffee", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🧁", "cupcake sweet dessert", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🎂", "cake birthday party janamdin", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🍫", "chocolate sweet", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🍨", "ice cream kulfi dessert", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🍕", "pizza party food", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🍔", "burger fast food", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🍟", "fries chips", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🥪", "sandwich nashta", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🥤", "cold drink lassi juice", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🍺", "beer cheers party", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🥂", "cheers toast celebrate", EmojiCategoryTab.FOOD),
        EmojiCatalogItem("🍽️", "plate dinner lunch khana", EmojiCategoryTab.FOOD),

        // TRAVEL
        EmojiCatalogItem("🇮🇳", "india bharat flag tiranga desi", EmojiCategoryTab.TRAVEL),
        EmojiCatalogItem("🛺", "auto rickshaw tuk tuk india", EmojiCategoryTab.TRAVEL),
        EmojiCatalogItem("🚆", "train metro rail yatra", EmojiCategoryTab.TRAVEL),
        EmojiCatalogItem("✈️", "airplane flight travel safar", EmojiCategoryTab.TRAVEL),
        EmojiCatalogItem("🚀", "rocket launch fast grow startup", EmojiCategoryTab.TRAVEL),
        EmojiCatalogItem("🚗", "car drive gaadi", EmojiCategoryTab.TRAVEL),
        EmojiCatalogItem("🏍️", "bike motorcycle", EmojiCategoryTab.TRAVEL),
        EmojiCatalogItem("🛕", "temple mandir india", EmojiCategoryTab.TRAVEL),
        EmojiCatalogItem("🕌", "mosque masjid eid", EmojiCategoryTab.TRAVEL),
        EmojiCatalogItem("🏠", "home house ghar", EmojiCategoryTab.TRAVEL),
        EmojiCatalogItem("🏢", "office building kaam", EmojiCategoryTab.TRAVEL),
        EmojiCatalogItem("🌍", "earth globe world duniya", EmojiCategoryTab.TRAVEL),
        EmojiCatalogItem("🗺️", "map travel rasta", EmojiCategoryTab.TRAVEL),
        EmojiCatalogItem("🏔️", "mountain pahad himalaya", EmojiCategoryTab.TRAVEL),
        EmojiCatalogItem("🏖️", "beach goa sea vacation", EmojiCategoryTab.TRAVEL),
        EmojiCatalogItem("📍", "location pin address jagah", EmojiCategoryTab.TRAVEL),

        // OBJECTS / SYMBOLS
        EmojiCatalogItem("💰", "money bag cash payment paisa rupaye", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("💸", "money flying kharcha payment", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("💳", "card upi payment bank", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("💎", "diamond gem heera", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("💼", "briefcase office work business job kaam", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("📱", "phone mobile call", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("💻", "laptop computer work code", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("📸", "camera photo selfie", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("📞", "phone call baat", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("🎁", "gift present tohfa birthday", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("🎈", "balloon party", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("📚", "books study padhai", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("📝", "note write likho memo", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("📌", "pin important save", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("🔒", "lock private safe security tala", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("⏰", "alarm clock time samay", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("✅", "check tick done ok yes sahi ho gaya", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("❌", "cross no cancel galat", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("⚠️", "warning alert careful dhyan", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("❓", "question mark kya", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("❗", "exclamation important", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("➡️", "arrow right next aage", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("⬆️", "arrow up above", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("🕉️", "om hindu shanti", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("₹", "rupee inr money price paisa", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("✓", "tick check done sahi", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("★", "star favorite rating sitara", EmojiCategoryTab.OBJECTS_SYMBOLS),
        EmojiCatalogItem("™", "trademark brand", EmojiCategoryTab.OBJECTS_SYMBOLS)
    )

    val KAOMOJI_CATALOG: List<KaomojiItem> = listOf(
        // Happy
        KaomojiItem("(≧◡≦)", "Happy Blush", "Happy", "happy blush smile khush hasi"),
        KaomojiItem("(ﾉ◕ヮ◕)ﾉ*:･ﾟ✧", "Sparkle Yay", "Happy", "magic happy yay sparkle khush"),
        KaomojiItem("٩(◕‿◕｡)۶", "Cheer", "Happy", "cheer excited hurray khush"),
        KaomojiItem("(✧ω✧)", "Starry Eyes", "Happy", "starry wow amazed badhiya"),
        KaomojiItem("(☞ﾟヮﾟ)☞", "Finger Guns", "Happy", "point nice sahi ayy"),
        KaomojiItem("(•‿•)", "Gentle Smile", "Happy", "smile cute simple"),
        KaomojiItem("(^_^)", "Classic Joy", "Happy", "happy smile classic"),
        KaomojiItem(":-D", "Big Grin", "Happy", "grin laugh smile"),
        // Love
        KaomojiItem("(づ｡◕‿◕｡)づ", "Warm Hug", "Love", "hug cute love gale pyaar"),
        KaomojiItem("(づ￣ ³￣)づ", "Blow Kiss", "Love", "kiss love muah pyaar"),
        KaomojiItem("♡(ŐωŐ人)", "Please Love", "Love", "love please beg cute"),
        KaomojiItem("(✿◠‿◠)", "Sweet Flower", "Love", "cute flower sweet smile"),
        KaomojiItem("(｡♥‿♥｡)", "Heart Eyes", "Love", "love crush heart pyaar"),
        KaomojiItem("(♥ω♥*)", "Adore", "Love", "adore love dil"),
        KaomojiItem("(っ˘з(˘⌣˘ )", "Sweet Kiss", "Love", "kiss romance couple love pyaar"),
        KaomojiItem("(*˘︶˘*).｡.:*♡", "Dreaming", "Love", "dream love heart sweet romantic"),
        KaomojiItem("(ɔ◔‿◔)ɔ ♥", "Sending Love", "Love", "heart send love care dil"),
        KaomojiItem("(ﾉ´ з `)ノ", "Muah", "Love", "kiss muah cute love"),
        KaomojiItem("♡( ◡‿◡ )", "Shy Love", "Love", "shy love blush cute dil"),
        // Shrug / Swag
        KaomojiItem("¯\\_(ツ)_/¯", "Shrug", "Shrug", "shrug whatever dunno pata nahi"),
        KaomojiItem("(⌐■_■)", "Cool Swag", "Shrug", "cool sunglasses deal swag mast"),
        KaomojiItem("(¬‿¬)", "Smirk", "Shrug", "smirk playful tease"),
        KaomojiItem("(•_•)", "Deadpan", "Shrug", "stare blank poker"),
        KaomojiItem("(o_O)", "Wait What", "Shrug", "surprised confused kya"),
        KaomojiItem("(-_-)", "Done With It", "Shrug", "tired bored meh"),
        // Angry
        KaomojiItem("(╯°□°)╯︵┻━┻", "Table Flip", "Angry", "table flip angry rage gussa"),
        KaomojiItem("┬─┬ノ(º_ºノ)", "Calm Down", "Angry", "put table back calm shaant"),
        KaomojiItem("ಠ_ಠ", "Disapprove", "Angry", "stare look disapprove dekh"),
        KaomojiItem("(ง •̀_•́)ง", "Fired Up", "Angry", "fight ready energy himmat"),
        KaomojiItem("(╬ಠ益ಠ)", "Furious", "Angry", "angry rage mad gussa"),
        // Cute
        KaomojiItem("ʕ•ᴥ•ʔ", "Bear", "Cute", "bear cute animal pyara"),
        KaomojiItem("(◕‿◕✿)", "Blossom", "Cute", "flower cute kawaii"),
        KaomojiItem("(=^･ω･^=)", "Kitty", "Cute", "cat kitty billi cute"),
        KaomojiItem("(U・x・U)", "Puppy", "Cute", "dog puppy cute"),
        KaomojiItem("(๑˃ᴗ˂)ﻭ", "Proud Yay", "Cute", "proud yay cute cheer wah"),
        KaomojiItem("(｡•̀ᴗ-)✧", "Cute Wink", "Cute", "wink sparkle cute flirt"),
        KaomojiItem("(ᵔᴥᵔ)", "Happy Pup", "Cute", "dog puppy happy cute smile"),
        KaomojiItem("₍ᐢ.ˬ.ᐢ₎", "Bunny", "Cute", "bunny rabbit cute soft kawaii"),
        // Sad
        KaomojiItem("(ಥ﹏ಥ)", "Tears", "Sad", "cry tears sad emotional rona"),
        KaomojiItem("(T_T)", "Crying", "Sad", "cry sad tears rona"),
        KaomojiItem("(｡•́︿•̀｡)", "Pout", "Sad", "sad pout sorry dukhi")
    )

    val EMOJI_ART_CATALOG: List<EmojiArtItem> = listOf(
        EmojiArtItem("❤️🧡💛\n💚💙💜\n🖤🤍🤎", "Rainbow Hearts", "Love", "hearts rainbow love pyaar dil"),
        EmojiArtItem("💌✨🌹\n❤️🫶❤️\n😘💖✨", "Love Letter", "Love", "love rose kiss dil letter"),
        EmojiArtItem("🌸🫂🌸\n💛🫶💛\n✨💖✨", "Big Hug", "Love", "hug care friend gale"),
        EmojiArtItem("🌹🌷🌺\n💐🌸🌻\n🌿💚🌿", "Bouquet", "Love", "flowers bouquet rose phool"),
        EmojiArtItem("💖💘💝\n  ❤️‍🔥  \n💝💘💖", "Love Burst", "Love", "love burst heart romance dil"),
        EmojiArtItem("🪔✨🙏✨🪔\n🌸 Namaste 🌸\n💛✨🙏✨💛", "Namaste", "Wishes", "namaste diya shubh thanks india"),
        EmojiArtItem("☀️🌼✨\nGood Morning\n☕🙏🌿", "Good Morning", "Wishes", "morning chai suprabhat subah"),
        EmojiArtItem("🌙⭐✨\nSweet Dreams\n💤🌌✨", "Good Night", "Wishes", "night sleep moon shubh ratri"),
        EmojiArtItem("🕯️🕯️🕯️\n🎂🍓🎂\n🥳🎁🎈", "Birthday", "Wishes", "birthday cake party janamdin"),
        EmojiArtItem("🪔✨🎆\n✨🏠✨\n🍬🙏🪔", "Festive Diya", "Wishes", "diwali festive diya mithai"),
        EmojiArtItem("🎊🎉🥳\n✨ Boom ✨\n🎈🥂🎁", "Party Blast", "Wishes", "party congrats celebrate badhai"),
        EmojiArtItem("  💨💨\n☕☕☕\nChai Time!", "Chai Break", "Vibes", "chai coffee tea break subah"),
        EmojiArtItem("  👑\n😎🔥💯\nBoss Mode", "Boss Mode", "Vibes", "boss swag cool king mast"),
        EmojiArtItem("  🚀\n🔥💨🔥\nLet's Go!", "Launch", "Vibes", "rocket launch startup hustle"),
        EmojiArtItem("🏏💥🔥\n🏆🥇🎉\n🇮🇳👏🇮🇳", "Champion", "Vibes", "cricket win trophy india jeet"),
        EmojiArtItem("🎧🎶✨\n🎵💃🕺\n🔊💜🔥", "Music Vibe", "Vibes", "music dance party gaana"),
        EmojiArtItem("☕💻⚡\nFocus Mode\n🚀📈✨", "Coffee & Code", "Vibes", "work code coffee office focus"),
        EmojiArtItem("Disco Night\n🪩💃🕺🪩\n🎶✨🔥🎶", "Dance Floor", "Vibes", "dance party disco fun night"),
        EmojiArtItem("✧･ﾟ: *✧･ﾟ:* *:･ﾟ✧*:･ﾟ✧", "Sparkle Line", "Borders", "divider border sparkle line"),
        EmojiArtItem("★·.·´¯`·.·★ ✨ ★·.·´¯`·.·★", "Star Frame", "Borders", "star border divider frame"),
        EmojiArtItem("══♡═══♡═══♡══", "Heart Line", "Borders", "heart divider love border line"),
        EmojiArtItem("˚₊· ͟͟͞͞➳❥ ✨ ˚₊· ͟͟͞͞➳❥", "Sparkle Arrow", "Borders", "aesthetic cute border arrow sparkle")
    )

    val STICKER_CATALOG: List<StickerItem> = listOf(
        // Indian
        StickerItem("namaste", "🙏", "Namaste", "Indian", 0xFFF59E0B, "namaste please thanks pranam shukriya hello"),
        StickerItem("chai_time", "☕", "Chai Time!", "Indian", 0xFFEA580C, "chai tea coffee break subah shaam"),
        StickerItem("shukriya", "🫶", "Shukriya", "Indian", 0xFFEC4899, "shukriya thanks thank you dhanyawad dil"),
        StickerItem("mast_hai", "🔥", "Mast Hai!", "Indian", 0xFFEF4444, "mast fire awesome lit zabardast"),
        StickerItem("jai_hind", "🇮🇳", "Jai Hind!", "Indian", 0xFF16A34A, "india bharat tiranga jai hind"),
        StickerItem("arre_yaar", "🤦", "Arre Yaar!", "Indian", 0xFFD97706, "arre yaar oh no facepalm desi"),
        StickerItem("bilkul_pakka", "💯", "Bilkul Pakka", "Indian", 0xFF059669, "pakka done 100 agree desi confirm"),
        // Reactions
        StickerItem("haha_lol", "😂", "HAHAHA", "Reactions", 0xFFEAB308, "laugh funny lol haha comedy hasi"),
        StickerItem("love_you", "❤️", "Love You", "Reactions", 0xFFE11D48, "love heart pyaar dil"),
        StickerItem("mind_blown", "🤯", "OMG!!", "Reactions", 0xFF7C3AED, "omg shock mind blown crazy"),
        StickerItem("swag_boss", "😎", "Okay Boss", "Reactions", 0xFF2563EB, "cool swag boss ok done"),
        StickerItem("respect_salute", "🫡", "Respect!", "Reactions", 0xFF0F766E, "respect salute ji sir done"),
        StickerItem("eyes_on_it", "👀", "Spotted!", "Reactions", 0xFF6366F1, "eyes spotted tea notice look"),
        // Wishes
        StickerItem("celebrate", "🥳", "Congrats!", "Wishes", 0xFF9333EA, "congrats party celebrate badhai win"),
        StickerItem("birthday", "🎂", "Happy B'Day", "Wishes", 0xFFDB2777, "birthday cake janamdin party wishes"),
        StickerItem("good_morning", "☀️", "Good Morning", "Wishes", 0xFFF97316, "good morning suprabhat sun subah"),
        StickerItem("good_night", "🌙", "Good Night", "Wishes", 0xFF4F46E5, "good night sleep moon raat shubh ratri"),
        StickerItem("shubh_diwali", "🪔", "Shubh Diwali", "Wishes", 0xFFF59E0B, "diwali festive diya shubh wishes india"),
        StickerItem("best_luck", "🤞", "All The Best", "Wishes", 0xFF10B981, "luck best wishes exam interview"),
        // Work
        StickerItem("on_my_way", "🚀", "On My Way", "Work", 0xFF0EA5E9, "rocket fast coming omw abhi aaya"),
        StickerItem("done_deal", "✅", "Done Deal", "Work", 0xFF10B981, "done check agreed ho gaya pakka"),
        StickerItem("call_me", "📞", "Call Me", "Work", 0xFF0D9488, "call phone baat meeting ping"),
        StickerItem("meeting_time", "💼", "In A Meeting", "Work", 0xFF334155, "meeting office work call busy"),
        StickerItem("shipped_it", "⚡", "Shipped It!", "Work", 0xFF7C3AED, "launch deploy fast shipped done"),
        // Gen-Z
        StickerItem("no_cap", "🧢", "No Cap", "Gen-Z", 0xFF2563EB, "no cap real truth honest genz"),
        StickerItem("slay_mode", "✨", "Slay!", "Gen-Z", 0xFFEC4899, "slay queen aesthetic fire genz"),
        StickerItem("vibe_check", "💜", "Vibe Check", "Gen-Z", 0xFF7C3AED, "vibe check mood purple genz flowlolo"),
        StickerItem("say_less", "🤝", "Say Less", "Gen-Z", 0xFF14B8A6, "say less bet deal ok genz"),
        StickerItem("main_char", "👑", "Main Character", "Gen-Z", 0xFFF59E0B, "crown main character energy hero genz"),
        StickerItem("big_yikes", "🫠", "I'm Melting", "Gen-Z", 0xFFF97316, "melting awkward oof cringe genz")
    )

    val VIBES_QUICK_INSERTS: List<VibeQuickInsertItem> = listOf(
        VibeQuickInsertItem("purple_aura", "✨💜✨", "Purple Aura", "Love", "aura purple sparkle aesthetic love"),
        VibeQuickInsertItem("dil_se", "❤️‍🔥🌹", "Dil Se", "Love", "love heart fire rose passion pyaar"),
        VibeQuickInsertItem("big_hug", "🫂💛🫶", "Warm Hug", "Love", "hug care friend pyaar love"),
        VibeQuickInsertItem("cute_crush", "🥹💗✨", "Soft Vibes", "Love", "soft cute blush heart crush"),
        VibeQuickInsertItem("full_fire", "🔥💯🚀", "Full Fire", "Energy", "fire lit 100 rocket hype energy"),
        VibeQuickInsertItem("boss_energy", "😎👑⚡", "Boss Energy", "Energy", "boss crown cool swag energy"),
        VibeQuickInsertItem("focus_flow", "☕💻✨", "Focus Flow", "Energy", "focus work coffee code grind"),
        VibeQuickInsertItem("desi_chai", "☕🙏✨", "Chai Vibes", "Desi", "chai namaste india morning vibe"),
        VibeQuickInsertItem("festive_glow", "🪔🎆💛", "Festive Glow", "Desi", "diwali diya festive lights india"),
        VibeQuickInsertItem("team_india", "🇮🇳🏏🔥", "Cricket Hype", "Desi", "india cricket ipl match win"),
        VibeQuickInsertItem("bday_boom", "🎂🥳🎉", "B'Day Boom", "Celebrate", "birthday cake party wish celebrate"),
        VibeQuickInsertItem("champ_mode", "🏆👏🎊", "Big Win", "Celebrate", "win trophy congrats clap celebrate")
    )

    val ANIMATED_GIFS = listOf(
        AnimatedGifItem("1f602", "😂", "Laughing", "laugh funny haha lol hasi comedy", "Reactions"),
        AnimatedGifItem("2764_fe0f", "❤️", "Heart", "love heart pyaar dil red", "Love"),
        AnimatedGifItem("1f525", "🔥", "Fire", "fire lit mast hot awesome desi", "Desi"),
        AnimatedGifItem("1f44f", "👏", "Clap", "clap bravo congrats applause wah", "Celebrate"),
        AnimatedGifItem("1f389", "🎉", "Party", "party celebrate congrats birthday", "Celebrate"),
        AnimatedGifItem("1f60d", "😍", "Heart Eyes", "love crush wow cute adorable", "Love"),
        AnimatedGifItem("1f64f", "🙏", "Namaste", "namaste please thanks namaskar shukriya desi", "Desi"),
        AnimatedGifItem("1f44d", "👍", "Thumbs Up", "ok yes good nice agree done", "Reactions"),
        AnimatedGifItem("1f92f", "🤯", "Mind Blown", "mind blown shock omg crazy", "Reactions"),
        AnimatedGifItem("1f680", "🚀", "Rocket", "rocket launch fast grow startup work", "Work"),
        AnimatedGifItem("1f4af", "💯", "100", "100 perfect agree sach real", "Reactions"),
        AnimatedGifItem("1f973", "🥳", "Celebrate", "party birthday cheer celebration", "Celebrate"),
        AnimatedGifItem("1f483", "💃", "Dance", "dance nach happy party music desi", "Desi"),
        AnimatedGifItem("1f62d", "😭", "Cry", "cry sad tears emotional rona", "Reactions"),
        AnimatedGifItem("1f60e", "😎", "Cool", "cool swag boss sunglasses desi", "Desi"),
        AnimatedGifItem("1f91d", "🤝", "Handshake", "deal partner agree business work", "Work"),
        AnimatedGifItem("1fac2", "🫂", "Hug", "hug pyaar care friend comfort", "Love"),
        AnimatedGifItem("1fae1", "🫡", "Salute", "salute respect sir yes done", "Reactions"),
        AnimatedGifItem("1f914", "🤔", "Thinking", "think hmm doubt question", "Reactions"),
        AnimatedGifItem("1f929", "🤩", "Starry", "wow amazing star bright", "Celebrate"),
        AnimatedGifItem("1f4b0", "💰", "Money", "money cash payment rupee wealth work", "Work"),
        AnimatedGifItem("2615", "☕", "Chai / Coffee", "chai coffee tea morning work desi", "Desi"),
        AnimatedGifItem("1f3c6", "🏆", "Trophy", "win winner first champion award", "Celebrate"),
        AnimatedGifItem("2728", "✨", "Sparkles", "sparkle magic clean wow shine", "Love"),
        AnimatedGifItem("1f609", "😉", "Wink", "wink playful tease smile", "Love"),
        AnimatedGifItem("1f634", "😴", "Sleep", "sleep tired goodnight sone meme", "Memes"),
        AnimatedGifItem("1f44b", "👋", "Wave", "hi hello bye tata wave", "Reactions"),
        AnimatedGifItem("1f382", "🎂", "Birthday", "birthday cake happy party", "Celebrate"),
        AnimatedGifItem("1f621", "😡", "Angry", "angry mad gussa rage meme", "Memes"),
        AnimatedGifItem("1f440", "👀", "Eyes", "eyes looking watch notice meme", "Memes"),
        AnimatedGifItem("1f4aa", "💪", "Strong", "strong muscle power gym work hustle", "Work"),
        AnimatedGifItem("1f422", "🐢", "Slow", "slow turtle late wait meme funny", "Memes"),
        AnimatedGifItem("1f4a9", "💩", "Oops", "oops poop funny joke meme", "Memes"),
        AnimatedGifItem("1f54a_fe0f", "🕊️", "Peace", "peace dove calm love shanti", "Love")
    )

    private fun assetFilesForCategory(category: EmojiCategoryTab): List<String> = when (category) {
        EmojiCategoryTab.RECENTS -> emptyList()
        EmojiCategoryTab.SMILEYS -> listOf("emoji/SMILEYS_AND_EMOTION.txt")
        EmojiCategoryTab.HEART_VIBES -> listOf("emoji/ACTIVITIES.txt")
        EmojiCategoryTab.HANDS_PEOPLE -> listOf("emoji/PEOPLE_AND_BODY.txt")
        EmojiCategoryTab.ANIMALS_NATURE -> listOf("emoji/ANIMALS_AND_NATURE.txt")
        EmojiCategoryTab.FOOD -> listOf("emoji/FOOD_AND_DRINK.txt")
        EmojiCategoryTab.TRAVEL -> listOf("emoji/TRAVEL_AND_PLACES.txt", "emoji/FLAGS.txt")
        EmojiCategoryTab.OBJECTS_SYMBOLS -> listOf("emoji/OBJECTS.txt", "emoji/SYMBOLS.txt")
    }

    fun curatedEmojisForCategory(category: EmojiCategoryTab): List<String> =
        EMOJI_TAG_CATALOG.filter { it.category == category }.map { it.glyph }

    suspend fun loadCategoryEmojis(context: Context, category: EmojiCategoryTab): List<String> {
        if (category == EmojiCategoryTab.RECENTS) return emptyList()
        emojiCategoryCache[category]?.let { return it }
        return withContext(Dispatchers.IO) {
            emojiCategoryCache[category]?.let { return@withContext it }
            val result = LinkedHashSet<String>()
            curatedEmojisForCategory(category).forEach { result.add(it) }
            assetFilesForCategory(category).forEach { path ->
                runCatching {
                    context.assets.open(path).bufferedReader().useLines { lines ->
                        lines.forEach { rawLine ->
                            val firstToken = rawLine.trim().split(' ', '\t').firstOrNull().orEmpty()
                            if (firstToken.isNotEmpty() && !SupportedEmojis.isUnsupported(firstToken)) {
                                result.add(firstToken)
                            }
                        }
                    }
                }
            }
            val list = result.toList()
            emojiCategoryCache[category] = list
            list
        }
    }

    fun filterEmojis(
        query: String,
        category: EmojiCategoryTab? = null,
        loadedCategoryEmojis: List<String>? = null
    ): List<String> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            return loadedCategoryEmojis?.takeIf { it.isNotEmpty() }
                ?: category?.let { curatedEmojisForCategory(it) }
                ?: EMOJI_TAG_CATALOG.map { it.glyph }
        }
        val matches = LinkedHashSet<String>()
        EMOJI_TAG_CATALOG.forEach { item ->
            if (item.tags.contains(q) || item.glyph.contains(q) || item.category.label.lowercase().contains(q)) {
                matches.add(item.glyph)
            }
        }
        loadedCategoryEmojis?.forEach { glyph ->
            if (glyph.contains(q)) matches.add(glyph)
        }
        return matches.toList()
    }

    fun filterKaomoji(query: String, category: String = "All"): List<KaomojiItem> {
        val q = query.trim().lowercase()
        return KAOMOJI_CATALOG.filter { item ->
            val catOk = q.isNotEmpty() || category == "All" || item.category.equals(category, ignoreCase = true)
            val qOk = q.isEmpty() || item.tags.contains(q) || item.label.lowercase().contains(q) || item.glyph.lowercase().contains(q)
            catOk && qOk
        }
    }

    fun filterEmojiArt(query: String, category: String = "All"): List<EmojiArtItem> {
        val q = query.trim().lowercase()
        return EMOJI_ART_CATALOG.filter { item ->
            val catOk = q.isNotEmpty() || category == "All" || item.category.equals(category, ignoreCase = true)
            val qOk = q.isEmpty() || item.tags.contains(q) || item.title.lowercase().contains(q) || item.art.contains(q)
            catOk && qOk
        }
    }

    fun filterStickers(query: String, category: String = "All"): List<StickerItem> {
        val q = query.trim().lowercase()
        return STICKER_CATALOG.filter { item ->
            val catOk = q.isNotEmpty() || category == "All" || item.category.equals(category, ignoreCase = true)
            val qOk = q.isEmpty() || item.tags.contains(q) || item.caption.lowercase().contains(q) || item.emoji.contains(q)
            catOk && qOk
        }
    }

    fun filterVibes(query: String, category: String = "All"): List<VibeQuickInsertItem> {
        val q = query.trim().lowercase()
        return VIBES_QUICK_INSERTS.filter { item ->
            val catOk = q.isNotEmpty() || category == "All" || item.category.equals(category, ignoreCase = true)
            val qOk = q.isEmpty() || item.tags.contains(q) || item.title.lowercase().contains(q) || item.combo.contains(q)
            catOk && qOk
        }
    }

    fun filterGifs(query: String): List<AnimatedGifItem> = filterGifs(query, "All")

    fun filterGifs(query: String, category: String): List<AnimatedGifItem> {
        val q = query.trim().lowercase()
        return ANIMATED_GIFS.filter { item ->
            val catOk = q.isNotEmpty() || category == "All" || item.category.equals(category, ignoreCase = true)
            val qOk = q.isEmpty() || item.tags.contains(q) || item.title.lowercase().contains(q) || item.emoji.contains(q)
            catOk && qOk
        }
    }

    private fun clipboardMediaDir(context: Context): File =
        File(context.filesDir, "clipboard").apply { mkdirs() }

    private val stickerPreviewCache = LruCache<String, Bitmap>(32)

    fun stickerMimeType(preferWebp: Boolean = false): String =
        if (preferWebp) "image/webp" else "image/png"

    fun cachedStickerFile(context: Context, item: StickerItem, preferWebp: Boolean = false): File {
        val ext = if (preferWebp) "webp" else "png"
        return File(clipboardMediaDir(context), "flowlolo_sticker_v2_${item.id}.$ext")
    }

    fun cachedGifFile(context: Context, item: AnimatedGifItem): File =
        File(clipboardMediaDir(context), "flowlolo_gif_${item.cacheKey}.gif")

    private fun cachedWebpFile(context: Context, item: AnimatedGifItem): File =
        File(clipboardMediaDir(context), "flowlolo_gif_${item.cacheKey}.webp")

    private fun shiftColorBrightness(color: Int, factor: Float): Int {
        val a = AndroidColor.alpha(color)
        val r = (AndroidColor.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (AndroidColor.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (AndroidColor.blue(color) * factor).toInt().coerceIn(0, 255)
        return AndroidColor.argb(a, r, g, b)
    }

    private fun renderStickerBitmap(item: StickerItem): Bitmap {
        val w = 512
        val h = 320
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val accentInt = item.accentHex.toInt()
        val lightAccent = shiftColorBrightness(accentInt, 1.24f)
        val deepAccent = shiftColorBrightness(accentInt, 0.62f)

        val cardRect = RectF(18f, 18f, w - 18f, h - 22f)
        val shadowRect = RectF(22f, 26f, w - 14f, h - 14f)

        // Soft drop shadow for sticker depth
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(72, 15, 23, 42)
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(shadowRect, 54f, 54f, shadowPaint)

        // Rich diagonal gradient body
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cardRect.left, cardRect.top, cardRect.right, cardRect.bottom,
                intArrayOf(lightAccent, accentInt, deepAccent),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(cardRect, 54f, 54f, bgPaint)

        // Subtle decorative glossy highlights inside clipped rounded card
        canvas.save()
        val clipPath = Path().apply {
            addRoundRect(cardRect, 54f, 54f, Path.Direction.CW)
        }
        canvas.clipPath(clipPath)
        val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(46, 255, 255, 255)
            style = Paint.Style.FILL
        }
        canvas.drawCircle(92f, 64f, 120f, orbPaint)
        canvas.drawCircle(w - 60f, h - 52f, 96f, orbPaint)
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(120, 255, 255, 255)
            style = Paint.Style.FILL
        }
        canvas.drawCircle(76f, 76f, 8f, dotPaint)
        canvas.drawCircle(104f, 54f, 5f, dotPaint)
        canvas.drawCircle(w - 80f, h - 70f, 7f, dotPaint)
        canvas.restore()

        // Crisp double artwork border (outer white sticker edge + soft inner glow)
        val outerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(242, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 9f
        }
        canvas.drawRoundRect(cardRect, 54f, 54f, outerBorderPaint)
        val innerRect = RectF(cardRect.left + 9f, cardRect.top + 9f, cardRect.right - 9f, cardRect.bottom - 9f)
        val innerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(95, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        canvas.drawRoundRect(innerRect, 46f, 46f, innerBorderPaint)

        // Category badge pill top-right
        val catLabel = item.category.uppercase()
        val catTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val catW = (catTextPaint.measureText(catLabel) + 28f).coerceAtLeast(84f)
        val catRect = RectF(cardRect.right - 22f - catW, cardRect.top + 18f, cardRect.right - 22f, cardRect.top + 52f)
        val catBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(66, 0, 0, 0)
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(catRect, 18f, 18f, catBgPaint)
        canvas.drawText(catLabel, catRect.centerX(), catRect.centerY() + 7f, catTextPaint)

        // Bold sticker emoji illustration
        val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 132f
            textAlign = Paint.Align.CENTER
            setShadowLayer(8f, 0f, 5f, AndroidColor.argb(95, 0, 0, 0))
        }
        canvas.drawText(item.emoji, w / 2f, 178f, emojiPaint)

        // Stylized auto-scaled bold caption typography
        val maxTextWidth = w - 92f
        var captionSize = 54f
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = captionSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            setShadowLayer(6f, 0f, 3f, AndroidColor.argb(125, 0, 0, 0))
        }
        while (captionSize > 30f && labelPaint.measureText(item.caption) > maxTextWidth) {
            captionSize -= 2f
            labelPaint.textSize = captionSize
        }
        canvas.drawText(item.caption, w / 2f, 260f, labelPaint)
        return bmp
    }

    private fun compressStickerFile(bmp: Bitmap, target: File, preferWebp: Boolean): Boolean {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        return runCatching {
            val format = if (preferWebp) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
            } else {
                Bitmap.CompressFormat.PNG
            }
            val quality = if (preferWebp) 90 else 95
            FileOutputStream(tmp).use { fos ->
                bmp.compress(format, quality, fos)
            }
            if (tmp.length() > 256L) {
                target.delete()
                tmp.renameTo(target)
            } else {
                tmp.delete()
                false
            }
        }.getOrDefault(false)
    }

    suspend fun loadStickerPreviewBitmap(
        context: Context,
        item: StickerItem,
        preferWebp: Boolean = false
    ): Bitmap? {
        stickerPreviewCache.get(item.id)?.takeIf { !it.isRecycled }?.let { return it }
        return withContext(Dispatchers.IO) {
            stickerPreviewCache.get(item.id)?.takeIf { !it.isRecycled }?.let { return@withContext it }
            val file = cachedStickerFile(context, item, preferWebp)
            if (!file.exists() || file.length() < 256L) {
                val rendered = runCatching { renderStickerBitmap(item) }.getOrNull()
                if (rendered != null) {
                    compressStickerFile(rendered, file, preferWebp)
                    val thumb = runCatching { Bitmap.createScaledBitmap(rendered, 256, 160, true) }.getOrNull()
                    if (thumb != null && thumb !== rendered) {
                        rendered.recycle()
                        stickerPreviewCache.put(item.id, thumb)
                        return@withContext thumb
                    }
                    stickerPreviewCache.put(item.id, rendered)
                    return@withContext rendered
                }
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            val decoded = runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }.getOrNull()
            if (decoded != null) {
                stickerPreviewCache.put(item.id, decoded)
            }
            decoded
        }
    }

    suspend fun ensureStickerContentUri(
        context: Context,
        item: StickerItem,
        preferWebp: Boolean = false
    ): Uri? = withContext(Dispatchers.IO) {
        val target = cachedStickerFile(context, item, preferWebp)
        if (!target.exists() || target.length() < 256L) {
            val rendered = runCatching {
                val bmp = renderStickerBitmap(item)
                try {
                    compressStickerFile(bmp, target, preferWebp)
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }.getOrDefault(false)
            if (!rendered || !target.exists()) return@withContext null
        }
        uriForClipboardFile(context, target)
    }

    fun resolveCachedGifOrWebpFile(context: Context, item: AnimatedGifItem): File? {
        val gifFile = cachedGifFile(context, item)
        if (KlipyGifClient.isValidGifOrWebpFile(gifFile)) return gifFile
        if (gifFile.exists()) runCatching { gifFile.delete() }

        val webpFile = cachedWebpFile(context, item)
        if (KlipyGifClient.isValidGifOrWebpFile(webpFile)) return webpFile
        if (webpFile.exists()) runCatching { webpFile.delete() }
        return null
    }

    suspend fun ensureGifContentWithMime(context: Context, item: AnimatedGifItem): Pair<Uri, String>? =
        withContext(Dispatchers.IO) {
            val cached = resolveCachedGifOrWebpFile(context, item)
            if (cached != null) {
                val uri = uriForClipboardFile(context, cached) ?: return@withContext null
                return@withContext uri to KlipyGifClient.mimeTypeForFile(cached)
            }
            if (FlowLoLoPrefs.snapshot.value.offlineOnly) return@withContext null

            val gifTarget = cachedGifFile(context, item)
            val gifOk = KlipyGifClient.downloadAndValidateMedia(item.gifUrl, gifTarget)
            if (gifOk && KlipyGifClient.isValidGifOrWebpFile(gifTarget)) {
                val uri = uriForClipboardFile(context, gifTarget) ?: return@withContext null
                return@withContext uri to KlipyGifClient.mimeTypeForFile(gifTarget)
            }

            // Fallback to animated WebP (helps when Noto .gif fails/404s or Klipy returns webp-only)
            val webpUrl = item.webpUrl
            if (webpUrl.isNotBlank() && webpUrl != item.gifUrl) {
                val webpTarget = cachedWebpFile(context, item)
                val webpOk = KlipyGifClient.downloadAndValidateMedia(webpUrl, webpTarget)
                if (webpOk && KlipyGifClient.isValidGifOrWebpFile(webpTarget)) {
                    val uri = uriForClipboardFile(context, webpTarget) ?: return@withContext null
                    return@withContext uri to KlipyGifClient.mimeTypeForFile(webpTarget)
                }
            }
            null
        }

    suspend fun ensureGifContentUri(context: Context, item: AnimatedGifItem): Uri? =
        ensureGifContentWithMime(context, item)?.first

    fun trimBeyond(context: Context, maxCount: Int = MAX_SIGNATURES): List<File> {
        val limit = maxCount.coerceAtLeast(0)
        val dir = clipboardMediaDir(context)
        val all = dir.listFiles { f ->
            f.isFile && f.name.startsWith("flowlolo_sig_") && f.name.endsWith(".png")
        }.orEmpty()
        val valid = mutableListOf<File>()
        for (f in all) {
            if (f.length() > 64L) {
                valid += f
            } else {
                runCatching { f.delete() }
            }
        }
        val sorted = valid.sortedWith(
            compareByDescending<File> { it.lastModified() }.thenByDescending { it.name }
        )
        if (sorted.size > limit) {
            sorted.drop(limit).forEach { runCatching { it.delete() } }
        }
        return sorted.take(limit)
    }

    fun listSavedSignatures(context: Context): List<File> =
        trimBeyond(context, MAX_SIGNATURES)

    fun uriForClipboardFile(context: Context, file: File): Uri? = runCatching {
        val authority = context.getString(R.string.clipboard_provider_authority)
        FileProvider.getUriForFile(context, authority, file)
    }.getOrNull()

    fun deleteSavedSignature(file: File) {
        runCatching { file.delete() }
    }

    fun saveSignatureFile(
        context: Context,
        strokes: List<Pair<List<Offset>, Color>>,
        canvasWidth: Int,
        canvasHeight: Int
    ): File? {
        if (strokes.isEmpty() || canvasWidth <= 0 || canvasHeight <= 0) return null
        val outW = 640
        val outH = 280
        val sx = outW.toFloat() / canvasWidth.toFloat()
        val sy = outH.toFloat() / canvasHeight.toFloat()

        val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(AndroidColor.WHITE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        for ((pts, col) in strokes) {
            if (pts.isEmpty()) continue
            paint.color = col.toArgb()
            if (pts.size == 1) {
                canvas.drawPoint(pts[0].x * sx, pts[0].y * sy, paint)
            } else {
                val path = Path()
                path.moveTo(pts[0].x * sx, pts[0].y * sy)
                for (i in 1 until pts.size) {
                    path.lineTo(pts[i].x * sx, pts[i].y * sy)
                }
                canvas.drawPath(path, paint)
            }
        }

        val dir = clipboardMediaDir(context)
        val seq = sigSequence.incrementAndGet().toString().padStart(4, '0')
        val file = File(dir, "flowlolo_sig_${System.currentTimeMillis()}_$seq.png")
        return runCatching {
            val ok = try {
                FileOutputStream(file).use { fos ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
                }
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
            if (!ok || !file.exists() || file.length() <= 64L) {
                runCatching { file.delete() }
                return null
            }
            // Enforce strict MAX_SIGNATURES = 6 on disk & catalog list
            trimBeyond(context, MAX_SIGNATURES)
            if (file.exists()) file else null
        }.getOrNull()
    }

    fun renderAndSaveSignaturePng(
        context: Context,
        strokes: List<Pair<List<Offset>, Color>>,
        canvasWidth: Int,
        canvasHeight: Int
    ): Pair<File, Uri>? {
        val file = saveSignatureFile(context, strokes, canvasWidth, canvasHeight) ?: return null
        val uri = uriForClipboardFile(context, file) ?: return null
        return file to uri
    }
}

private suspend fun loadAnimatedPreviewDrawable(context: Context, item: AnimatedGifItem): Drawable? =
    withContext(Dispatchers.IO) {
        var file = FlowLoLoMediaCatalog.resolveCachedGifOrWebpFile(context, item)
        if (file == null) {
            if (!FlowLoLoPrefs.snapshot.value.offlineOnly) {
                FlowLoLoMediaCatalog.ensureGifContentWithMime(context, item)
                file = FlowLoLoMediaCatalog.resolveCachedGifOrWebpFile(context, item)
            }
        }
        val target = file ?: return@withContext null
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val src = ImageDecoder.createSource(target)
                ImageDecoder.decodeDrawable(src)
            } else {
                val bmp = BitmapFactory.decodeFile(target.absolutePath) ?: return@runCatching null
                android.graphics.drawable.BitmapDrawable(context.resources, bmp)
            }
        }.getOrElse {
            // Corrupt blob that failed decoding despite header: remove cleanly so emoji preview stays visible
            runCatching { target.delete() }
            null
        }
    }

@Composable
fun AnimatedGifTile(
    item: AnimatedGifItem,
    isDarkSurface: Boolean,
    modifier: Modifier = Modifier,
    onSelectGif: (Uri) -> Unit,
    onFallbackEmoji: (String) -> Unit,
    onSelectGifWithMime: ((Uri, String) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var drawable by remember(item.hexCode) { mutableStateOf<Drawable?>(null) }
    var isSending by remember { mutableStateOf(false) }

    val fieldBg = if (isDarkSurface) Color(0xFF252B3B) else Color.White
    val borderColor = if (isDarkSurface) Color(0xFF343C50) else Color(0xFFDCE3ED)
    val fgColor = if (isDarkSurface) Color(0xFFF1F5F9) else Color(0xFF111827)
    val accent = Color(0xFF7C3AED)

    LaunchedEffect(item.hexCode, item.gifUrl) {
        drawable = loadAnimatedPreviewDrawable(context, item)
    }

    DisposableEffect(item.hexCode, drawable) {
        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && drawable is AnimatedImageDrawable) {
                runCatching { (drawable as AnimatedImageDrawable).stop() }
            }
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(fieldBg)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable(enabled = !isSending) {
                isSending = true
                scope.launch {
                    val result = FlowLoLoMediaCatalog.ensureGifContentWithMime(context, item)
                    isSending = false
                    if (result != null) {
                        if (onSelectGifWithMime != null) {
                            onSelectGifWithMime(result.first, result.second)
                        } else {
                            onSelectGif(result.first)
                        }
                    } else {
                        onFallbackEmoji(item.emoji)
                    }
                }
            }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (isDarkSurface) Color(0xFF1A1F2B) else Color(0xFFF3F6FA)),
            contentAlignment = Alignment.Center
        ) {
            // Render emoji preview underneath ImageView so transparent frame 0 never leaves a blank icon
            Text(item.emoji, fontSize = 24.sp)
            val activeDrawable = drawable
            if (activeDrawable != null) {
                AndroidView(
                    factory = { ctx ->
                        ImageView(ctx).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                        }
                    },
                    update = { imgView ->
                        if (imgView.drawable !== activeDrawable) {
                            imgView.setImageDrawable(activeDrawable)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && activeDrawable is AnimatedImageDrawable) {
                                activeDrawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                                imgView.post {
                                    runCatching {
                                        if (imgView.drawable === activeDrawable && !activeDrawable.isRunning) {
                                            activeDrawable.start()
                                        }
                                    }
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize().padding(2.dp)
                )
            }
            if (isSending) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.25f)),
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
                text = item.title,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = fgColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(accent.copy(alpha = if (isDarkSurface) 0.22f else 0.12f))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = if (item.isKlipy) "KLIPY" else "GIF",
                    fontSize = 9.sp,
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
fun GifThumbnailTile(
    item: AnimatedGifItem,
    isDarkSurface: Boolean,
    onSelectGif: (Uri) -> Unit,
    onFallbackEmoji: (String) -> Unit,
    onSelectGifWithMime: ((Uri, String) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var drawable by remember(item.hexCode) { mutableStateOf<Drawable?>(null) }
    var isSending by remember { mutableStateOf(false) }

    val fieldBg = if (isDarkSurface) Color(0xFF252B3B) else Color.White
    val borderColor = if (isDarkSurface) Color(0xFF343C50) else Color(0xFFDCE3ED)
    val fgColor = if (isDarkSurface) Color(0xFFF1F5F9) else Color(0xFF111827)
    val accent = Color(0xFF7C3AED)

    LaunchedEffect(item.hexCode, item.gifUrl) {
        drawable = loadAnimatedPreviewDrawable(context, item)
    }

    DisposableEffect(item.hexCode, drawable) {
        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && drawable is AnimatedImageDrawable) {
                runCatching { (drawable as AnimatedImageDrawable).stop() }
            }
        }
    }

    Column(
        modifier = Modifier
            .width(64.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(fieldBg)
            .border(0.75.dp, borderColor, RoundedCornerShape(10.dp))
            .clickable(enabled = !isSending) {
                isSending = true
                scope.launch {
                    val result = FlowLoLoMediaCatalog.ensureGifContentWithMime(context, item)
                    isSending = false
                    if (result != null) {
                        if (onSelectGifWithMime != null) {
                            onSelectGifWithMime(result.first, result.second)
                        } else {
                            onSelectGif(result.first)
                        }
                    } else {
                        onFallbackEmoji(item.emoji)
                    }
                }
            }
            .padding(vertical = 4.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Box(
            modifier = Modifier.size(38.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(item.emoji, fontSize = 22.sp)
            val activeDrawable = drawable
            if (activeDrawable != null) {
                AndroidView(
                    factory = { ctx ->
                        ImageView(ctx).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                        }
                    },
                    update = { imgView ->
                        if (imgView.drawable !== activeDrawable) {
                            imgView.setImageDrawable(activeDrawable)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && activeDrawable is AnimatedImageDrawable) {
                                activeDrawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                                imgView.post {
                                    runCatching {
                                        if (imgView.drawable === activeDrawable && !activeDrawable.isRunning) {
                                            activeDrawable.start()
                                        }
                                    }
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (isSending) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = accent)
            }
        }
        Text(
            text = item.title,
            fontSize = 9.sp,
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun DrawAndSignatureOverlay(
    isDarkSurface: Boolean,
    onInsertImageUri: (Uri, String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val strokes = remember { mutableStateListOf<Pair<List<Offset>, Color>>() }
    var activePoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var activeInk by remember { mutableStateOf(Color(0xFF111827)) }
    var canvasSize by remember { mutableStateOf(IntSize(600, 240)) }
    var savedSigTick by remember { mutableIntStateOf(0) }

    val savedSignatures = remember(savedSigTick) {
        FlowLoLoMediaCatalog.listSavedSignatures(context)
    }
    val isAtSignatureLimit = savedSignatures.size >= FlowLoLoMediaCatalog.MAX_SIGNATURES

    val cardBg = if (isDarkSurface) Color(0xFF1A1F2B) else Color(0xFFF3F6FA)
    val padBg = Color.White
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
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(Icons.Rounded.Draw, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = "Draw & Sign",
                    color = fgColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (isAtSignatureLimit) accent.copy(alpha = 0.18f)
                            else if (isDarkSurface) Color(0xFF252B3B) else Color.White
                        )
                        .border(0.75.dp, if (isAtSignatureLimit) accent else borderColor, RoundedCornerShape(8.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "Saved ${savedSignatures.size}/${FlowLoLoMediaCatalog.MAX_SIGNATURES}",
                        color = if (isAtSignatureLimit) (if (isDarkSurface) Color(0xFFC4B5FD) else accent) else mutedColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            // Ink swatches
            listOf(
                Color(0xFF111827),
                Color(0xFF7C3AED),
                Color(0xFF2563EB),
                Color(0xFFDC2626)
            ).forEach { ink ->
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(ink)
                        .border(
                            width = if (activeInk == ink) 2.dp else 1.dp,
                            color = if (activeInk == ink) accent else borderColor,
                            shape = CircleShape
                        )
                        .clickable { activeInk = ink }
                )
            }
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(if (isDarkSurface) Color(0xFF252B3B) else Color.White)
                    .clickable {
                        if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex)
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Undo, contentDescription = "Undo", tint = fgColor, modifier = Modifier.size(14.dp))
            }
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(if (isDarkSurface) Color(0xFF252B3B) else Color.White)
                    .clickable {
                        strokes.clear()
                        activePoints = emptyList()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear", tint = mutedColor, modifier = Modifier.size(14.dp))
            }
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(if (isDarkSurface) Color(0xFF252B3B) else Color.White)
                    .clickable { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Close Draw Pad", tint = mutedColor, modifier = Modifier.size(14.dp))
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(108.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(padBg)
                .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                .onSizeChanged { canvasSize = it }
                .pointerInput(activeInk) {
                    detectDragGestures(
                        onDragStart = { start -> activePoints = listOf(start) },
                        onDrag = { change, _ ->
                            change.consume()
                            activePoints = activePoints + change.position
                        },
                        onDragEnd = {
                            if (activePoints.isNotEmpty()) {
                                strokes.add(activePoints to activeInk)
                            }
                            activePoints = emptyList()
                        },
                        onDragCancel = { activePoints = emptyList() }
                    )
                }
        ) {
            if (strokes.isEmpty() && activePoints.isEmpty()) {
                Text(
                    "Sign or doodle here...",
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            ComposeCanvas(modifier = Modifier.fillMaxSize()) {
                for ((pts, col) in strokes) {
                    drawStrokePath(pts, col)
                }
                if (activePoints.isNotEmpty()) {
                    drawStrokePath(activePoints, activeInk)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (savedSignatures.isEmpty()) {
                    Text(
                        "No saved signatures (max ${FlowLoLoMediaCatalog.MAX_SIGNATURES})",
                        fontSize = 10.sp,
                        color = mutedColor,
                        maxLines = 1,
                        softWrap = false
                    )
                } else {
                    savedSignatures.forEachIndexed { idx, file ->
                        key(file.absolutePath) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isDarkSurface) Color(0xFF252B3B) else Color.White)
                                    .border(0.75.dp, borderColor, RoundedCornerShape(10.dp))
                                    .padding(start = 8.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "Sig ${idx + 1}",
                                    fontSize = 10.sp,
                                    color = fgColor,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier
                                        .clickable {
                                            FlowLoLoMediaCatalog.uriForClipboardFile(context, file)?.let { uri ->
                                                onInsertImageUri(uri, "Saved Signature")
                                            }
                                        }
                                        .padding(vertical = 2.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            FlowLoLoMediaCatalog.deleteSavedSignature(file)
                                            FlowLoLoMediaCatalog.trimBeyond(context, FlowLoLoMediaCatalog.MAX_SIGNATURES)
                                            savedSigTick++
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Delete Signature ${idx + 1}",
                                        tint = mutedColor,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val hasStrokes = strokes.isNotEmpty()
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isDarkSurface) Color(0xFF252B3B) else Color.White)
                    .border(0.75.dp, if (hasStrokes) borderColor else borderColor.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .clickable(enabled = hasStrokes) {
                        val saved = FlowLoLoMediaCatalog.saveSignatureFile(
                            context, strokes.toList(), canvasSize.width, canvasSize.height
                        )
                        if (saved != null) {
                            savedSigTick++
                        }
                    }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    Icons.Rounded.BookmarkAdd,
                    contentDescription = null,
                    tint = if (hasStrokes) accent else accent.copy(alpha = 0.4f),
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = if (isAtSignatureLimit) "Replace" else "Save",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (hasStrokes) fgColor else mutedColor,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (hasStrokes) accent else accent.copy(alpha = 0.4f))
                    .clickable(enabled = hasStrokes) {
                        val saved = FlowLoLoMediaCatalog.renderAndSaveSignaturePng(
                            context, strokes.toList(), canvasSize.width, canvasSize.height
                        )
                        if (saved != null) {
                            savedSigTick++
                            onInsertImageUri(saved.second, "FlowLoLo Signature")
                            onClose()
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(Icons.Rounded.Send, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                Text(
                    text = "Send PNG",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStrokePath(
    pts: List<Offset>,
    color: Color
) {
    if (pts.isEmpty()) return
    if (pts.size == 1) {
        drawCircle(color = color, radius = 3.5f, center = pts[0])
        return
    }
    val p = androidx.compose.ui.graphics.Path()
    p.moveTo(pts[0].x, pts[0].y)
    for (i in 1 until pts.size) {
        p.lineTo(pts[i].x, pts[i].y)
    }
    drawPath(
        path = p,
        color = color,
        style = androidx.compose.ui.graphics.drawscope.Stroke(
            width = 5f,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    )
}
