package com.papermind.service.impl;

import com.papermind.config.PaperChatProperties;
import com.papermind.dto.PaperSearchResult;
import com.papermind.dto.PaperStatusResponse;
import com.papermind.entity.Paper;
import com.papermind.entity.PaperPage;
import com.papermind.entity.PaperSection;
import com.papermind.mapper.PaperFigureMapper;
import com.papermind.mapper.PaperMapper;
import com.papermind.mapper.PaperPageMapper;
import com.papermind.mapper.PaperSectionMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PaperSearchServiceImplTests {

    private PaperMapper paperMapper;
    private PaperPageMapper paperPageMapper;
    private PaperSectionMapper paperSectionMapper;
    private PaperFigureMapper paperFigureMapper;
    private PaperSearchServiceImpl service;

    @BeforeEach
    void setUp() {
        paperMapper = mock(PaperMapper.class);
        paperPageMapper = mock(PaperPageMapper.class);
        paperSectionMapper = mock(PaperSectionMapper.class);
        paperFigureMapper = mock(PaperFigureMapper.class);

        PaperChatProperties properties = new PaperChatProperties();
        properties.getSearch().setSnippetLength(80);
        service = new PaperSearchServiceImpl(
                paperMapper,
                paperPageMapper,
                paperSectionMapper,
                paperFigureMapper,
                properties
        );
    }

    @Test
    void searchesSectionsFirstAndFillsFromPages() {
        Paper paper = parsedPaper();
        when(paperMapper.selectById(1L)).thenReturn(paper);
        when(paperPageMapper.countNonEmptyPages(1L)).thenReturn(5L);

        PaperSection section = new PaperSection();
        section.setTitle("Method");
        section.setStartPage(3);
        section.setEndPage(4);
        section.setContent("Before ".repeat(20) + "Transformer" + " after".repeat(20));
        when(paperSectionMapper.searchByKeyword(1L, "Transformer", 10))
                .thenReturn(List.of(section));

        PaperPage page = new PaperPage();
        page.setPageNumber(5);
        page.setText("The Transformer experiment improves accuracy.");
        when(paperPageMapper.searchByKeyword(1L, "Transformer", 9))
                .thenReturn(List.of(page));

        List<PaperSearchResult> results = service.queryPaperContentByKeyword(
                1L,
                "Transformer",
                null
        );

        assertThat(results).hasSize(2);
        assertThat(results.getFirst().getSourceType()).isEqualTo("section");
        assertThat(results.getFirst().getContentSnippet()).contains("Transformer");
        assertThat(results.getFirst().getContentSnippet().length()).isLessThanOrEqualTo(86);
        assertThat(results.get(1).getSourceType()).isEqualTo("page");
        assertThat(results.get(1).getPageNumber()).isEqualTo(5);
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
