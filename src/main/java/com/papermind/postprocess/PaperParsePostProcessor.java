package com.papermind.postprocess;

import com.papermind.dto.PdfPageDTO;
import com.papermind.dto.PdfParseResponse;
import com.papermind.dto.PdfSectionDTO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

@Slf4j
@Component
public class PaperParsePostProcessor {

    private final PaperTextCleaner textCleaner;
    private final SectionClassifier sectionClassifier;
    private final LlmSectionClassifier llmSectionClassifier;
    private final PaperChunkBuilder chunkBuilder;
    private final PaperChunkDeduplicator deduplicator;

    public PaperParsePostProcessor(
            PaperTextCleaner textCleaner,
            SectionClassifier sectionClassifier,
            LlmSectionClassifier llmSectionClassifier,
            PaperChunkBuilder chunkBuilder,
            PaperChunkDeduplicator deduplicator
    ) {
        this.textCleaner = textCleaner;
        this.sectionClassifier = sectionClassifier;
        this.llmSectionClassifier = llmSectionClassifier;
        this.chunkBuilder = chunkBuilder;
        this.deduplicator = deduplicator;
    }

    public PaperParsePostProcessResult process(Long paperId, PdfParseResponse response) {
        int rawBlockCount = safeSize(response.getPages()) + safeSize(response.getSections());
        AtomicInteger shortFiltered = new AtomicInteger();
        List<PdfPageDTO> pages = cleanPages(response.getPages(), shortFiltered);
        List<ProcessedSection> sections = buildSections(response, pages, shortFiltered);
        List<PaperChunk> builtChunks = chunkBuilder.build(paperId, sections);
        PaperChunkDeduplicator.DeduplicationResult deduplicated =
                deduplicator.deduplicate(builtChunks);

        long llmCount = sections.stream()
                .filter(section -> "LLM".equals(section.classifiedBy()))
                .count();
        long unknownCount = sections.stream()
                .filter(section -> section.sectionType() == SectionType.UNKNOWN)
                .count();
        Map<SectionType, Long> typeCounts = sections.stream().collect(Collectors.groupingBy(
                ProcessedSection::sectionType,
                () -> new EnumMap<>(SectionType.class),
                Collectors.counting()
        ));
        PaperParseStatistics statistics = new PaperParseStatistics(
                rawBlockCount,
                pages.size() + sections.size(),
                sections.size() - (int) llmCount,
                (int) llmCount,
                (int) unknownCount,
                sections.size(),
                deduplicated.chunks().size(),
                deduplicated.removedCount(),
                shortFiltered.get(),
                typeCounts
        );
        logStatistics(paperId, statistics);
        return new PaperParsePostProcessResult(
                pages, sections, deduplicated.chunks(), statistics
        );
    }

    private List<PdfPageDTO> cleanPages(
            List<PdfPageDTO> rawPages,
            AtomicInteger shortFiltered
    ) {
        if (rawPages == null) {
            return List.of();
        }
        List<PdfPageDTO> pages = new ArrayList<>();
        for (PdfPageDTO rawPage : rawPages) {
            String cleaned = textCleaner.clean(rawPage.getText());
            if (!cleaned.isEmpty() && textCleaner.isTooShort(cleaned)) {
                shortFiltered.incrementAndGet();
                cleaned = "";
            }
            PdfPageDTO page = new PdfPageDTO();
            page.setPageNumber(rawPage.getPageNumber());
            page.setText(cleaned);
            pages.add(page);
        }
        return List.copyOf(pages);
    }

    private List<ProcessedSection> buildSections(
            PdfParseResponse response,
            List<PdfPageDTO> pages,
            AtomicInteger shortFiltered
    ) {
        List<PdfSectionDTO> rawSections = response.getSections();
        if (rawSections == null || rawSections.isEmpty()) {
            List<ProcessedSection> fallbackSections =
                    new ArrayList<>(fallbackPageSections(pages, shortFiltered));
            prependAbstractIfMissing(response, fallbackSections);
            return reindexSections(fallbackSections);
        }

        List<ProcessedSection> sections = new ArrayList<>();
        int order = 1;
        for (PdfSectionDTO raw : rawSections) {
            String contentClean = textCleaner.clean(raw.getContent());
            if (textCleaner.isTooShort(contentClean)) {
                shortFiltered.incrementAndGet();
                continue;
            }
            int startPage = fallbackStartPage(raw.getStartPage(), pages);
            int endPage = raw.getEndPage() == null ? startPage
                    : Math.max(startPage, raw.getEndPage());
            if (response.getPageCount() != null && response.getPageCount() > 0) {
                startPage = Math.min(startPage, response.getPageCount());
                endPage = Math.min(Math.max(startPage, endPage), response.getPageCount());
            }
            String title = fallbackTitle(raw.getTitle(), startPage);
            SectionClassification rule = sectionClassifier.classify(raw.getTitle(), contentClean);
            SectionClassification classification = llmSectionClassifier.enhance(
                    raw.getTitle(), contentClean, startPage, endPage, rule
            );
            sections.add(new ProcessedSection(
                    "section-" + order,
                    title,
                    classification.sectionType(),
                    classification.confidence(),
                    classification.classifiedBy(),
                    order,
                    raw.getLevel() == null ? 1 : Math.max(1, raw.getLevel()),
                    startPage,
                    endPage,
                    contentClean,
                    textCleaner.cleanForComparison(contentClean)
            ));
            order++;
        }
        prependAbstractIfMissing(response, sections);
        return reindexSections(sections);
    }

