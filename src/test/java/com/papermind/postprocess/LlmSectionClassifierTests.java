package com.papermind.postprocess;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.papermind.service.AiChatService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LlmSectionClassifierTests {

    @Test
    void enhancesOnlyLowConfidenceClassification() {
        AiChatService ai = mock(AiChatService.class);
        when(ai.generateAnswer(contains("sectionTitle: Analysis details")))
                .thenReturn("""
                        {"sectionType":"DISCUSSION","confidence":0.82,
                        "reason":"内容在解释实验发现"}
                        """);
        LlmSectionClassifier classifier = new LlmSectionClassifier(ai, new ObjectMapper());
        SectionClassification fallback = new SectionClassification(
                SectionType.UNKNOWN, 0.3, "RULE", "unknown"
        );

        SectionClassification result = classifier.enhance(
                "Analysis details", "Long paper body ".repeat(40), 4, 5, fallback
        );

        assertThat(result.sectionType()).isEqualTo(SectionType.DISCUSSION);
        assertThat(result.classifiedBy()).isEqualTo("LLM");
        verify(ai).generateAnswer(contains("content:"));
    }

    @Test
    void keepsRuleResultWhenLlmFails() {
        AiChatService ai = mock(AiChatService.class);
        when(ai.generateAnswer(contains("sectionTitle: Custom")))
                .thenThrow(new RuntimeException("unavailable"));
        LlmSectionClassifier classifier = new LlmSectionClassifier(ai, new ObjectMapper());
        SectionClassification fallback = new SectionClassification(
                SectionType.UNKNOWN, 0.3, "RULE", "unknown"
        );

        assertThat(classifier.enhance(
                "Custom", "Long paper body ".repeat(40), 1, 1, fallback
        )).isSameAs(fallback);
    }
}
