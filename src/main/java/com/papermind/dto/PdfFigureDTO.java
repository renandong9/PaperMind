package com.papermind.dto;

import lombok.Data;

@Data
public class PdfFigureDTO {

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
}