    private void prependAbstractIfMissing(
            PdfParseResponse response,
            List<ProcessedSection> sections
    ) {
        boolean hasAbstract = sections.stream()
                .anyMatch(section -> section.sectionType() == SectionType.ABSTRACT);
        String abstractText = textCleaner.clean(response.getAbstractText());
        if (hasAbstract || textCleaner.isTooShort(abstractText)) {
            return;
        }
        sections.addFirst(new ProcessedSection(
                "abstract",
                "Abstract",
                SectionType.ABSTRACT,
                0.95,
                "RULE",
                1,
                1,
                1,
                1,
                abstractText,
                textCleaner.cleanForComparison(abstractText)
        ));
    }

    private List<ProcessedSection> reindexSections(List<ProcessedSection> sections) {
        List<ProcessedSection> reindexed = new ArrayList<>(sections.size());
        for (int index = 0; index < sections.size(); index++) {
            ProcessedSection section = sections.get(index);
            reindexed.add(new ProcessedSection(
                    "section-" + (index + 1),
                    section.title(),
                    section.sectionType(),
                    section.confidence(),
                    section.classifiedBy(),
                    index + 1,
                    section.level(),
                    section.startPage(),
                    section.endPage(),
                    section.content(),
                    section.contentClean()
            ));
        }
        return List.copyOf(reindexed);
    }

    private List<ProcessedSection> fallbackPageSections(
            List<PdfPageDTO> pages,
            AtomicInteger shortFiltered
    ) {
        List<ProcessedSection> sections = new ArrayList<>();
        int order = 1;
        for (PdfPageDTO page : pages) {
            String content = textCleaner.clean(page.getText());
            if (textCleaner.isTooShort(content)) {
                shortFiltered.incrementAndGet();
                continue;
            }
            int pageNumber = page.getPageNumber() == null ? 1 : page.getPageNumber();
            SectionClassification rule = sectionClassifier.classify(null, content);
            SectionClassification classification = llmSectionClassifier.enhance(
                    null, content, pageNumber, pageNumber, rule
            );
            sections.add(new ProcessedSection(
                    "page-" + pageNumber,
                    "第" + pageNumber + "页",
                    classification.sectionType(),
                    classification.confidence(),
                    classification.classifiedBy(),
                    order++,
                    1,
                    pageNumber,
                    pageNumber,
                    content,
                    textCleaner.cleanForComparison(content)
            ));
        }
        return List.copyOf(sections);
    }

    private int fallbackStartPage(Integer startPage, List<PdfPageDTO> pages) {
        if (startPage != null && startPage > 0) {
            return startPage;
        }
        return pages.stream()
                .map(PdfPageDTO::getPageNumber)
                .filter(number -> number != null && number > 0)
                .findFirst()
                .orElse(1);
    }

    private String fallbackTitle(String title, int startPage) {
        if (title != null && !title.isBlank()) {
            return textCleaner.cleanForComparison(title);
        }
        return startPage > 0 ? "第" + startPage + "页" : "未识别章节";
    }

    private int safeSize(List<?> values) {
        return values == null ? 0 : values.size();
    }

    private void logStatistics(Long paperId, PaperParseStatistics stats) {
        log.info(
                "PaperParsePostProcessor paperId={}: rawBlocks={}, cleanedBlocks={}, "
                        + "ruleClassified={}, llmClassified={}, unknown={}, sections={}, "
                        + "chunks={}, deduplicated={}, shortFiltered={}, sectionTypes={}",
                paperId,
                stats.rawBlockCount(),
                stats.cleanedBlockCount(),
                stats.ruleClassificationCount(),
                stats.llmClassificationCount(),
                stats.unknownCount(),
                stats.sectionCount(),
                stats.chunkCount(),
                stats.deduplicatedCount(),
                stats.shortTextFilteredCount(),
                stats.sectionTypeCounts()
        );
    }
}
