# PaperMind AI Project Context

This document is the canonical technical context for AI agents working on
PaperMind. Read it before modifying the parsing, persistence, retrieval, or chat
flows. It describes the current implementation, not an aspirational design.

## 1. Product Goal

PaperMind turns an uploaded academic PDF into structured, searchable paper
content and provides grounded question answering.

Core product rules:

1. MinerU remains the parser for scanned or text-poor PDFs.
2. PyMuPDF is the fast path for PDFs with a usable text layer.
3. `PaperParsePostProcessor` owns cleaning, normalized section classification,
   fallback values, chunk construction, and deduplication.
4. LLM classification is an enhancement for low-confidence sections only.
5. The final answering LLM may only use retrieved paper context.
6. Public upload and chat endpoint paths must remain backward compatible.

## 2. Repository Map

```text
PaperMind/
├── pdf-parser-service/
│   ├── main.py                  FastAPI parser and PyMuPDF/MinerU routing
│   ├── application.properties  MinerU command/API/output configuration
│   └── requirements.txt        Python dependencies
├── src/main/java/com/papermind/
│   ├── client/                  Python parser and DashScope HTTP clients
│   ├── config/                  RestTemplate, MinIO, chat, and AI configuration
│   ├── controller/              Public REST endpoints
│   ├── dto/ and vo/             API and parser transport objects
│   ├── entity/ and mapper/      MyBatis Plus persistence layer
│   ├── postprocess/             Parser post-processing pipeline
│   ├── service/impl/            Upload, retrieval, chat, and AI services
│   └── storage/                 MinIO integration
├── src/main/resources/
│   ├── application.yml          Spring configuration
│   └── db/schema.sql            Complete MySQL schema
└── src/test/java/               Unit, context, and optional integration tests
```

## 3. Runtime Topology

| Component | Port | Responsibility |
|---|---:|---|
| Spring Boot | 8081 | API, storage, post-processing, persistence, retrieval, chat |
| FastAPI parser | 8001 | PDF inspection and raw parser response |
| MinerU API | 8002 | OCR and layout parsing backend |
| MySQL | 3306 | Structured paper data and retrieval chunks |
| MinIO | 9000 | Original PDF object storage |
| DashScope | remote | Low-confidence classification and final answers |

The Spring service depends on the Python parser. The Python parser depends on
MinerU only for the OCR path. A text PDF can parse successfully while MinerU is
unavailable, but the Python service itself must always be running.

## 4. End-to-End Upload Control Flow

Entry point:

```text
POST /api/papers/upload-parse
```

Call chain:

```text
PaperController
  -> PaperServiceImpl.uploadAndParse
     -> validate PDF extension/content
     -> upload original bytes to MinIO
     -> insert paper(PARSING)
     -> PdfParserClient.parse
        -> POST Python /api/pdf/parse
           -> inspect_pdf_sample
           -> PyMuPDF or MinerU
           -> build raw pages/sections/references
     -> validateParseResponse
     -> PaperParsePostProcessor.process
     -> transactionally insert pages, sections, chunks, references
     -> update paper(PARSED)
```

On any exception after the `paper` row is created, the service attempts to set
the status to `FAILED` and stores a truncated failure message.

The upload call is currently synchronous. The HTTP request remains open during
parsing, post-processing, and database persistence.

## 5. Python Parser Behavior

File: `pdf-parser-service/main.py`

### 5.1 Preflight

`inspect_pdf_sample` currently examines the first two pages:

- Total sampled text below 200 characters: scanned.
- Average sampled text below 100 characters/page: scanned.
- At least half the sampled pages empty: scanned.

This is intentionally simple but can misclassify PDFs whose first pages are
covers or image-heavy.

### 5.2 PyMuPDF Path

For a usable text layer, every page is extracted with:

```python
page.get_text("text")
```

The parser then heuristically identifies:

- Title
- Abstract
- Standard section headings
- References

PDF ligatures such as `ﬁ` may be emitted by PyMuPDF. Java's
`PaperTextCleaner` applies Unicode NFKC normalization so `ﬁeld` becomes
`field`.

### 5.3 MinerU Path

MinerU is invoked as a CLI subprocess using values from
`pdf-parser-service/application.properties`.

Current Windows development configuration:

```properties
mineru.command=D:\venvs\mineru311\Scripts\mineru.exe -b pipeline -m ocr -l en
mineru.api-url=http://127.0.0.1:8002
mineru.output-dir=D:\code\pdf-parser-service\target\mineru-output
mineru.timeout-seconds=900
```

These paths are machine-specific. Do not assume they work on another machine.

The CLI delegates work to the persistent MinerU API using `--api-url`. Parsed
JSON is preferred; Markdown is the fallback.

### 5.4 Heading False-Positive Guard

An unnumbered lowercase word such as `experiments` can be an isolated wrapped
body line rather than a heading. The parser rejects such lowercase unnumbered
matches. This prevents a Discussion section from being incorrectly truncated.

## 6. Post-Processing Pipeline

Package: `com.papermind.postprocess`

