-- Additive, idempotent migration for exam paper layout density (NORMAL | COMPACT | TIGHT)
ALTER TABLE exams
    ADD COLUMN IF NOT EXISTS layout_density VARCHAR(16) DEFAULT 'NORMAL';

UPDATE exams
SET layout_density = 'NORMAL'
WHERE layout_density IS NULL OR TRIM(layout_density) = '';
