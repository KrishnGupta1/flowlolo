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

    var clipboardHistoryManager: ClipboardHistoryManager? = null

    var pinnedIconResId = 0
    var itemBackgroundId = 0
    var itemTypeFace: Typeface? = null
    var itemTextColor = 0
    var itemTextSize = 0f

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.clipboard_entry_key, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.setContent(getItem(position))
    }

    private fun getItem(position: Int) = clipboardHistoryManager?.getHistoryEntry(position)

    override fun getItemCount() = clipboardHistoryManager?.getHistorySize() ?: 0

    inner class ViewHolder(
            view: View
    ) : RecyclerView.ViewHolder(view), View.OnClickListener, View.OnTouchListener, View.OnLongClickListener {

        private val pinnedIconView: ImageView
        private val deleteIconView: ImageView
        private val contentTextView: TextView
        private val contentImageView: ImageView

        init {
            view.apply {
                setOnClickListener(this@ViewHolder)
                setOnTouchListener(this@ViewHolder)
                setOnLongClickListener(this@ViewHolder)
                setBackgroundResource(itemBackgroundId)
                isHapticFeedbackEnabled = false
            }
            val colors = Settings.getValues().mColors
            colors.setBackground(view, ColorType.KEY_BACKGROUND)
            pinnedIconView = view.findViewById<ImageView>(R.id.clipboard_entry_pinned_icon).apply {
                visibility = View.VISIBLE
                setImageResource(pinnedIconResId)
                setOnClickListener {
                    val clipId = itemView.tag as? Long ?: return@setOnClickListener
                    clipboardHistoryManager?.toggleClipPinned(clipId)
                }
            }
            deleteIconView = view.findViewById<ImageView>(R.id.clipboard_entry_delete_icon).apply {
                alpha = 0.6f
                setOnClickListener {
                    val clipId = itemView.tag as? Long ?: return@setOnClickListener
                    clipboardHistoryManager?.removeEntryById(clipId)
                }
            }
            contentTextView = view.findViewById<TextView>(R.id.clipboard_entry_text_content).apply {
                typeface = itemTypeFace
                setTextColor(itemTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, itemTextSize * 0.90f)
            }
            contentImageView = view.findViewById(R.id.clipboard_entry_image_content)
            clipboardLayoutParams.setItemProperties(view)
            colors.setColor(pinnedIconView, ColorType.CLIPBOARD_PIN)
            colors.setColor(deleteIconView, ColorType.KEY_TEXT)
        }

        fun setContent(historyEntry: ClipboardHistoryEntry?) {
            if (historyEntry == null) return
            itemView.tag = historyEntry.id
            if (historyEntry.filename != null) {
                historyEntry.setImageAndDescription(contentImageView, contentTextView)
            } else {
                contentTextView.text = historyEntry.text?.take(1000) // truncate displayed text for performance reasons
            }
            pinnedIconView.visibility = View.VISIBLE
            pinnedIconView.alpha = if (historyEntry.isPinned) 1.0f else 0.34f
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
            clipboardHistoryManager?.toggleClipPinned(clipId)
            return true
        }
    }
}
