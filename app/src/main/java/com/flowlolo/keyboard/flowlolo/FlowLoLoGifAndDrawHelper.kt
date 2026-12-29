package com.flowlolo.keyboard.flowlolo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.flowlolo.keyboard.latin.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

data class AnimatedGifItem(
    val hexCode: String,
    val emoji: String,
    val title: String,
    val tags: String
) {
    val gifUrl: String
        get() = "https://fonts.gstatic.com/s/e/notoemoji/latest/$hexCode/512.gif"
}

/**
 * Key-free searchable library of Google Official Noto Animated Emoji GIFs
 * (`fonts.gstatic.com/s/e/notoemoji/latest/<hex>/512.gif`, CC-BY 4.0) + local Draw/Signature PNG storage.
 */
object FlowLoLoMediaCatalog {

    val ANIMATED_GIFS = listOf(
        AnimatedGifItem("1f602", "😂", "Laughing", "laugh funny haha lol hasi comedy"),
        AnimatedGifItem("2764_fe0f", "❤️", "Heart", "love heart pyaar dil red"),
        AnimatedGifItem("1f525", "🔥", "Fire", "fire lit mast hot awesome"),
        AnimatedGifItem("1f44f", "👏", "Clap", "clap bravo congrats applause wah"),
        AnimatedGifItem("1f389", "🎉", "Party", "party celebrate congrats birthday"),
        AnimatedGifItem("1f60d", "😍", "Heart Eyes", "love crush wow cute adorable"),
        AnimatedGifItem("1f64f", "🙏", "Namaste", "namaste please thanks namaskar shukriya"),
        AnimatedGifItem("1f44d", "👍", "Thumbs Up", "ok yes good nice agree done"),
        AnimatedGifItem("1f92f", "🤯", "Mind Blown", "mind blown shock omg crazy"),
        AnimatedGifItem("1f680", "🚀", "Rocket", "rocket launch fast grow startup"),
        AnimatedGifItem("1f4af", "💯", "100", "100 perfect agree sach real"),
        AnimatedGifItem("1f973", "🥳", "Celebrate", "party birthday cheer celebration"),
        AnimatedGifItem("1f483", "💃", "Dance", "dance nach happy party music"),
        AnimatedGifItem("1f62d", "😭", "Cry", "cry sad tears emotional rona"),
        AnimatedGifItem("1f60e", "😎", "Cool", "cool swag boss sunglasses"),
        AnimatedGifItem("1f91d", "🤝", "Handshake", "deal partner agree business"),
        AnimatedGifItem("1fac2", "🫂", "Hug", "hug pyaar care friend comfort"),
        AnimatedGifItem("1fae1", "🫡", "Salute", "salute respect sir yes done"),
        AnimatedGifItem("1f914", "🤔", "Thinking", "think hmm doubt question"),
        AnimatedGifItem("1f929", "🤩", "Starry", "wow amazing star bright"),
        AnimatedGifItem("1f4b0", "💰", "Money", "money cash payment rupee wealth"),
        AnimatedGifItem("2615", "☕", "Chai / Coffee", "chai coffee tea morning work"),
        AnimatedGifItem("1f3c6", "🏆", "Trophy", "win winner first champion award"),
        AnimatedGifItem("2728", "✨", "Sparkles", "sparkle magic clean wow shine"),
        AnimatedGifItem("1f609", "😉", "Wink", "wink playful tease smile"),
        AnimatedGifItem("1f634", "😴", "Sleep", "sleep tired goodnight sone"),
        AnimatedGifItem("1f44b", "👋", "Wave", "hi hello bye tata wave"),
        AnimatedGifItem("1f382", "🎂", "Birthday", "birthday cake happy party"),
        AnimatedGifItem("1f621", "😡", "Angry", "angry mad gussa rage"),
        AnimatedGifItem("1f440", "👀", "Eyes", "eyes looking watch notice")
    )

