package com.example.crm.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.time.LocalDateTime;

/**
 * Stores an AI-generated or rule-based snapshot of recommendations for a lead.
 */
@Entity
@Table(name = "lead_insights")
public class LeadInsight {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lead_id", nullable = false)
    private Lead lead;

    @Min(0)
    @Max(100)
    @Column(nullable = false)
    private Integer score;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private LeadTier tier;

    @Column(name = "score_reasons", nullable = false, columnDefinition = "TEXT")
    private String scoreReasons;

    @Column(name = "next_action", columnDefinition = "TEXT")
    private String nextAction;

    @Column(name = "draft_email", columnDefinition = "TEXT")
    private String draftEmail;

    @Column(name = "raw_notes", columnDefinition = "LONGTEXT")
    private String rawNotes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InsightSource source;

    @Enumerated(EnumType.STRING)
    @Column(name = "score_source", length = 20)
    private InsightSource scoreSource;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /**
     * Required by JPA.
     */
    public LeadInsight() {
    }

    /**
     * Sets the creation timestamp before the insight is first stored.
     */
    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
        if (scoreSource == null) {
            scoreSource = source;
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Lead getLead() {
        return lead;
    }

    public void setLead(Lead lead) {
        this.lead = lead;
    }

    public Integer getScore() {
        return score;
    }

    public void setScore(Integer score) {
        this.score = score;
    }

    public LeadTier getTier() {
        return tier;
    }

    public void setTier(LeadTier tier) {
        this.tier = tier;
    }

    public String getScoreReasons() {
        return scoreReasons;
    }

    public void setScoreReasons(String scoreReasons) {
        this.scoreReasons = scoreReasons;
    }

    public String getNextAction() {
        return nextAction;
    }

    public void setNextAction(String nextAction) {
        this.nextAction = nextAction;
    }

    public String getDraftEmail() {
        return draftEmail;
    }

    public void setDraftEmail(String draftEmail) {
        this.draftEmail = draftEmail;
    }

    public String getRawNotes() {
        return rawNotes;
    }

    public void setRawNotes(String rawNotes) {
        this.rawNotes = rawNotes;
    }

    public InsightSource getSource() {
        return source;
    }

    public void setSource(InsightSource source) {
        this.source = source;
    }

    public InsightSource getScoreSource() {
        return scoreSource;
    }

    public void setScoreSource(InsightSource scoreSource) {
        this.scoreSource = scoreSource;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
