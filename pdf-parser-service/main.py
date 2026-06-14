import json
import logging
import os
import re
import shlex
import subprocess
import tempfile
import uuid
from dataclasses import dataclass
from pathlib import Path

import fitz
from fastapi import FastAPI, File, HTTPException, UploadFile

app = FastAPI(title="PDF Parser Service")
logger = logging.getLogger("uvicorn.error")

DEBUG_OUTPUT_PATH = Path(__file__).resolve().parent / "target" / "parser-actual.json"
DEFAULT_MINERU_OUTPUT_DIR = Path(__file__).resolve().parent / "target" / "mineru-output"
APPLICATION_PROPERTIES_PATH = Path(__file__).resolve().parent / "application.properties"


def load_application_properties(path: Path) -> dict[str, str]:
    if not path.exists():
        return {}

    properties: dict[str, str] = {}
    for raw_line in path.read_text(encoding="utf-8").splitlines():
        line = raw_line.strip()
        if not line or line.startswith(("#", "!")):
            continue

        separator_index = line.find("=")
        if separator_index < 0:
            separator_index = line.find(":")
        if separator_index < 0:
            continue

        key = line[:separator_index].strip()
        value = line[separator_index + 1 :].strip()
        if key:
            properties[key] = value
    return properties


APPLICATION_PROPERTIES = load_application_properties(APPLICATION_PROPERTIES_PATH)


def get_config_value(property_name: str, environment_name: str, default: str = "") -> str:
    environment_value = os.getenv(environment_name)
    if environment_value is not None:
        return environment_value.strip()
    return APPLICATION_PROPERTIES.get(property_name, default).strip()


MINERU_COMMAND = get_config_value("mineru.command", "MINERU_COMMAND")
MINERU_API_URL = get_config_value("mineru.api-url", "MINERU_API_URL")
MINERU_OUTPUT_DIR = Path(
    get_config_value(
        "mineru.output-dir",
        "MINERU_OUTPUT_DIR",
        str(DEFAULT_MINERU_OUTPUT_DIR),
    )
).expanduser()
MINERU_TIMEOUT_SECONDS = int(
    get_config_value("mineru.timeout-seconds", "MINERU_TIMEOUT_SECONDS", "600")
)

SAMPLE_PAGE_COUNT = 2
MIN_SAMPLE_TEXT_LENGTH = 200
MIN_SAMPLE_TEXT_DENSITY = 100
MAX_SAMPLE_EMPTY_PAGE_RATIO = 0.5

SECTION_TYPES = {
    "abstract": "ABSTRACT",
    "introduction": "INTRODUCTION",
    "related work": "RELATED_WORK",
    "method": "METHOD",
    "methods": "METHODS",
    "methodology": "METHODOLOGY",
    "materials and methods": "MATERIALS_AND_METHODS",
    "experiment": "EXPERIMENT",
    "experiments": "EXPERIMENTS",
    "results": "RESULTS",
    "discussion": "DISCUSSION",
    "conclusion": "CONCLUSION",
    "conclusion and future work": "CONCLUSION",
    "references": "REFERENCES",
    "bibliography": "REFERENCES",
}
SECTION_HEADING_PATTERN = re.compile(
    r"^\s*(?:(\d+(?:\.\d+)*|[IVXLCDM]+)[\s.)-]+)?"
    r"(Abstract|Introduction|Related\s+Work|Methods?|Methodology|"
    r"Materials\s+and\s+Methods|Experiments?|Results|Discussion|"
    r"Conclusions?(?:\s+and\s+Future\s+Work)?|References|Bibliography)"
    r"\s*[:.]?\s*$",
    re.IGNORECASE,
)
REFERENCE_START_PATTERN = re.compile(r"^\s*\[1]\s+")
JOURNAL_PATTERN = re.compile(
    r"\b(PHYSICAL\s+REVIEW|NATURE|SCIENCE|IEEE|SPRINGER|ELSEVIER|"
    r"OPTICS\s+(?:EXPRESS|LETTERS)|JOURNAL|PROCEEDINGS)\b",
    re.IGNORECASE,
)
AFFILIATION_PATTERN = re.compile(
    r"\b(Institute|University|Laboratory|Lab(?:oratory)?|School|Department|"
    r"College|Faculty|Center|Centre|Academy|Hospital)\b",
    re.IGNORECASE,
)
DATE_PATTERN = re.compile(
    r"\b(Received|Revised|Accepted|Published|Submitted|Available online)\b",
    re.IGNORECASE,
)


