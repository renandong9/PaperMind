package com.papermind.vo;

import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;

@Value
@Builder
public class PaperUploadVO {

    Long id;

    String originalFileName;

    String fileUrl;

    Integer pageCount;

    String parserType;

    Boolean isScanned;

    Long textLength;

    BigDecimal textDensity;

    String parseMessage;

    String parseStatus;
}
