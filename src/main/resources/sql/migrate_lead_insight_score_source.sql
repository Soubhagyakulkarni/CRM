-- Run once on databases that already contain lead_insights.
ALTER TABLE lead_insights
    ADD COLUMN score_source VARCHAR(20) NULL;

UPDATE lead_insights
SET score_source = source
WHERE score_source IS NULL;

ALTER TABLE lead_insights
    MODIFY COLUMN score_source VARCHAR(20) NOT NULL;
