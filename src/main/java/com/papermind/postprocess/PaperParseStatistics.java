package com.papermind.postprocess;

import java.util.Map;

public record PaperParseStatistics(
        int rawBlockCount,
        int cleanedBlockCount,
        int ruleClassificationCount,
        int llmClassificationCount,
        int unknownCount,
        int sectionCount,
        int chunkCount,
        int deduplicatedCount,
        int shortTextFilteredCount,
        Map<SectionType, Long> sectionTypeCounts
) {
}
