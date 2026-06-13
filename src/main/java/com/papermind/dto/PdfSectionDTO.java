package com.papermind.dto;

import lombok.Data;

@Data
public class PdfSectionDTO {

    private String title;

    private String sectionType;

    private Integer sectionOrder;

    private Integer level;

    private Integer startPage;

    private Integer endPage;

    private String content;
}
