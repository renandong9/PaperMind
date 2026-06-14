package com.papermind.service;

import com.papermind.dto.PaperChatRequest;
import com.papermind.dto.PaperChatResponse;

public interface PaperChatService {

    PaperChatResponse chat(Long paperId, PaperChatRequest request);
}
