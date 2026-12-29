/*
 * Copyright (C) 2015 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */
package com.flowlolo.keyboard.keyboard.emoji

import android.content.Context
import android.content.res.TypedArray
import android.graphics.Paint
import androidx.core.graphics.PaintCompat
import com.flowlolo.keyboard.keyboard.Key
import com.flowlolo.keyboard.keyboard.KeyboardElement
import com.flowlolo.keyboard.keyboard.KeyboardLayoutSet
import com.flowlolo.keyboard.latin.R
import com.flowlolo.keyboard.latin.settings.Defaults
import com.flowlolo.keyboard.latin.settings.Settings
import com.flowlolo.keyboard.latin.utils.Log
import com.flowlolo.keyboard.latin.utils.ResourceUtils
import com.flowlolo.keyboard.latin.utils.prefs
import java.util.concurrent.ConcurrentHashMap
import androidx.core.content.edit

internal class EmojiCategory(private val context: Context, private val layoutSet: KeyboardLayoutSet, emojiPaletteViewAttr: TypedArray) {
    inner class CategoryProperties(val category: Category) {
        var mPageCount = -1

        val pageCount: Int
            get() {
                if (mPageCount < 0) mPageCount = computeCategoryPageCount(category)
                return mPageCount
            }
    }

    private val prefs = context.prefs()
    private val maxRecentsKeyCount = context.resources.getInteger(R.integer.config_emoji_keyboard_max_recents_key_count)

    private val categoryTabIconId = IntArray(Category.entries.size) { i ->
        emojiPaletteViewAttr.getResourceId(Category.entries[i].iconAttr, 0)
    }

    val shownCategories = listOfNotNull(
        CategoryProperties(Category.RECENTS),
        CategoryProperties(Category.SMILEYS),
        CategoryProperties(Category.PEOPLE),
        CategoryProperties(Category.NATURE),
        CategoryProperties(Category.FOOD),
        CategoryProperties(Category.TRAVEL_PLACES),
        CategoryProperties(Category.ACTIVITIES),
        CategoryProperties(Category.OBJECTS),
        CategoryProperties(Category.SYMBOLS),
        if (canShowFlagEmoji()) CategoryProperties(Category.FLAGS) else null,
        CategoryProperties(Category.EMOTICONS)
    )

    private val categoryKeyboardMap = ConcurrentHashMap<Long, DynamicGridKeyboard>()

    var currentCategory: Category = defaultCategory
        set(value) {
            field = value
            prefs.edit { putInt(Settings.PREF_LAST_SHOWN_EMOJI_CATEGORY_ID, value.ordinal) }
        }

    var currentCategoryPageId = 0
        set(value) {
            field = value
            prefs.edit { putInt(Settings.PREF_LAST_SHOWN_EMOJI_CATEGORY_PAGE_ID, value) }
        }

    fun initialize() {
        val recentsKbd = getKeyboard(Category.RECENTS, 0)
        currentCategory = Category.entries[prefs.getInt(Settings.PREF_LAST_SHOWN_EMOJI_CATEGORY_ID, defaultCategory.ordinal)]
        currentCategoryPageId =
            prefs.getInt(Settings.PREF_LAST_SHOWN_EMOJI_CATEGORY_PAGE_ID, Defaults.PREF_LAST_SHOWN_EMOJI_CATEGORY_PAGE_ID)
        if (shownCategories.none { it.category == currentCategory }) {
            currentCategory = defaultCategory
        } else if (currentCategory == Category.RECENTS && recentsKbd.sortedKeys.isEmpty()) {
            currentCategory = defaultCategory
        }

        if (currentCategoryPageId >= computeCategoryPageCount(currentCategory)) {
            currentCategoryPageId = 0
        }
    }

    fun clearKeyboardCache() {
        categoryKeyboardMap.clear()
        for (props in shownCategories) props.mPageCount = -1 // reset page count in case size (number of keys per row) changed
    }

    fun getCategoryTabIcon(category: Category) = categoryTabIconId[category.ordinal]

    fun getAccessibilityDescription(category: Category) = context.getString(category.element.descriptionResId)

    val currentCategoryPageCount get() = getCategoryPageCount(currentCategory)

