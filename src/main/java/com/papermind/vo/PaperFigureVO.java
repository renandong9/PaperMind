package com.papermind.vo;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

@Value
@Builder
public class PaperFigureVO {

    Long id;

    Long paperId;

    Integer pageNumber;

    String figureNumber;

    String title;

    String caption;

    String objectName;

    String imageUrl;

    String imageFormat;

    Integer width;

    Integer height;

    Integer figureOrder;

    LocalDateTime createdAt;

    LocalDateTime updatedAt;
}
