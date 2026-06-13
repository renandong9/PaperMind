package com.papermind.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class PaperPageDTO {

    private Long id;

    private Long paperId;

    private Integer pageNumber;

    private String text;

    private LocalDateTime createdAt;
}
