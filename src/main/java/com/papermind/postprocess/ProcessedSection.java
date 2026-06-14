package com.papermind.postprocess;

public record ProcessedSection(
        String sourceId,
        String title,
        SectionType sectionType,
        double confidence,
        String classifiedBy,
        int orderIndex,
        int level,
        int startPage,
        int endPage,
        String content,
        String contentClean
) {
}
