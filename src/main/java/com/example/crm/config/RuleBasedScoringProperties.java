package com.example.crm.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;

/**
 * Weights and boundaries for the offline lead-scoring rules.
 */
@Validated
@ConfigurationProperties(prefix = "crm.lead-scoring")
public class RuleBasedScoringProperties {

    @DecimalMin("0.0")
    @Digits(integer = 12, fraction = 2)
    private BigDecimal smallBudgetThreshold = new BigDecimal("10000");

    @DecimalMin("0.0")
    @Digits(integer = 12, fraction = 2)
    private BigDecimal mediumBudgetThreshold = new BigDecimal("50000");

    @DecimalMin("0.0")
    @Digits(integer = 12, fraction = 2)
    private BigDecimal largeBudgetThreshold = new BigDecimal("100000");

    @Min(0)
    @Max(100)
    private int smallBudgetPoints = 10;

    @Min(0)
    @Max(100)
    private int mediumBudgetPoints = 20;

    @Min(0)
    @Max(100)
    private int largeBudgetPoints = 30;

    @Min(0)
    @Max(100)
    private int urgentPoints = 25;

    @Min(0)
    @Max(100)
    private int decisionMakerPoints = 20;

    @Min(0)
    private int recentContactDays = 7;

    @Min(0)
    @Max(100)
    private int recentContactPoints = 15;

    @Min(0)
    private int agingContactDays = 30;

    @Min(0)
    @Max(100)
    private int agingContactPoints = 8;

    @Min(0)
    @Max(100)
    private int interactionPointsEach = 4;

    @Min(0)
    @Max(100)
    private int interactionPointsCap = 20;

    public BigDecimal getSmallBudgetThreshold() {
        return smallBudgetThreshold;
    }

    public void setSmallBudgetThreshold(BigDecimal smallBudgetThreshold) {
        this.smallBudgetThreshold = smallBudgetThreshold;
    }

    public BigDecimal getMediumBudgetThreshold() {
        return mediumBudgetThreshold;
    }

    public void setMediumBudgetThreshold(BigDecimal mediumBudgetThreshold) {
        this.mediumBudgetThreshold = mediumBudgetThreshold;
    }

    public BigDecimal getLargeBudgetThreshold() {
        return largeBudgetThreshold;
    }

    public void setLargeBudgetThreshold(BigDecimal largeBudgetThreshold) {
        this.largeBudgetThreshold = largeBudgetThreshold;
    }

    public int getSmallBudgetPoints() {
        return smallBudgetPoints;
    }

    public void setSmallBudgetPoints(int smallBudgetPoints) {
        this.smallBudgetPoints = smallBudgetPoints;
    }

    public int getMediumBudgetPoints() {
        return mediumBudgetPoints;
    }

    public void setMediumBudgetPoints(int mediumBudgetPoints) {
        this.mediumBudgetPoints = mediumBudgetPoints;
    }

    public int getLargeBudgetPoints() {
        return largeBudgetPoints;
    }

    public void setLargeBudgetPoints(int largeBudgetPoints) {
        this.largeBudgetPoints = largeBudgetPoints;
    }

    public int getUrgentPoints() {
        return urgentPoints;
    }

    public void setUrgentPoints(int urgentPoints) {
        this.urgentPoints = urgentPoints;
    }

    public int getDecisionMakerPoints() {
        return decisionMakerPoints;
    }

    public void setDecisionMakerPoints(int decisionMakerPoints) {
        this.decisionMakerPoints = decisionMakerPoints;
    }

    public int getRecentContactDays() {
        return recentContactDays;
    }

    public void setRecentContactDays(int recentContactDays) {
        this.recentContactDays = recentContactDays;
    }

    public int getRecentContactPoints() {
        return recentContactPoints;
    }

    public void setRecentContactPoints(int recentContactPoints) {
        this.recentContactPoints = recentContactPoints;
    }

    public int getAgingContactDays() {
        return agingContactDays;
    }

    public void setAgingContactDays(int agingContactDays) {
        this.agingContactDays = agingContactDays;
    }

    public int getAgingContactPoints() {
        return agingContactPoints;
    }

    public void setAgingContactPoints(int agingContactPoints) {
        this.agingContactPoints = agingContactPoints;
    }

    public int getInteractionPointsEach() {
        return interactionPointsEach;
    }

    public void setInteractionPointsEach(int interactionPointsEach) {
        this.interactionPointsEach = interactionPointsEach;
    }

    public int getInteractionPointsCap() {
        return interactionPointsCap;
    }

    public void setInteractionPointsCap(int interactionPointsCap) {
        this.interactionPointsCap = interactionPointsCap;
    }

    /**
     * Ensures the budget bands are strictly increasing.
     *
     * @return true when all budget bands are in ascending order
     */
    @AssertTrue(message = "Budget thresholds must be strictly increasing")
    public boolean isBudgetThresholdOrderValid() {
        return smallBudgetThreshold != null
                && mediumBudgetThreshold != null
                && largeBudgetThreshold != null
                && smallBudgetThreshold.compareTo(mediumBudgetThreshold) < 0
                && mediumBudgetThreshold.compareTo(largeBudgetThreshold) < 0;
    }

    /**
     * Ensures the recent-contact band ends before the aging-contact band.
     *
     * @return true when contact-age boundaries are in ascending order
     */
    @AssertTrue(message = "Aging contact days must be greater than recent contact days")
    public boolean isContactBoundaryOrderValid() {
        return agingContactDays > recentContactDays;
    }
}
