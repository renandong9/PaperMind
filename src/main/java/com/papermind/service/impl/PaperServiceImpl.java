package com.papermind.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.papermind.client.PdfParserClient;
import com.papermind.common.exception.BusinessException;
import com.papermind.dto.PdfPageDTO;
import com.papermind.dto.PdfParseResponse;
import com.papermind.dto.PdfSectionDTO;
import com.papermind.entity.Paper;
import com.papermind.entity.PaperChunkEntity;
import com.papermind.entity.PaperPage;
import com.papermind.entity.PaperParseStatus;
import com.papermind.entity.PaperReference;
import com.papermind.entity.PaperSection;
import com.papermind.mapper.PaperMapper;
import com.papermind.mapper.PaperChunkMapper;
import com.papermind.mapper.PaperPageMapper;
import com.papermind.mapper.PaperReferenceMapper;
import com.papermind.mapper.PaperSectionMapper;
import com.papermind.service.PaperService;
import com.papermind.postprocess.PaperChunk;
import com.papermind.postprocess.PaperParsePostProcessResult;
import com.papermind.postprocess.PaperParsePostProcessor;
import com.papermind.postprocess.ProcessedSection;
import com.papermind.storage.MinioStorageService;
import com.papermind.vo.PaperDetailVO;
import com.papermind.vo.PaperPageVO;
import com.papermind.vo.PaperReferenceVO;
import com.papermind.vo.PaperSectionVO;
import com.papermind.vo.PaperUploadVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.DigestUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
public class PaperServiceImpl implements PaperService {

    private static final String PDF_CONTENT_TYPE = "application/pdf";
    private static final DateTimeFormatter OBJECT_PATH_DATE_FORMAT =
            DateTimeFormatter.ofPattern("yyyy/MM/dd");
    private static final Pattern REFERENCE_START_PATTERN = Pattern.compile(
            "(?m)^\\s*(?:\\[\\d{1,3}]|\\d{1,3}[.)])\\s+"
    );

    private final PaperMapper paperMapper;
    private final PaperPageMapper paperPageMapper;
    private final PaperSectionMapper paperSectionMapper;
    private final PaperReferenceMapper paperReferenceMapper;
    private final PaperChunkMapper paperChunkMapper;
    private final MinioStorageService minioStorageService;
    private final PdfParserClient pdfParserClient;
    private final PaperParsePostProcessor postProcessor;
    private final TransactionTemplate transactionTemplate;

