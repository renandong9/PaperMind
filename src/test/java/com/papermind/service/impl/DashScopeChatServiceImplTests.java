package com.papermind.service.impl;

import com.papermind.client.DashScopeClient;
import com.papermind.common.exception.BusinessException;
import com.papermind.dto.DashScopeResponse;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DashScopeChatServiceImplTests {

    @Test
    void returnsTheFirstModelAnswer() {
        DashScopeClient client = mock(DashScopeClient.class);
        when(client.chat("prompt")).thenReturn(new DashScopeResponse(
                "id",
                "qwen-plus",
                List.of(new DashScopeResponse.Choice(
                        0,
                        new DashScopeResponse.Message("assistant", "answer"),
                        "stop"
                )),
                null
        ));

        DashScopeChatServiceImpl service = new DashScopeChatServiceImpl(client);

        assertThat(service.generateAnswer("prompt")).isEqualTo("answer");
    }

    @Test
    void rejectsAnEmptyModelAnswer() {
        DashScopeClient client = mock(DashScopeClient.class);
        when(client.chat("prompt")).thenReturn(new DashScopeResponse(
                "id",
                "qwen-plus",
                List.of(),
                null
        ));

        DashScopeChatServiceImpl service = new DashScopeChatServiceImpl(client);

        assertThatThrownBy(() -> service.generateAnswer("prompt"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("DashScope model returned an empty answer");
    }
}
