package com.papermind.controller;

import com.papermind.common.result.Result;
import com.papermind.dto.PaperChatRequest;
import com.papermind.dto.PaperChatResponse;
import com.papermind.dto.PaperSearchResult;
import com.papermind.dto.PaperStatusResponse;
import com.papermind.service.PaperChatService;
import com.papermind.service.PaperSearchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Paper Chat", description = "Lightweight MySQL-based paper retrieval and Q&A")
@RestController
@RequestMapping("/api/papers/{paperId}")
public class PaperChatController {

    private final PaperChatService paperChatService;
    private final PaperSearchService paperSearchService;

    public PaperChatController(
            PaperChatService paperChatService,
            PaperSearchService paperSearchService
    ) {
        this.paperChatService = paperChatService;
        this.paperSearchService = paperSearchService;
    }

    @Operation(summary = "Ask a question about a parsed paper")
    @PostMapping("/chat")
    public Result<PaperChatResponse> chat(
            @Parameter(description = "Paper ID", required = true)
            @PathVariable Long paperId,
            @Valid @RequestBody PaperChatRequest request
    ) {
        return Result.success(paperChatService.chat(paperId, request));
    }

    @Operation(summary = "Tool: query paper content by keyword")
    @GetMapping("/tools/content")
    public Result<List<PaperSearchResult>> queryPaperContentByKeyword(
            @PathVariable Long paperId,
            @RequestParam String keyword,
            @RequestParam(required = false) Integer limit
    ) {
        return Result.success(
                paperSearchService.queryPaperContentByKeyword(paperId, keyword, limit)
        );
    }

    @Operation(summary = "Tool: check paper parse status")
    @GetMapping("/tools/parse-status")
    public Result<PaperStatusResponse> checkPaperParseStatus(
            @PathVariable Long paperId
    ) {
        return Result.success(paperSearchService.checkPaperParseStatus(paperId));
    }

    @Operation(summary = "Get paper parsing readiness status")
    @GetMapping("/status")
    public Result<PaperStatusResponse> getPaperStatus(
            @Parameter(description = "Paper ID", required = true)
            @PathVariable Long paperId
    ) {
        return Result.success(paperSearchService.checkPaperParseStatus(paperId));
    }

    @Operation(summary = "Tool: query a structured paper section")
    @GetMapping("/tools/sections")
    public Result<List<PaperSearchResult>> queryPaperSection(
            @PathVariable Long paperId,
            @RequestParam String sectionKeyword,
            @RequestParam(required = false) Integer limit
    ) {
        return Result.success(
                paperSearchService.queryPaperSection(paperId, sectionKeyword, limit)
        );
    }
}