### 6.1 `PaperTextCleaner`

Performs:

- Unicode NFKC normalization.
- Removal of control characters except newline/tab.
- CRLF normalization.
- English line-break hyphen repair: `quan-\ntum` -> `quantum`.
- Repeated-space and blank-line normalization.
- Removal of `Downloaded from`, copyright, rights, and isolated page-number
  lines.
- Minimum usable text threshold of 20 normalized characters.

### 6.2 `SectionClassifier`

Returns:

```text
sectionType, confidence, classifiedBy, reason
```

Supported normalized types:

```text
TITLE, ABSTRACT, INTRODUCTION, METHOD, EXPERIMENT, RESULT, DISCUSSION,
CONCLUSION, REFERENCE, ACKNOWLEDGEMENT, FUNDING, AUTHOR_CONTRIBUTION,
FIGURE, TABLE, UNKNOWN
```

Standard heading matches are rule-based with confidence from 0.9 to 0.95.
Unmatched headings become `UNKNOWN` with confidence 0.3. Competing-interest
statements are conservatively `UNKNOWN`, not `FUNDING`.

### 6.3 `LlmSectionClassifier`

The LLM is called only when:

- Rule type is `UNKNOWN`.
- Rule confidence is below 0.7.
- The title is empty and content is at least 300 characters.

The request includes only title, the first 1500 content characters, and page
range. Expected output is strict JSON. Any timeout, configuration error, invalid
JSON, or invalid enum falls back to the rule result and must not fail parsing.

Important: this classifier currently reuses `AiChatService`, so it uses the same
DashScope configuration as final chat.

### 6.4 Abstract Fallback

If the Python response contains `abstractText` but no classified ABSTRACT
section, the post-processor inserts an `Abstract` section at page 1. This is
important for contribution, background, and summary questions.

### 6.5 `PaperChunkBuilder`

Constants:

```text
MIN_CHUNK_LENGTH = 120
MAX_CHUNK_LENGTH = 1800
```

Behavior:

- Processes sections in paper order.
- Splits by natural paragraphs first.
- Splits long paragraphs at sentence boundaries.
- Uses hard character splitting only for a single oversized sentence.
- Merges a short trailing chunk into the previous chunk when possible.
- Estimates tokens using CJK characters plus roughly four non-CJK characters
  per token.

Each chunk retains:

```text
paperId, sectionId, sectionTitle, sectionType, startPage, endPage,
content, contentClean, tokenCount, orderIndex, sourceType
```

Only section chunks are currently generated. Page text is retained for display
and diagnostics but is not a default chat source.

### 6.6 `PaperChunkDeduplicator`

Duplicates are removed when:

- Normalized content is identical.
- The first 120 characters are identical.
- A text of at least `MIN_CHUNK_LENGTH` is contained in a longer text.

If equivalent PAGE and SECTION chunks ever coexist, SECTION wins.

### 6.7 Fallback Fields

Before persistence:

- Missing title becomes `第X页` or `未识别章节`.
- Missing start page uses the first known page, otherwise page 1.
- Missing end page becomes start page.
- Page ranges are clamped to the document page count.

### 6.8 Statistics

The post-processor logs:

- Raw block count
- Cleaned block count
- Rule and LLM classification counts
- UNKNOWN count
- Section and chunk counts
- Deduplication count
- Short-text filter count
- Count by section type

## 7. Persistence Model

### `paper`

One row per uploaded file. Holds storage URL, metadata, parser type, text
metrics, and `PARSING/PARSED/FAILED`.

### `paper_page`

One row per PDF page. Used for display, parse validation, and diagnostics.

### `paper_section`

Normalized post-processed sections. The original parser section type is not
persisted; the post-processor's enum name is stored.

### `paper_chunk`

Primary Q&A retrieval unit. Chat retrieval should prefer this table.

### `paper_reference`

Bibliography split into numbered raw entries. Structured citation metadata is
reserved but not populated yet.

### `paper_figure`

Schema and API types exist, but current upload persistence does not insert
parser figures.

All child tables use `ON DELETE CASCADE` from `paper`, except optional section
links which use `ON DELETE SET NULL`.

## 8. Retrieval and Chat

### 8.1 Retrieval Technology

Current retrieval is MySQL `LIKE`, not vector search. It performs:

1. Chinese concept-to-English keyword expansion.
2. Search against `paper_chunk.content_clean` and `section_title`.
3. Section-type filtering and intent-specific ranking.
4. Intent-related section fallback if literal keywords return too few chunks.
5. Deduplication of returned snippets in Java.

### 8.2 Default Exclusions

Ordinary questions exclude:

```text
REFERENCE, ACKNOWLEDGEMENT, FUNDING, AUTHOR_CONTRIBUTION
```

Reference chunks are allowed only for questions containing reference, citation,
related-work, bibliography, or matching Chinese terms.

### 8.3 Intent Policies

Contribution/background questions prioritize:

```text
ABSTRACT, INTRODUCTION, CONCLUSION, DISCUSSION, RESULT, EXPERIMENT
```

They also prioritize chunks containing:

