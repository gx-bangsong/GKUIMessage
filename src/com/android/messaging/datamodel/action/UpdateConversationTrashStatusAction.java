package com.android.messaging.datamodel.action;

import android.os.Parcel;
import android.os.Parcelable;
import android.text.TextUtils;

import androidx.annotation.NonNull;

import com.android.messaging.datamodel.BugleDatabaseOperations;
import com.android.messaging.datamodel.DataModel;
import com.android.messaging.datamodel.DatabaseWrapper;
import com.android.messaging.datamodel.MessagingContentProvider;
import com.android.messaging.util.Assert;

/**
 * Moves a conversation to the trash (recycle bin) or restores it. Trashed conversations keep their
 * telephony data; only the local trashed_at marker changes.
 */
public class UpdateConversationTrashStatusAction extends Action {

    public static void trashConversation(final String conversationId) {
        final UpdateConversationTrashStatusAction action =
                new UpdateConversationTrashStatusAction(conversationId, true /* trashed */);
        action.start();
    }

    public static void restoreConversation(final String conversationId) {
        final UpdateConversationTrashStatusAction action =
                new UpdateConversationTrashStatusAction(conversationId, false /* trashed */);
        action.start();
    }

    private static final String KEY_CONVERSATION_ID = "conversation_id";
    private static final String KEY_TRASHED = "trashed";

    protected UpdateConversationTrashStatusAction(
            final String conversationId, final boolean trashed) {
        Assert.isTrue(!TextUtils.isEmpty(conversationId));
        actionParameters.putString(KEY_CONVERSATION_ID, conversationId);
        actionParameters.putBoolean(KEY_TRASHED, trashed);
    }

    @Override
    protected Object executeAction() {
        final String conversationId = actionParameters.getString(KEY_CONVERSATION_ID);
        final boolean trashed = actionParameters.getBoolean(KEY_TRASHED);

        final DatabaseWrapper db = DataModel.get().getDatabase();
        db.beginTransaction();
        try {
            BugleDatabaseOperations.updateConversationTrashStatusInTransaction(
                    db, conversationId, trashed);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }

        MessagingContentProvider.notifyConversationListChanged();
        MessagingContentProvider.notifyConversationMetadataChanged(conversationId);
        return null;
    }

    protected UpdateConversationTrashStatusAction(final Parcel in) {
        super(in);
    }

    public static final Parcelable.Creator<UpdateConversationTrashStatusAction> CREATOR
            = new Parcelable.Creator<>() {
        @Override
        public UpdateConversationTrashStatusAction createFromParcel(final Parcel in) {
            return new UpdateConversationTrashStatusAction(in);
        }

        @Override
        public UpdateConversationTrashStatusAction[] newArray(final int size) {
            return new UpdateConversationTrashStatusAction[size];
        }
    };

    @Override
    public void writeToParcel(@NonNull final Parcel parcel, final int flags) {
        writeActionToParcel(parcel, flags);
    }
}