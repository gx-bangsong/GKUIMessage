/*
 * Copyright (C) 2026
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.messaging.yellowpage;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;

import androidx.annotation.Nullable;

import com.android.messaging.util.LogUtil;

/**
 * Reads yellow-page data from the dialer's read-only provider. Returns null when the dialer is
 * not installed, the number is unknown, or the query fails. Call from a background thread.
 */
public final class DialerYellowPageClient {
    private static final String AUTHORITY = "com.gkui.dialer.yellowpage";

    /** One yellow-page record. Missing fields are null and must not be displayed. */
    public static final class Info {
        public final String number;
        public final String name;
        public final String category;
        public final String serviceHours;
        public final String website;
        public final String avatarUri;

        Info(final String number, final String name, final String category,
                final String serviceHours, final String website, final String avatarUri) {
            this.number = number;
            this.name = name;
            this.category = category;
            this.serviceHours = serviceHours;
            this.website = website;
            this.avatarUri = avatarUri;
        }
    }

    private DialerYellowPageClient() {}

    @Nullable
    public static Info lookup(final Context context, final String rawNumber) {
        if (rawNumber == null) {
            return null;
        }
        final String digits = rawNumber.replaceAll("\\D", "");
        if (digits.isEmpty()) {
            return null;
        }
        final Uri uri = new Uri.Builder().scheme("content").authority(AUTHORITY)
                .appendPath("number").appendPath(digits).build();
        try (Cursor cursor = context.getContentResolver().query(uri, null, null, null, null)) {
            if (cursor == null || !cursor.moveToFirst()) {
                return null;
            }
            return new Info(
                    cursor.getString(cursor.getColumnIndexOrThrow("number")),
                    cursor.getString(cursor.getColumnIndexOrThrow("name")),
                    cursor.getString(cursor.getColumnIndexOrThrow("category")),
                    cursor.getString(cursor.getColumnIndexOrThrow("service_hours")),
                    cursor.getString(cursor.getColumnIndexOrThrow("website")),
                    cursor.getString(cursor.getColumnIndexOrThrow("avatar_uri")));
        } catch (final RuntimeException exception) {
            // Dialer missing or provider refused: not an error for the user.
            LogUtil.w(LogUtil.BUGLE_TAG, "Yellow page lookup unavailable");
            return null;
        }
    }
}