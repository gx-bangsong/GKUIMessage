/*
 * Copyright (C) 2026
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.messaging.companyname;

import android.content.Context;

import com.android.messaging.datamodel.DatabaseHelper;
import com.android.messaging.datamodel.DatabaseWrapper;
import com.android.messaging.util.LogUtil;

/**
 * Stores the company named in a service-number SMS signature on the conversation, so the
 * conversation list can group every number of one company like a contact with several numbers.
 * Only runs for incoming SMS on the receive path; the list never scans message bodies.
 */
public final class CompanyGroupManager {
    private static final String TAG = LogUtil.BUGLE_TAG;

    private CompanyGroupManager() {}

    public static void updateForIncoming(final Context context, final DatabaseWrapper db,
            final String conversationId, final String sender, final String body) {
        if (conversationId == null || !ServiceNumberTitle.isServiceNumber(sender) || body == null) {
            return;
        }
        final String company = CompanyNameDetector.detect(body,
                CompanyNameRules.getEnabledRules(context));
        if (company == null) {
            return;
        }
        db.execSQL("UPDATE " + DatabaseHelper.CONVERSATIONS_TABLE
                        + " SET " + DatabaseHelper.ConversationColumns.COMPANY_GROUP + " = ?"
                        + " WHERE " + DatabaseHelper.ConversationColumns._ID + " = ?",
                new String[] {company, conversationId});
        LogUtil.i(TAG, "CompanyGroup: conversation grouped under a company name");
    }
}