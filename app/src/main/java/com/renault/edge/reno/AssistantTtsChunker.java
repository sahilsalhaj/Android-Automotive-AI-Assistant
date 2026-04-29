package com.renault.edge.reno;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class AssistantTtsChunker {

    private static final String ABBREVIATIONS =
            "|mr|mrs|ms|dr|prof|sr|jr|vs|etc|e.g|i.e|u.s|u.k|";

    private final boolean splitOnCommas;
    private final StringBuilder pending = new StringBuilder();

    AssistantTtsChunker() {
        this(false);
    }

    AssistantTtsChunker(boolean splitOnCommas) {
        this.splitOnCommas = splitOnCommas;
    }

    List<String> feed(String chunk) {
        if (chunk == null || chunk.isEmpty()) {
            return new ArrayList<>();
        }
        pending.append(chunk);
        return drain(false);
    }

    List<String> flush() {
        return drain(true);
    }

    private List<String> drain(boolean force) {
        List<String> chunks = new ArrayList<>();

        int boundaryIndex;
        while ((boundaryIndex = findBoundaryIndex()) >= 0) {
            int endIndex = includeTrailingBoundaryChars(boundaryIndex + 1);
            String chunk = pending.substring(0, endIndex).trim();
            if (!chunk.isEmpty()) {
                chunks.add(chunk);
            }
            pending.delete(0, endIndex);
            trimLeadingWhitespace();
        }

        if (force) {
            String remainder = pending.toString().trim();
            if (!remainder.isEmpty()) {
                chunks.add(remainder);
            }
            pending.setLength(0);
        }

        return chunks;
    }

    private int findBoundaryIndex() {
        for (int i = 0; i < pending.length(); i++) {
            char current = pending.charAt(i);
            if (isSentenceEndingPunctuation(current) && shouldSplitAt(i, current)) {
                return i;
            }
        }
        return -1;
    }

    private boolean shouldSplitAt(int index, char punctuation) {
        if (punctuation == '\n') {
            return true;
        }

        if (punctuation == ',') {
            int next = skipClosingPunctuation(index + 1);
            return next >= pending.length() || Character.isWhitespace(pending.charAt(next));
        }

        if (punctuation == '.') {
            if (isDecimalPoint(index) || isKnownAbbreviation(index)) {
                return false;
            }
        }

        int next = skipClosingPunctuation(index + 1);
        if (next >= pending.length()) {
            return true;
        }

        char nextChar = pending.charAt(next);
        return Character.isWhitespace(nextChar);
    }

    private boolean isSentenceEndingPunctuation(char c) {
        return c == '.' || c == '!' || c == '?' || c == ';' || c == ':' ||
                (splitOnCommas && c == ',') ||
                c == '\n' || c == '\u0964' || c == '\u0965' || c == '\u2026';
    }

    private boolean isDecimalPoint(int index) {
        return index > 0 &&
                index + 1 < pending.length() &&
                Character.isDigit(pending.charAt(index - 1)) &&
                Character.isDigit(pending.charAt(index + 1));
    }

    private boolean isKnownAbbreviation(int dotIndex) {
        int start = dotIndex - 1;
        while (start >= 0) {
            char c = pending.charAt(start);
            if (!Character.isLetter(c) && c != '.') {
                break;
            }
            start--;
        }

        String token = pending.substring(start + 1, dotIndex).toLowerCase(Locale.US);
        return ABBREVIATIONS.contains("|" + token + "|");
    }

    private int skipClosingPunctuation(int index) {
        while (index < pending.length()) {
            char c = pending.charAt(index);
            if (c == '"' || c == '\'' || c == ')' || c == ']' || c == '}' ||
                    c == '\u201d' || c == '\u2019') {
                index++;
            } else {
                break;
            }
        }
        return index;
    }

    private int includeTrailingBoundaryChars(int endIndex) {
        while (endIndex < pending.length()) {
            char c = pending.charAt(endIndex);
            if (c == '"' || c == '\'' || c == ')' || c == ']' || c == '}' ||
                    Character.isWhitespace(c) || c == '\u201d' || c == '\u2019') {
                endIndex++;
            } else {
                break;
            }
        }
        return endIndex;
    }

    private void trimLeadingWhitespace() {
        while (pending.length() > 0 && Character.isWhitespace(pending.charAt(0))) {
            pending.deleteCharAt(0);
        }
    }
}
