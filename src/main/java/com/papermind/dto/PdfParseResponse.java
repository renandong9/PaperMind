package com.papermind.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
public class PdfParseResponse {

    private String fileName;

    private Integer pageCount;

    private String title;

    private String abstractText;

    private List<PdfSectionDTO> sections;

    private String referencesText;

    private List<PdfPageDTO> pages;

    private List<PdfFigureDTO> figures;

    private String parserType;

    private Boolean isScanned;

    private Long textLength;

    private BigDecimal textDensity;

    private String parseMessage;
}