@dataclass
class Heading:
    title: str
    section_type: str
    level: int
    page_index: int
    line_index: int


@app.get("/health")
def health():
    return {"status": "ok"}


@app.post("/api/pdf/parse")
async def parse_pdf(file: UploadFile = File(...)):
    file_name = file.filename or ""
    if not file_name.lower().endswith(".pdf"):
        raise HTTPException(status_code=400, detail="Only PDF files are supported")

    data = await file.read()
    if not data:
        raise HTTPException(status_code=400, detail="PDF file must not be empty")

    try:
        preflight = inspect_pdf_sample(data)
        if preflight["isScanned"]:
            try:
                result = parse_with_mineru(
                    file_name,
                    data,
                    preflight["pageCount"],
                    "Sample text is insufficient, fallback to MinerU",
                )
            except Exception as exception:
                raise RuntimeError(f"MinerU failed: {exception}") from exception
        else:
            try:
                result = parse_with_pymupdf(
                    file_name,
                    data,
                    preflight["pageCount"],
                    "Sample text is sufficient, parsed by PyMuPDF",
                )
            except Exception as pymupdf_exception:
                parse_message = (
                    "PyMuPDF failed, fallback to MinerU: "
                    f"{truncate_message(str(pymupdf_exception))}"
                )
                try:
                    result = parse_with_mineru(
                        file_name,
                        data,
                        preflight["pageCount"],
                        parse_message,
                    )
                except Exception as mineru_exception:
                    raise RuntimeError(
                        f"{parse_message}; MinerU failed: {mineru_exception}"
                    ) from mineru_exception

        write_debug_result(result)
        logger.info(
            "Parsed PDF %s with %s: scanned=%s, textLength=%d, "
            "textDensity=%.2f, sections=%d",
            file_name,
            result["parserType"],
            result["isScanned"],
            result["textLength"],
            result["textDensity"],
            len(result["sections"]),
        )
        return result
    except HTTPException:
        raise
    except Exception as exception:
        raise HTTPException(
            status_code=500,
            detail=f"PDF parse failed: {str(exception)}",
        ) from exception


def inspect_pdf_sample(data: bytes) -> dict:
    with fitz.open(stream=data, filetype="pdf") as doc:
        page_count = len(doc)
        sample_page_count = min(SAMPLE_PAGE_COUNT, page_count)
        sample_texts = [
            doc[page_index].get_text("text").strip()
            for page_index in range(sample_page_count)
        ]

    sample_text_length = sum(len(text) for text in sample_texts)
    sample_empty_page_count = sum(not text for text in sample_texts)
    sample_text_density = (
        sample_text_length / sample_page_count
        if sample_page_count
        else 0
    )
    sample_empty_page_ratio = (
        sample_empty_page_count / sample_page_count
        if sample_page_count
        else 1
    )
    is_scanned = (
        sample_text_length < MIN_SAMPLE_TEXT_LENGTH
        or sample_text_density < MIN_SAMPLE_TEXT_DENSITY
        or sample_empty_page_ratio >= MAX_SAMPLE_EMPTY_PAGE_RATIO
    )
    logger.info(
        "PDF sample preflight: pages=%d, sampled=%d, textLength=%d, "
        "textDensity=%.2f, emptyPages=%d, emptyRatio=%.2f, scanned=%s",
        page_count,
        sample_page_count,
        sample_text_length,
        sample_text_density,
        sample_empty_page_count,
        sample_empty_page_ratio,
        is_scanned,
    )
    return {
        "pageCount": page_count,
        "isScanned": is_scanned,
    }


