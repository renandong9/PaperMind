package com.papermind.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Paper question request")
public record PaperChatRequest(
        @Schema(description = "Question about the paper", example = "这篇论文的创新点是什么？")
        @NotBlank(message = "question must not be blank")
        @Size(max = 2000, message = "question must not exceed 2000 characters")
        String question,

        @Schema(description = "Client-side session identifier", example = "1")
        Long sessionId
) {
}
