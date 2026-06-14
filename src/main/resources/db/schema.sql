CREATE DATABASE IF NOT EXISTS papermind
    DEFAULT CHARACTER SET utf8mb4
    DEFAULT COLLATE utf8mb4_unicode_ci;

USE papermind;

CREATE TABLE IF NOT EXISTS paper
(
    id                 BIGINT        NOT NULL AUTO_INCREMENT COMMENT 'Primary key',
    file_name          VARCHAR(255)  NOT NULL COMMENT 'Generated storage file name',
    original_file_name VARCHAR(255)  NOT NULL COMMENT 'Original uploaded file name',
    file_md5           CHAR(32)      NOT NULL COMMENT 'PDF MD5',
    file_url           VARCHAR(1024) NOT NULL COMMENT 'MinIO object URL',
    title              VARCHAR(1024) NULL COMMENT 'Paper title',
    abstract_text      LONGTEXT      NULL COMMENT 'Paper abstract',
    authors            TEXT          NULL COMMENT 'Authors as a JSON array string',
    keywords           TEXT          NULL COMMENT 'Keywords as a JSON array string',
    page_count         INT           NULL COMMENT 'Parsed page count',
    parser_type        VARCHAR(20)   NULL COMMENT 'Parser engine: PYMUPDF or MINERU',
    is_scanned         TINYINT(1)    NULL COMMENT 'Whether the PDF was classified as scanned',
    text_length        BIGINT        NULL COMMENT 'Total extracted text length',
    text_density       DECIMAL(12,2) NULL COMMENT 'Average extracted text length per page',
    parse_message      VARCHAR(1024) NULL COMMENT 'Parser decision or failure message',
    parse_status       VARCHAR(20)   NOT NULL COMMENT 'PARSING, PARSED, FAILED',
    created_at         DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at         DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_paper_file_md5 (file_md5),
    KEY idx_paper_parse_status (parse_status),
    KEY idx_paper_created_at (created_at),
    KEY idx_paper_title (title(191))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci
  COMMENT = 'Paper metadata and parsing status';

CREATE TABLE IF NOT EXISTS paper_page
(
    id          BIGINT      NOT NULL AUTO_INCREMENT COMMENT 'Primary key',
    paper_id    BIGINT      NOT NULL COMMENT 'Paper ID',
    page_number INT         NOT NULL COMMENT 'One-based page number',
    text        LONGTEXT    NULL COMMENT 'Extracted page text',
    created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_paper_page_number (paper_id, page_number),
    CONSTRAINT fk_paper_page_paper
        FOREIGN KEY (paper_id) REFERENCES paper (id)
            ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci
  COMMENT = 'Extracted text by PDF page';

CREATE TABLE IF NOT EXISTS paper_section
(
    id                BIGINT        NOT NULL AUTO_INCREMENT COMMENT 'Primary key',
    paper_id          BIGINT        NOT NULL COMMENT 'Paper ID',
    parent_section_id BIGINT        NULL COMMENT 'Parent section ID for nested sections',
    section_type      VARCHAR(50)   NULL COMMENT 'Normalized type such as ABSTRACT or INTRODUCTION',
    title             VARCHAR(1024) NOT NULL COMMENT 'Section heading',
    section_order     INT           NOT NULL COMMENT 'Display order within the paper',
    level             INT           NOT NULL DEFAULT 1 COMMENT 'Heading level, starting at 1',
    start_page        INT           NULL COMMENT 'First page containing the section',
    end_page          INT           NULL COMMENT 'Last page containing the section',
    content           LONGTEXT      NULL COMMENT 'Section text',
    created_at        DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at        DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_paper_section_order (paper_id, section_order),
    KEY idx_section_paper_type (paper_id, section_type),
    KEY idx_section_parent (parent_section_id),
    CONSTRAINT fk_paper_section_paper
        FOREIGN KEY (paper_id) REFERENCES paper (id)
            ON DELETE CASCADE,
    CONSTRAINT fk_paper_section_parent
        FOREIGN KEY (parent_section_id) REFERENCES paper_section (id)
            ON DELETE SET NULL
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci
  COMMENT = 'Structured paper sections for section-level retrieval';

CREATE TABLE IF NOT EXISTS paper_figure
(
    id            BIGINT        NOT NULL AUTO_INCREMENT COMMENT 'Primary key',
    paper_id      BIGINT        NOT NULL COMMENT 'Paper ID',
    page_number   INT           NULL COMMENT 'Page containing the figure',
    figure_number VARCHAR(100)  NULL COMMENT 'Figure label such as Figure 1',
    title         VARCHAR(1024) NULL COMMENT 'Figure title',
    caption       LONGTEXT      NULL COMMENT 'Figure caption',
    object_name   VARCHAR(1024) NOT NULL COMMENT 'MinIO object name',
    image_url     VARCHAR(1024) NOT NULL COMMENT 'Stored image URL',
    image_format  VARCHAR(20)   NULL COMMENT 'Image format such as PNG or JPEG',
    width         INT           NULL COMMENT 'Image width in pixels',
    height        INT           NULL COMMENT 'Image height in pixels',
    figure_order  INT           NOT NULL COMMENT 'Display order within the paper',
    created_at    DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at    DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_paper_figure_order (paper_id, figure_order),
    KEY idx_figure_paper_page (paper_id, page_number),
    CONSTRAINT fk_paper_figure_paper
        FOREIGN KEY (paper_id) REFERENCES paper (id)
            ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci
  COMMENT = 'Figures extracted from papers';

CREATE TABLE IF NOT EXISTS paper_reference
(
    id               BIGINT        NOT NULL AUTO_INCREMENT COMMENT 'Primary key',
    paper_id         BIGINT        NOT NULL COMMENT 'Paper ID',
    reference_number INT           NOT NULL COMMENT 'Reference order in bibliography',
    raw_text         LONGTEXT      NOT NULL COMMENT 'Original reference text',
    title            VARCHAR(1024) NULL COMMENT 'Referenced work title',
    authors          TEXT          NULL COMMENT 'Authors as a JSON array string',
    publication_year INT           NULL COMMENT 'Publication year',
    venue            VARCHAR(1024) NULL COMMENT 'Journal, conference, or publisher',
    doi              VARCHAR(255)  NULL COMMENT 'Digital Object Identifier',
    url              VARCHAR(2048) NULL COMMENT 'External reference URL',
    created_at       DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at       DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_paper_reference_number (paper_id, reference_number),
    KEY idx_reference_doi (doi),
    KEY idx_reference_year (publication_year),
    CONSTRAINT fk_paper_reference_paper
        FOREIGN KEY (paper_id) REFERENCES paper (id)
            ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci
  COMMENT = 'Paper bibliography references';

CREATE TABLE IF NOT EXISTS paper_chunk
(
    id            BIGINT        NOT NULL AUTO_INCREMENT COMMENT 'Primary key',
    paper_id      BIGINT        NOT NULL COMMENT 'Paper ID',
    section_id    BIGINT        NULL COMMENT 'Source paper_section ID',
    section_title VARCHAR(1024) NOT NULL COMMENT 'Non-empty source section title',
    section_type  VARCHAR(50)   NOT NULL COMMENT 'Normalized section type',
    start_page    INT           NOT NULL COMMENT 'First page covered by this chunk',
    end_page      INT           NOT NULL COMMENT 'Last page covered by this chunk',
    content       LONGTEXT      NOT NULL COMMENT 'Chunk text',
    content_clean LONGTEXT      NOT NULL COMMENT 'Normalized text for retrieval and deduplication',
    token_count   INT           NOT NULL COMMENT 'Estimated token count',
    order_index   INT           NOT NULL COMMENT 'Chunk order within the paper',
    source_type   VARCHAR(20)   NOT NULL DEFAULT 'SECTION' COMMENT 'SECTION or PAGE',
    created_at    DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_paper_chunk_order (paper_id, order_index),
    KEY idx_chunk_paper_type (paper_id, section_type),
    KEY idx_chunk_section (section_id),
    CONSTRAINT fk_paper_chunk_paper
        FOREIGN KEY (paper_id) REFERENCES paper (id)
            ON DELETE CASCADE,
    CONSTRAINT fk_paper_chunk_section
        FOREIGN KEY (section_id) REFERENCES paper_section (id)
            ON DELETE SET NULL
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci
  COMMENT = 'Post-processed chunks used by paper question answering';
