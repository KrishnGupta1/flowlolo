// SPDX-License-Identifier: GPL-3.0-only

package com.flowlolo.keyboard.latin

import android.annotation.SuppressLint
import android.content.ClipDescription
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Build
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.FileProvider
import com.flowlolo.keyboard.latin.common.ColorType
import com.flowlolo.keyboard.latin.settings.Settings
import com.flowlolo.keyboard.latin.utils.Log
import androidx.core.view.inputmethod.InputContentInfoCompat
import com.flowlolo.keyboard.latin.database.ClipboardDao
import java.io.File

class ClipboardHistoryEntry(
    val id: Long,
    var timeStamp: Long,
    var isPinned: Boolean,
    val text: String?,
    val filename: String?,
    val mimeTypes: List<String>?
) : Comparable<ClipboardHistoryEntry> {
    // for display order
    override fun compareTo(other: ClipboardHistoryEntry): Int {
        val result = other.isPinned.compareTo(isPinned)
        if (result == 0) return other.timeStamp.compareTo(timeStamp)
        if (Settings.getValues()?.mClipboardHistoryPinnedFirst == false) return -result
        return result
    }

    fun getContentInfo(context: Context): InputContentInfoCompat? {
        val uri = getContentUri(context) ?: return null
        val safeMimes = mimeTypes?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() } ?: listOf("*/*")
        return runCatching {
            InputContentInfoCompat(uri, ClipDescription(text ?: "", safeMimes.toTypedArray()), null)
        }.onFailure {
            Log.w("ClipboardHistoryEntry", "could not build InputContentInfo for clip $id", it)
        }.getOrNull()
    }

    fun getContentUri(context: Context): android.net.Uri? {
        val safeName = filename?.takeIf { it.isNotBlank() }?.let { File(it).name } ?: return null
        val dir = ClipboardDao.resolveClipFilesDir(context)
        return runCatching {
            FileProvider.getUriForFile(
                context,
                context.getString(R.string.clipboard_provider_authority),
                File(dir, safeName)
            )
        }.onFailure {
            Log.w("ClipboardHistoryEntry", "could not resolve content Uri for clip $id", it)
        }.getOrNull()
    }

    // todo: if slow we could decode images it in a coroutine, or use cached preview images
    @SuppressLint("SetTextI18n")
    fun setImageAndDescription(imageView: ImageView, textView: TextView) {
        imageView.setImageDrawable(null)
        val safeName = filename?.takeIf { it.isNotBlank() }?.let { File(it).name }
        if (safeName == null) {
            textView.text = text?.take(1000)
            return
        }
        val file = File(ClipboardDao.resolveClipFilesDir(imageView.context), safeName)
        if (file.isFile) {
            try {
                val opt = BitmapFactory.Options()
                opt.inJustDecodeBounds = true
                BitmapFactory.decodeFile(file.absolutePath, opt)
                if (opt.outWidth > 0 && opt.outHeight > 0) {
                    val widthPx = imageView.resources.displayMetrics.widthPixels.takeIf { it > 0 } ?: 720
                    val targetMax = (widthPx / 2).coerceIn(180, 540)
                    var sample = 1
                    while (opt.outWidth / sample > targetMax || opt.outHeight / sample > targetMax) {
                        sample *= 2
                    }
                    opt.inSampleSize = sample
                    opt.inJustDecodeBounds = false
                    val bitmap = BitmapFactory.decodeFile(file.absolutePath, opt)
                    if (bitmap != null) {
                        imageView.setImageBitmap(bitmap)
                        textView.text = null
                        return
                    }
                }
            } catch (t: Throwable) {
                Log.w("ClipboardHistoryEntry", "could not load image for clip $id", t)
            }
        }
        val primaryMime = mimeTypes?.firstOrNull { it.isNotBlank() } ?: "*/*"
        val description = if (text.isNullOrBlank()) ""
            else "\n" + textView.context.getString(R.string.item_description, text.take(300))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val typeInfo = runCatching {
                imageView.context.contentResolver.getTypeInfo(primaryMime)
            }.getOrNull()
            if (typeInfo != null) {
                runCatching {
                    val icon = typeInfo.icon
                    icon.setTint(Settings.getValues().mColors.get(ColorType.EMOJI_CATEGORY))
                    imageView.setImageIcon(icon)
                }.onFailure {
                    imageView.setImageResource(R.drawable.ic_dictionary)
                    Settings.getValues().mColors.setColor(imageView, ColorType.EMOJI_CATEGORY)
                }
                textView.text = textView.context.getString(R.string.item_type, typeInfo.label.toString()) + description
                return
            }
        }
        imageView.setImageResource(R.drawable.ic_dictionary)
        Settings.getValues().mColors.setColor(imageView, ColorType.EMOJI_CATEGORY)
        textView.text = textView.context.getString(R.string.item_type, primaryMime) + description
    }
}
