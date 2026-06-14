package com.papermind.postprocess;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.papermind.service.AiChatService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Locale;

@Slf4j
@Component
public class LlmSectionClassifier {

    private static final int CONTENT_LIMIT = 1500;

    private final AiChatService aiChatService;
    private final ObjectMapper objectMapper;

    public LlmSectionClassifier(AiChatService aiChatService, ObjectMapper objectMapper) {
        this.aiChatService = aiChatService;
        this.objectMapper = objectMapper;
    }

    public SectionClassification enhance(
            String sectionTitle,
            String content,
            Integer startPage,
            Integer endPage,
            SectionClassification fallback
    ) {
        if (!shouldClassify(sectionTitle, content, fallback)) {
            return fallback;
        }
        try {
            String prompt = buildPrompt(sectionTitle, content, startPage, endPage);
            JsonNode json = objectMapper.readTree(stripCodeFence(aiChatService.generateAnswer(prompt)));
            SectionType type = SectionType.valueOf(
                    json.path("sectionType").asText().trim().toUpperCase(Locale.ROOT)
            );
            double confidence = json.path("confidence").asDouble(-1);
            if (confidence < 0 || confidence > 1) {
                throw new IllegalArgumentException("Invalid confidence");
            }
            return new SectionClassification(
                    type,
                    confidence,
                    "LLM",
                    json.path("reason").asText("")
            );
        } catch (Exception exception) {
            log.warn("LLM section classification failed; keeping rule result: {}",
                    exception.getMessage());
            return fallback;
        }
    }

    boolean shouldClassify(
            String sectionTitle,
            String content,
            SectionClassification classification
    ) {
        int contentLength = content == null ? 0 : content.trim().length();
        boolean titleMissing = sectionTitle == null || sectionTitle.isBlank();
        boolean bodyLike = contentLength >= 300;
        return classification.sectionType() == SectionType.UNKNOWN
                || classification.confidence() < 0.7
                || (titleMissing && bodyLike);
    }

    private String buildPrompt(
            String title,
            String content,
            Integer startPage,
            Integer endPage
    ) {
        String excerpt = content == null ? "" : content.substring(
                0, Math.min(CONTENT_LIMIT, content.length())
        );
        return """
                你是论文章节分类器。只能从以下类型中选择：
                TITLE, ABSTRACT, INTRODUCTION, METHOD, EXPERIMENT, RESULT, DISCUSSION,
                CONCLUSION, REFERENCE, ACKNOWLEDGEMENT, FUNDING, AUTHOR_CONTRIBUTION,
                FIGURE, TABLE, UNKNOWN。
                只返回 JSON，不要 Markdown 或额外文字：
                {"sectionType":"...","confidence":0.0,"reason":"一句话说明原因"}

                sectionTitle: %s
                content: %s
                startPage: %s
                endPage: %s
                """.formatted(
                title == null ? "" : title,
                excerpt,
                startPage,
                endPage
        );
    }

    private String stripCodeFence(String value) {
        String trimmed = value.trim();
        if (trimmed.startsWith("```")) {
            trimmed = trimmed.replaceFirst("^```(?:json)?\\s*", "")
                    .replaceFirst("\\s*```$", "");
        }
        return trimmed.trim();
    }
}
