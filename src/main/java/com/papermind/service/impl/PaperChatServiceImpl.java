package com.papermind.service.impl;

import com.papermind.config.PaperChatProperties;
import com.papermind.dto.PaperChatRequest;
import com.papermind.dto.PaperChatResponse;
import com.papermind.dto.PaperSearchResult;
import com.papermind.dto.PaperStatusResponse;
import com.papermind.service.AiChatService;
import com.papermind.service.PaperChatService;
import com.papermind.service.PaperSearchService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.regex.Pattern;

@Service
public class PaperChatServiceImpl implements PaperChatService {

    private static final Pattern STATUS_QUESTION_PATTERN = Pattern.compile(
            "解析.*(完成|成功|失败|状态)|能不能.*(提问|问答)|parse.*status|parsed|ready",
            Pattern.CASE_INSENSITIVE
    );

    private final PaperSearchService paperSearchService;
    private final AiChatService aiChatService;
    private final PaperChatProperties properties;

    public PaperChatServiceImpl(
            PaperSearchService paperSearchService,
            AiChatService aiChatService,
            PaperChatProperties properties
    ) {
        this.paperSearchService = paperSearchService;
        this.aiChatService = aiChatService;
        this.properties = properties;
    }

    @Override
    public PaperChatResponse chat(Long paperId, PaperChatRequest request) {
        String question = request.question().trim();
        if (isStatusQuestion(question)) {
            PaperStatusResponse status = paperSearchService.checkPaperParseStatus(paperId);
            return PaperChatResponse.builder()
                    .paperId(paperId)
                    .sessionId(request.sessionId())
                    .question(question)
                    .answer(formatStatusAnswer(status))
                    .references(List.of())
                    .build();
        }

        List<PaperSearchResult> sources = paperSearchService.searchPaperContent(paperId, question);
        if (sources.isEmpty()) {
            return PaperChatResponse.builder()
                    .paperId(paperId)
                    .sessionId(request.sessionId())
                    .question(question)
                    .answer("当前论文内容中没有检索到足够相关的信息，建议换一种问法或检查论文是否解析完整。")
                    .references(List.of())
                    .build();
        }
        return answerFromSources(
                paperId,
                request,
                question,
                sources
        );
    }

    private PaperChatResponse answerFromSources(
            Long paperId,
            PaperChatRequest request,
            String question,
            List<PaperSearchResult> sources
    ) {
        String prompt = buildPrompt(question, sources);
        String answer = aiChatService.generateAnswer(prompt);
        return PaperChatResponse.builder()
                .paperId(paperId)
                .sessionId(request.sessionId())
                .question(question)
                .answer(answer)
                .references(sources)
                .build();
    }

    private boolean isStatusQuestion(String question) {
        return STATUS_QUESTION_PATTERN.matcher(question).find();
    }

    private String buildPrompt(String question, List<PaperSearchResult> sources) {
        StringBuilder context = new StringBuilder();
        int maxContextLength = properties.getSearch().getMaxContextLength();
        for (int index = 0; index < sources.size(); index++) {
            PaperSearchResult source = sources.get(index);
            String label = formatSourceLabel(source);
            String block = "[" + (index + 1) + "] " + label + "\n"
                    + source.getContentSnippet() + "\n\n";
            if (context.length() + block.length() > maxContextLength) {
                int remaining = maxContextLength - context.length();
                if (remaining > 0) {
                    context.append(block, 0, Math.min(remaining, block.length()));
                }
                break;
            }
            context.append(block);
        }

        return """
                [Role]
                你是一个严谨的论文阅读助手。

                [Task]
                根据后端提供的论文片段回答用户问题。

                [Constraints]
                1. 只能基于给定的论文片段回答。
                2. 不允许引入外部知识。
                3. 如果片段不足以回答问题，必须明确说明“当前检索到的论文内容不足以回答该问题”。
                4. 回答中尽量指出信息来自哪一页或哪一章节。
                5. 不要输出无关寒暄。

                [Context]
                %s

                [Question]
                %s
                """.formatted(context, question);
    }

    private String formatSourceLabel(PaperSearchResult source) {
        if ("section".equals(source.getSourceType())
                || "chunk".equals(source.getSourceType())) {
            String pageRange = source.getStartPage() == null
                    ? ""
                    : "，第" + source.getStartPage()
                    + (source.getEndPage() != null
                    && !source.getEndPage().equals(source.getStartPage())
                    ? "-" + source.getEndPage()
                    : "")
                    + "页";
            return "章节：" + source.getSectionTitle() + pageRange;
        }
        return source.getPageNumber() == null
                ? "分页内容"
                : "第" + source.getPageNumber() + "页";
    }

    private String formatStatusAnswer(PaperStatusResponse status) {
        StringBuilder answer = new StringBuilder()
                .append("论文解析状态：")
                .append(status.getStatus())
                .append("。页数：")
                .append(status.getPageCount() == null ? 0 : status.getPageCount())
                .append("，章节数：")
                .append(status.getSectionCount())
                .append("，图片数：")
                .append(status.getFigureCount())
                .append("。");
        if (status.getMessage() != null && !status.getMessage().isBlank()) {
            answer.append(status.getMessage());
        }
        return answer.toString();
    }
}
