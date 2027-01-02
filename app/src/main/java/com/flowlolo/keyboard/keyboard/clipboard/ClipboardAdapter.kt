// SPDX-License-Identifier: GPL-3.0-only

package com.flowlolo.keyboard.keyboard.clipboard

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.flowlolo.keyboard.latin.ClipboardHistoryEntry
import com.flowlolo.keyboard.latin.ClipboardHistoryManager
import com.flowlolo.keyboard.latin.R
import com.flowlolo.keyboard.latin.common.ColorType
import com.flowlolo.keyboard.latin.database.ClipboardDao
import com.flowlolo.keyboard.latin.settings.Settings
import java.io.File
import kotlin.math.roundToInt

class ClipboardAdapter(
       val clipboardLayoutParams: ClipboardLayoutParams,
       val keyEventListener: OnKeyEventListener
) : RecyclerView.Adapter<ClipboardAdapter.ViewHolder>() {

    private data class ClipRowSnapshot(
        val id: Long,
        val isPinned: Boolean,
        val text: String?,
        val filename: String?
    )

    var clipboardHistoryManager: ClipboardHistoryManager? = null
    var onMenuClicked: ((ClipboardHistoryEntry) -> Unit)? = null
    var onItemsChanged: ((Int) -> Unit)? = null
    var pinnedOnlyFilter: Boolean = false
    var searchQuery: String = ""

    private val items = mutableListOf<ClipboardHistoryEntry>()
    private var snapshots: List<ClipRowSnapshot> = emptyList()
    private var attachedRecyclerView: RecyclerView? = null
    private var pendingSync = false

    var pinnedIconResId = 0
    var itemBackgroundId = 0
    var itemTypeFace: Typeface? = null
    var itemTextColor = 0
    var itemTextSize = 0f

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        attachedRecyclerView = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        if (attachedRecyclerView === recyclerView) {
            attachedRecyclerView = null
        }
        pendingSync = false
        super.onDetachedFromRecyclerView(recyclerView)
    }

    fun syncFromManager() {
        val rv = attachedRecyclerView
        if (rv != null && rv.isComputingLayout) {
            if (!pendingSync) {
                pendingSync = true
                rv.post {
                    pendingSync = false
                    if (attachedRecyclerView != null) {
                        syncFromManagerInternal()
                    }
                }
            }
            return
        }
        syncFromManagerInternal()
    }

    private fun syncFromManagerInternal() {
        val rv = attachedRecyclerView
        if (rv != null && rv.isComputingLayout) {
            syncFromManager()
            return
        }
        val all = runCatching { clipboardHistoryManager?.getAllHistoryEntries() }.getOrNull().orEmpty()
        val tabFiltered = if (pinnedOnlyFilter) all.filter { it.isPinned } else all
        val query = searchQuery.trim()
        val nextEntries = if (query.isEmpty()) {
            tabFiltered.toList()
        } else {
            tabFiltered.filter { entry ->
                val textMatch = entry.text?.contains(query, ignoreCase = true) == true
                val mimeMatch = entry.filename != null &&
                    entry.mimeTypes?.any { it.contains(query, ignoreCase = true) } == true
                textMatch || mimeMatch
            }
        }
        val nextSnapshots = nextEntries.map {
            ClipRowSnapshot(id = it.id, isPinned = it.isPinned, text = it.text, filename = it.filename)
        }
        val oldSnapshots = snapshots
        if (oldSnapshots.isEmpty() && nextSnapshots.isEmpty()) {
            items.clear()
            snapshots = emptyList()
            onItemsChanged?.invoke(0)
            return
        }
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = oldSnapshots.size
            override fun getNewListSize() = nextSnapshots.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int) =
                oldSnapshots.getOrNull(oldItemPosition)?.id == nextSnapshots.getOrNull(newItemPosition)?.id
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int) =
                oldSnapshots.getOrNull(oldItemPosition) == nextSnapshots.getOrNull(newItemPosition)
        })
        items.clear()
        items.addAll(nextEntries)
        snapshots = nextSnapshots
        runCatching { diff.dispatchUpdatesTo(this) }
            .onFailure { runCatching { notifyDataSetChanged() } }
        onItemsChanged?.invoke(items.size)
    }

    fun getItemAt(position: Int): ClipboardHistoryEntry? {
        if (position < 0 || position >= items.size) return null
        return items[position]
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.clipboard_entry_key, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.setContent(getItemAt(position))
    }

    override fun onViewRecycled(holder: ViewHolder) {
        super.onViewRecycled(holder)
        holder.clearBitmap()
    }

    override fun getItemCount() = items.size

    inner class ViewHolder(
            view: View
    ) : RecyclerView.ViewHolder(view), View.OnClickListener, View.OnTouchListener, View.OnLongClickListener {

        private val pinnedIconView: ImageView
        private val menuIconView: ImageView
        private val contentTextView: TextView
        private val contentImageView: ImageView
        private val cardBackground: GradientDrawable
        private val borderStrokePx: Int
        private val defaultBorderColor: Int
        private val pinnedBorderColor: Int

        init {
            val density = view.resources.displayMetrics.density
            val padPx = (10f * density).roundToInt()
            borderStrokePx = (1f * density).roundToInt().coerceAtLeast(1)

            val colors = runCatching { Settings.getValues().mColors }.getOrNull()
            val cardBg = colors?.get(ColorType.KEY_BACKGROUND) ?: Color.WHITE
            val textCol = if (itemTextColor != 0) itemTextColor else (colors?.get(ColorType.KEY_TEXT) ?: Color.BLACK)
            val isDarkCard = ColorUtils.calculateLuminance(cardBg) < 0.5
            val pressedBg = if (isDarkCard) {
                ColorUtils.blendARGB(cardBg, Color.WHITE, 0.14f)
            } else {
                ColorUtils.blendARGB(cardBg, Color.BLACK, 0.08f)
            }
            defaultBorderColor = ColorUtils.setAlphaComponent(textCol, 36)
            pinnedBorderColor = colors?.get(ColorType.CLIPBOARD_PIN)?.let {
                ColorUtils.setAlphaComponent(it, 150)
            } ?: defaultBorderColor

            cardBackground = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 12f * density
                setColor(
                    ColorStateList(
                        arrayOf(intArrayOf(android.R.attr.state_pressed), intArrayOf()),
                        intArrayOf(pressedBg, cardBg)
                    )
                )
                setStroke(borderStrokePx, defaultBorderColor)
            }

            view.apply {
                setOnClickListener(this@ViewHolder)
                setOnTouchListener(this@ViewHolder)
                setOnLongClickListener(this@ViewHolder)
                background = cardBackground
                setPadding(padPx, padPx, padPx, padPx)
                isHapticFeedbackEnabled = false
            }

            val resolvedPinIcon = if (pinnedIconResId != 0) pinnedIconResId else R.drawable.ic_clipboard_pin_rounded
            pinnedIconView = view.findViewById<ImageView>(R.id.clipboard_entry_pinned_icon).apply {
                visibility = View.VISIBLE
                runCatching { setImageResource(resolvedPinIcon) }
                setOnClickListener {
                    val clipId = itemView.tag as? Long ?: return@setOnClickListener
                    val manager = clipboardHistoryManager ?: return@setOnClickListener
                    if (manager.getHistoryEntryContent(clipId) == null) return@setOnClickListener
                    runCatching { manager.toggleClipPinned(clipId) }
                }
            }
            menuIconView = view.findViewById<ImageView>(R.id.clipboard_entry_menu_icon).apply {
                alpha = 0.78f
                setOnClickListener {
                    val clipId = itemView.tag as? Long ?: return@setOnClickListener
                    val entry = items.firstOrNull { it.id == clipId }
                        ?: clipboardHistoryManager?.getHistoryEntryContent(clipId)
                        ?: return@setOnClickListener
                    onMenuClicked?.invoke(entry)
                }
            }
            contentTextView = view.findViewById<TextView>(R.id.clipboard_entry_text_content).apply {
                typeface = itemTypeFace
                setTextColor(textCol)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                maxLines = 4
                ellipsize = TextUtils.TruncateAt.END
            }
            contentImageView = view.findViewById(R.id.clipboard_entry_image_content)
            clipboardLayoutParams.setItemProperties(view)
            colors?.setColor(pinnedIconView, ColorType.CLIPBOARD_PIN)
            colors?.setColor(menuIconView, ColorType.KEY_TEXT)
        }

        fun clearBitmap() {
            contentImageView.setImageDrawable(null)
        }

        fun setContent(historyEntry: ClipboardHistoryEntry?) {
            if (historyEntry == null) {
                itemView.tag = null
                contentTextView.text = null
                contentImageView.setImageDrawable(null)
                contentImageView.visibility = View.GONE
                contentTextView.visibility = View.GONE
                pinnedIconView.alpha = 0.34f
                cardBackground.setStroke(borderStrokePx, defaultBorderColor)
                return
            }
            itemView.tag = historyEntry.id
            if (historyEntry.filename != null) {
                val safeName = historyEntry.filename.takeIf { it.isNotBlank() }?.let { File(it).name }
                val clipFile = safeName?.let { File(ClipboardDao.resolveClipFilesDir(itemView.context), it) }
                if (clipFile != null && clipFile.isFile) {
                    runCatching {
                        historyEntry.setImageAndDescription(contentImageView, contentTextView)
                        contentImageView.visibility = View.VISIBLE
                    }.onFailure {
                        contentImageView.setImageDrawable(null)
                        contentImageView.visibility = View.GONE
                        contentTextView.text = historyEntry.text?.takeIf { t -> t.isNotBlank() }?.take(300)
                            ?: "Clip unavailable"
                    }
                } else {
                    contentImageView.setImageDrawable(null)
                    contentImageView.visibility = View.GONE
                    val desc = historyEntry.text?.trim().orEmpty()
                    contentTextView.text = if (desc.isNotEmpty()) {
                        "Clip file missing · ${desc.take(200)}"
                    } else {
                        "Clip file unavailable"
                    }
                }
            } else {
                val raw = historyEntry.text.orEmpty()
                contentImageView.setImageDrawable(null)
                contentImageView.visibility = View.GONE
                contentTextView.text = if (raw.length > 1000) raw.take(1000) + "…" else raw
            }
            pinnedIconView.visibility = View.VISIBLE
            pinnedIconView.alpha = if (historyEntry.isPinned) 1.0f else 0.34f
            cardBackground.setStroke(
                borderStrokePx,
                if (historyEntry.isPinned) pinnedBorderColor else defaultBorderColor
            )
            contentTextView.visibility = if (contentTextView.text.isNullOrEmpty()) View.GONE else View.VISIBLE
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(view: View, event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                val clipId = view.tag as? Long ?: return false
                val exists = items.any { it.id == clipId } ||
                    clipboardHistoryManager?.getHistoryEntryContent(clipId) != null
                if (!exists) return false
                keyEventListener.onKeyDown(clipId)
            }
            return false
        }

        override fun onClick(view: View) {
            val clipId = view.tag as? Long ?: return
            keyEventListener.onKeyUp(clipId)
        }

        override fun onLongClick(view: View): Boolean {
            val clipId = view.tag as? Long ?: return false
            val entry = items.firstOrNull { it.id == clipId }
                ?: clipboardHistoryManager?.getHistoryEntryContent(clipId)
                ?: return false
            onMenuClicked?.invoke(entry)
            return true
        }
    }
}
