-- Run once on databases that already contain reminders.
ALTER TABLE reminders
    ADD COLUMN processing_started_at DATETIME NULL;
