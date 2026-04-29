package com.renault.edge.reno;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class MapDestinationExtractor {

    private static final Pattern MODEL_SPECIAL_TOKEN_PATTERN =
            Pattern.compile("(?i)<\\s*(?:unused\\d+|pad|mask|bos|eos|unk|s|/s)\\s*>");

    private MapDestinationExtractor() {
    }

    static String normalizeExtractedDestination(String rawOutput) {
        if (rawOutput == null) {
            return null;
        }

        String cleaned = stripModelSpecialTokens(rawOutput).trim();
        if (cleaned.isEmpty()) {
            return null;
        }

        cleaned = cleaned.replace("`", "")
                .replace("\"", "")
                .replace("'", "")
                .trim();

        String[] lines = cleaned.split("\\R");
        for (String line : lines) {
            String candidate = stripModelSpecialTokens(line).trim();
            if (candidate.isEmpty()) {
                continue;
            }

            candidate = candidate.replaceFirst("(?i)^(place|destination|location)\\s*:\\s*", "")
                    .replaceFirst("(?i)^command\\s*:\\s*", "")
                    .replaceFirst("(?i)^(the\\s+)?(place|destination|location)\\s+is\\s+", "")
                    .trim();

            if (candidate.equalsIgnoreCase("NO_LOCATION")) {
                return null;
            }

            candidate = candidate.replaceAll("[.?!,;:]+$", "").trim();
            if (candidate.isEmpty() || isModelJunk(candidate)) {
                continue;
            }

            String extractedFromEcho = extractDestinationHeuristically(candidate);
            if (extractedFromEcho != null) {
                candidate = extractedFromEcho;
            }

            if (!candidate.equalsIgnoreCase("NO_LOCATION") && !isModelJunk(candidate)) {
                return candidate;
            }
        }

        return null;
    }

    static String extractDestinationHeuristically(String userQuery) {
        if (userQuery == null) {
            return null;
        }

        String cleaned = stripModelSpecialTokens(userQuery).trim().replaceAll("\\s+", " ");
        if (cleaned.isEmpty() || isModelJunk(cleaned)) {
            return null;
        }

        Pattern[] patterns = new Pattern[] {
                Pattern.compile("(?i)\\b(?:navigate(?:\\s+me)?|route(?:\\s+me)?|guide\\s+me|take\\s+me|show\\s+route)\\s+to\\s+(.+)$"),
                Pattern.compile("(?i)\\b(?:give\\s+directions|directions|navigation)\\s+(?:to|for)\\s+(.+)$"),
                Pattern.compile("(?i)\\bhow\\s+to\\s+reach\\s+(.+)$")
        };

        for (Pattern pattern : patterns) {
            Matcher matcher = pattern.matcher(cleaned);
            if (!matcher.find()) {
                continue;
            }

            String candidate = matcher.group(1);
            if (candidate == null) {
                continue;
            }

            candidate = stripModelSpecialTokens(candidate).trim()
                    .replaceAll("[.?!,;:]+$", "")
                    .trim();
            if (!candidate.isEmpty() && !isModelJunk(candidate)) {
                return candidate;
            }
        }

        return null;
    }

    private static String stripModelSpecialTokens(String text) {
        return MODEL_SPECIAL_TOKEN_PATTERN.matcher(text).replaceAll(" ");
    }

    private static boolean isModelJunk(String text) {
        if (text == null) {
            return true;
        }

        String stripped = stripModelSpecialTokens(text)
                .replaceAll("[\\p{Punct}\\p{Z}\\p{Cntrl}]+", "")
                .trim();
        if (stripped.isEmpty()) {
            return true;
        }

        for (int i = 0; i < stripped.length(); i++) {
            if (Character.isLetterOrDigit(stripped.charAt(i))) {
                return false;
            }
        }
        return true;
    }
}
