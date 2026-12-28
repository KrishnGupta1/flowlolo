/*
 * Copyright (C) 2012 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.flowlolo.keyboard.latin.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import java.io.File;

public final class DeviceProtectedUtils {

    static final String TAG = DeviceProtectedUtils.class.getSimpleName();
    private static volatile SharedPreferences prefs;

    public static SharedPreferences getSharedPreferences(final Context context) {
        final SharedPreferences cached = prefs;
        if (cached != null)
            return cached;
        synchronized (DeviceProtectedUtils.class) {
            if (prefs != null)
                return prefs;
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
                prefs = getDefaultSharedPreferences(context);
                return prefs;
            }
            final Context deviceProtectedContext = getDeviceProtectedContext(context);
            final SharedPreferences devicePrefs = getDefaultSharedPreferences(deviceProtectedContext);
            try {
                final java.util.Map<String, ?> all = devicePrefs.getAll();
                if (all != null && all.isEmpty()) {
                    Log.i(TAG, "Device encrypted storage is empty, copying values from credential encrypted storage");
                    deviceProtectedContext.moveSharedPreferencesFrom(
                            context,
                            android.preference.PreferenceManager.getDefaultSharedPreferencesName(context)
                    );
                }
            } catch (Throwable t) {
                Log.w(TAG, "Skipping credential-encrypted prefs migration: " + t.getMessage());
            }
            prefs = devicePrefs;
            return prefs;
        }
    }

    // keep this private to avoid accidental use of device protected context anywhere in the app
    private static Context getDeviceProtectedContext(final Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return context;
        final Context ctx = context.isDeviceProtectedStorage() ? context : context.createDeviceProtectedStorageContext();
        if (ctx == null) return context; // happens for compose previews
        else return ctx;
    }

    private static SharedPreferences getDefaultSharedPreferences(Context context) {
        // from androidx.preference.PreferenceManager
        return context.getSharedPreferences(context.getPackageName() + "_preferences", Context.MODE_PRIVATE);
    }

    public static File getFilesDir(final Context context) {
        return getDeviceProtectedContext(context).getFilesDir();
    }

    private DeviceProtectedUtils() {
        // This utility class is not publicly instantiable.
    }
}
