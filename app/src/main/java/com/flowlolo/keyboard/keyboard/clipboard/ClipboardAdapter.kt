// SPDX-License-Identifier: GPL-3.0-only

package com.flowlolo.keyboard.keyboard.clipboard

import android.annotation.SuppressLint
import android.graphics.Typeface
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.flowlolo.keyboard.latin.ClipboardHistoryEntry
import com.flowlolo.keyboard.latin.ClipboardHistoryManager
import com.flowlolo.keyboard.latin.R
import com.flowlolo.keyboard.latin.common.ColorType
import com.flowlolo.keyboard.latin.settings.Settings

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

    private val items = mutableListOf<ClipboardHistoryEntry>()
    private var snapshots: List<ClipRowSnapshot> = emptyList()

    var pinnedIconResId = 0
    var itemBackgroundId = 0
    var itemTypeFace: Typeface? = null
    var itemTextColor = 0
    var itemTextSize = 0f

    fun syncFromManager() {
        val all = clipboardHistoryManager?.getAllHistoryEntries() ?: emptyList()
        val nextEntries = if (pinnedOnlyFilter) all.filter { it.isPinned } else all.toList()
        val nextSnapshots = nextEntries.map {
            ClipRowSnapshot(id = it.id, isPinned = it.isPinned, text = it.text, filename = it.filename)
        }
        val oldSnapshots = snapshots
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = oldSnapshots.size
            override fun getNewListSize() = nextSnapshots.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int) =
                oldSnapshots[oldItemPosition].id == nextSnapshots[newItemPosition].id
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int) =
                oldSnapshots[oldItemPosition] == nextSnapshots[newItemPosition]
        })
        items.clear()
        items.addAll(nextEntries)
        snapshots = nextSnapshots
        diff.dispatchUpdatesTo(this)
        onItemsChanged?.invoke(items.size)
    }

    fun getItemAt(position: Int): ClipboardHistoryEntry? = items.getOrNull(position)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.clipboard_entry_key, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.setContent(getItemAt(position))
    }

    override fun getItemCount() = items.size

    inner class ViewHolder(
            view: View
    ) : RecyclerView.ViewHolder(view), View.OnClickListener, View.OnTouchListener, View.OnLongClickListener {

        private val pinnedIconView: ImageView
        private val menuIconView: ImageView
        private val contentTextView: TextView
        private val contentImageView: ImageView

        init {
            view.apply {
                setOnClickListener(this@ViewHolder)
                setOnTouchListener(this@ViewHolder)
                setOnLongClickListener(this@ViewHolder)
                if (itemBackgroundId != 0) {
                    runCatching { setBackgroundResource(itemBackgroundId) }
                }
                isHapticFeedbackEnabled = false
            }
            val colors = runCatching { Settings.getValues().mColors }.getOrNull()
            colors?.setBackground(view, ColorType.KEY_BACKGROUND)
            pinnedIconView = view.findViewById<ImageView>(R.id.clipboard_entry_pinned_icon).apply {
                visibility = View.VISIBLE
                if (pinnedIconResId != 0) {
                    runCatching { setImageResource(pinnedIconResId) }
                }
                setOnClickListener {
                    val clipId = itemView.tag as? Long ?: return@setOnClickListener
                    clipboardHistoryManager?.toggleClipPinned(clipId)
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
                if (itemTextColor != 0) setTextColor(itemTextColor)
                if (itemTextSize > 0f) setTextSize(TypedValue.COMPLEX_UNIT_PX, itemTextSize * 0.88f)
            }
            contentImageView = view.findViewById(R.id.clipboard_entry_image_content)
            clipboardLayoutParams.setItemProperties(view)
            colors?.setColor(pinnedIconView, ColorType.CLIPBOARD_PIN)
            colors?.setColor(menuIconView, ColorType.KEY_TEXT)
        }

        fun setContent(historyEntry: ClipboardHistoryEntry?) {
            if (historyEntry == null) {
                itemView.tag = null
                contentTextView.text = null
                contentImageView.setImageDrawable(null)
                contentImageView.visibility = View.GONE
                contentTextView.visibility = View.GONE
                return
            }
            itemView.tag = historyEntry.id
            if (historyEntry.filename != null) {
                runCatching {
                    historyEntry.setImageAndDescription(contentImageView, contentTextView)
                }.onFailure {
                    contentImageView.visibility = View.GONE
                    contentTextView.text = historyEntry.text?.take(300) ?: "Clip unavailable"
                }
            } else {
                val raw = historyEntry.text.orEmpty()
                contentImageView.setImageDrawable(null)
                contentTextView.text = if (raw.length > 1000) raw.take(1000) + "…" else raw
            }
            pinnedIconView.visibility = View.VISIBLE
            pinnedIconView.alpha = if (historyEntry.isPinned) 1.0f else 0.28f
            contentImageView.visibility = if (historyEntry.filename != null) View.VISIBLE else View.GONE
            contentTextView.visibility = if (contentTextView.text.isNullOrEmpty()) View.GONE else View.VISIBLE
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(view: View, event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                val clipId = view.tag as? Long ?: return false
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
