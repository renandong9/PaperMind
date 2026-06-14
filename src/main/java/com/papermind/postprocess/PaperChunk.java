package com.papermind.postprocess;

public record PaperChunk(
        Long paperId,
        String sectionId,
        String sectionTitle,
        SectionType sectionType,
        int startPage,
        int endPage,
        String content,
        String contentClean,
        int tokenCount,
        int orderIndex,
        String sourceType
) {
}
