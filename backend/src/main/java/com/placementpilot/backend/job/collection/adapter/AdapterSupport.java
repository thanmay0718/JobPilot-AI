package com.placementpilot.backend.job.collection.adapter;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;

/**
 * Shared, defensive JSON access helpers for provider adapters. Missing and malformed
 * optional fields degrade to null rather than failing the whole collection.
 */
public final class AdapterSupport {

    private AdapterSupport() {
    }

    public static String textOrNull(JsonNode node, String field) {
        if (node == null) {
            return null;
        }
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        String text = value.isTextual() ? value.textValue() : value.toString();
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.trim();
    }

    public static String firstTextOrNull(JsonNode arrayNode, String field) {
        if (arrayNode == null || !arrayNode.isArray() || arrayNode.isEmpty()) {
            return null;
        }
        for (JsonNode element : arrayNode) {
            String text = textOrNull(element, field);
            if (text != null) {
                return text;
            }
        }
        return null;
    }

    public static Instant parseInstantOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(value.trim()).toInstant();
        } catch (DateTimeParseException ignored) {
            // fall through
        }
        try {
            return Instant.parse(value.trim());
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    public static Instant fromEpochMillisOrNull(JsonNode node, String field) {
        if (node == null) {
            return null;
        }
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || !value.canConvertToLong()) {
            return null;
        }
        long epochMillis = value.longValue();
        if (epochMillis <= 0) {
            return null;
        }
        return Instant.ofEpochMilli(epochMillis);
    }
}
