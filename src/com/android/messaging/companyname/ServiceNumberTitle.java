/*
 * Copyright (C) 2026
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.messaging.companyname;

import android.content.Context;

import androidx.annotation.Nullable;

import com.android.messaging.yellowpage.DialerYellowPageClient;

/**
 * Chooses the notification title for service-number SMS (10xxxx). The company named in the SMS
 * signature is the group key; the dialer's yellow-page name is the fallback. Other senders keep
 * their own title.
 */
public final class ServiceNumberTitle {
    private ServiceNumberTitle() {}

    /** Service numbers: digits only, starting with 10, 5 or 6 digits long. */
    public static boolean isServiceNumber(@Nullable final String sender) {
        if (sender == null) {
            return false;
        }
        final String digits = sender.replaceAll("\\D", "");
        return digits.startsWith("10") && (digits.length() == 5 || digits.length() == 6);
    }

    public static String resolve(final Context context, @Nullable final String sender,
            @Nullable final CharSequence body, final String fallback) {
        if (!isServiceNumber(sender)) {
            return fallback;
        }
        final String company = CompanyNameDetector.detect(String.valueOf(body),
                CompanyNameRules.getEnabledRules(context));
        if (company != null) {
            return company;
        }
        final DialerYellowPageClient.Info info = DialerYellowPageClient.lookup(context, sender);
        if (info != null && info.name != null && !info.name.isEmpty()) {
            return info.name;
        }
        return fallback;
    }
}