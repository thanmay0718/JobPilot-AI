package com.placementpilot.backend.job.collection.normalization;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Minimal, deterministic HTML entity decoder (single pass, no external dependency).
 * Because scanning resumes after each match, {@code &amp;lt;} correctly decodes to
 * {@code &lt;} (one level only), never to {@code <}.
 */
public final class HtmlEntities {

    private static final Pattern ENTITY = Pattern.compile(
            "&(lt|gt|amp|quot|apos|nbsp|#\\d+|#x[0-9a-fA-F]+);");

    private static final Map<String, String> NAMED = Map.of(
            "lt", "<",
            "gt", ">",
            "quot", "\"",
            "apos", "'",
            "nbsp", " ");

    private HtmlEntities() {
    }

    public static String decode(String input) {
        if (input == null || input.indexOf('&') < 0) {
            return input;
        }
        Matcher matcher = ENTITY.matcher(input);
        StringBuilder sb = new StringBuilder(input.length());
        while (matcher.find()) {
            String entity = matcher.group(1);
            String replacement;
            if (entity.startsWith("#x") || entity.startsWith("#X")) {
                replacement = codePointString(Integer.parseInt(entity.substring(2), 16));
            } else if (entity.startsWith("#")) {
                replacement = codePointString(Integer.parseInt(entity.substring(1)));
            } else {
                replacement = NAMED.getOrDefault(entity, matcher.group(0));
            }
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    private static String codePointString(int codePoint) {
        if (!Character.isValidCodePoint(codePoint)) {
            return "";
        }
        return new String(Character.toChars(codePoint));
    }
}
