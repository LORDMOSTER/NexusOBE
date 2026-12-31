-- Idempotent additive DDL for generated diagrams on figures
-- Keeps schema nullable / default-safe and adds lookup index for repeat cooldown queries.

ALTER TABLE figures ADD COLUMN IF NOT EXISTS generated BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE figures ADD COLUMN IF NOT EXISTS generator_type VARCHAR(32);
ALTER TABLE figures ADD COLUMN IF NOT EXISTS generator_spec TEXT;
ALTER TABLE figures ADD COLUMN IF NOT EXISTS seed BIGINT;
ALTER TABLE figures ADD COLUMN IF NOT EXISTS signature VARCHAR(200);
ALTER TABLE figures ADD COLUMN IF NOT EXISTS facts_source VARCHAR(24);
ALTER TABLE figures ADD COLUMN IF NOT EXISTS edited_after_generation BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE figures ADD COLUMN IF NOT EXISTS computed_json TEXT;

CREATE INDEX IF NOT EXISTS idx_figures_course_signature ON figures (course_id, signature);
CREATE INDEX IF NOT EXISTS idx_figures_course_generated ON figures (course_id, generated, created_at);
