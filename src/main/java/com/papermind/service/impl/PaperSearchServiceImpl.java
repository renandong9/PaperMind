package com.papermind.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.papermind.common.exception.BusinessException;
import com.papermind.config.PaperChatProperties;
import com.papermind.dto.PaperSearchResult;
import com.papermind.dto.PaperStatusResponse;
import com.papermind.entity.Paper;
import com.papermind.entity.PaperChunkEntity;
import com.papermind.entity.PaperFigure;
import com.papermind.entity.PaperPage;
import com.papermind.entity.PaperSection;
import com.papermind.mapper.PaperFigureMapper;
import com.papermind.mapper.PaperChunkMapper;
import com.papermind.mapper.PaperMapper;
import com.papermind.mapper.PaperPageMapper;
import com.papermind.mapper.PaperSectionMapper;
import com.papermind.service.PaperSearchService;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class PaperSearchServiceImpl implements PaperSearchService {

    private static final Map<String, List<String>> CONCEPT_KEYWORDS = Map.of(
            "创新点", List.of("contribution", "novel", "propose", "innovation"),
            "核心贡献", List.of("contribution", "propose", "novel"),
            "消融实验", List.of("ablation"),
            "损失函数", List.of("loss"),
            "实验结果", List.of("results", "experiment"),
            "研究背景", List.of("background", "introduction", "motivation"),
            "方法", List.of("method", "approach", "proposed"),
            "流程", List.of("method", "procedure", "pipeline"),
            "参考文献", List.of("references", "bibliography"),
            "公式", List.of("equation")
    );
    private static final Set<String> QUESTION_FILLERS = Set.of(
            "这篇论文", "本文", "请问", "什么是", "是什么", "有哪些", "如何",
            "怎么", "为什么", "请介绍", "请说明", "请分析", "告诉我", "核心", "主要", "的"
    );

    private final PaperMapper paperMapper;
    private final PaperPageMapper paperPageMapper;
    private final PaperSectionMapper paperSectionMapper;
    private final PaperChunkMapper paperChunkMapper;
    private final PaperFigureMapper paperFigureMapper;
    private final PaperChatProperties properties;

    public PaperSearchServiceImpl(
            PaperMapper paperMapper,
            PaperPageMapper paperPageMapper,
            PaperSectionMapper paperSectionMapper,
            PaperChunkMapper paperChunkMapper,
            PaperFigureMapper paperFigureMapper,
            PaperChatProperties properties
    ) {
        this.paperMapper = paperMapper;
        this.paperPageMapper = paperPageMapper;
        this.paperSectionMapper = paperSectionMapper;
        this.paperChunkMapper = paperChunkMapper;
        this.paperFigureMapper = paperFigureMapper;
        this.properties = properties;
    }

    /**
     * Current early-stage retrieval uses MySQL LIKE. A future RAG implementation
     * can replace this service with embedding and vector retrieval while keeping
     * the controller and chat service contracts unchanged.
     */
    @Override
    public List<PaperSearchResult> searchPaperContent(Long paperId, String question) {
        Paper paper = requirePaper(paperId);
        ensureParsed(paper);
        List<String> keywords = extractKeywords(question);
        RetrievalPolicy policy = RetrievalPolicy.fromQuestion(question);
        Map<String, PaperSearchResult> uniqueResults = new LinkedHashMap<>();

        try {
            for (String keyword : keywords) {
                for (PaperSearchResult result : queryPaperContentByKeyword(
                        paperId,
                        keyword,
                        properties.getSearch().getDefaultLimit(),
                        policy
                )) {
                    String key = result.getSourceType()
                            + "|" + result.getSectionTitle()
                            + "|" + result.getPageNumber()
                            + "|" + result.getContentSnippet();
                    uniqueResults.putIfAbsent(key, result);
                    if (uniqueResults.size() >= properties.getSearch().getDefaultLimit()) {
                        return List.copyOf(uniqueResults.values());
                    }
                }
            }
            return List.copyOf(uniqueResults.values());
        } catch (DataAccessException exception) {
            throw new BusinessException(
                    HttpStatus.INTERNAL_SERVER_ERROR.value(),
                    "Failed to query paper content",
                    exception
            );
        }
    }

    @Override
    public List<PaperSearchResult> queryPaperContentByKeyword(
            Long paperId,
            String keyword,
            Integer limit
    ) {
        requirePaper(paperId);
        String normalizedKeyword = requireKeyword(keyword);
        return queryPaperContentByKeyword(
                paperId,
                normalizedKeyword,
                limit,
                RetrievalPolicy.fromQuestion(normalizedKeyword)
        );
    }

    private List<PaperSearchResult> queryPaperContentByKeyword(
            Long paperId,
            String keyword,
            Integer limit,
            RetrievalPolicy policy
    ) {
        String normalizedKeyword = requireKeyword(keyword);
        int resolvedLimit = resolveLimit(limit);
        PaperChatProperties.Search search = properties.getSearch();

        List<PaperChunkEntity> chunks = paperChunkMapper.searchByKeyword(
                paperId,
                normalizedKeyword,
                policy.includeReferences(),
                policy.boostedTypes(),
                resolvedLimit
        );
        List<PaperChunkEntity> resolvedChunks = new ArrayList<>(chunks);
        if (resolvedChunks.size() < resolvedLimit && !policy.boostedTypes().isEmpty()) {
            List<PaperChunkEntity> fallbackChunks = paperChunkMapper.searchBySectionTypes(
                    paperId,
                    policy.boostedTypes(),
                    resolvedLimit - resolvedChunks.size()
            );
            Set<Long> existingIds = resolvedChunks.stream()
                    .map(PaperChunkEntity::getId)
                    .collect(java.util.stream.Collectors.toSet());
            fallbackChunks.stream()
                    .filter(chunk -> !existingIds.contains(chunk.getId()))
                    .forEach(resolvedChunks::add);
        }
        return resolvedChunks.stream()
                .map(chunk -> toChunkResult(
                        chunk,
                        chunks.contains(chunk)
                                ? snippet(chunk.getContentClean(), normalizedKeyword,
                                        search.getSnippetLength())
                                : intentSnippet(
                                        chunk.getContentClean(),
                                        policy,
                                        search.getSnippetLength()
                                )
                ))
                .toList();
    }

    @Override
    public PaperStatusResponse checkPaperParseStatus(Long paperId) {
        Paper paper = requirePaper(paperId);
        long nonEmptyPageCount = paperPageMapper.countNonEmptyPages(paperId);
        long sectionCount = paperSectionMapper.selectCount(
                new LambdaQueryWrapper<PaperSection>()
                        .eq(PaperSection::getPaperId, paperId)
        );
        long figureCount = paperFigureMapper.selectCount(
                new LambdaQueryWrapper<PaperFigure>()
                        .eq(PaperFigure::getPaperId, paperId)
        );
        return PaperStatusResponse.builder()
                .paperId(paper.getId())
                .title(paper.getTitle())
                .status(paper.getParseStatus())
                .pageCount(paper.getPageCount())
                .sectionCount(sectionCount)
                .figureCount(figureCount)
                .message(statusMessage(paper, nonEmptyPageCount))
                .build();
    }

    @Override
    public List<PaperSearchResult> queryPaperSection(
            Long paperId,
            String sectionKeyword,
            Integer limit
    ) {
        requirePaper(paperId);
        String normalizedKeyword = requireKeyword(sectionKeyword);
        int resolvedLimit = resolveLimit(limit);
        int summaryLength = properties.getSearch().getSectionSummaryLength();

        return paperSectionMapper.searchBySectionKeyword(
                        paperId,
                        normalizedKeyword,
                        resolvedLimit
                )
                .stream()
                .map(section -> toSectionResult(
                        section,
                        truncate(section.getContent(), summaryLength)
                ))
                .toList();
    }

    private PaperSearchResult toSectionResult(PaperSection section, String content) {
        return PaperSearchResult.builder()
                .sourceType("section")
                .sectionTitle(section.getTitle())
                .sectionType(section.getSectionType())
                .pageNumber(section.getStartPage())
                .startPage(section.getStartPage())
                .endPage(section.getEndPage())
                .contentSnippet(content)
                .build();
    }

    private PaperSearchResult toChunkResult(PaperChunkEntity chunk, String content) {
        return PaperSearchResult.builder()
                .sourceType("chunk")
                .sectionTitle(chunk.getSectionTitle())
                .sectionType(chunk.getSectionType())
                .pageNumber(chunk.getStartPage())
                .startPage(chunk.getStartPage())
                .endPage(chunk.getEndPage())
                .contentSnippet(content)
                .build();
    }

    private Paper requirePaper(Long paperId) {
        if (paperId == null || paperId <= 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST.value(), "Invalid paper ID");
        }
        Paper paper = paperMapper.selectById(paperId);
        if (paper == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND.value(), "Paper not found");
        }
        return paper;
    }

    private String requireKeyword(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST.value(), "keyword must not be blank");
        }
        return keyword.trim();
    }

    private void ensureParsed(Paper paper) {
        if (!"PARSED".equalsIgnoreCase(paper.getParseStatus())) {
            String message = "FAILED".equalsIgnoreCase(paper.getParseStatus())
                    ? "Paper parsing failed: " + safeMessage(paper.getParseMessage())
                    : "Paper parsing is not complete";
            throw new BusinessException(HttpStatus.CONFLICT.value(), message);
        }
        if (paperPageMapper.countNonEmptyPages(paper.getId()) == 0) {
            throw new BusinessException(
                    HttpStatus.CONFLICT.value(),
                    "Paper is marked PARSED but contains no readable text; please re-upload and parse it"
            );
        }
    }

    private String statusMessage(Paper paper, long nonEmptyPageCount) {
        if ("PARSED".equalsIgnoreCase(paper.getParseStatus())) {
            if (nonEmptyPageCount == 0) {
                return "论文记录标记为已解析，但没有可读取的正文，请重新上传并解析";
            }
            return "论文解析完成，可以开始提问";
        }
        if ("FAILED".equalsIgnoreCase(paper.getParseStatus())) {
            return "论文解析失败：" + safeMessage(paper.getParseMessage());
        }
        return "论文正在解析，请稍后再试";
    }

    private String safeMessage(String message) {
        return message == null || message.isBlank() ? "未提供失败原因" : message;
    }

    private List<String> extractKeywords(String question) {
        String normalizedQuestion = requireKeyword(question);
        for (Map.Entry<String, List<String>> entry : CONCEPT_KEYWORDS.entrySet()) {
            if (normalizedQuestion.contains(entry.getKey())) {
                return entry.getValue();
            }
        }

        String candidate = normalizedQuestion;
        for (String filler : QUESTION_FILLERS) {
            candidate = candidate.replace(filler, " ");
        }
        candidate = candidate.replaceAll("[，。！？、；：,.!?;:\\s]+", " ").trim();
        if (candidate.isBlank()) {
            return List.of(normalizedQuestion);
        }

        List<String> keywords = new ArrayList<>();
        for (String token : candidate.split("\\s+")) {
            if (token.length() >= 2 && keywords.size() < 4) {
                keywords.add(token);
            }
        }
        return keywords.isEmpty() ? List.of(candidate) : List.copyOf(keywords);
    }

    private int resolveLimit(Integer limit) {
        PaperChatProperties.Search search = properties.getSearch();
        if (limit == null) {
            return search.getDefaultLimit();
        }
        if (limit < 1) {
            throw new BusinessException(HttpStatus.BAD_REQUEST.value(), "limit must be positive");
        }
        return Math.min(limit, search.getMaxLimit());
    }

    private String snippet(String content, String keyword, int maxLength) {
        String normalized = normalizeContent(content);
        if (normalized.length() <= maxLength) {
            return normalized;
        }

        int keywordIndex = normalized.toLowerCase(Locale.ROOT)
                .indexOf(keyword.toLowerCase(Locale.ROOT));
        if (keywordIndex < 0) {
            return truncate(normalized, maxLength);
        }

        int start = Math.max(0, keywordIndex - maxLength / 2);
        int end = Math.min(normalized.length(), start + maxLength);
        start = Math.max(0, end - maxLength);
        return (start > 0 ? "..." : "")
                + normalized.substring(start, end)
                + (end < normalized.length() ? "..." : "");
    }

    private String truncate(String content, int maxLength) {
        String normalized = normalizeContent(content);
        if (normalized.length() <= maxLength) {
            return normalized;
        }
        return normalized.substring(0, maxLength) + "...";
    }

    private String intentSnippet(
            String content,
            RetrievalPolicy policy,
            int maxLength
    ) {
        if (policy.isContributionQuestion()) {
            for (String cue : List.of(
                    "in summary",
                    "we demonstrate",
                    "this work",
                    "first step",
                    "future measurements",
                    "novel",
                    "contribution"
            )) {
                String normalized = normalizeContent(content);
                if (normalized.toLowerCase(Locale.ROOT).contains(cue)) {
                    return snippet(normalized, cue, maxLength);
                }
            }
        }
        return truncate(content, maxLength);
    }

    private String normalizeContent(String content) {
        if (content == null || content.isBlank()) {
            return "";
        }
        return content.replaceAll("\\s+", " ").trim();
    }

    private record RetrievalPolicy(
            boolean includeReferences,
            List<String> boostedTypes,
            boolean contributionQuestion
    ) {

        private static final String CONTRIBUTION_QUESTIONS =
                "创新点|贡献|研究背景|innovation|contribution|background";
        private static final String METHOD_QUESTIONS =
                "实验|方法|流程|怎么做|如何做|experiment|method|workflow|procedure";
        private static final String REFERENCE_QUESTIONS =
                "参考文献|引用|相关工作|reference|citation|related work|bibliography";

        static RetrievalPolicy fromQuestion(String question) {
            String normalized = question == null
                    ? ""
                    : question.toLowerCase(Locale.ROOT);
            boolean references = normalized.matches("(?s).*(" + REFERENCE_QUESTIONS + ").*");
            if (references) {
                return new RetrievalPolicy(true, List.of("REFERENCE"), false);
            }
            if (normalized.matches("(?s).*(" + CONTRIBUTION_QUESTIONS + ").*")) {
                return new RetrievalPolicy(
                        false,
                        List.of(
                                "ABSTRACT",
                                "INTRODUCTION",
                                "CONCLUSION",
                                "DISCUSSION",
                                "RESULT",
                                "EXPERIMENT"
                        ),
                        true
                );
            }
            if (normalized.matches("(?s).*(" + METHOD_QUESTIONS + ").*")) {
                return new RetrievalPolicy(
                        false,
                        List.of("METHOD", "EXPERIMENT", "RESULT"),
                        false
                );
            }
            return new RetrievalPolicy(false, List.of(), false);
        }

        boolean isContributionQuestion() {
            return contributionQuestion;
        }
    }
}
