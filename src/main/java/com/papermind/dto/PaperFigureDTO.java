package com.papermind.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class PaperFigureDTO {

    private Long id;

    private Long paperId;

    private Integer pageNumber;

    private String figureNumber;

    private String title;

    private String caption;

    private String objectName;

    private String imageUrl;

    private String imageFormat;

    private Integer width;

    private Integer height;

    private Integer figureOrder;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
