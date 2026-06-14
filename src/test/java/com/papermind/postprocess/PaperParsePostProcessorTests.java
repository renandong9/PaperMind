package com.papermind.postprocess;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.papermind.dto.PdfPageDTO;
import com.papermind.dto.PdfParseResponse;
import com.papermind.dto.PdfSectionDTO;
import com.papermind.service.AiChatService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class PaperParsePostProcessorTests {

    @Test
    void addsAbstractSectionWhenParserOnlyReturnsBodySections() {
        PdfPageDTO page = new PdfPageDTO();
        page.setPageNumber(1);
        page.setText("Readable page content ".repeat(20));

        PdfSectionDTO results = new PdfSectionDTO();
        results.setTitle("Results");
        results.setSectionType("RESULTS");
        results.setSectionOrder(1);
        results.setLevel(1);
        results.setStartPage(2);
        results.setEndPage(2);
        results.setContent("Experimental result content ".repeat(20));

        PdfParseResponse response = new PdfParseResponse();
        response.setPageCount(2);
        response.setPages(List.of(page));
        response.setSections(List.of(results));
        response.setAbstractText(
                "We demonstrate a new hybrid quantum interface and coherent atomic control. "
                        .repeat(5)
        );

        PaperParsePostProcessor processor = new PaperParsePostProcessor(
                new PaperTextCleaner(),
                new SectionClassifier(),
                new LlmSectionClassifier(mock(AiChatService.class), new ObjectMapper()),
                new PaperChunkBuilder(),
                new PaperChunkDeduplicator()
        );

        PaperParsePostProcessResult processed = processor.process(1L, response);

        assertThat(processed.sections().getFirst().sectionType())
                .isEqualTo(SectionType.ABSTRACT);
        assertThat(processed.sections().getFirst().title()).isEqualTo("Abstract");
        assertThat(processed.chunks())
                .anyMatch(chunk -> chunk.sectionType() == SectionType.ABSTRACT);
    }
}
