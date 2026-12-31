-- Idempotent DDL for separating exam edit locks from Exam content @Version
-- and tracking last writer session metadata cleanly without false conflicts.

CREATE TABLE IF NOT EXISTS exam_edit_locks (
    exam_id           BIGINT PRIMARY KEY,
    user_id           BIGINT NOT NULL,
    user_name         VARCHAR(150),
    client_session_id VARCHAR(80),
    expires_at        TIMESTAMP NOT NULL,
    updated_at        TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_exam_edit_locks_expires ON exam_edit_locks (expires_at);

ALTER TABLE exams ADD COLUMN IF NOT EXISTS last_saved_by_user_id BIGINT;
ALTER TABLE exams ADD COLUMN IF NOT EXISTS last_saved_by_name VARCHAR(150);
ALTER TABLE exams ADD COLUMN IF NOT EXISTS last_saved_client_session_id VARCHAR(80);
