package com.papermind.postprocess;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PaperChunkProcessingTests {

    @Test
    void buildsSentenceAwareChunksAndRemovesDuplicates() {
        String content = "This is a complete sentence about the method. ".repeat(80);
        ProcessedSection section = new ProcessedSection(
                "section-1", "Method", SectionType.METHOD, 0.95, "RULE",
                1, 1, 2, 3, content, content
        );
        PaperChunkBuilder builder = new PaperChunkBuilder();
        List<PaperChunk> chunks = builder.build(1L, List.of(section));

        assertThat(chunks).hasSizeGreaterThan(1);
        assertThat(chunks).allSatisfy(chunk -> {
            assertThat(chunk.contentClean().length())
                    .isLessThanOrEqualTo(PaperChunkBuilder.MAX_CHUNK_LENGTH);
            assertThat(chunk.sectionTitle()).isEqualTo("Method");
            assertThat(chunk.tokenCount()).isPositive();
        });

        PaperChunkDeduplicator deduplicator = new PaperChunkDeduplicator();
        PaperChunk duplicate = chunks.getFirst();
        PaperChunkDeduplicator.DeduplicationResult result =
                deduplicator.deduplicate(List.of(duplicate, duplicate));

        assertThat(result.chunks()).hasSize(1);
        assertThat(result.removedCount()).isEqualTo(1);
    }
}