    fun getCategoryPageCount(category: Category): Int {
        shownCategories.firstOrNull { it.category == category }?.let { return it.pageCount }
        Log.w(TAG, "Invalid category: $category")
        // Should not reach here.
        return 0
    }

    val isInRecentTab get() = currentCategory == Category.RECENTS

    fun getTabIdFromCategoryId(category: Category): Int {
        val i = shownCategories.indexOfFirst { it.category == category }
        return if (i == -1) 0 else i
    }

    val recentTabId get() = getTabIdFromCategoryId(Category.RECENTS)

    private fun computeCategoryPageCount(category: Category): Int {
        val keyboard = layoutSet.getKeyboard(category.element)
        if (category == Category.EMOTICONS) {
            return groupEmoticonsByPage(keyboard.sortedKeys).size
        }
        return (keyboard.sortedKeys.size - 1) / computeMaxKeyCountPerPage() + 1
    }

    // Returns a keyboard from the recycler view's adapter position.
    fun getKeyboardFromAdapterPosition(category: Category, position: Int): DynamicGridKeyboard {
        if (position >= 0 && position < getCategoryPageCount(category)) {
            return getKeyboard(category, position)
        }
        Log.w(TAG, "invalid position for category : $category")
        return getKeyboard(category, 0)
    }

    fun reloadRecents() = categoryKeyboardMap[getCategoryKeyboardMapKey(Category.RECENTS, 0)]?.loadRecentKeys(categoryKeyboardMap.values)

    fun getKeyboard(category: Category, id: Int): DynamicGridKeyboard {
        synchronized(categoryKeyboardMap) {
            val categoryKeyboardMapKey = getCategoryKeyboardMapKey(category, id)
            categoryKeyboardMap[categoryKeyboardMapKey]?.let { return it }

            val currentWidth = ResourceUtils.getKeyboardWidth(context, Settings.getValues())
            if (category == Category.RECENTS) {
                val kbd = DynamicGridKeyboard.ofKeyCount(
                    prefs,
                    layoutSet.getKeyboard(KeyboardElement.EMOJI_RECENTS),
                    maxRecentsKeyCount, category == Category.RECENTS, currentWidth
                )
                categoryKeyboardMap[categoryKeyboardMapKey] = kbd
                kbd.loadRecentKeys(categoryKeyboardMap.values)
                return kbd
            }

            val keyboard = layoutSet.getKeyboard(category.element)
            val keyCountPerPage = computeMaxKeyCountPerPage()
            val sortedKeysPages = if (category == Category.EMOTICONS) {
                groupEmoticonsByPage(keyboard.sortedKeys)
            } else {
                sortKeysGrouped(keyboard.sortedKeys, keyCountPerPage)
            }
            for (pageId in sortedKeysPages.indices) {
                val tempKeyboard = DynamicGridKeyboard.ofKeyCount(prefs,
                    layoutSet.getKeyboard(KeyboardElement.EMOJI_RECENTS),
                    keyCountPerPage, category == Category.RECENTS, currentWidth)
                for (emojiKey in sortedKeysPages[pageId]) {
                    if (emojiKey == null) {
                        break
                    }
                    tempKeyboard.addKeyLast(emojiKey)
                }
                categoryKeyboardMap[getCategoryKeyboardMapKey(category, pageId)] = tempKeyboard
            }
            return categoryKeyboardMap[categoryKeyboardMapKey]!!
        }
    }

    private fun groupEmoticonsByPage(inKeys: MutableList<Key>): Array<Array<Key?>> {
        val tempKeyboard = DynamicGridKeyboard.ofKeyCount(
            prefs,
            layoutSet.getKeyboard(KeyboardElement.EMOJI_RECENTS),
            0, true, ResourceUtils.getKeyboardWidth(context, Settings.getValues())
        )
        val cols = tempKeyboard.occupiedColumnCount.coerceAtLeast(3)
        val keys = inKeys.sortedWith(compareBy({ it.hitBox.top }, { it.hitBox.left }, { it.code }))
        val pages = ArrayList<List<Key>>()
        var currentPage = ArrayList<Key>()
        var rowIdx = 0
        var colInRow = 0
        for (k in keys) {
            val asciiCount = k.label?.count { it.code in 0x21..0x7E } ?: 0
            val span = when {
                asciiCount >= 10 -> 3.coerceAtMost(cols)
                asciiCount >= 3 -> 2.coerceAtMost(cols)
                else -> 1
            }
            if (colInRow + span > cols) {
                rowIdx++
                colInRow = 0
            }
            if (rowIdx >= MAX_LINE_COUNT_PER_PAGE) {
                if (currentPage.isNotEmpty()) pages.add(currentPage)
                currentPage = ArrayList()
                rowIdx = 0
                colInRow = 0
            }
            currentPage.add(k)
            colInRow += span
        }
        if (currentPage.isNotEmpty() || pages.isEmpty()) pages.add(currentPage)
        return Array(pages.size) { pageIdx ->
            val list = pages[pageIdx]
            Array<Key?>(list.size) { i -> list[i] }
        }
    }

