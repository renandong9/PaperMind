package com.papermind.service.impl;

import com.papermind.config.PaperChatProperties;
import com.papermind.dto.PaperChatRequest;
import com.papermind.dto.PaperChatResponse;
import com.papermind.dto.PaperSearchResult;
import com.papermind.dto.PaperStatusResponse;
import com.papermind.service.PaperSearchService;
import com.papermind.service.AiChatService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaperChatServiceImplTests {

    private PaperSearchService searchService;
    private AiChatService aiChatService;
    private PaperChatServiceImpl service;

    @BeforeEach
    void setUp() {
        searchService = mock(PaperSearchService.class);
        aiChatService = mock(AiChatService.class);
        service = new PaperChatServiceImpl(
                searchService,
                aiChatService,
                new PaperChatProperties()
        );
    }

    @Test
    void answersStatusQuestionsWithoutCallingTheModel() {
        when(searchService.checkPaperParseStatus(1L)).thenReturn(
                PaperStatusResponse.builder()
                        .paperId(1L)
                        .status("PARSED")
                        .pageCount(9)
                        .sectionCount(4L)
                        .figureCount(0L)
                        .message("论文解析完成，可以开始提问")
                        .build()
        );

        PaperChatResponse response = service.chat(
                1L,
                new PaperChatRequest("这篇论文解析完成了吗？", 7L)
        );

        assertThat(response.getAnswer()).contains("PARSED").contains("章节数：4");
        verify(aiChatService, never()).generateAnswer(contains("[Role]"));
    }

    @Test
    void returnsExplicitMessageWhenNoContentIsFound() {
        when(searchService.searchPaperContent(1L, "Transformer"))
                .thenReturn(List.of());

        PaperChatResponse response = service.chat(
                1L,
                new PaperChatRequest("Transformer", 8L)
        );

        assertThat(response.getAnswer()).contains("没有检索到足够相关的信息");
        assertThat(response.getReferences()).isEmpty();
        verify(aiChatService, never()).generateAnswer(contains("[Role]"));
    }

    @Test
    void buildsGroundedPromptFromRetrievedSections() {
        PaperSearchResult source = PaperSearchResult.builder()
                .sourceType("section")
                .sectionTitle("Method")
                .startPage(3)
                .endPage(4)
                .contentSnippet("The proposed method uses a compact optical architecture.")
                .build();
        when(searchService.searchPaperContent(1L, "请说明论文的方法"))
                .thenReturn(List.of(source));
        when(aiChatService.generateAnswer(contains("只能基于给定的论文片段回答")))
                .thenReturn("该方法来自 Method 章节第3-4页。");

        PaperChatResponse response = service.chat(
                1L,
                new PaperChatRequest("请说明论文的方法", 9L)
        );

        assertThat(response.getAnswer()).contains("Method");
        assertThat(response.getReferences()).containsExactly(source);
        verify(aiChatService).generateAnswer(contains("The proposed method"));
    }
}
