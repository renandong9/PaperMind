package com.papermind.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "paper-chat")
public class PaperChatProperties {

    private final Search search = new Search();

    @Data
    public static class Search {

        private int defaultLimit = 10;
        private int maxLimit = 20;
        private int minSectionResults = 3;
        private int snippetLength = 800;
        private int sectionSummaryLength = 1200;
        private int maxContextLength = 8000;
    }
}
