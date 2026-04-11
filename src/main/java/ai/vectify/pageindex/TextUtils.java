package ai.vectify.pageindex;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

final class TextUtils {

    private static final Pattern NON_ALPHANUMERIC = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private TextUtils() {
    }

    static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value;
    }

    static String collapseWhitespace(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return WHITESPACE.matcher(value.trim()).replaceAll(" ");
    }

    static String normalizeForSearch(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String lowered = value.toLowerCase(Locale.ROOT);
        String normalized = NON_ALPHANUMERIC.matcher(lowered).replaceAll(" ");
        return collapseWhitespace(normalized);
    }

    static List<String> tokenize(String normalizedValue) {
        if (normalizedValue == null || normalizedValue.isBlank()) {
            return List.of();
        }
        return Arrays.stream(normalizedValue.split(" "))
                .filter(token -> !token.isBlank())
                .toList();
    }

    static String slugify(String value) {
        String normalized = normalizeForSearch(value);
        if (normalized.isBlank()) {
            return "section";
        }
        return normalized.replace(' ', '-');
    }

    static String summarize(String text, String fallbackTitle) {
        String firstLine = firstNonBlankLine(text);
        if (firstLine.isBlank()) {
            return fallbackTitle;
        }

        String compact = collapseWhitespace(firstLine);
        int boundary = findSentenceBoundary(compact);
        String candidate = boundary > 0 ? compact.substring(0, boundary).trim() : compact;

        if (candidate.length() > 180) {
            candidate = candidate.substring(0, 177).trim() + "...";
        }

        return candidate.isBlank() ? fallbackTitle : candidate;
    }

    static int wordCount(String value) {
        String compact = collapseWhitespace(value);
        if (compact.isBlank()) {
            return 0;
        }
        return compact.split(" ").length;
    }

    private static String firstNonBlankLine(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String[] lines = text.split("\\R");
        for (String line : lines) {
            if (!line.isBlank()) {
                return line.trim();
            }
        }
        return "";
    }

    private static int findSentenceBoundary(String text) {
        for (int index = 0; index < text.length(); index++) {
            char current = text.charAt(index);
            if ((current == '.' || current == '!' || current == '?') && index >= 20) {
                return index + 1;
            }
        }
        return -1;
    }
}
