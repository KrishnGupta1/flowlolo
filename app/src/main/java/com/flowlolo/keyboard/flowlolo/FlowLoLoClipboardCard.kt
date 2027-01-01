package com.flowlolo.keyboard.flowlolo

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flowlolo.keyboard.latin.ClipboardHistoryEntry
import com.flowlolo.keyboard.latin.database.ClipboardDao

/**
 * Compact multi-clip Clipboard & Pinned Snippets manager inside the FlowLoLo companion app.
 * Lets users view, add, pin/unpin, copy, and remove clips alongside the 3-column keyboard grid.
 */
@Composable
fun FlowLoLoClipboardCard() {
    val context = LocalContext.current
    val dao = remember(context) { runCatching { ClipboardDao.getInstance(context) }.getOrNull() }
    var refreshTick by remember { mutableIntStateOf(0) }
    var showAll by remember { mutableStateOf(false) }
    var newClipText by remember { mutableStateOf("") }

    val clips: List<ClipboardHistoryEntry> = remember(dao, refreshTick) {
        dao?.getAll()?.toList().orEmpty()
    }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val pinnedCount = clips.count { it.isPinned }
    val visibleClips = if (showAll) clips.take(24) else clips.take(6)

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Clipboard & Pinned Clips", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(
                        "${clips.size} saved · $pinnedCount pinned",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (clips.size > pinnedCount && dao != null) {
                    OutlinedButton(onClick = {
                        dao.clearNonPinned()
                        refreshTick++
                    }) {
                        Text("Clear unpinned", fontSize = 11.sp)
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = newClipText,
                    onValueChange = { newClipText = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("Save a pinned note, email, UPI or reply", fontSize = 12.sp) }
                )
                FilledTonalButton(
                    enabled = newClipText.isNotBlank() && dao != null,
                    onClick = {
                        val trimmed = newClipText.trim()
                        if (trimmed.isNotEmpty() && dao != null) {
                            dao.addClip(System.currentTimeMillis(), true, trimmed)
                            newClipText = ""
                            refreshTick++
                        }
                    }
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Pin clip", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("Pin", fontSize = 12.sp)
                }
            }

            if (visibleClips.isEmpty()) {
                Text(
                    "Copy anything in any app — it stays saved here and in the keyboard Clipboard tab.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                visibleClips.forEach { entry ->
                    val label = entry.text?.trim().takeIf { !it.isNullOrBlank() }
                        ?: entry.filename?.let { "Saved media clip" }
                        ?: "Empty clip"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (entry.isPinned) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            )
                            .clickable(enabled = !entry.text.isNullOrBlank()) {
                                copyClipText(context, entry.text.orEmpty())
                            }
                            .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            modifier = Modifier.weight(1f),
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        IconButton(
                            onClick = {
                                dao?.togglePinned(entry.id)
                                refreshTick++
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.Rounded.PushPin,
                                contentDescription = if (entry.isPinned) "Unpin" else "Pin",
                                modifier = Modifier.size(16.dp),
                                tint = if (entry.isPinned) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            )
                        }
                        if (!entry.text.isNullOrBlank()) {
                            IconButton(
                                onClick = { copyClipText(context, entry.text) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                dao?.deleteClipById(entry.id)
                                refreshTick++
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete",
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                        }
                    }
                }
            }

            if (clips.size > 6) {
                OutlinedButton(
                    onClick = { showAll = !showAll },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (showAll) "Show less" else "Show all (${clips.size})", fontSize = 11.sp)
                }
            }
        }
    }
}

private fun copyClipText(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val bounded = if (text.length > 100_000) text.take(100_000) else text
    val ok = runCatching {
        cm.setPrimaryClip(ClipData.newPlainText("FlowLoLo clip", bounded))
    }.isSuccess
    Toast.makeText(context, if (ok) "Copied" else "Could not copy clip", Toast.LENGTH_SHORT).show()
}