def parse_with_pymupdf(
    file_name: str,
    data: bytes,
    page_count: int,
    parse_message: str,
) -> dict:
    with fitz.open(stream=data, filetype="pdf") as doc:
        pages = [
            {
                "pageNumber": page_index + 1,
                "text": page.get_text("text"),
            }
            for page_index, page in enumerate(doc)
        ]

    return build_result_from_pages(
        file_name=file_name,
        pages=pages,
        page_count=page_count,
        parser_type="PYMUPDF",
        is_scanned=False,
        parse_message=parse_message,
    )


def parse_with_mineru(
    file_name: str,
    data: bytes,
    page_count: int,
    parse_message: str,
) -> dict:
    if not MINERU_COMMAND:
        raise RuntimeError("MINERU_COMMAND is not configured")

    MINERU_OUTPUT_DIR.mkdir(parents=True, exist_ok=True)
    request_output_dir = MINERU_OUTPUT_DIR / uuid.uuid4().hex
    request_output_dir.mkdir(parents=True, exist_ok=False)

    with tempfile.TemporaryDirectory(prefix="papermind-mineru-") as temp_dir:
        input_path = Path(temp_dir) / safe_pdf_file_name(file_name)
        input_path.write_bytes(data)
        command = build_mineru_command(input_path, request_output_dir)
        logger.info("Running MinerU command: %s", subprocess.list2cmdline(command))
        completed = subprocess.run(
            command,
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
            env=mineru_subprocess_environment(),
            timeout=MINERU_TIMEOUT_SECONDS,
            check=False,
        )

    if completed.returncode != 0:
        error_output = (completed.stderr or completed.stdout).strip()
        raise RuntimeError(
            f"command exited with code {completed.returncode}: "
            f"{truncate_message(error_output)}"
        )

    pages, source_path = read_mineru_pages(request_output_dir, page_count)
    if not any(page["text"].strip() for page in pages):
        raise RuntimeError("MinerU produced no readable markdown or JSON text")

    logger.info("Loaded MinerU result from %s", source_path)
    return build_result_from_pages(
        file_name=file_name,
        pages=pages,
        page_count=page_count,
        parser_type="MINERU",
        is_scanned=True,
        parse_message=parse_message,
    )


def build_mineru_command(input_path: Path, output_path: Path) -> list[str]:
    arguments = shlex.split(MINERU_COMMAND, posix=os.name != "nt")
    if os.name == "nt":
        arguments = [argument.strip('"') for argument in arguments]

    has_input_placeholder = any("{input}" in argument for argument in arguments)
    has_output_placeholder = any("{output}" in argument for argument in arguments)
    arguments = [
        argument.format(input=str(input_path), output=str(output_path))
        for argument in arguments
    ]
    executable = arguments[0]
    configured_arguments = arguments[1:]
    dynamic_arguments: list[str] = []
    if not has_input_placeholder:
        dynamic_arguments.extend(["-p", str(input_path)])
    if not has_output_placeholder:
        dynamic_arguments.extend(["-o", str(output_path)])
    if MINERU_API_URL and "--api-url" not in arguments:
        dynamic_arguments.extend(["--api-url", MINERU_API_URL])
    return [executable, *dynamic_arguments, *configured_arguments]


def mineru_subprocess_environment() -> dict[str, str]:
    environment = os.environ.copy()
    no_proxy = "localhost,127.0.0.1,::1"
    environment["NO_PROXY"] = no_proxy
    environment["no_proxy"] = no_proxy
    return environment


