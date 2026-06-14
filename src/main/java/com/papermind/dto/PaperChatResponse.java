package com.papermind.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

@Value
@Builder
@Schema(description = "Paper question response")
public class PaperChatResponse {

    Long paperId;

    Long sessionId;

    String question;

    String answer;

    List<PaperSearchResult> references;
}