```text
in summary, we demonstrate, this work, first step, future measurements,
novel, contribution
```

Method/experiment questions prioritize:

```text
METHOD, EXPERIMENT, RESULT
```

### 8.4 Snippets and Context

- Default returned snippet length: 800 characters.
- Chat context maximum: 8000 characters.
- Keyword matches produce centered snippets.
- Contribution fallbacks center snippets around summary cues where possible.

### 8.5 Final Answer

`PaperChatServiceImpl` builds a prompt containing numbered sources and instructs
DashScope:

- Use only provided paper context.
- Do not add external knowledge.
- Say when context is insufficient.
- Cite page or section when possible.

If retrieval returns no sources, the service does not call the LLM.

## 9. Public API Contracts

Do not change these paths without an explicit compatibility decision:

```text
POST /api/papers/upload-parse
GET  /api/papers/{paperId}
GET  /api/papers/{paperId}/pages
GET  /api/papers/{paperId}/sections
GET  /api/papers/{paperId}/references
POST /api/papers/{paperId}/chat
GET  /api/papers/{paperId}/tools/content
GET  /api/papers/{paperId}/tools/parse-status
GET  /api/papers/{paperId}/tools/sections
GET  /api/papers/{paperId}/status
```

All endpoints return the common `Result<T>` envelope.

## 10. Configuration Reference

Spring configuration lives in `src/main/resources/application.yml`.

Important environment variables:

```text
MYSQL_URL
MYSQL_USERNAME
MYSQL_PASSWORD
MINIO_ENDPOINT
MINIO_ACCESS_KEY
MINIO_SECRET_KEY
MINIO_BUCKET_NAME
PYTHON_PARSER_BASE_URL
PYTHON_PARSER_PARSE_PATH
PYTHON_PARSER_CONNECT_TIMEOUT
PYTHON_PARSER_READ_TIMEOUT
DASHSCOPE_BASE_URL
DASHSCOPE_API_KEY
DASHSCOPE_MODEL
DASHSCOPE_TEMPERATURE
DASHSCOPE_MAX_TOKENS
```

Never commit a real DashScope API key or production storage credentials.

## 11. Testing

The Java tests cover:

- Spring context startup.
- Parser response validation.
- Text cleaning and Unicode ligatures.
- Standard section classification.
- LLM enhancement and failure fallback.
- Abstract fallback.
- Sentence-aware chunking and deduplication.
- Retrieval filtering, intent boosting, fallback, and summary snippets.
- Chat response behavior.
- DashScope response handling.

Run:

```text
mvn test
```

`DashScopeClientIntegrationTests` requires a real API key and is skipped when
one is unavailable.

The Python parser currently has no automated pytest suite. When changing parser
heading logic, replay a real `parser-actual.json` or add focused Python tests.

## 12. Known Technical Risks

1. **Synchronous upload:** OCR can hold an HTTP request open for minutes.
2. **Two-page scan detection:** covers can cause false MinerU routing.
3. **CLI process overhead:** each MinerU parse starts a CLI subprocess.
4. **No vector retrieval:** literal and heuristic retrieval can miss semantic
   equivalents.
5. **LLM classification latency:** multiple UNKNOWN sections are classified
   serially.
6. **Heuristic metadata:** unusual publisher layouts can confuse title or
   abstract extraction.
7. **Reparse requirement:** historical records do not automatically gain new
   chunks, Unicode cleaning, or corrected section boundaries.
8. **Machine-specific MinerU properties:** current paths are Windows-specific.
9. **No migration framework:** `schema.sql` is the source of truth; deployed
   databases require manual schema updates.
10. **MinIO cleanup:** deleting database rows does not automatically remove
    historical objects unless an explicit storage cleanup is performed.

## 13. Recommended Next Work

Highest-impact improvements:

1. Make upload parsing asynchronous with a job queue and progress states.
2. Sample distributed pages and implement per-page PyMuPDF/MinerU routing.
3. Call the persistent MinerU API directly instead of starting a CLI process.
4. Batch low-confidence section classification or run it asynchronously.
5. Add embeddings and vector retrieval while preserving current service
   contracts.
6. Persist figures and captions.
7. Introduce Flyway or Liquibase migrations.
8. Add Python parser regression tests with representative PDFs.
9. Add end-to-end tests covering upload, persistence, retrieval, and chat.

## 14. Safe Change Checklist for AI Agents

Before changing parser or retrieval behavior:

1. Read `PaperServiceImpl`, `PaperParsePostProcessor`,
   `PaperSearchServiceImpl`, and the relevant Mapper.
2. Preserve upload and chat endpoint paths.
3. Ensure LLM classification failure cannot fail parsing.
4. Keep page records even when chat does not search them.
5. Maintain non-null section title and page range invariants.
6. Update `schema.sql` for every persistence model change.
7. Add tests for cleaning, section boundaries, retrieval policy, and fallback.
8. Reparse an existing PDF when validating changes that affect stored chunks.
9. Run the full Maven test suite.
10. Document operational changes in this file and `README.md`.