def read_mineru_pages(output_dir: Path, page_count: int) -> tuple[list[dict], Path]:
    json_files = sorted(
        output_dir.rglob("*.json"),
        key=mineru_json_priority,
    )
    for json_path in json_files:
        pages = pages_from_mineru_json(json_path, page_count)
        if pages and any(page["text"].strip() for page in pages):
            return pages, json_path

    markdown_files = sorted(
        output_dir.rglob("*.md"),
        key=lambda path: path.stat().st_size,
        reverse=True,
    )
    for markdown_path in markdown_files:
        text = markdown_path.read_text(encoding="utf-8", errors="replace").strip()
        if text:
            return pages_from_markdown(text, page_count), markdown_path

    raise RuntimeError(f"no markdown or supported JSON found under {output_dir}")


def mineru_json_priority(path: Path) -> tuple[int, int]:
    name = path.name.lower()
    if "content_list" in name:
        priority = 0
    elif "middle" in name:
        priority = 1
    else:
        priority = 2
    return priority, -path.stat().st_size


def pages_from_mineru_json(json_path: Path, page_count: int) -> list[dict] | None:
    try:
        payload = json.loads(json_path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError):
        return None

    page_texts: dict[int, list[str]] = {}
    collect_mineru_text(payload, page_texts, None)
    if not page_texts:
        return None
    return [
        {
            "pageNumber": page_number,
            "text": "\n".join(page_texts.get(page_number - 1, [])).strip(),
        }
        for page_number in range(1, page_count + 1)
    ]


def collect_mineru_text(
    value,
    page_texts: dict[int, list[str]],
    inherited_page_index: int | None,
) -> None:
    if isinstance(value, list):
        for item in value:
            collect_mineru_text(item, page_texts, inherited_page_index)
        return
    if not isinstance(value, dict):
        return

    page_index = extract_page_index(value, inherited_page_index)
    text = extract_mineru_item_text(value)
    if text and page_index is not None:
        page_texts.setdefault(page_index, []).append(text)

    for key, child in value.items():
        if key not in {"text", "content", "html", "latex", "img_path"}:
            collect_mineru_text(child, page_texts, page_index)


def extract_page_index(value: dict, fallback: int | None) -> int | None:
    for key in ("page_idx", "page_index", "pageIndex"):
        page_index = value.get(key)
        if isinstance(page_index, int):
            return page_index
    page_number = value.get("page_number", value.get("pageNumber"))
    if isinstance(page_number, int):
        return max(0, page_number - 1)
    return fallback


def extract_mineru_item_text(value: dict) -> str:
    item_type = str(value.get("type", "")).lower()
    if item_type in {"image", "figure"}:
        return ""
    for key in ("text", "content", "html", "latex"):
        text = value.get(key)
        if isinstance(text, str) and text.strip():
            return text.strip()
    return ""


def pages_from_markdown(markdown: str, page_count: int) -> list[dict]:
    page_chunks = re.split(
        r"(?im)^\s*(?:<!--\s*page\s*break\s*-->|---\s*page\s+\d+\s*---)\s*$",
        markdown,
    )
    if len(page_chunks) == page_count:
        texts = page_chunks
    else:
        texts = [markdown] + [""] * max(0, page_count - 1)
    return [
        {
            "pageNumber": page_number,
            "text": markdown_to_text(texts[page_number - 1]),
        }
        for page_number in range(1, page_count + 1)
    ]


def markdown_to_text(markdown: str) -> str:
    text = re.sub(r"!\[[^\]]*]\([^)]*\)", "", markdown)
    text = re.sub(r"\[([^\]]+)]\([^)]*\)", r"\1", text)
    text = re.sub(r"(?m)^\s{0,3}#{1,6}\s*", "", text)
    text = re.sub(r"(?m)^\s*[-*_]{3,}\s*$", "", text)
    text = re.sub(r"(?m)^\s*>\s?", "", text)
    return text.strip()


def safe_pdf_file_name(file_name: str) -> str:
    sanitized = re.sub(r'[<>:"/\\|?*\x00-\x1f]', "_", Path(file_name).name)
    return sanitized if sanitized.lower().endswith(".pdf") else f"{sanitized}.pdf"


