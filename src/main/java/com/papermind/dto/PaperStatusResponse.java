package com.papermind.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

@Value
@Builder
@Schema(description = "Paper parsing readiness status")
public class PaperStatusResponse {

    Long paperId;

    String title;

    String status;

    Integer pageCount;

    Long sectionCount;

    Long figureCount;

    String message;
}
