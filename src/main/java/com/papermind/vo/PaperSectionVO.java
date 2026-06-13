package com.papermind.vo;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

@Value
@Builder
public class PaperSectionVO {

    Long id;

    Long paperId;

    Long parentSectionId;

    String sectionType;

    String title;

    Integer sectionOrder;

    Integer level;

    Integer startPage;

    Integer endPage;

    String content;

    LocalDateTime createdAt;

    LocalDateTime updatedAt;
}