    public PaperServiceImpl(
            PaperMapper paperMapper,
            PaperPageMapper paperPageMapper,
            PaperSectionMapper paperSectionMapper,
            PaperReferenceMapper paperReferenceMapper,
            PaperChunkMapper paperChunkMapper,
            MinioStorageService minioStorageService,
            PdfParserClient pdfParserClient,
            PaperParsePostProcessor postProcessor,
            PlatformTransactionManager transactionManager
    ) {
        this.paperMapper = paperMapper;
        this.paperPageMapper = paperPageMapper;
        this.paperSectionMapper = paperSectionMapper;
        this.paperReferenceMapper = paperReferenceMapper;
        this.paperChunkMapper = paperChunkMapper;
        this.minioStorageService = minioStorageService;
        this.pdfParserClient = pdfParserClient;
        this.postProcessor = postProcessor;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Override
    public PaperUploadVO uploadAndParse(MultipartFile file) {
        validatePdf(file);

        String originalFileName = file.getOriginalFilename();
        byte[] content = readFile(file);
        String fileMd5 = DigestUtils.md5DigestAsHex(content);
        String storedFileName = UUID.randomUUID() + ".pdf";
        String objectName = buildObjectName(storedFileName);

        minioStorageService.upload(
                objectName,
                new ByteArrayInputStream(content),
                content.length,
                PDF_CONTENT_TYPE
        );

        Paper paper = createParsingPaper(
                storedFileName,
                originalFileName,
                fileMd5,
                minioStorageService.getObjectUrl(objectName)
        );

        try {
            paperMapper.insert(paper);
        } catch (RuntimeException exception) {
            deleteUploadedObjectQuietly(objectName);
            throw exception;
        }

        try {
            PdfParseResponse parseResponse = pdfParserClient.parse(originalFileName, content);
            validateParseResponse(parseResponse);
            persistParseResult(paper, parseResponse);
            return toUploadVO(paper);
        } catch (Exception exception) {
            markParseFailed(paper, exception);
            if (exception instanceof BusinessException businessException) {
                throw businessException;
            }
            throw new BusinessException(
                    HttpStatus.INTERNAL_SERVER_ERROR.value(),
                    "Failed to parse and save PDF",
                    exception
            );
        }
    }

    @Override
    public PaperDetailVO getPaperDetail(Long paperId) {
        Paper paper = getRequiredPaper(paperId);
        return toDetailVO(paper);
    }

    @Override
    public List<PaperPageVO> listPaperPages(Long paperId) {
        getRequiredPaper(paperId);
        return paperPageMapper.selectList(
                        new LambdaQueryWrapper<PaperPage>()
                                .eq(PaperPage::getPaperId, paperId)
                                .orderByAsc(PaperPage::getPageNumber)
                )
                .stream()
                .map(this::toPageVO)
                .toList();
    }

    @Override
    public List<PaperSectionVO> listPaperSections(Long paperId) {
        getRequiredPaper(paperId);
        return paperSectionMapper.selectList(
                        new LambdaQueryWrapper<PaperSection>()
                                .eq(PaperSection::getPaperId, paperId)
                                .orderByAsc(PaperSection::getSectionOrder)
                )
                .stream()
                .map(this::toSectionVO)
                .toList();
    }

    @Override
    public List<PaperReferenceVO> listPaperReferences(Long paperId) {
        getRequiredPaper(paperId);
        return paperReferenceMapper.selectList(
                        new LambdaQueryWrapper<PaperReference>()
                                .eq(PaperReference::getPaperId, paperId)
                                .orderByAsc(PaperReference::getReferenceNumber)
                )
                .stream()
                .map(this::toReferenceVO)
                .toList();
    }

    private void validatePdf(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST.value(), "PDF file must not be empty");
        }

