-- These tables reference the existing CRM tables created from User and Lead entities.
-- The matching JPA table names are `users` and `leads`.

CREATE TABLE IF NOT EXISTS lead_insights (
    id BIGINT NOT NULL AUTO_INCREMENT,
    lead_id BIGINT NOT NULL,
    score INT NOT NULL,
    tier VARCHAR(10) NOT NULL,
    score_reasons TEXT NOT NULL,
    next_action TEXT NULL,
    draft_email TEXT NULL,
    raw_notes LONGTEXT NULL,
    source VARCHAR(20) NOT NULL,
    score_source VARCHAR(20) NOT NULL,
    created_at DATETIME NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT chk_lead_insights_score CHECK (score BETWEEN 0 AND 100),
    CONSTRAINT fk_lead_insights_lead
        FOREIGN KEY (lead_id) REFERENCES leads (id)
        ON DELETE CASCADE,
    INDEX idx_lead_insights_lead_created (lead_id, created_at)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS reminders (
    id BIGINT NOT NULL AUTO_INCREMENT,
    lead_id BIGINT NOT NULL,
    assigned_user_id BIGINT NOT NULL,
    due_date DATETIME NOT NULL,
    message TEXT NOT NULL,
    status VARCHAR(20) NOT NULL,
    processing_started_at DATETIME NULL,
    processing_token VARCHAR(36) NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_reminders_lead
        FOREIGN KEY (lead_id) REFERENCES leads (id)
        ON DELETE CASCADE,
    CONSTRAINT fk_reminders_assigned_user
        FOREIGN KEY (assigned_user_id) REFERENCES users (id),
    INDEX idx_reminders_status_due (status, due_date),
    INDEX idx_reminders_assigned_user (assigned_user_id)
) ENGINE=InnoDB;
