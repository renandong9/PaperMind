package com.papermind.vo;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

@Value
@Builder
public class PaperReferenceVO {

    Long id;

    Long paperId;

    Integer referenceNumber;

    String rawText;

    String title;

    String authors;

    Integer publicationYear;

    String venue;

    String doi;

    String url;

    LocalDateTime createdAt;

    LocalDateTime updatedAt;
}
