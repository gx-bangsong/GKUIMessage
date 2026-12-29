package com.android.messaging.category;

import android.content.ContentValues;
import android.util.Log;

import com.android.messaging.Factory;
import com.android.messaging.datamodel.DatabaseHelper;
import com.android.messaging.datamodel.DatabaseHelper.ConversationColumns;
import com.android.messaging.datamodel.DatabaseHelper.MessageColumns;
import com.android.messaging.datamodel.DatabaseWrapper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Moves messages in promotion conversations to the recycle bin once they are older than
 * {@link #DELAY_MS}. Runs in the background when the app starts.
 */
public final class PromotionAutoTrash {

    private static final String TAG = "PromotionAutoTrash";

    /** Promotion messages are trashed one day after they were received. */
    public static final long DELAY_MS = TimeUnit.DAYS.toMillis(1);

    private PromotionAutoTrash() {
    }

    public static void runAsync() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    runNow(System.currentTimeMillis());
                } catch (RuntimeException e) {
                    Log.w(TAG, "auto trash failed", e);
                }
            }
        }, TAG).start();
    }

    static void runNow(final long now) {
        final List<Integer> promoIds = new ArrayList<>();
        for (SmsCategory category : SmsCategoryRepository.getCategories(true)) {
            if (category.type == SmsCategoryType.PROMOTION) {
                promoIds.add(category.id);
            }
        }
        if (promoIds.isEmpty()) {
            return;
        }
        final StringBuilder ids = new StringBuilder();
        for (int i = 0; i < promoIds.size(); i++) {
            if (i > 0) {
                ids.append(',');
            }
            ids.append(promoIds.get(i));
        }
        final long cutoff = now - DELAY_MS;
        final DatabaseWrapper db = Factory.get().getDataModel().getDatabase();
        db.beginTransaction();
        try {
            final ContentValues values = new ContentValues();
            values.put(MessageColumns.TRASHED_AT, now);
            db.update(DatabaseHelper.MESSAGES_TABLE, values,
                    MessageColumns.TRASHED_AT + "=0 AND " + MessageColumns.RECEIVED_TIMESTAMP
                            + "<? AND " + MessageColumns.CONVERSATION_ID + " IN (SELECT "
                            + ConversationColumns._ID + " FROM " + DatabaseHelper.CONVERSATIONS_TABLE
                            + " WHERE " + ConversationColumns.CATEGORY_ID + " IN (" + ids + "))",
                    new String[] {String.valueOf(cutoff)});
            db.execSQL("UPDATE conversations SET snippet_text = COALESCE((SELECT p.text FROM parts p"
                    + " JOIN messages m ON p.message_id = m._id WHERE m.conversation_id"
                    + " = conversations._id AND m.trashed_at = 0 AND p.content_type = 'text/plain'"
                    + " AND p.text IS NOT NULL ORDER BY m.received_timestamp DESC LIMIT 1), '')"
                    + " WHERE category_id IN (" + ids + ")", new String[0]);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }
}