        String originalFileName = file.getOriginalFilename();
        if (originalFileName == null
                || !originalFileName.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST.value(),
                    "Only PDF files are supported"
            );
        }
    }

    private byte[] readFile(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException exception) {
            throw new BusinessException(
                    HttpStatus.INTERNAL_SERVER_ERROR.value(),
                    "Failed to read uploaded PDF",
                    exception
            );
        }
    }

    private Paper createParsingPaper(
            String storedFileName,
            String originalFileName,
            String fileMd5,
            String fileUrl
    ) {
        LocalDateTime now = LocalDateTime.now();
        Paper paper = new Paper();
        paper.setFileName(storedFileName);
        paper.setOriginalFileName(originalFileName);
        paper.setFileMd5(fileMd5);
        paper.setFileUrl(fileUrl);
        paper.setParseStatus(PaperParseStatus.PARSING.name());
        paper.setCreatedAt(now);
        paper.setUpdatedAt(now);
        return paper;
    }

    private static void validateParseResponse(PdfParseResponse response) {
        if (response.getPageCount() == null || response.getPageCount() < 0) {
            throw new BusinessException(
                    HttpStatus.BAD_GATEWAY.value(),
                    "PDF parser returned an invalid page count"
            );
        }
        if (response.getPages() == null) {
            throw new BusinessException(
                    HttpStatus.BAD_GATEWAY.value(),
                    "PDF parser returned no page data"
            );
        }
        if (response.getPages().size() != response.getPageCount()) {
            throw new BusinessException(
                    HttpStatus.BAD_GATEWAY.value(),
                    "PDF parser page count does not match page data"
            );
        }

        Set<Integer> pageNumbers = new HashSet<>();
        long extractedTextLength = 0;
        for (PdfPageDTO page : response.getPages()) {
            if (page == null
                    || page.getPageNumber() == null
                    || page.getPageNumber() < 1
                    || page.getPageNumber() > response.getPageCount()) {
                throw new BusinessException(
                        HttpStatus.BAD_GATEWAY.value(),
                        "PDF parser returned an invalid page number"
                );
            }
            if (!pageNumbers.add(page.getPageNumber())) {
                throw new BusinessException(
                        HttpStatus.BAD_GATEWAY.value(),
                        "PDF parser returned duplicate page numbers"
                );
            }
            if (page.getText() != null) {
                extractedTextLength += page.getText().trim().length();
            }
        }
        if (extractedTextLength == 0) {
            throw new BusinessException(
                    HttpStatus.BAD_GATEWAY.value(),
                    "PDF parser returned no readable text"
            );
        }
        validateSections(response.getSections(), response.getPageCount());
    }

    private void persistParseResult(Paper paper, PdfParseResponse response) {
        PaperParsePostProcessResult processed = postProcessor.process(paper.getId(), response);
        if (processed.chunks().isEmpty()) {
            throw new BusinessException(
                    HttpStatus.BAD_GATEWAY.value(),
                    "PDF parser returned no usable text after post-processing"
            );
        }
        List<PaperPage> pages = toPageEntities(paper.getId(), processed.pages());
        List<PaperSection> sections = toSectionEntities(
                paper.getId(),
                processed.sections()
        );
        List<PaperReference> references = toReferenceEntities(
                paper.getId(),
                response.getReferencesText()
        );
        transactionTemplate.executeWithoutResult(status -> {
            if (!pages.isEmpty()) {
                paperPageMapper.insert(pages);
            }
            if (!sections.isEmpty()) {
                paperSectionMapper.insert(sections);
            }
            List<PaperChunkEntity> chunks = toChunkEntities(
                    paper.getId(), processed.chunks(), sections
            );
            if (!chunks.isEmpty()) {
                paperChunkMapper.insert(chunks);
            }
            if (!references.isEmpty()) {
                paperReferenceMapper.insert(references);
            }
            paper.setTitle(response.getTitle());
            paper.setAbstractText(response.getAbstractText());
            paper.setPageCount(response.getPageCount());
            paper.setParserType(response.getParserType());
            paper.setIsScanned(response.getIsScanned());
            paper.setTextLength(response.getTextLength());
            paper.setTextDensity(response.getTextDensity());
            paper.setParseMessage(response.getParseMessage());
            paper.setParseStatus(PaperParseStatus.PARSED.name());
            paper.setUpdatedAt(LocalDateTime.now());
            paperMapper.updateById(paper);
        });
    }

    private List<PaperPage> toPageEntities(Long paperId, List<PdfPageDTO> pageDTOs) {
        if (pageDTOs == null || pageDTOs.isEmpty()) {
            return Collections.emptyList();
        }
        LocalDateTime now = LocalDateTime.now();
        return pageDTOs.stream()
                .map(pageDTO -> {
                    PaperPage page = new PaperPage();
                    page.setPaperId(paperId);
                    page.setPageNumber(pageDTO.getPageNumber());
                    page.setText(pageDTO.getText());
                    page.setCreatedAt(now);
                    return page;
                })
                .toList();
    }

    private static void validateSections(List<PdfSectionDTO> sections, int pageCount) {
        if (sections == null) {
            return;
        }

        Set<Integer> sectionOrders = new HashSet<>();
        for (PdfSectionDTO section : sections) {
            if (section == null) {
                throw new BusinessException(
                        HttpStatus.BAD_GATEWAY.value(),
                        "PDF parser returned invalid section data"
                );
            }
            if (section.getSectionOrder() != null
                    && !sectionOrders.add(section.getSectionOrder())) {
                throw new BusinessException(
                        HttpStatus.BAD_GATEWAY.value(),
                        "PDF parser returned duplicate section orders"
                );
            }
        }
    }

    private List<PaperSection> toSectionEntities(
            Long paperId,
            List<ProcessedSection> processedSections
    ) {
        if (processedSections == null || processedSections.isEmpty()) {
            return Collections.emptyList();
        }

        LocalDateTime now = LocalDateTime.now();
        return processedSections.stream()
                .map(processed -> {
                    PaperSection section = new PaperSection();
                    section.setPaperId(paperId);
                    section.setSectionType(processed.sectionType().name());
                    section.setTitle(processed.title());
                    section.setSectionOrder(processed.orderIndex());
                    section.setLevel(processed.level());
                    section.setStartPage(processed.startPage());
                    section.setEndPage(processed.endPage());
                    section.setContent(processed.contentClean());
                    section.setCreatedAt(now);
                    section.setUpdatedAt(now);
                    return section;
                })
                .toList();
    }

    private List<PaperChunkEntity> toChunkEntities(
            Long paperId,
            List<PaperChunk> chunks,
            List<PaperSection> persistedSections
    ) {
        if (chunks == null || chunks.isEmpty()) {
            return Collections.emptyList();
        }
        LocalDateTime now = LocalDateTime.now();
        return chunks.stream().map(chunk -> {
            PaperChunkEntity entity = new PaperChunkEntity();
            entity.setPaperId(paperId);
            entity.setSectionId(resolveSectionId(chunk.sectionId(), persistedSections));
            entity.setSectionTitle(chunk.sectionTitle());
            entity.setSectionType(chunk.sectionType().name());
            entity.setStartPage(chunk.startPage());
            entity.setEndPage(chunk.endPage());
            entity.setContent(chunk.content());
            entity.setContentClean(chunk.contentClean());
            entity.setTokenCount(chunk.tokenCount());
            entity.setOrderIndex(chunk.orderIndex());
            entity.setSourceType(chunk.sourceType());
            entity.setCreatedAt(now);
            return entity;
        }).toList();
    }

    private Long resolveSectionId(String sourceId, List<PaperSection> sections) {
        if (sourceId == null) {
            return null;
        }
        int separator = sourceId.lastIndexOf('-');
        if (separator < 0) {
            return null;
        }
        try {
            int sourceOrder = Integer.parseInt(sourceId.substring(separator + 1));
            return sections.stream()
                    .filter(section -> section.getSectionOrder() == sourceOrder)
                    .map(PaperSection::getId)
                    .findFirst()
                    .orElse(null);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private List<PaperReference> toReferenceEntities(
            Long paperId,
            String referencesText
    ) {
        List<String> rawReferences = splitReferences(referencesText);
        if (rawReferences.isEmpty()) {
            return Collections.emptyList();
        }

        LocalDateTime now = LocalDateTime.now();
        return java.util.stream.IntStream.range(0, rawReferences.size())
                .mapToObj(index -> {
                    PaperReference reference = new PaperReference();
                    reference.setPaperId(paperId);
                    reference.setReferenceNumber(index + 1);
                    reference.setRawText(rawReferences.get(index));
                    reference.setCreatedAt(now);
                    reference.setUpdatedAt(now);
                    return reference;
                })
                .toList();
    }

    private List<String> splitReferences(String referencesText) {
        if (referencesText == null || referencesText.isBlank()) {
            return Collections.emptyList();
        }

        String normalized = referencesText.replace("\r\n", "\n").trim();
        Matcher matcher = REFERENCE_START_PATTERN.matcher(normalized);
        List<Integer> starts = new java.util.ArrayList<>();
        while (matcher.find()) {
            starts.add(matcher.start());
        }

        if (starts.isEmpty()) {
            return java.util.Arrays.stream(normalized.split("\\n\\s*\\n+"))
                    .map(String::trim)
                    .filter(value -> !value.isEmpty())
                    .toList();
        }

        List<String> references = new java.util.ArrayList<>();
        for (int index = 0; index < starts.size(); index++) {
            int start = starts.get(index);
            int end = index + 1 < starts.size() ? starts.get(index + 1) : normalized.length();
            String reference = normalized.substring(start, end)
                    .replaceAll("\\s*\\n\\s*", " ")
                    .trim();
            if (!reference.isEmpty()) {
                references.add(reference);
            }
        }
        return references;
    }

    private void markParseFailed(Paper paper, Exception exception) {
        try {
            paper.setParseStatus(PaperParseStatus.FAILED.name());
            paper.setParseMessage(extractFailureMessage(exception));
            paper.setUpdatedAt(LocalDateTime.now());
            paperMapper.updateById(paper);
        } catch (Exception updateException) {
            log.error("Failed to mark paper {} as FAILED", paper.getId(), updateException);
        }
    }

    private String extractFailureMessage(Exception exception) {
        String message = exception.getMessage();
        if ((message == null || message.isBlank()) && exception.getCause() != null) {
            message = exception.getCause().getMessage();
        }
        if (message == null || message.isBlank()) {
            message = exception.getClass().getSimpleName();
        }
        return message.length() <= 1024 ? message : message.substring(0, 1024);
    }

    private Paper getRequiredPaper(Long paperId) {
        if (paperId == null || paperId <= 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST.value(), "Invalid paper ID");
        }
        Paper paper = paperMapper.selectById(paperId);
        if (paper == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND.value(), "Paper not found");
        }
        return paper;
    }

    private String buildObjectName(String storedFileName) {
        return LocalDate.now().format(OBJECT_PATH_DATE_FORMAT) + "/" + storedFileName;
    }

    private void deleteUploadedObjectQuietly(String objectName) {
        try {
            minioStorageService.delete(objectName);
        } catch (Exception deleteException) {
            log.error("Failed to clean up MinIO object {}", objectName, deleteException);
        }
    }

    private PaperUploadVO toUploadVO(Paper paper) {
        return PaperUploadVO.builder()
                .id(paper.getId())
                .originalFileName(paper.getOriginalFileName())
                .fileUrl(paper.getFileUrl())
                .pageCount(paper.getPageCount())
                .parserType(paper.getParserType())
                .isScanned(paper.getIsScanned())
                .textLength(paper.getTextLength())
                .textDensity(paper.getTextDensity())
                .parseMessage(paper.getParseMessage())
                .parseStatus(paper.getParseStatus())
                .build();
    }

    private PaperDetailVO toDetailVO(Paper paper) {
        return PaperDetailVO.builder()
                .id(paper.getId())
                .fileName(paper.getFileName())
                .originalFileName(paper.getOriginalFileName())
                .fileMd5(paper.getFileMd5())
                .fileUrl(paper.getFileUrl())
                .title(paper.getTitle())
                .abstractText(paper.getAbstractText())
                .authors(paper.getAuthors())
                .keywords(paper.getKeywords())
                .pageCount(paper.getPageCount())
                .parserType(paper.getParserType())
                .isScanned(paper.getIsScanned())
                .textLength(paper.getTextLength())
                .textDensity(paper.getTextDensity())
                .parseMessage(paper.getParseMessage())
                .parseStatus(paper.getParseStatus())
                .createdAt(paper.getCreatedAt())
                .updatedAt(paper.getUpdatedAt())
                .build();
    }

    private PaperPageVO toPageVO(PaperPage page) {
        return PaperPageVO.builder()
                .id(page.getId())
                .paperId(page.getPaperId())
                .pageNumber(page.getPageNumber())
                .text(page.getText())
                .createdAt(page.getCreatedAt())
                .build();
    }

    private PaperSectionVO toSectionVO(PaperSection section) {
        return PaperSectionVO.builder()
                .id(section.getId())
                .paperId(section.getPaperId())
                .parentSectionId(section.getParentSectionId())
                .sectionType(section.getSectionType())
                .title(section.getTitle())
                .sectionOrder(section.getSectionOrder())
                .level(section.getLevel())
                .startPage(section.getStartPage())
                .endPage(section.getEndPage())
                .content(section.getContent())
                .createdAt(section.getCreatedAt())
                .updatedAt(section.getUpdatedAt())
                .build();
    }

    private PaperReferenceVO toReferenceVO(PaperReference reference) {
        return PaperReferenceVO.builder()
                .id(reference.getId())
                .paperId(reference.getPaperId())
                .referenceNumber(reference.getReferenceNumber())
                .rawText(reference.getRawText())
                .title(reference.getTitle())
                .authors(reference.getAuthors())
                .publicationYear(reference.getPublicationYear())
                .venue(reference.getVenue())
                .doi(reference.getDoi())
                .url(reference.getUrl())
                .createdAt(reference.getCreatedAt())
                .updatedAt(reference.getUpdatedAt())
                .build();
    }
}
