/*
 * Copyright (C) 2026
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.messaging.companyname;

import java.util.regex.Pattern;

/**
 * One rule that extracts a company name from an SMS. The pattern must contain a capture group
 * for the name; group 1 is used.
 */
public final class CompanyNameRule {
    public final String id;
    public final String pattern;
    public final int priority;
    public final boolean enabled;
    public final boolean builtIn;

    public CompanyNameRule(final String id, final String pattern, final int priority,
            final boolean enabled, final boolean builtIn) {
        this.id = id;
        this.pattern = pattern;
        this.priority = priority;
        this.enabled = enabled;
        this.builtIn = builtIn;
    }

    /** True when the pattern compiles and has at least one capture group. */
    public static boolean isValid(final String pattern) {
        if (pattern == null || pattern.isEmpty()) {
            return false;
        }
        try {
            return Pattern.compile(pattern).matcher("").groupCount() >= 1;
        } catch (final RuntimeException exception) {
            return false;
        }
    }
}