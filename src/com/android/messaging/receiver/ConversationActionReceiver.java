/*
 * Copyright (C) 2026
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.messaging.receiver;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.messaging.datamodel.BugleNotifications;
import com.android.messaging.datamodel.action.UpdateConversationTrashStatusAction;

/** Handles the "mark read" and "delete" actions attached to a conversation notification. */
public final class ConversationActionReceiver extends BroadcastReceiver {
    public static final String ACTION_MARK_READ = "com.android.messaging.action.NOTIFY_MARK_READ";
    public static final String ACTION_TRASH = "com.android.messaging.action.NOTIFY_TRASH";
    private static final String EXTRA_CONVERSATION_ID =
            "com.android.messaging.extra.CONVERSATION_ID";

    /** Creates an immutable, per-conversation PendingIntent for a notification action. */
    @NonNull
    public static PendingIntent getPendingIntent(@NonNull final Context context,
            @NonNull final String conversationId, @NonNull final String action) {
        final Intent intent = new Intent(context, ConversationActionReceiver.class)
                .setAction(action)
                .setData(new Uri.Builder().scheme("messaging").authority("conv-action")
                        .appendPath(action).appendPath(conversationId).build())
                .putExtra(EXTRA_CONVERSATION_ID, conversationId);
        return PendingIntent.getBroadcast(context, (action + conversationId).hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Override
    public void onReceive(@NonNull final Context context, @Nullable final Intent intent) {
        if (intent == null) {
            return;
        }
        final String conversationId = intent.getStringExtra(EXTRA_CONVERSATION_ID);
        if (TextUtils.isEmpty(conversationId)) {
            return;
        }
        if (ACTION_MARK_READ.equals(intent.getAction())) {
            BugleNotifications.markMessagesAsRead(conversationId);
        } else if (ACTION_TRASH.equals(intent.getAction())) {
            UpdateConversationTrashStatusAction.trashConversation(conversationId);
        }
    }
}