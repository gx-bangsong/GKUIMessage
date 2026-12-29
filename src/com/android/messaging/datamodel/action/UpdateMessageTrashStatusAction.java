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

/** Moves a single message to the recycle bin or restores it from there. */
public class UpdateMessageTrashStatusAction extends Action {

    public static void trashMessage(final String messageId) {
        new UpdateMessageTrashStatusAction(messageId, true /* trashed */).start();
    }

    public static void restoreMessage(final String messageId) {
        new UpdateMessageTrashStatusAction(messageId, false /* trashed */).start();
    }

    private static final String KEY_MESSAGE_ID = "message_id";
    private static final String KEY_TRASHED = "trashed";

    protected UpdateMessageTrashStatusAction(final String messageId, final boolean trashed) {
        Assert.isTrue(!TextUtils.isEmpty(messageId));
        actionParameters.putString(KEY_MESSAGE_ID, messageId);
        actionParameters.putBoolean(KEY_TRASHED, trashed);
    }

    @Override
    protected Object executeAction() {
        final String messageId = actionParameters.getString(KEY_MESSAGE_ID);
        final boolean trashed = actionParameters.getBoolean(KEY_TRASHED);

        final DatabaseWrapper db = DataModel.get().getDatabase();
        db.beginTransaction();
        try {
            BugleDatabaseOperations.updateMessageTrashStatusInTransaction(db, messageId, trashed);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }

        MessagingContentProvider.notifyConversationListChanged();
        MessagingContentProvider.notifyAllMessagesChanged();
        return null;
    }

    protected UpdateMessageTrashStatusAction(final Parcel in) {
        super(in);
    }

    public static final Parcelable.Creator<UpdateMessageTrashStatusAction> CREATOR
            = new Parcelable.Creator<>() {
        @Override
        public UpdateMessageTrashStatusAction createFromParcel(final Parcel in) {
            return new UpdateMessageTrashStatusAction(in);
        }

        @Override
        public UpdateMessageTrashStatusAction[] newArray(final int size) {
            return new UpdateMessageTrashStatusAction[size];
        }
    };

    @Override
    public void writeToParcel(@NonNull final Parcel parcel, final int flags) {
        writeActionToParcel(parcel, flags);
    }
}