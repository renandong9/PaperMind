package com.papermind.postprocess;

public record SectionClassification(
        SectionType sectionType,
        double confidence,
        String classifiedBy,
        String reason
) {
}