def truncate_message(message: str, limit: int = 500) -> str:
    if not message:
        return "no error output"
    return message if len(message) <= limit else message[:limit] + "..."


def build_result_from_pages(
    file_name: str,
    pages: list[dict],
    page_count: int,
    parser_type: str,
    is_scanned: bool,
    parse_message: str,
) -> dict:
    page_lines = [
        markdown_to_text(page["text"]).splitlines()
        for page in pages
    ]
    headings = find_section_headings(page_lines)
    add_reference_fallback_heading(page_lines, headings)
    headings.sort(key=lambda heading: (heading.page_index, heading.line_index))
    sections = build_sections(page_lines, headings)
    sections = ensure_section_fallback(sections, pages, page_count)
    text_length = sum(len(page["text"] or "") for page in pages)
    text_density = text_length / page_count if page_count else 0
    return {
        "fileName": file_name,
        "pageCount": page_count,
        "title": extract_title(page_lines, headings),
        "abstractText": extract_abstract_text(page_lines, headings, sections),
        "sections": sections,
        "referencesText": extract_references_text(sections),
        "pages": pages,
        "figures": [],
        "parserType": parser_type,
        "parseEngine": parser_type,
        "isScanned": is_scanned,
        "textLength": text_length,
        "textDensity": round(text_density, 2),
        "parseMessage": parse_message,
    }


def extract_title(page_lines: list[list[str]], headings: list[Heading]) -> str | None:
    if not page_lines:
        return None

    first_heading_line = next(
        (
            heading.line_index
            for heading in headings
            if heading.page_index == 0
        ),
        len(page_lines[0]),
    )
    candidates = []
    search_limit = min(first_heading_line, 30)

    for line_index, raw_line in enumerate(page_lines[0][:search_limit]):
        line = normalize_line(raw_line)
        if not is_title_candidate(line):
            continue
        candidates.append((line_index, line))

    if not candidates:
        return None

    best_start, best_line = max(candidates, key=lambda item: title_score(item[1], item[0]))
    title_parts = [best_line]

    for line_index, line in candidates:
        if line_index <= best_start or line_index > best_start + 2:
            continue
        if line_index != best_start + len(title_parts):
            break
        if len(line) < 12 or len(line.split()) < 2:
            continue
        if len(" ".join(title_parts + [line])) > 240:
            break
        title_parts.append(line)

    return " ".join(title_parts)


def is_title_candidate(line: str) -> bool:
    if not line or len(line) < 12 or len(line) > 200:
        return False
    lowered = line.lower()
    if SECTION_HEADING_PATTERN.match(line):
        return False
    if JOURNAL_PATTERN.search(line) or AFFILIATION_PATTERN.search(line):
        return False
    if DATE_PATTERN.search(line):
        return False
    if any(token in lowered for token in ("@", "doi:", "arxiv:", "http://", "https://")):
        return False
    if lowered.startswith(("keywords", "author", "affiliation", "submitted", "copyright")):
        return False
    if line.isupper():
        return False
    if looks_like_author_line(line):
        return False
    if re.fullmatch(r"[\d\s.,;:/()-]+", line):
        return False
    return True


def title_score(line: str, line_index: int) -> float:
    word_count = len(line.split())
    if word_count < 3 or word_count > 28:
        return -1000

    score = 100
    score -= abs(len(line) - 85) * 0.7
    score -= line_index * 1.5
    if 5 <= word_count <= 18:
        score += 35
    if re.search(r"\b(of|for|with|using|based|via|toward|towards|on|in)\b", line, re.IGNORECASE):
        score += 18
    if any(character.islower() for character in line):
        score += 15
    if line.endswith((".", ";", ",")):
        score -= 25
    return score


