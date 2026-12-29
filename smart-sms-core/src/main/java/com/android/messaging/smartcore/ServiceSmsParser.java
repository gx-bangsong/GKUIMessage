/* SPDX-License-Identifier: Apache-2.0 */
package com.android.messaging.smartcore;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Pure Java trigger, extraction, and confidence engine for service SMS rules. */
public final class ServiceSmsParser {
    private ServiceSmsParser() {}

    public static List<ParsedServiceCard> parse(final List<ServiceCardRule> rules,
            final String body, final String sender, final float minimumConfidence) {
        final ArrayList<ParsedServiceCard> cards = new ArrayList<>();
        if (rules == null || body == null) return cards;
        for (final ServiceCardRule rule : rules) {
            if (!isTriggered(rule, body, sender)) continue;
            final ParsedServiceCard card = parseRule(rule, body);
            if (card != null && card.confidence >= bounded(minimumConfidence)) cards.add(card);
        }
        return cards;
    }

    public static boolean isTriggered(final ServiceCardRule rule, final String body,
            final String sender) {
        if (rule == null || body == null) return false;
        final String lower = body.toLowerCase(Locale.ROOT);
        // A veto word wins over any keyword match. Overlapping rule sets (bank vs recharge,
        // both watching 余额) would otherwise emit two cards for a single SMS.
        for (final String veto : rule.excludes) {
            if (veto != null && !veto.isEmpty() && lower.contains(veto.toLowerCase(Locale.ROOT))) {
                return false;
            }
        }
        for (final String keyword : rule.keywords) {
            if (keyword != null && lower.contains(keyword.toLowerCase(Locale.ROOT))) return true;
        }
        for (final String prefix : rule.senderPrefixes) {
            if (prefix != null && senderMatches(sender, prefix)) return true;
        }
        return false;
    }

    private static ParsedServiceCard parseRule(final ServiceCardRule rule, final String body) {
        final Map<String, String> fields = new LinkedHashMap<>();
        float matchedWeight = 0f;
        float requiredWeight = 0f;
        for (final ServiceCardField field : rule.fields) {
            if (field.required) requiredWeight += field.weight;
            String value = findFirst(field.patterns, body);
            if (value != null) value = polish(field.name, value);
            if (value != null) {
                fields.put(field.name, value);
                matchedWeight += field.weight;
            }
        }
        if (requiredWeight <= 0f) requiredWeight = 1f;
        return new ParsedServiceCard(rule.cardType, fields,
                Math.min(1f, Math.max(0f, matchedWeight / requiredWeight)));
    }

    /**
     * Trims residue that survives the capture group: filler following a keyword
     * ("预约成功提醒您" -> 成功提醒您) or a unit already implied by the field
     * ("120.00元" in a balance field).
     */
    private static final String[] SUBJECT_FILLERS = {
            "成功提醒您", "已成功提醒您", "成功", "提醒您", "已提醒您"
    };

    private static String polish(final String fieldName, final String value) {
        String v = value.trim();
        if ("subject".equals(fieldName)) {
            for (final String filler : SUBJECT_FILLERS) {
                if (v.startsWith(filler)) {
                    v = v.substring(filler.length()).trim();
                    break;
                }
            }
        }
        if ("balance".equals(fieldName) && v.endsWith("元")) {
            v = v.substring(0, v.length() - 1).trim();
        }
        return v;
    }

    private static String findFirst(final List<String> patterns, final String body) {
        for (final String expression : patterns) {
            try {
                final Matcher matcher = Pattern.compile(expression,
                        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(body);
                if (!matcher.find()) continue;
                final StringBuilder joined = new StringBuilder();
                for (int group = 1; group <= matcher.groupCount(); group++) {
                    final String part = matcher.group(group);
                    if (part == null || part.trim().isEmpty()) continue;
                    if (joined.length() > 0) joined.append(" - ");
                    joined.append(part.trim());
                }
                if (joined.length() > 0) return joined.toString();
                return matcher.group().trim();
            } catch (final PatternSyntaxException ignored) {
                // Imported malformed expressions are ignored instead of stopping the parser.
            }
        }
        return null;
    }

    private static float bounded(final float value) { return Math.max(0f, Math.min(1f, value)); }

    private static boolean senderMatches(final String sender, final String prefix) {
        final String normalizedSender = normalize(sender);
        final String normalizedPrefix = normalize(prefix);
        return normalizedSender.startsWith(normalizedPrefix)
                || normalizedSender.startsWith("+86" + normalizedPrefix)
                || normalizedSender.startsWith("86" + normalizedPrefix);
    }

    private static String normalize(final String sender) {
        return sender == null ? "" : sender.replaceAll("[^0-9A-Za-z+]", "");
    }
}
