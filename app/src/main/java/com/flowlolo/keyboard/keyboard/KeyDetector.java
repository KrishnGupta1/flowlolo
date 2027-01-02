/*
 * Copyright (C) 2010 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.flowlolo.keyboard.keyboard;

import android.graphics.Rect;

import com.flowlolo.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode;

import java.util.List;

/**
 * This class handles key detection.
 */
public class KeyDetector {
    private final int mKeyHysteresisDistanceSquared;
    private final int mKeyHysteresisDistanceForSlidingModifierSquared;

    private Keyboard mKeyboard;
    private int mCorrectionX;
    private int mCorrectionY;

    public KeyDetector() {
        this(0.0f /* keyHysteresisDistance */, 0.0f /* keyHysteresisDistanceForSlidingModifier */);
    }

    /**
     * Key detection object constructor with key hysteresis distances.
     *
     * @param keyHysteresisDistance if the pointer movement distance is smaller than this, the
     * movement will not be handled as meaningful movement. The unit is pixel.
     * @param keyHysteresisDistanceForSlidingModifier the same parameter for sliding input that
     * starts from a modifier key such as shift and symbols key.
     */
    public KeyDetector(final float keyHysteresisDistance,
            final float keyHysteresisDistanceForSlidingModifier) {
        mKeyHysteresisDistanceSquared = (int)(keyHysteresisDistance * keyHysteresisDistance);
        mKeyHysteresisDistanceForSlidingModifierSquared = (int)(
                keyHysteresisDistanceForSlidingModifier * keyHysteresisDistanceForSlidingModifier);
    }

    public void setKeyboard(final Keyboard keyboard, final float correctionX,
            final float correctionY) {
        if (keyboard == null) {
            throw new NullPointerException();
        }
        mCorrectionX = (int)correctionX;
        mCorrectionY = (int)correctionY;
        mKeyboard = keyboard;
    }

    public int getKeyHysteresisDistanceSquared(final boolean isSlidingFromModifier) {
        return isSlidingFromModifier
                ? mKeyHysteresisDistanceForSlidingModifierSquared : mKeyHysteresisDistanceSquared;
    }

    public int getTouchX(final int x) {
        return x + mCorrectionX;
    }

    // TODO: Remove vertical correction.
    public int getTouchY(final int y) {
        return y + mCorrectionY;
    }

    public Keyboard getKeyboard() {
        return mKeyboard;
    }

    public boolean alwaysAllowsKeySelectionByDraggingFinger() {
        return false;
    }

