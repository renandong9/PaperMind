package com.papermind.controller;

import com.papermind.common.result.Result;
import com.papermind.service.PaperService;
import com.papermind.vo.PaperDetailVO;
import com.papermind.vo.PaperPageVO;
import com.papermind.vo.PaperReferenceVO;
import com.papermind.vo.PaperSectionVO;
import com.papermind.vo.PaperUploadVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Tag(name = "Paper Parsing", description = "PDF upload, parsing and result queries")
@RestController
@RequestMapping("/api/papers")
public class PaperController {

    private final PaperService paperService;

    public PaperController(PaperService paperService) {
        this.paperService = paperService;
    }

    @Operation(summary = "Upload and parse a PDF")
    @PostMapping(
            value = "/upload-parse",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public Result<PaperUploadVO> uploadAndParse(
            @Parameter(description = "PDF file", required = true)
            @RequestPart("file") MultipartFile file
    ) {
        return Result.success(paperService.uploadAndParse(file));
    }

    @Operation(summary = "Get paper details")
    @GetMapping("/{paperId}")
    public Result<PaperDetailVO> getPaperDetail(
            @Parameter(description = "Paper ID", required = true)
            @PathVariable Long paperId
    ) {
        return Result.success(paperService.getPaperDetail(paperId));
    }

    @Operation(summary = "List parsed pages")
    @GetMapping("/{paperId}/pages")
    public Result<List<PaperPageVO>> listPaperPages(
            @Parameter(description = "Paper ID", required = true)
            @PathVariable Long paperId
    ) {
        return Result.success(paperService.listPaperPages(paperId));
    }

    @Operation(summary = "List parsed sections")
    @GetMapping("/{paperId}/sections")
    public Result<List<PaperSectionVO>> listPaperSections(
            @Parameter(description = "Paper ID", required = true)
            @PathVariable Long paperId
    ) {
        return Result.success(paperService.listPaperSections(paperId));
    }

    @Operation(summary = "List parsed references")
    @GetMapping("/{paperId}/references")
    public Result<List<PaperReferenceVO>> listPaperReferences(
            @Parameter(description = "Paper ID", required = true)
            @PathVariable Long paperId
    ) {
        return Result.success(paperService.listPaperReferences(paperId));
    }
}
