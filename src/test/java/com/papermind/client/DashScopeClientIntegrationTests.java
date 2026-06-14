package com.papermind.client;

import com.papermind.config.DashScopeConfig;
import com.papermind.config.DashScopeProperties;
import com.papermind.dto.DashScopeResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.web.client.RestTemplateBuilder;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(
        named = "DASHSCOPE_API_KEY",
        matches = ".+"
)
class DashScopeClientIntegrationTests {

    @Test
    void callsQwenPlusWithTheConfiguredEnvironmentKey() {
        DashScopeProperties properties = new DashScopeProperties();
        properties.setApiKey(System.getenv("DASHSCOPE_API_KEY"));
        properties.setMaxTokens(32);

        DashScopeClient client = new DashScopeClient(
                new DashScopeConfig().dashScopeRestTemplate(
                        new RestTemplateBuilder(),
                        properties
                ),
                properties
        );

        DashScopeResponse response = client.chat(
                "Only reply with OK. This request verifies API connectivity."
        );

        assertThat(response.model()).isNotBlank();
        assertThat(response.choices()).isNotEmpty();
        assertThat(response.choices().getFirst().message().content()).isNotBlank();
    }
}
