package com.papermind.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class PaperDTO {

    private Long id;

    private String fileName;

    private String originalFileName;

    private String fileMd5;

    private String fileUrl;

    private String title;

    private String abstractText;

    private String authors;

    private String keywords;

    private Integer pageCount;

    private String parserType;

    private Boolean isScanned;

    private Long textLength;

    private BigDecimal textDensity;

    private String parseMessage;

    private String parseStatus;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
