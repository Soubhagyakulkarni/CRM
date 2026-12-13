-- Run once on databases that already contain reminder delivery claims.
ALTER TABLE reminders
    ADD COLUMN processing_token VARCHAR(36) NULL;
