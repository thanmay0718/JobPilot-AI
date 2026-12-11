package com.placementpilot.backend.job.collection.normalization;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Conservative, deterministic allowlist HTML sanitizer for provider-supplied job descriptions.
 * Removes active content (script/style/iframe/object/embed blocks and comments entirely),
 * unwraps non-allowlisted tags while keeping their text, strips all attributes except a
 * scheme-validated {@code href} on anchors, and HTML-escapes stray angle brackets in text.
 * The output is safe for storage and later rendering.
 */
public final class DescriptionSanitizer {

    private static final Set<String> ALLOWED_TAGS = Set.of(
            "p", "br", "hr", "ul", "ol", "li", "strong", "b", "em", "i", "u", "s",
            "h1", "h2", "h3", "h4", "h5", "h6", "a", "code", "pre", "blockquote",
            "table", "thead", "tbody", "tr", "td", "th", "span", "div", "small", "sub", "sup");

    private static final Set<String> STRIPPED_WITH_CONTENT = Set.of(
            "script", "style", "iframe", "object", "embed", "noscript", "template", "svg", "form", "head", "title");

    private static final Pattern TAG_PATTERN = Pattern.compile(
            "<\\s*(/?)\\s*([a-zA-Z][a-zA-Z0-9]*)((?:\"[^\"]*\"|'[^']*'|[^<>])*)>",
            Pattern.DOTALL);

    private static final Pattern COMMENT_PATTERN = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
    private static final Pattern BLOCK_PATTERN = buildBlockPattern();
    private static final Pattern HREF_PATTERN = Pattern.compile(
            "href\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+))", Pattern.CASE_INSENSITIVE);

    private DescriptionSanitizer() {
    }

    public static String sanitize(String html) {
        if (html == null) {
            return null;
        }
        String working = BLOCK_PATTERN.matcher(html).replaceAll("");
        working = COMMENT_PATTERN.matcher(working).replaceAll("");

        StringBuilder sb = new StringBuilder(working.length());
        Matcher matcher = TAG_PATTERN.matcher(working);
        int last = 0;
        while (matcher.find()) {
            sb.append(escapeAngleBrackets(working, last, matcher.start()));
            sb.append(reconstructTag(matcher));
            last = matcher.end();
        }
        sb.append(escapeAngleBrackets(working, last, working.length()));
        return sb.toString().trim();
    }

    /**
     * Rebuilds a matched tag: allowlisted tags keep their name (anchors keep a validated
     * href); everything else is unwrapped — the tag is dropped and its text is preserved.
     */
    private static String reconstructTag(Matcher matcher) {
        boolean closing = !matcher.group(1).isEmpty();
        String name = matcher.group(2).toLowerCase(Locale.ROOT);
        String attributes = matcher.group(3) == null ? "" : matcher.group(3);
        if (!ALLOWED_TAGS.contains(name)) {
            return "";
        }
        if (closing) {
            return "</" + name + ">";
        }
        if ("a".equals(name)) {
            String href = safeHref(attributes);
            return href == null ? "<a>" : "<a href=\"" + href + "\">";
        }
        return "<" + name + ">";
    }

    private static String escapeAngleBrackets(String input, int start, int end) {
        String segment = input.substring(start, end);
        if (segment.indexOf('<') < 0 && segment.indexOf('>') < 0) {
            return segment;
        }
        return segment.replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String safeHref(String attributes) {
        if (attributes == null || attributes.isBlank()) {
            return null;
        }
        Matcher matcher = HREF_PATTERN.matcher(attributes);
        if (!matcher.find()) {
            return null;
        }
        String href = firstNonNull(matcher.group(2), matcher.group(3), matcher.group(4));
        if (href == null) {
            return null;
        }
        String trimmed = href.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("mailto:")) {
            return trimmed.replace("\"", "&quot;");
        }
        return null;
    }

    private static String firstNonNull(String... values) {
        for (String value : values) {
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private static Pattern buildBlockPattern() {
        StringBuilder names = new StringBuilder();
        for (String tag : STRIPPED_WITH_CONTENT) {
            if (names.length() > 0) {
                names.append('|');
            }
            names.append(tag);
        }
        // Remove complete blocks including their content, plus unclosed/self-cycled variants.
        return Pattern.compile("(?is)<\\s*(" + names + ")(\\s[^>]*)?>.*?(?:<\\s*/\\s*\\1\\s*>|(?=<\\s*(?:"
                + names + ")(?:\\s[^>]*)?>|\\Z))"
                + "|(?is)<\\s*(" + names + ")(\\s[^>]*)?/?>");
    }
}
