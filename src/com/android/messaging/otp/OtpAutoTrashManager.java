/*
 * Copyright (C) 2026
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.messaging.otp;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;

import com.android.messaging.datamodel.DataModel;
import com.android.messaging.datamodel.DatabaseWrapper;
import com.android.messaging.datamodel.action.DeleteMessageAction;
import com.android.messaging.datamodel.action.UpdateMessageTrashStatusAction;
import com.android.messaging.util.BuglePrefs;
import com.android.messaging.util.LogUtil;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Moves OTP messages to the recycle bin (or deletes them) after a user-chosen delay. Only SMS that
 * matched an OTP rule on receive are queued; history is never scanned. Delay 0 turns it off.
 */
public final class OtpAutoTrashManager {
    private static final String TAG = LogUtil.BUGLE_TAG;

    public static final String PREF_DELAY_MINUTES = "otp_auto_trash_delay_minutes";
    public static final String PREF_ACTION = "otp_auto_trash_action";
    public static final String ACTION_TRASH = "trash";
    public static final String ACTION_DELETE = "delete";
    public static final int DEFAULT_DELAY_MINUTES = 1440;

    private static final String PREF_PENDING = "otp_auto_trash_pending";
    private static final long MATCH_WINDOW_MILLIS = 120000L;
    private static final long MINUTE_MILLIS = 60000L;

    private static final ExecutorService EXECUTOR =
            Executors.newSingleThreadExecutor(runnable -> {
                final Thread thread = new Thread(runnable, "OtpAutoTrash");
                thread.setPriority(Thread.MIN_PRIORITY);
                return thread;
            });

    private OtpAutoTrashManager() {}

    private static SharedPreferences prefs(final Context context) {
        return context.getApplicationContext().getSharedPreferences(
                BuglePrefs.SHARED_PREFERENCES_NAME, Context.MODE_PRIVATE);
    }

    public static int getDelayMinutes(final Context context) {
        return prefs(context).getInt(PREF_DELAY_MINUTES, DEFAULT_DELAY_MINUTES);
    }

    public static void setDelayMinutes(final Context context, final int minutes) {
        prefs(context).edit().putInt(PREF_DELAY_MINUTES, minutes).apply();
    }

    public static String getAction(final Context context) {
        return prefs(context).getString(PREF_ACTION, ACTION_TRASH);
    }

    public static void setAction(final Context context, final String action) {
        prefs(context).edit().putString(PREF_ACTION, action).apply();
    }

    /** Queues one OTP SMS body. Safe to call from any thread. */
    public static void enqueue(final Context context, final String body) {
        final Context app = context.getApplicationContext();
        final int delay = getDelayMinutes(app);
        if (delay <= 0 || body == null) {
            return;
        }
        EXECUTOR.execute(() -> {
            final long now = System.currentTimeMillis();
            final Set<String> pending =
                    new HashSet<>(prefs(app).getStringSet(PREF_PENDING, new HashSet<>()));
            pending.add((now + delay * MINUTE_MILLIS) + "|" + now + "|" + body.hashCode());
            prefs(app).edit().putStringSet(PREF_PENDING, pending).apply();
        });
    }

    /** Processes queued entries whose delay has passed. Runs on the background thread. */
    public static void sweepAsync(final Context context) {
        final Context app = context.getApplicationContext();
        EXECUTOR.execute(() -> sweep(app));
    }

    private static void sweep(final Context app) {
        final long now = System.currentTimeMillis();
        final SharedPreferences prefs = prefs(app);
        final Set<String> pending = new HashSet<>(prefs.getStringSet(PREF_PENDING, new HashSet<>()));
        if (pending.isEmpty()) {
            return;
        }
        final Set<String> remaining = new HashSet<>();
        final String action = getAction(app);
        for (final String entry : pending) {
            final String[] parts = entry.split("\\|");
            if (parts.length != 3) {
                continue;
            }
            final long due;
            final long enqueued;
            final int hash;
            try {
                due = Long.parseLong(parts[0]);
                enqueued = Long.parseLong(parts[1]);
                hash = Integer.parseInt(parts[2]);
            } catch (final NumberFormatException exception) {
                continue;
            }
            if (due > now) {
                remaining.add(entry);
                continue;
            }
            final List<String> ids = findMessageIds(enqueued, hash);
            for (final String id : ids) {
                if (ACTION_DELETE.equals(action)) {
                    DeleteMessageAction.deleteMessage(id);
                } else {
                    UpdateMessageTrashStatusAction.trashMessage(id);
                }
            }
            LogUtil.i(TAG, "OtpAutoTrash: entry processed, matches=" + ids.size());
        }
        prefs.edit().putStringSet(PREF_PENDING, remaining).apply();
    }

    private static List<String> findMessageIds(final long enqueued, final int hash) {
        final List<String> ids = new ArrayList<>();
        final DatabaseWrapper db = DataModel.get().getDatabase();
        final String sql = "SELECT m._id, p.text FROM messages m"
                + " JOIN parts p ON p.message_id = m._id"
                + " WHERE m.received_timestamp BETWEEN ? AND ?"
                + " AND m.trashed_at = 0 AND p.content_type = 'text/plain'";
        final String[] args = {
                String.valueOf(enqueued - MATCH_WINDOW_MILLIS),
                String.valueOf(enqueued + MATCH_WINDOW_MILLIS)};
        try (Cursor cursor = db.rawQuery(sql, args)) {
            while (cursor != null && cursor.moveToNext()) {
                final String text = cursor.getString(1);
                if (text != null && text.hashCode() == hash) {
                    ids.add(cursor.getString(0));
                }
            }
        }
        return ids;
    }
}