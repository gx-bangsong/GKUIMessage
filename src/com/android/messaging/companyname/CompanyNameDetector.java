/*
 * Copyright (C) 2026
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.messaging.companyname;

import androidx.annotation.Nullable;

import com.android.messaging.util.LogUtil;

import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts a company name from an SMS using ordered rules. Matching is bounded like OTP matching:
 * a pathological pattern times out and yields null instead of blocking the caller.
 */
public final class CompanyNameDetector {
    public static final long MATCH_TIMEOUT_MILLIS = 300L;
    /** Only the head and tail of a message are searched; signatures sit at either end. */
    static final int HEAD_CHARS = 300;
    static final int TAIL_CHARS = 100;

    private static final ExecutorService MATCH_EXECUTOR = new ThreadPoolExecutor(
            0, 2, 10L, TimeUnit.SECONDS, new SynchronousQueue<Runnable>(), runnable -> {
                final Thread thread = new Thread(runnable, "CompanyNameMatcher");
                thread.setPriority(Thread.MIN_PRIORITY);
                return thread;
            });

    private CompanyNameDetector() {}

    /** Returns the trimmed company name, or null when no rule matches or matching times out. */
    @Nullable
    public static String detect(final String message, final List<CompanyNameRule> rules) {
        if (message == null || message.isEmpty() || rules.isEmpty()) {
            return null;
        }
        final Future<String> future;
        try {
            future = MATCH_EXECUTOR.submit(() -> match(message, rules));
        } catch (final RejectedExecutionException exception) {
            return null;
        }
        try {
            return future.get(MATCH_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (final TimeoutException exception) {
            future.cancel(true);
            LogUtil.w(LogUtil.BUGLE_TAG, "Company name matching timed out");
        } catch (final InterruptedException exception) {
            future.cancel(true);
            Thread.currentThread().interrupt();
        } catch (final ExecutionException exception) {
            LogUtil.w(LogUtil.BUGLE_TAG, "Company name matching failed", exception.getCause());
        }
        return null;
    }

    @Nullable
    private static String match(final String message, final List<CompanyNameRule> rules) {
        final String head = message.length() > HEAD_CHARS
                ? message.substring(0, HEAD_CHARS) : message;
        final String tail = message.length() > HEAD_CHARS + TAIL_CHARS
                ? message.substring(message.length() - TAIL_CHARS) : message;
        for (final CompanyNameRule rule : rules) {
            final Pattern pattern;
            try {
                pattern = Pattern.compile(rule.pattern);
            } catch (final RuntimeException exception) {
                continue;
            }
            for (final String text : new String[] {head, tail}) {
                final Matcher matcher = pattern.matcher(text);
                if (matcher.find()) {
                    final String name = matcher.group(1);
                    if (name != null && !name.trim().isEmpty()) {
                        return name.trim();
                    }
                }
            }
        }
        return null;
    }
}