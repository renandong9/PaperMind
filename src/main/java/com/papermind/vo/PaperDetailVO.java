package com.papermind.vo;

import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Value
@Builder
public class PaperDetailVO {

    Long id;

    String fileName;

    String originalFileName;

    String fileMd5;

    String fileUrl;

    String title;

    String abstractText;

    String authors;

    String keywords;

    Integer pageCount;

    String parserType;

    Boolean isScanned;

    Long textLength;

    BigDecimal textDensity;

    String parseMessage;

    String parseStatus;

    LocalDateTime createdAt;

    LocalDateTime updatedAt;
}
