package com.papermind.vo;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

@Value
@Builder
public class PaperPageVO {

    Long id;

    Long paperId;

    Integer pageNumber;

    String text;

    LocalDateTime createdAt;
}
