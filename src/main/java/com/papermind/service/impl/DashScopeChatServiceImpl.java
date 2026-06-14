package com.papermind.service.impl;

import com.papermind.client.DashScopeClient;
import com.papermind.common.exception.BusinessException;
import com.papermind.dto.DashScopeResponse;
import com.papermind.service.AiChatService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class DashScopeChatServiceImpl implements AiChatService {

    private final DashScopeClient dashScopeClient;

    public DashScopeChatServiceImpl(DashScopeClient dashScopeClient) {
        this.dashScopeClient = dashScopeClient;
    }

    @Override
    public String generateAnswer(String prompt) {
        DashScopeResponse response = dashScopeClient.chat(prompt);
        if (response.choices() == null || response.choices().isEmpty()
                || response.choices().getFirst().message() == null
                || response.choices().getFirst().message().content() == null
                || response.choices().getFirst().message().content().isBlank()) {
            throw new BusinessException(
                    HttpStatus.BAD_GATEWAY.value(),
                    "DashScope model returned an empty answer"
            );
        }
        return response.choices().getFirst().message().content().trim();
    }
}
