/*
 * Copyright (C) 2012 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.flowlolo.keyboard.latin;

import android.content.Context;
import android.media.AudioManager;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.HapticFeedbackConstants;
import android.view.View;

import com.flowlolo.keyboard.event.HapticEvent;
import com.flowlolo.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode;
import com.flowlolo.keyboard.latin.common.Constants;
import com.flowlolo.keyboard.latin.settings.SettingsValues;

/**
 * This class gathers audio feedback and haptic feedback functions.
 * <p>
 * It offers a consistent and simple interface that allows LatinIME to forget about the
 * complexity of settings and the like.
 */
public final class AudioAndHapticFeedbackManager {
    private AudioManager mAudioManager;
    private Vibrator mVibrator;

    private SettingsValues mSettingsValues;
    private boolean mSoundOn;
    private boolean mDoNotDisturb;

    private static final AudioAndHapticFeedbackManager sInstance =
            new AudioAndHapticFeedbackManager();

    public static AudioAndHapticFeedbackManager getInstance() {
        return sInstance;
    }

    private AudioAndHapticFeedbackManager() {
        // Intentional empty constructor for singleton.
    }

    public static void init(final Context context) {
        sInstance.initInternal(context);
    }

    private void initInternal(final Context context) {
        if (context == null) {
            return;
        }
        mAudioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        mVibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        try {
            mDoNotDisturb = android.provider.Settings.Global.getInt(
                    context.getContentResolver(), "zen_mode", 0) != 0;
        } catch (final Throwable ignored) {
            mDoNotDisturb = false;
        }
        mSoundOn = reevaluateIfSoundIsOn();
    }

    public void performHapticAndAudioFeedback(
        final int code,
        final View viewToPerformHapticFeedbackOn,
        final HapticEvent hapticEvent
    ) {
        performHapticFeedback(viewToPerformHapticFeedbackOn, hapticEvent);
        performAudioFeedback(code, hapticEvent);
    }

    public boolean hasVibrator() {
        if (mVibrator == null) {
            return false;
        }
        try {
            return mVibrator.hasVibrator();
        } catch (final Throwable ignored) {
            return false;
        }
    }

    public void vibrate(final long milliseconds) {
        if (!hasVibrator() || milliseconds <= 0) {
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                mVibrator.vibrate(VibrationEffect.createOneShot(
                        milliseconds, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                mVibrator.vibrate(milliseconds);
            }
        } catch (final Throwable ignored) {
            // Ignore hardware/service exceptions on devices with restricted vibrator access.
        }
    }

    private boolean isRingerModeNormal() {
        if (mAudioManager == null) {
            return false;
        }
        try {
            return mAudioManager.getRingerMode() == AudioManager.RINGER_MODE_NORMAL;
        } catch (final Throwable ignored) {
            return false;
        }
    }

    private boolean reevaluateIfSoundIsOn() {
        if (mSettingsValues == null || !mSettingsValues.mSoundOn || mAudioManager == null || mDoNotDisturb) {
            return false;
        }
        return isRingerModeNormal();
    }

    public void performAudioFeedback(final int code, final HapticEvent hapticEvent) {
        // if mAudioManager is null, we can't play a sound anyway, so return
        if (mAudioManager == null || mSettingsValues == null || !mSettingsValues.mSoundOn) {
            return;
        }
        if (mDoNotDisturb || !mSoundOn || !isRingerModeNormal()) {
            return;
        }
        if (hapticEvent != HapticEvent.KEY_PRESS) {
            return;
        }
        final int sound = switch (code) {
            case KeyCode.DELETE -> AudioManager.FX_KEYPRESS_DELETE;
            case Constants.CODE_ENTER -> AudioManager.FX_KEYPRESS_RETURN;
            case Constants.CODE_SPACE -> AudioManager.FX_KEYPRESS_SPACEBAR;
            default -> AudioManager.FX_KEYPRESS_STANDARD;
        };
        final float volume = mSettingsValues.mKeypressSoundVolume;
        try {
            if (Float.isNaN(volume) || volume < 0.0f) {
                // Negative slider sentinel ("system default") delegates volume selection to AudioManager.
                mAudioManager.playSoundEffect(sound);
            } else if (volume > 0.0f) {
                mAudioManager.playSoundEffect(sound, Math.min(1.0f, volume));
            }
        } catch (final Throwable ignored) {
            // Ignore audio service failures.
        }
    }

    public void performHapticFeedback(final View viewToPerformHapticFeedbackOn, final HapticEvent hapticEvent) {
        if (mSettingsValues == null || hapticEvent == null) {
            return;
        }
        if (!mSettingsValues.mVibrateOn || (mDoNotDisturb && !mSettingsValues.mVibrateInDndMode)) {
            return;
        }
        if (hapticEvent == HapticEvent.NO_HAPTICS) {
            // Avoid surprises with the handling of HapticFeedbackConstants.NO_HAPTICS
            return;
        }
        if (mSettingsValues.mKeypressVibrationDuration == 0) {
            return;
        }
        if (hapticEvent.allowCustomDuration && mSettingsValues.mKeypressVibrationDuration > 0) {
            vibrate(mSettingsValues.mKeypressVibrationDuration);
            return;
        }
        // Go ahead with the system default
        if (viewToPerformHapticFeedbackOn != null) {
            viewToPerformHapticFeedbackOn.performHapticFeedback(
                    hapticEvent.feedbackConstant,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        }
    }

    public void onSettingsChanged(final SettingsValues settingsValues) {
        mSettingsValues = settingsValues;
        mSoundOn = reevaluateIfSoundIsOn();
    }

    public void onRingerModeChanged(boolean doNotDisturb) {
        mDoNotDisturb = doNotDisturb;
        mSoundOn = reevaluateIfSoundIsOn();
    }
}
