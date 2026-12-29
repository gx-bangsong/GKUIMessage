/*
 * Copyright (C) 2026
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.messaging.companyname;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Built-in and user-defined company-name rules. Built-in rules can be edited (pattern, priority,
 * enabled) but not deleted; their edits are stored as overrides. Custom rules are stored as JSON.
 * Everything lives in SharedPreferences, so no database migration is needed.
 */
public final class CompanyNameRules {
    private static final String PREFS = "company_name_rules";
    private static final String KEY_CUSTOM = "custom_json";
    private static final String KEY_BUILTIN = "builtin_json";

    static final List<CompanyNameRule> BUILT_IN = Collections.unmodifiableList(Arrays.asList(
            new CompanyNameRule("bracket_prefix", "^\\s*\u3010([^\u3011\\n]{2,40})\u3011", 10,
                    true, true),
            new CompanyNameRule("bracket_suffix", "\u3010([^\u3011\\n]{2,40})\u3011\\s*$", 20,
                    true, true),
            new CompanyNameRule("bracket_ascii", "^\\s*\\[([^\\]\\n]{2,40})\\]", 30, true, true)));

    private CompanyNameRules() {}

    /** Built-in rules with any saved overrides applied, followed by custom rules. */
    public static List<CompanyNameRule> getAllRules(final Context context) {
        final ArrayList<CompanyNameRule> all = new ArrayList<>();
        final JSONObject overrides = loadOverrides(context);
        for (final CompanyNameRule base : BUILT_IN) {
            final JSONObject o = overrides.optJSONObject(base.id);
            if (o == null || !CompanyNameRule.isValid(o.optString("pattern"))) {
                all.add(base);
            } else {
                all.add(new CompanyNameRule(base.id, o.optString("pattern"),
                        o.optInt("priority", base.priority), o.optBoolean("enabled", true), true));
            }
        }
        all.addAll(loadCustom(context));
        return all;
    }

    /** Enabled rules ordered by priority. */
    public static List<CompanyNameRule> getEnabledRules(final Context context) {
        final ArrayList<CompanyNameRule> enabled = new ArrayList<>();
        for (final CompanyNameRule rule : getAllRules(context)) {
            if (rule.enabled) {
                enabled.add(rule);
            }
        }
        Collections.sort(enabled, new Comparator<CompanyNameRule>() {
            @Override
            public int compare(final CompanyNameRule a, final CompanyNameRule b) {
                return Integer.compare(a.priority, b.priority);
            }
        });
        return enabled;
    }

    /** Saves an edit to a built-in rule. Invalid patterns are ignored. */
    public static void saveBuiltInOverride(final Context context, final CompanyNameRule rule) {
        if (!rule.builtIn || !CompanyNameRule.isValid(rule.pattern)) {
            return;
        }
        try {
            final JSONObject overrides = loadOverrides(context);
            final JSONObject o = new JSONObject();
            o.put("pattern", rule.pattern);
            o.put("priority", rule.priority);
            o.put("enabled", rule.enabled);
            overrides.put(rule.id, o);
            prefs(context).edit().putString(KEY_BUILTIN, overrides.toString()).apply();
        } catch (final Exception ignored) {
            // Keep the previous overrides.
        }
    }

    /** Custom rules only. Invalid entries are skipped. */
    public static List<CompanyNameRule> loadCustom(final Context context) {
        final ArrayList<CompanyNameRule> out = new ArrayList<>();
        try {
            final String json = prefs(context).getString(KEY_CUSTOM, "[]");
            final JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                final JSONObject o = array.getJSONObject(i);
                final String pattern = o.optString("pattern");
                if (!CompanyNameRule.isValid(pattern)) {
                    continue;
                }
                out.add(new CompanyNameRule(o.optString("id"), pattern,
                        o.optInt("priority", 100), o.optBoolean("enabled", true), false));
            }
        } catch (final Exception ignored) {
            // Corrupt JSON: fall back to built-in rules only.
        }
        return out;
    }

    /** Replaces the custom rules. Built-in rules and invalid patterns are not stored. */
    public static void saveCustom(final Context context, final List<CompanyNameRule> rules) {
        final JSONArray array = new JSONArray();
        try {
            for (final CompanyNameRule rule : rules) {
                if (rule.builtIn || !CompanyNameRule.isValid(rule.pattern)) {
                    continue;
                }
                final JSONObject o = new JSONObject();
                o.put("id", rule.id);
                o.put("pattern", rule.pattern);
                o.put("priority", rule.priority);
                o.put("enabled", rule.enabled);
                array.put(o);
            }
        } catch (final Exception ignored) {
            return;
        }
        prefs(context).edit().putString(KEY_CUSTOM, array.toString()).apply();
    }

    private static JSONObject loadOverrides(final Context context) {
        try {
            return new JSONObject(prefs(context).getString(KEY_BUILTIN, "{}"));
        } catch (final Exception e) {
            return new JSONObject();
        }
    }

    private static SharedPreferences prefs(final Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}