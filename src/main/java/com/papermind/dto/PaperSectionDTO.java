package com.papermind.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class PaperSectionDTO {

    private Long id;

    private Long paperId;

    private Long parentSectionId;

    private String sectionType;

    private String title;

    private Integer sectionOrder;

    private Integer level;

    private Integer startPage;

    private Integer endPage;

    private String content;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