    /**
     * Detect the key whose hitbox the touch point is in.
     *
     * @param x The x-coordinate of a touch point
     * @param y The y-coordinate of a touch point
     * @return the key that the touch point hits.
     */
    public Key detectHitKey(final int x, final int y) {
        if (mKeyboard == null || mKeyboard.mOccupiedWidth <= 0 || mKeyboard.mOccupiedHeight <= 0) {
            return null;
        }
        final int touchX = getTouchX(x);
        final int touchY = getTouchY(y);
        if (touchX < 0 || touchY < 0 || touchX >= mKeyboard.mOccupiedWidth) {
            return null;
        }
        final boolean isEmojiLayout = mKeyboard.mId != null && mKeyboard.mId.getElement().isEmojiLayout();
        if (!isEmojiLayout && touchY >= mKeyboard.mOccupiedHeight) {
            return null;
        }

        int minDistance = Integer.MAX_VALUE;
        Key primaryKey = null;
        boolean hitDisabledKey = false;
        for (final Key key : mKeyboard.getNearestKeys(touchX, touchY)) {
            if (key == null || !key.isOnKey(touchX, touchY)) {
                continue;
            }
            if (key.isSpacer()) {
                continue;
            }
            if (!key.isEnabled() || key.getCode() == KeyCode.NOT_SPECIFIED) {
                hitDisabledKey = true;
                continue;
            }
            // An edge key always has its enlarged hitbox to respond to an event that occurred in
            // the empty area around the key. (@see Key#markAsLeftEdge(KeyboardParams)} etc.)
            final int distance = key.squaredDistanceToEdge(touchX, touchY);
            if (distance > minDistance) {
                continue;
            }
            // To take care of hitbox overlaps, we compare key's code here too.
            if (primaryKey == null || distance < minDistance
                    || key.getCode() > primaryKey.getCode()) {
                minDistance = distance;
                primaryKey = key;
            }
        }
        if (primaryKey != null) {
            return primaryKey;
        }
        if (hitDisabledKey) {
            return null;
        }

        // Fallback: snap fast thumb taps in small inter-key gaps or edge padding to the nearest
        // valid enabled key in the target row, without snapping across wide empty gaps or disabled keys.
        final List<Key> allKeys = mKeyboard.getSortedKeys();
        if (allKeys.isEmpty()) {
            return null;
        }
        if (isEmojiLayout) {
            int maxEmojiBottom = mKeyboard.mOccupiedHeight;
            for (final Key key : allKeys) {
                if (key != null && !key.isSpacer()) {
                    maxEmojiBottom = Math.max(maxEmojiBottom, key.getHitBox().bottom);
                }
            }
            if (touchY >= maxEmojiBottom) {
                return null;
            }
        }

        final int refKeyWidth = mKeyboard.mMostCommonKeyWidth > 0
                ? mKeyboard.mMostCommonKeyWidth : Math.max(1, mKeyboard.mOccupiedWidth / 10);
        final int refKeyHeight = mKeyboard.mMostCommonKeyHeight > 0
                ? mKeyboard.mMostCommonKeyHeight : Math.max(1, mKeyboard.mOccupiedHeight / 4);
        final int maxSnapX = Math.max(4, refKeyWidth / 2);
        final int maxSnapY = Math.max(4, refKeyHeight / 2);

        Key bestKey = null;
        int bestDy = Integer.MAX_VALUE;
        int bestDx = Integer.MAX_VALUE;
        int bestDistSq = Integer.MAX_VALUE;
        for (final Key key : allKeys) {
            if (key == null || key.isSpacer()) {
                continue;
            }
            if (!key.isEnabled() || key.getCode() == KeyCode.NOT_SPECIFIED) {
                if (key.isOnKey(touchX, touchY)) {
                    return null;
                }
                continue;
            }
            if (key.isOnKey(touchX, touchY)) {
                final int distSq = key.squaredDistanceToEdge(touchX, touchY);
                if (bestKey == null || bestDy > 0 || bestDx > 0
                        || distSq < bestDistSq
                        || (distSq == bestDistSq && key.getCode() > bestKey.getCode())) {
                    bestKey = key;
                    bestDy = 0;
                    bestDx = 0;
                    bestDistSq = distSq;
                }
                continue;
            }
            final Rect hb = key.getHitBox();
            if (hb.isEmpty()) {
                continue;
            }
            final int clampedX = touchX < hb.left ? hb.left : (touchX >= hb.right ? hb.right - 1 : touchX);
            final int clampedY = touchY < hb.top ? hb.top : (touchY >= hb.bottom ? hb.bottom - 1 : touchY);
            final int dx = Math.abs(touchX - clampedX);
            final int dy = Math.abs(touchY - clampedY);
            if (dx > maxSnapX || dy > maxSnapY) {
                continue;
            }
            final int distSq = key.squaredDistanceToEdge(touchX, touchY);
            if (bestKey == null
                    || dy < bestDy
                    || (dy == bestDy && (dx < bestDx
                        || (dx == bestDx && (distSq < bestDistSq
                            || (distSq == bestDistSq && key.getCode() > bestKey.getCode())))))) {
                bestKey = key;
                bestDy = dy;
                bestDx = dx;
                bestDistSq = distSq;
            }
        }
        return bestKey;
    }
}
