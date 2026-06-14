# PaperMind

PaperMind is a local paper parsing and question-answering backend. It accepts PDF
papers, stores the original file in MinIO, extracts text with PyMuPDF or MinerU,
normalizes the parser output into sections and retrieval chunks, and answers
questions with DashScope using only retrieved paper context.

The project currently consists of:

- A Spring Boot 3 / Java 21 API on port `8081`.
- A FastAPI PDF parser adapter on port `8001`.
- A persistent MinerU API on port `8002`.
- MySQL for paper metadata, pages, sections, references, and chunks.
- MinIO for original PDF storage.
- DashScope for low-confidence section classification and final answers.

For a complete implementation guide intended for both developers and AI agents,
read [docs/AI_PROJECT_CONTEXT.md](docs/AI_PROJECT_CONTEXT.md).

## Architecture

```mermaid
flowchart LR
    U["Client / Knife4j"] --> J["Spring Boot API :8081"]
    J --> M["MinIO :9000"]
    J --> P["FastAPI parser :8001"]
    P --> F["PyMuPDF fast path"]
    P --> R["MinerU API :8002"]
    J --> X["PaperParsePostProcessor"]
    X --> D["MySQL papermind"]
    J --> S["Chunk retrieval"]
    S --> L["DashScope"]
```

## Parsing Flow

1. `POST /api/papers/upload-parse` validates and uploads the PDF to MinIO.
2. A `paper` row is created with status `PARSING`.
3. The Java API sends the PDF to the FastAPI parser.
4. FastAPI samples the first pages:
   - Text-rich PDF: parse with PyMuPDF.
   - Text-poor/scanned PDF: parse with MinerU OCR.
5. Java runs `PaperParsePostProcessor`:
   - Cleans text and Unicode ligatures.
   - Classifies sections with rules.
   - Calls the LLM only for low-confidence sections.
   - Adds a missing abstract section when possible.
   - Builds sentence-aware chunks.
   - Deduplicates chunks.
6. Pages, sections, references, and chunks are saved in one transaction.
7. The paper status changes to `PARSED`; failures change it to `FAILED`.

## Prerequisites

- Java 21
- Maven 3.9+
- Python 3.11
- MySQL 8+
- MinIO
- MinerU with its API service
- A DashScope API key for chat and optional LLM section enhancement

## Database

Create the database and all tables:

```bash
mysql -u root -p < src/main/resources/db/schema.sql
```

The important retrieval table is `paper_chunk`. Existing installations created
before the post-processor was added must apply the latest schema and reparse
papers to populate this table.

## Start Services

### 1. MySQL and MinIO

Default local configuration:

```text
MySQL: localhost:3306/papermind
MinIO: http://127.0.0.1:9000
```

Configuration can be overridden with environment variables documented below.

### 2. MinerU API

Start the MinerU API on `127.0.0.1:8002`. The exact command depends on the
installed MinerU version. Verify:

```bash
curl http://127.0.0.1:8002/health
```

Update `pdf-parser-service/application.properties` so `mineru.command`,
`mineru.api-url`, and `mineru.output-dir` match the local machine. The committed
values are Windows development defaults and are not portable.

### 3. Python Parser

```powershell
cd pdf-parser-service
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
.\.venv\Scripts\python.exe -m uvicorn main:app --host 127.0.0.1 --port 8001
```

Verify:

```bash
curl http://127.0.0.1:8001/health
```

### 4. Spring Boot API

Set the DashScope key:

```powershell
$env:DASHSCOPE_API_KEY = "your-api-key"
.\mvnw.cmd spring-boot:run
```

Open Knife4j:

```text
http://localhost:8081/doc.html
```

## Main API

| Method | Path | Purpose |
|---|---|---|
| `POST` | `/api/papers/upload-parse` | Upload and synchronously parse a PDF |
| `GET` | `/api/papers/{paperId}` | Paper metadata and parse status |
| `GET` | `/api/papers/{paperId}/pages` | Cleaned page text |
| `GET` | `/api/papers/{paperId}/sections` | Normalized sections |
| `GET` | `/api/papers/{paperId}/references` | Parsed bibliography entries |
| `POST` | `/api/papers/{paperId}/chat` | Ask a question about the paper |
| `GET` | `/api/papers/{paperId}/tools/content` | Debug keyword retrieval |
| `GET` | `/api/papers/{paperId}/tools/sections` | Debug section retrieval |
| `GET` | `/api/papers/{paperId}/status` | Parsing readiness |

Example chat request:

```json
{
  "question": "这篇论文的创新点是什么？",
  "sessionId": "demo-session"
}
```

## Configuration

| Variable | Default |
|---|---|
| `MYSQL_URL` | `jdbc:mysql://localhost:3306/papermind...` |
| `MYSQL_USERNAME` | `root` |
| `MYSQL_PASSWORD` | `1234` |
| `MINIO_ENDPOINT` | `http://127.0.0.1:9000` |
| `MINIO_ACCESS_KEY` | `minioadmin` |
| `MINIO_SECRET_KEY` | `minioadmin` |
| `MINIO_BUCKET_NAME` | `papers` |
| `PYTHON_PARSER_BASE_URL` | `http://localhost:8001` |
| `DASHSCOPE_API_KEY` | empty |
| `DASHSCOPE_MODEL` | `qwen-plus` |

See `src/main/resources/application.yml` for all timeout and retrieval settings.

## Tests

Run the complete Java test suite:

```powershell
.\mvnw.cmd test
```

If the Windows Maven wrapper cannot start in the current shell, use an installed
Maven binary:

```powershell
mvn test
```

The DashScope integration test is skipped unless a real API key is configured.

## Current Limitations

- Upload parsing is synchronous and may take minutes for scanned PDFs.
- Scanned-PDF routing samples only the first two pages.
- MinerU is invoked through its CLI wrapper even though a persistent API is used
  as the backend.
- Retrieval uses MySQL `LIKE`, section intent rules, and summary cues rather than
  embeddings or a vector database.
- Parser metadata extraction is heuristic and can misidentify unusual titles.
- Figures are represented in the schema but are not yet persisted by the current
  upload flow.
- Existing papers must be reparsed after chunking or cleaning changes.