def looks_like_author_line(line: str) -> bool:
    if re.search(r"\b(et\s+al\.?|ORCID)\b", line, re.IGNORECASE):
        return True
    if re.search(r"(?:^|\s)[,*†‡]\s*$", line):
        return True
    if re.search(r"\b\d+(?:,\d+)*[,*†‡]?\b", line) and "," in line:
        return True

    words = re.findall(r"[A-Za-z][A-Za-z'-]*", line)
    if not words or len(words) > 18:
        return False
    connectors = {"and", "de", "van", "von", "da", "del"}
    name_like = sum(
        1
        for word in words
        if word.lower() in connectors
        or word[0].isupper()
        or (len(word) == 1 and word.isupper())
    )
    return "," in line and name_like / len(words) > 0.75


def find_section_headings(page_lines: list[list[str]]) -> list[Heading]:
    headings = []

    for page_index, lines in enumerate(page_lines):
        for line_index, raw_line in enumerate(lines):
            line = normalize_line(raw_line)
            match = SECTION_HEADING_PATTERN.match(line)
            if not match:
                continue

            number, title = match.groups()
            # A wrapped body sentence can leave a lowercase word such as
            # "experiments" on its own line. Unnumbered paper headings are
            # normally title-cased or uppercase, so reject that false positive.
            if not number and title[:1].islower():
                continue
            normalized_title = re.sub(r"\s+", " ", title.strip())
            canonical_title = normalized_title.rstrip("s").lower()
            section_type = SECTION_TYPES.get(
                normalized_title.lower(),
                SECTION_TYPES.get(canonical_title, canonical_title.upper()),
            )
            level = number.count(".") + 1 if number and number[0].isdigit() else 1
            headings.append(
                Heading(
                    title=normalized_title,
                    section_type=section_type,
                    level=level,
                    page_index=page_index,
                    line_index=line_index,
                )
            )

    return headings


