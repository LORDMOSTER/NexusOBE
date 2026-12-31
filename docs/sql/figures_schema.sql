-- Idempotent DDL for Nexus OBE Figures & Course Figure Policy
-- Keeps schema additive, nullable/default-safe, and indexed for query paths.

CREATE TABLE IF NOT EXISTS figures (
    id                BIGSERIAL PRIMARY KEY,
    course_id         VARCHAR(32) NOT NULL,
    title             VARCHAR(200) NOT NULL,
    caption           VARCHAR(400),
    figure_type       VARCHAR(40) NOT NULL DEFAULT 'OTHER',
    source_type       VARCHAR(24) NOT NULL DEFAULT 'UPLOADED',
    file_ref          VARCHAR(500) NOT NULL,
    mime_type         VARCHAR(64) NOT NULL,
    width_px          INTEGER,
    height_px         INTEGER,
    size_bytes        BIGINT,
    sha256            VARCHAR(64),
    drawio_xml        TEXT,
    facts_json        TEXT,
    facts_confirmed   BOOLEAN NOT NULL DEFAULT FALSE,
    unit              INTEGER,
    co_codes_json     TEXT,
    po_codes_json     TEXT,
    k_levels_json     TEXT,
    suggested_asks_json TEXT,
    status            VARCHAR(24) NOT NULL DEFAULT 'DRAFT',
    usable_manually   BOOLEAN NOT NULL DEFAULT TRUE,
    created_by        VARCHAR(80),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_figures_course_status_unit ON figures (course_id, status, unit);
CREATE INDEX IF NOT EXISTS idx_figures_course_sha256 ON figures (course_id, sha256);
CREATE INDEX IF NOT EXISTS idx_figures_course_created ON figures (course_id, created_at);

ALTER TABLE courses ADD COLUMN IF NOT EXISTS figure_policy VARCHAR(32);
ALTER TABLE courses ADD COLUMN IF NOT EXISTS figure_max_per_paper INTEGER;
