package com.papermind.service.impl;

import com.papermind.config.PaperChatProperties;
import com.papermind.dto.PaperSearchResult;
import com.papermind.dto.PaperStatusResponse;
import com.papermind.entity.Paper;
import com.papermind.entity.PaperChunkEntity;
import com.papermind.entity.PaperPage;
import com.papermind.entity.PaperSection;
import com.papermind.mapper.PaperFigureMapper;
import com.papermind.mapper.PaperChunkMapper;
import com.papermind.mapper.PaperMapper;
import com.papermind.mapper.PaperPageMapper;
import com.papermind.mapper.PaperSectionMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PaperSearchServiceImplTests {

    private PaperMapper paperMapper;
    private PaperPageMapper paperPageMapper;
    private PaperSectionMapper paperSectionMapper;
    private PaperChunkMapper paperChunkMapper;
    private PaperFigureMapper paperFigureMapper;
    private PaperSearchServiceImpl service;

    @BeforeEach
    void setUp() {
        paperMapper = mock(PaperMapper.class);
        paperPageMapper = mock(PaperPageMapper.class);
        paperSectionMapper = mock(PaperSectionMapper.class);
        paperChunkMapper = mock(PaperChunkMapper.class);
        paperFigureMapper = mock(PaperFigureMapper.class);

        PaperChatProperties properties = new PaperChatProperties();
        properties.getSearch().setSnippetLength(80);
        service = new PaperSearchServiceImpl(
                paperMapper,
                paperPageMapper,
                paperSectionMapper,
                paperChunkMapper,
                paperFigureMapper,
                properties
        );
    }

    @Test
    void searchesPostProcessedChunksWithoutFallingBackToPages() {
        Paper paper = parsedPaper();
        when(paperMapper.selectById(1L)).thenReturn(paper);
        when(paperPageMapper.countNonEmptyPages(1L)).thenReturn(5L);

        PaperChunkEntity chunk = new PaperChunkEntity();
        chunk.setSectionTitle("Method");
        chunk.setSectionType("METHOD");
        chunk.setStartPage(3);
        chunk.setEndPage(4);
        chunk.setContentClean("Before ".repeat(20) + "Transformer" + " after".repeat(20));
        when(paperChunkMapper.searchByKeyword(
                1L, "Transformer", false, List.of(), 10
        )).thenReturn(List.of(chunk));

        List<PaperSearchResult> results = service.queryPaperContentByKeyword(
                1L,
                "Transformer",
                null
        );

        assertThat(results).hasSize(1);
        assertThat(results.getFirst().getSourceType()).isEqualTo("chunk");
        assertThat(results.getFirst().getSectionType()).isEqualTo("METHOD");
        assertThat(results.getFirst().getContentSnippet()).contains("Transformer");
        assertThat(results.getFirst().getContentSnippet().length()).isLessThanOrEqualTo(86);
    }

    @Test
    void returnsParseStatusAndCountsWithoutAddingDatabaseFields() {
        Paper paper = parsedPaper();
        when(paperMapper.selectById(1L)).thenReturn(paper);
        when(paperPageMapper.countNonEmptyPages(1L)).thenReturn(5L);
        when(paperSectionMapper.selectCount(any())).thenReturn(4L);
        when(paperFigureMapper.selectCount(any())).thenReturn(2L);

        PaperStatusResponse result = service.checkPaperParseStatus(1L);

        assertThat(result.getPaperId()).isEqualTo(1L);
        assertThat(result.getStatus()).isEqualTo("PARSED");
        assertThat(result.getSectionCount()).isEqualTo(4);
        assertThat(result.getFigureCount()).isEqualTo(2);
        assertThat(result.getMessage()).isEqualTo("论文解析完成，可以开始提问");
    }

    @Test
    void boostsMethodSectionsForMethodQuestions() {
        when(paperMapper.selectById(1L)).thenReturn(parsedPaper());
        when(paperPageMapper.countNonEmptyPages(1L)).thenReturn(5L);
        when(paperChunkMapper.searchByKeyword(
                1L,
                "method",
                false,
                List.of("METHOD", "EXPERIMENT", "RESULT"),
                10
        )).thenReturn(List.of());

        service.queryPaperContentByKeyword(1L, "method", null);

        verify(paperChunkMapper).searchByKeyword(
                1L,
                "method",
                false,
                List.of("METHOD", "EXPERIMENT", "RESULT"),
                10
        );
    }

    @Test
    void includesReferencesOnlyForReferenceQuestions() {
        when(paperMapper.selectById(1L)).thenReturn(parsedPaper());
        when(paperPageMapper.countNonEmptyPages(1L)).thenReturn(5L);
        when(paperChunkMapper.searchByKeyword(
                1L, "references", true, List.of("REFERENCE"), 10
        )).thenReturn(List.of());

        service.queryPaperContentByKeyword(1L, "references", null);

        verify(paperChunkMapper).searchByKeyword(
                1L, "references", true, List.of("REFERENCE"), 10
        );
    }

    @Test
    void fallsBackToIntentRelevantSectionsWhenKeywordsDoNotMatch() {
        when(paperMapper.selectById(1L)).thenReturn(parsedPaper());
        when(paperPageMapper.countNonEmptyPages(1L)).thenReturn(5L);
        when(paperChunkMapper.searchByKeyword(
                1L,
                "innovation",
                false,
                List.of(
                        "ABSTRACT", "INTRODUCTION", "CONCLUSION",
                        "DISCUSSION", "RESULT", "EXPERIMENT"
                ),
                10
        )).thenReturn(List.of());

        PaperChunkEntity discussion = new PaperChunkEntity();
        discussion.setId(10L);
        discussion.setSectionTitle("Discussion");
        discussion.setSectionType("DISCUSSION");
        discussion.setStartPage(5);
        discussion.setEndPage(5);
        discussion.setContentClean(
                "In summary, the work demonstrates coherent control and outlines future improvements."
        );
        when(paperChunkMapper.searchBySectionTypes(
                1L,
                List.of(
                        "ABSTRACT", "INTRODUCTION", "CONCLUSION",
                        "DISCUSSION", "RESULT", "EXPERIMENT"
                ),
                10
        )).thenReturn(List.of(discussion));

        List<PaperSearchResult> results = service.queryPaperContentByKeyword(
                1L, "innovation", null
        );

        assertThat(results).singleElement()
                .satisfies(result -> {
                    assertThat(result.getSectionType()).isEqualTo("DISCUSSION");
                    assertThat(result.getContentSnippet()).contains("demonstrates coherent control");
                });
    }

    @Test
    void centersContributionFallbackSnippetOnSummaryCue() {
        when(paperMapper.selectById(1L)).thenReturn(parsedPaper());
        when(paperPageMapper.countNonEmptyPages(1L)).thenReturn(5L);
        List<String> types = List.of(
                "ABSTRACT", "INTRODUCTION", "CONCLUSION",
                "DISCUSSION", "RESULT", "EXPERIMENT"
        );
        when(paperChunkMapper.searchByKeyword(
                1L, "innovation", false, types, 10
        )).thenReturn(List.of());

        PaperChunkEntity summary = new PaperChunkEntity();
        summary.setId(11L);
        summary.setSectionTitle("Discussion");
        summary.setSectionType("DISCUSSION");
        summary.setStartPage(5);
        summary.setEndPage(5);
        summary.setContentClean(
                "Earlier limitations and implementation details. ".repeat(30)
                        + "In summary, we demonstrate coherent atomic control through the cavity."
        );
        when(paperChunkMapper.searchBySectionTypes(1L, types, 10))
                .thenReturn(List.of(summary));

        List<PaperSearchResult> results =
                service.queryPaperContentByKeyword(1L, "innovation", null);

        assertThat(results.getFirst().getContentSnippet())
                .contains("In summary")
                .contains("we demonstrate");
    }

    @Test
    void reportsHistoricalParsedRecordsWithoutTextAsInvalidForChat() {
        Paper paper = parsedPaper();
        when(paperMapper.selectById(1L)).thenReturn(paper);
        when(paperPageMapper.countNonEmptyPages(1L)).thenReturn(0L);
        when(paperSectionMapper.selectCount(any())).thenReturn(0L);
        when(paperFigureMapper.selectCount(any())).thenReturn(0L);

        PaperStatusResponse result = service.checkPaperParseStatus(1L);

        assertThat(result.getStatus()).isEqualTo("PARSED");
        assertThat(result.getMessage()).contains("没有可读取的正文").contains("重新上传");
    }

    private Paper parsedPaper() {
        Paper paper = new Paper();
        paper.setId(1L);
        paper.setTitle("Example Paper");
        paper.setParseStatus("PARSED");
        paper.setPageCount(9);
        return paper;
    }
}