    private fun computeMaxKeyCountPerPage(): Int {
        val tempKeyboard = DynamicGridKeyboard.ofKeyCount(prefs,
            layoutSet.getKeyboard(KeyboardElement.EMOJI_RECENTS),
            0, true, ResourceUtils.getKeyboardWidth(context, Settings.getValues())
        )
        return MAX_LINE_COUNT_PER_PAGE * tempKeyboard.occupiedColumnCount
    }

    enum class Category(val element: KeyboardElement, val iconAttr: Int) {
        RECENTS(KeyboardElement.EMOJI_RECENTS, R.styleable.EmojiPalettesView_iconEmojiRecentsTab),
        SMILEYS(KeyboardElement.EMOJI_SMILEYS, R.styleable.EmojiPalettesView_iconEmojiSmileysTab),
        PEOPLE(KeyboardElement.EMOJI_PEOPLE, R.styleable.EmojiPalettesView_iconEmojiPeopleTab),
        NATURE(KeyboardElement.EMOJI_NATURE, R.styleable.EmojiPalettesView_iconEmojiNatureTab),
        FOOD(KeyboardElement.EMOJI_FOOD, R.styleable.EmojiPalettesView_iconEmojiFoodTab),
        TRAVEL_PLACES(KeyboardElement.EMOJI_TRAVEL_PLACES, R.styleable.EmojiPalettesView_iconEmojiTravelPlacesTab),
        ACTIVITIES(KeyboardElement.EMOJI_ACTIVITIES, R.styleable.EmojiPalettesView_iconEmojiActivitiesTab),
        OBJECTS(KeyboardElement.EMOJI_OBJECTS, R.styleable.EmojiPalettesView_iconEmojiObjectsTab),
        SYMBOLS(KeyboardElement.EMOJI_SYMBOLS, R.styleable.EmojiPalettesView_iconEmojiSymbolsTab),
        FLAGS(KeyboardElement.EMOJI_FLAGS, R.styleable.EmojiPalettesView_iconEmojiFlagsTab),
        EMOTICONS(KeyboardElement.EMOJI_EMOTICONS, R.styleable.EmojiPalettesView_iconEmojiEmoticonsTab)
    }

    companion object {
        private val TAG = EmojiCategory::class.java.simpleName
        private val defaultCategory = Category.SMILEYS

        private const val MAX_LINE_COUNT_PER_PAGE = 3

        private fun getCategoryKeyboardMapKey(category: Category, id: Int) =
            ((category.ordinal.toLong()) shl Integer.SIZE) or id.toLong()

        private fun sortKeysGrouped(inKeys: MutableList<Key>, maxPageCount: Int): Array<Array<Key?>> {
            val keys = inKeys.sortedWith(compareBy({ it.hitBox.top }, { it.hitBox.left }, { it.code }))
            val pageCount = (keys.size - 1) / maxPageCount + 1
            val grouped = Array<Array<Key?>>(pageCount) { arrayOfNulls(maxPageCount) }
            for (i in keys.indices) {
                grouped[i / maxPageCount][i % maxPageCount] = keys[i]
            }
            return grouped
        }

        private fun canShowFlagEmoji(): Boolean {
            val paint = Paint()
            val switzerland = "\uD83C\uDDE8\uD83C\uDDED" //  U+1F1E8 U+1F1ED Flag for Switzerland
            return PaintCompat.hasGlyph(paint, switzerland)
        }
    }
}