    fun filterGifs(query: String): List<AnimatedGifItem> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return ANIMATED_GIFS
        return ANIMATED_GIFS.filter {
            it.tags.contains(q) || it.title.lowercase().contains(q) || it.emoji.contains(q)
        }
    }

    private fun clipboardMediaDir(context: Context): File =
        File(context.filesDir, "clipboard").apply { mkdirs() }

    fun cachedGifFile(context: Context, item: AnimatedGifItem): File =
        File(clipboardMediaDir(context), "flowlolo_gif_${item.hexCode}.gif")

    suspend fun ensureGifContentUri(context: Context, item: AnimatedGifItem): Uri? = withContext(Dispatchers.IO) {
        val target = cachedGifFile(context, item)
        if (!target.exists() || target.length() < 256L) {
            val req = Request.Builder()
                .url(item.gifUrl)
                .header("User-Agent", "FlowLoLo/2.5")
                .build()
            val ok = runCatching {
                SharedHttpClients.apiClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use false
                    val body = resp.body ?: return@use false
                    val tmp = File(target.parentFile, "${target.name}.tmp")
                    body.byteStream().use { input ->
                        FileOutputStream(tmp).use { out ->
                            input.copyTo(out, 16 * 1024)
                        }
                    }
                    if (tmp.length() > 256L) {
                        target.delete()
                        tmp.renameTo(target)
                    } else {
                        tmp.delete()
                        false
                    }
                }
            }.getOrDefault(false)
            if (!ok || !target.exists()) return@withContext null
        }
        runCatching {
            val authority = context.getString(R.string.clipboard_provider_authority)
            FileProvider.getUriForFile(context, authority, target)
        }.getOrNull()
    }

    fun listSavedSignatures(context: Context): List<File> {
        val dir = clipboardMediaDir(context)
        return dir.listFiles { f ->
            f.isFile && f.name.startsWith("flowlolo_sig_") && f.name.endsWith(".png") && f.length() > 100L
        }?.sortedByDescending { it.lastModified() }?.take(6).orEmpty()
    }

    fun uriForClipboardFile(context: Context, file: File): Uri? = runCatching {
        val authority = context.getString(R.string.clipboard_provider_authority)
        FileProvider.getUriForFile(context, authority, file)
    }.getOrNull()

    fun deleteSavedSignature(file: File) {
        runCatching { file.delete() }
    }

    fun renderAndSaveSignaturePng(
        context: Context,
        strokes: List<Pair<List<Offset>, Color>>,
        canvasWidth: Int,
        canvasHeight: Int
    ): Pair<File, Uri>? {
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
        val file = File(dir, "flowlolo_sig_${System.currentTimeMillis()}.png")
        return runCatching {
            FileOutputStream(file).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
            }
            bitmap.recycle()
            // Trim older signatures beyond 8 files
            val existing = listSavedSignatures(context)
            if (existing.size > 6) {
                existing.drop(6).forEach { runCatching { it.delete() } }
            }
            val uri = uriForClipboardFile(context, file) ?: return null
            file to uri
        }.getOrNull()
    }
}

@Composable
fun GifThumbnailTile(
    item: AnimatedGifItem,
    isDarkSurface: Boolean,
    onSelectGif: (Uri) -> Unit,
    onFallbackEmoji: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var drawable by remember(item.hexCode) { mutableStateOf<Drawable?>(null) }
    var isSending by remember { mutableStateOf(false) }

    val fieldBg = if (isDarkSurface) Color(0xFF252B3B) else Color.White
    val borderColor = if (isDarkSurface) Color(0xFF343C50) else Color(0xFFDCE3ED)
    val fgColor = if (isDarkSurface) Color(0xFFF1F5F9) else Color(0xFF111827)
    val accent = Color(0xFF7C3AED)

    LaunchedEffect(item.hexCode) {
        drawable = withContext(Dispatchers.IO) {
            val file = FlowLoLoMediaCatalog.cachedGifFile(context, item)
            if (!file.exists() || file.length() < 256L) {
                FlowLoLoMediaCatalog.ensureGifContentUri(context, item)
            }
            if (!file.exists() || file.length() < 256L) return@withContext null
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val src = ImageDecoder.createSource(file)
                    val d = ImageDecoder.decodeDrawable(src)
                    if (d is AnimatedImageDrawable) d.start()
                    d
                } else {
                    val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: return@runCatching null
                    android.graphics.drawable.BitmapDrawable(context.resources, bmp)
                }
            }.getOrNull()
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
                    val uri = FlowLoLoMediaCatalog.ensureGifContentUri(context, item)
                    isSending = false
                    if (uri != null) {
                        onSelectGif(uri)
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
            when {
                isSending -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = accent)
                drawable != null -> {
                    AndroidView(
                        factory = { ctx ->
                            ImageView(ctx).apply {
                                scaleType = ImageView.ScaleType.FIT_CENTER
                            }
                        },
                        update = { imgView ->
                            imgView.setImageDrawable(drawable)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && drawable is AnimatedImageDrawable) {
                                (drawable as AnimatedImageDrawable).start()
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                else -> Text(item.emoji, fontSize = 22.sp)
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
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Rounded.Draw, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            Text(
                "Draw & Signature Pad",
                color = fgColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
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
                    Text("No saved signatures", fontSize = 10.sp, color = mutedColor)
                } else {
                    savedSignatures.forEachIndexed { idx, file ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isDarkSurface) Color(0xFF252B3B) else Color.White)
                                .border(0.75.dp, borderColor, RoundedCornerShape(10.dp))
                                .clickable {
                                    FlowLoLoMediaCatalog.uriForClipboardFile(context, file)?.let { uri ->
                                        onInsertImageUri(uri, "Saved Signature")
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Sig ${idx + 1}", fontSize = 10.sp, color = fgColor, fontWeight = FontWeight.Medium)
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Delete Signature",
                                tint = mutedColor,
                                modifier = Modifier
                                    .size(12.dp)
                                    .clickable {
                                        FlowLoLoMediaCatalog.deleteSavedSignature(file)
                                        savedSigTick++
                                    }
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isDarkSurface) Color(0xFF252B3B) else Color.White)
                    .border(0.75.dp, borderColor, RoundedCornerShape(12.dp))
                    .clickable(enabled = strokes.isNotEmpty()) {
                        val saved = FlowLoLoMediaCatalog.renderAndSaveSignaturePng(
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
                Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, tint = accent, modifier = Modifier.size(13.dp))
                Text("Save", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = fgColor)
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent)
                    .clickable(enabled = strokes.isNotEmpty()) {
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
                Text("Send PNG", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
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
