package com.papermind.service;

import com.papermind.dto.PaperSearchResult;
import com.papermind.dto.PaperStatusResponse;

import java.util.List;

public interface PaperSearchService {

    List<PaperSearchResult> searchPaperContent(Long paperId, String question);

    List<PaperSearchResult> queryPaperContentByKeyword(
            Long paperId,
            String keyword,
            Integer limit
    );

    PaperStatusResponse checkPaperParseStatus(Long paperId);

    List<PaperSearchResult> queryPaperSection(
            Long paperId,
            String sectionKeyword,
            Integer limit
    );
}
