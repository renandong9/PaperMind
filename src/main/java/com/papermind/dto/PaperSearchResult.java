package com.papermind.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

@Value
@Builder
@Schema(description = "A paper content snippet returned by a search tool")
public class PaperSearchResult {

    String sourceType;

    String sectionTitle;

    String sectionType;

    Integer pageNumber;

    Integer startPage;

    Integer endPage;

    String contentSnippet;
}