def add_reference_fallback_heading(
    page_lines: list[list[str]],
    headings: list[Heading],
) -> None:
    if any(heading.section_type == "REFERENCES" for heading in headings):
        return

    for page_index in range(max(0, len(page_lines) // 2), len(page_lines)):
        for line_index, raw_line in enumerate(page_lines[page_index]):
            if REFERENCE_START_PATTERN.match(normalize_line(raw_line)):
                headings.append(
                    Heading(
                        title="References",
                        section_type="REFERENCES",
                        level=1,
                        page_index=page_index,
                        line_index=line_index - 1,
                    )
                )
                return


def build_sections(
    page_lines: list[list[str]],
    headings: list[Heading],
) -> list[dict]:
    sections = []

    for section_order, heading in enumerate(headings, start=1):
        next_heading = headings[section_order] if section_order < len(headings) else None
        content_lines = collect_lines_between(page_lines, heading, next_heading)
        end_page = next_heading.page_index + 1 if next_heading else len(page_lines)

        content = (
            join_reference_lines(content_lines)
            if heading.section_type == "REFERENCES"
            else join_content_lines(content_lines)
        )
        sections.append({
            "title": heading.title,
            "sectionType": heading.section_type,
            "sectionOrder": section_order,
            "level": heading.level,
            "startPage": heading.page_index + 1,
            "endPage": end_page,
            "content": content,
        })

    return sections


def ensure_section_fallback(
    sections: list[dict],
    pages: list[dict],
    page_count: int,
) -> list[dict]:
    full_text = "\n\n".join(
        page["text"].strip()
        for page in pages
        if page.get("text") and page["text"].strip()
    )
    if not full_text:
        return sections

    has_body_section = any(
        section["sectionType"] not in {"ABSTRACT", "REFERENCES"}
        and section.get("content", "").strip()
        for section in sections
    )
    if sections and has_body_section:
        return sections

    fallback = {
        "title": "Full Text",
        "sectionType": "FULL_TEXT",
        "sectionOrder": 1,
        "level": 1,
        "startPage": 1,
        "endPage": page_count,
        "content": full_text,
    }
    if not sections:
        return [fallback]

    result = [fallback]
    for section_order, section in enumerate(sections, start=2):
        result.append({
            **section,
            "sectionOrder": section_order,
        })
    return result


def collect_lines_between(
    page_lines: list[list[str]],
    heading: Heading,
    next_heading: Heading | None,
) -> list[str]:
    content = []
    final_page_index = next_heading.page_index if next_heading else len(page_lines) - 1

    for page_index in range(heading.page_index, final_page_index + 1):
        start_line = heading.line_index + 1 if page_index == heading.page_index else 0
        end_line = (
            next_heading.line_index
            if next_heading and page_index == next_heading.page_index
            else len(page_lines[page_index])
        )
        content.extend(page_lines[page_index][start_line:end_line])

    return content


def join_content_lines(lines: list[str]) -> str:
    paragraphs = []
    current = []

    for raw_line in lines:
        line = normalize_line(raw_line)
        if not line:
            if current:
                paragraphs.append(" ".join(current))
                current = []
            continue
        current.append(line)

    if current:
        paragraphs.append(" ".join(current))

    return "\n\n".join(paragraphs).strip()


def join_reference_lines(lines: list[str]) -> str:
    return "\n".join(
        line
        for line in (normalize_line(raw_line) for raw_line in lines)
        if line
    ).strip()


def extract_abstract_text(
    page_lines: list[list[str]],
    headings: list[Heading],
    sections: list[dict],
) -> str | None:
    abstract_section = next(
        (
            section
            for section in sections
            if section["sectionType"] == "ABSTRACT"
        ),
        None,
    )
    if abstract_section and abstract_section["content"]:
        return abstract_section["content"]
    return infer_abstract_text(page_lines, headings)


def infer_abstract_text(
    page_lines: list[list[str]],
    headings: list[Heading],
) -> str | None:
    if not page_lines:
        return None

    first_body_heading = next(
        (
            heading
            for heading in headings
            if heading.section_type not in {"ABSTRACT", "REFERENCES"}
        ),
        None,
    )
    end_line = (
        first_body_heading.line_index
        if first_body_heading and first_body_heading.page_index == 0
        else len(page_lines[0])
    )
    candidate_lines = page_lines[0][:end_line]

    date_index = next(
        (
            index
            for index, line in enumerate(candidate_lines)
            if DATE_PATTERN.search(normalize_line(line))
        ),
        None,
    )
    start_index = date_index + 1 if date_index is not None else 0
    filtered = []

    for raw_line in candidate_lines[start_index:]:
        line = normalize_line(raw_line)
        if not line:
            continue
        if line.lower().startswith(("doi:", "keywords:", "index terms")):
            break
        if JOURNAL_PATTERN.search(line) or AFFILIATION_PATTERN.search(line):
            continue
        if DATE_PATTERN.search(line) or looks_like_author_line(line):
            continue
        if re.fullmatch(r"\d{4}-\d+(?:-\d+)?", line):
            continue
        filtered.append(line)

    text = join_wrapped_lines(filtered)
    if len(text) < 200 or len(text.split()) < 35:
        return None
    return text


def join_wrapped_lines(lines: list[str]) -> str:
    text = ""
    for line in lines:
        if not text:
            text = line
        elif text.endswith("-") and line and line[0].islower():
            text = text[:-1] + line
        else:
            text += " " + line
    return normalize_line(text)


def extract_references_text(sections: list[dict]) -> str | None:
    references_section = next(
        (
            section
            for section in sections
            if section["sectionType"] == "REFERENCES"
        ),
        None,
    )
    return references_section["content"] if references_section else None


def normalize_line(line: str) -> str:
    return re.sub(r"\s+", " ", line).strip()


def write_debug_result(result: dict) -> None:
    try:
        DEBUG_OUTPUT_PATH.parent.mkdir(parents=True, exist_ok=True)
        DEBUG_OUTPUT_PATH.write_text(
            json.dumps(result, ensure_ascii=False, indent=2),
            encoding="utf-8",
        )
    except OSError:
        logger.exception("Failed to write parser debug output to %s", DEBUG_OUTPUT_PATH)
