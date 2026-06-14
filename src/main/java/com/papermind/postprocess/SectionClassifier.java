package com.papermind.postprocess;

import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.regex.Pattern;

@Component
public class SectionClassifier {

    public SectionClassification classify(String title, String content) {
        String normalized = normalizeTitle(title);
        if (normalized.isBlank()) {
            return unknown();
        }

        SectionClassification exact = classifyNormalized(normalized);
        if (exact != null) {
            return exact;
        }

        if (normalized.matches("(?i)fig(?:ure)?\\s*\\d+.*")) {
            return rule(SectionType.FIGURE, 0.9);
        }
        if (normalized.matches("(?i)table\\s*\\d+.*")) {
            return rule(SectionType.TABLE, 0.9);
        }
        return unknown();
    }

    private SectionClassification classifyNormalized(String title) {
        if (matches(title, "references?", "bibliography")) {
            return rule(SectionType.REFERENCE, 0.95);
        }
        if (matches(title, "acknowledg(?:e)?ments?")) {
            return rule(SectionType.ACKNOWLEDGEMENT, 0.95);
        }
        if (matches(title, "funding", "funding information", "financial support")) {
            return rule(SectionType.FUNDING, 0.95);
        }
        if (matches(title, "author contributions?", "authors?' contributions?",
                "credit authorship contribution statement")) {
            return rule(SectionType.AUTHOR_CONTRIBUTION, 0.95);
        }
        if (matches(title, "competing interests?", "conflicts? of interest",
                "declaration of interests?")) {
            return new SectionClassification(
                    SectionType.UNKNOWN, 0.6, "RULE",
                    "利益冲突声明不等同于资助信息，保守标记为 UNKNOWN"
            );
        }
        if (matches(title, "abstract")) {
            return rule(SectionType.ABSTRACT, 0.95);
        }
        if (matches(title, "introduction", "background")) {
            return rule(SectionType.INTRODUCTION, 0.95);
        }
        if (matches(title, "methods?", "materials? and methods?",
                "methodology", "proposed method", "approach")) {
            return rule(SectionType.METHOD, 0.95);
        }
        if (matches(title, "experiments?", "experimental setup", "experimental settings?")) {
            return rule(SectionType.EXPERIMENT, 0.9);
        }
        if (matches(title, "results?", "experimental results?")) {
            return rule(SectionType.RESULT, 0.9);
        }
        if (matches(title, "discussion", "discussions?")) {
            return rule(SectionType.DISCUSSION, 0.9);
        }
        if (matches(title, "conclusions?", "concluding remarks?",
                "conclusions? and future work")) {
            return rule(SectionType.CONCLUSION, 0.9);
        }
        if (matches(title, "title")) {
            return rule(SectionType.TITLE, 0.9);
        }
        return null;
    }

    private boolean matches(String title, String... expressions) {
        for (String expression : expressions) {
            if (Pattern.matches("(?i)^(?:\\d+(?:\\.\\d+)*[.)]?\\s*)?"
                    + expression + "\\s*$", title)) {
                return true;
            }
        }
        return false;
    }

    private String normalizeTitle(String title) {
        if (title == null) {
            return "";
        }
        return title.replaceAll("[\\p{Punct}&&[^.]]+", " ")
                .replaceAll("\\s+", " ")
                .trim()
                .toLowerCase(Locale.ROOT);
    }

    private SectionClassification rule(SectionType type, double confidence) {
        return new SectionClassification(type, confidence, "RULE", "标题规则匹配");
    }

    private SectionClassification unknown() {
        return new SectionClassification(
                SectionType.UNKNOWN, 0.3, "RULE", "未匹配到标准章节标题"
        );
    }
}
