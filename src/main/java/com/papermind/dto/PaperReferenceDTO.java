package com.papermind.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class PaperReferenceDTO {

    private Long id;

    private Long paperId;

    private Integer referenceNumber;

    private String rawText;

    private String title;

    private String authors;

    private Integer publicationYear;

    private String venue;

    private String doi;

    private String url;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
