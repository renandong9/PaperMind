package com.papermind.postprocess;

import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.regex.Pattern;

@Component
public class PaperTextCleaner {

    public static final int MIN_TEXT_LENGTH = 20;

    private static final Pattern ENGLISH_HYPHENATION =
            Pattern.compile("(?i)([a-z]{2,})-\\s*\\R\\s*([a-z]{2,})");
    private static final Pattern NOISE_LINE = Pattern.compile(
            "(?im)^\\s*(?:downloaded\\s+from\\b.*|copyright\\b.*|"
                    + "©.*|all\\s+rights\\s+reserved\\b.*|"
                    + "\\d{1,4})\\s*$"
    );
    private static final Pattern EXTRA_BLANK_LINES = Pattern.compile("(?:\\h*\\R){3,}");
    private static final Pattern CONTINUOUS_SPACES = Pattern.compile("[\\t\\x0B\\f ]{2,}");

    public String clean(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String cleaned = Normalizer.normalize(text, Normalizer.Form.NFKC)
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .replaceAll("[\\p{Cc}&&[^\\n\\t]]", "");
        cleaned = ENGLISH_HYPHENATION.matcher(cleaned).replaceAll("$1$2");
        cleaned = NOISE_LINE.matcher(cleaned).replaceAll("");
        cleaned = CONTINUOUS_SPACES.matcher(cleaned).replaceAll(" ");
        cleaned = cleaned.replaceAll("(?m)^\\h+|\\h+$", "");
        cleaned = EXTRA_BLANK_LINES.matcher(cleaned).replaceAll("\n\n");
        return cleaned.trim();
    }

    public String cleanForComparison(String text) {
        return clean(text).replaceAll("\\s+", " ").trim();
    }

    public boolean isTooShort(String text) {
        return cleanForComparison(text).length() < MIN_TEXT_LENGTH;
    }
}
