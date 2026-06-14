package com.papermind.postprocess;

import com.papermind.dto.PdfPageDTO;

import java.util.List;

public record PaperParsePostProcessResult(
        List<PdfPageDTO> pages,
        List<ProcessedSection> sections,
        List<PaperChunk> chunks,
        PaperParseStatistics statistics
) {
}
