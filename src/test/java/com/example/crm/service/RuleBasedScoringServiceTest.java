package com.example.crm.service;

import com.example.crm.config.RuleBasedScoringProperties;
import com.example.crm.dto.LeadAnalysisResult;
import com.example.crm.dto.LeadScoringInput;
import com.example.crm.dto.UrgencyLevel;
import com.example.crm.entity.LeadTier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit, negative, and validation tests for {@link RuleBasedScoringService}.
 */
class RuleBasedScoringServiceTest {

    private RuleBasedScoringProperties properties;
    private RuleBasedScoringService scoringService;

    @BeforeEach
    void setUp() {
        properties = new RuleBasedScoringProperties();
        scoringService = new RuleBasedScoringService(properties);
    }

    @Test
    void addsConfiguredPointsForAllSignalsAndCapsAtOneHundred() {
        LeadScoringInput input = new LeadScoringInput(
                new BigDecimal("150000"),
                "The buyer needs this this week. ASAP.",
                true,
                3,
                10);

        LeadAnalysisResult result = scoringService.scoreLead(input);

        assertEquals(100, result.score());
        assertEquals(LeadTier.HOT, result.tier());
        assertEquals(6, result.scoreReasons().size());
        assertTrue(result.scoreReasons().get(0).contains("+30 points"));
        assertTrue(result.scoreReasons().get(1).contains("+25 points"));
        assertTrue(result.scoreReasons().get(2).contains("+20 points"));
        assertTrue(result.scoreReasons().get(3).contains("+15 points"));
        assertTrue(result.scoreReasons().get(4).contains("+20 points"));
        assertTrue(result.scoreReasons().get(5).contains("capped at 100"));
        assertEquals("Contact the lead promptly to confirm requirements and timing.", result.nextAction());
    }

    @Test
    void appliesConfiguredWeightsAndReturnsReasonsForEachFactor() {
        properties.setSmallBudgetPoints(5);
        properties.setUrgentPoints(12);
        scoringService = new RuleBasedScoringService(properties);

        LeadAnalysisResult result = scoringService.scoreLead(new LeadScoringInput(
                new BigDecimal("10000"),
                "Customer asked for help ASAP.",
                false,
                null,
                0));

        assertEquals(17, result.score());
        assertEquals(LeadTier.COLD, result.tier());
        assertEquals(5, result.scoreReasons().size());
        assertTrue(result.scoreReasons().get(0).contains("+5 points"));
        assertTrue(result.scoreReasons().get(1).contains("+12 points"));
    }

    @Test
    void givesNoPointsForUnknownOrStaleSignals() {
        LeadAnalysisResult result = scoringService.scoreLead(new LeadScoringInput(
                new BigDecimal("9999.99"),
                "",
                false,
                45,
                0));

        assertEquals(0, result.score());
        assertEquals(LeadTier.COLD, result.tier());
        assertEquals(5, result.scoreReasons().size());
        assertTrue(result.scoreReasons().stream().allMatch(reason -> reason.contains("+0 points")));
        assertEquals("Confirm the lead's requirements, budget, and preferred follow-up date.", result.nextAction());
    }

    @Test
    void scoresModerateContactAgeAndCapsInteractionPoints() {
        LeadAnalysisResult result = scoringService.scoreLead(new LeadScoringInput(
                null,
                "",
                false,
                20,
                8));

        assertEquals(28, result.score());
        assertTrue(result.scoreReasons().get(3).contains("+8 points"));
        assertTrue(result.scoreReasons().get(4).contains("+20 points"));
    }

    @Test
    void classifiesAtTheSpecifiedTierBoundaries() {
        assertEquals(LeadTier.COLD, LeadTier.fromScore(0));
        assertEquals(LeadTier.COLD, LeadTier.fromScore(39));
        assertEquals(LeadTier.WARM, LeadTier.fromScore(40));
        assertEquals(LeadTier.WARM, LeadTier.fromScore(69));
        assertEquals(LeadTier.HOT, LeadTier.fromScore(70));
        assertEquals(LeadTier.HOT, LeadTier.fromScore(100));
        assertThrows(IllegalArgumentException.class, () -> LeadTier.fromScore(-1));
        assertThrows(IllegalArgumentException.class, () -> LeadTier.fromScore(101));
    }

    @Test
    void analyzesNotesForBudgetUrgencyAndDecisionMakerWithoutInventingIdentityFields() {
        LeadAnalysisResult result = scoringService.analyzeNotes(
                "Spoke with the CFO; budget is $125,000.50 and rollout is urgent.");

        assertNull(result.name());
        assertNull(result.company());
        assertNull(result.need());
        assertEquals(new BigDecimal("125000.50"), result.budget());
        assertEquals(UrgencyLevel.HIGH, result.urgency());
        assertEquals(75, result.score());
        assertEquals(LeadTier.HOT, result.tier());
    }

    @Test
    void detectsLowUrgencySignalInNotes() {
        LeadAnalysisResult result = scoringService.analyzeNotes(
                "Budget USD 15,000; no immediate timeline for purchase.");

        assertEquals(new BigDecimal("15000"), result.budget());
        assertEquals(UrgencyLevel.LOW, result.urgency());
        assertEquals(10, result.score());
        assertEquals(LeadTier.COLD, result.tier());
    }

    @Test
    void recalculatesReviewedLeadWithUrgencyOverrideAndPreservesDecisionMakerSignal() {
        LeadAnalysisResult result = scoringService.scoreReviewedLead(
                new BigDecimal("50000"),
                "Initial note from the VP of Operations.",
                UrgencyLevel.HIGH);

        assertEquals(UrgencyLevel.HIGH, result.urgency());
        assertEquals(65, result.score());
        assertEquals(LeadTier.WARM, result.tier());
        assertTrue(result.scoreReasons().get(1).contains("Reviewed urgency marked HIGH: +25 points."));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\n\t"})
    void analyzeNotesRejectsNullEmptyAndBlankInputs(String invalidNotes) {
        assertThrows(IllegalArgumentException.class, () -> scoringService.analyzeNotes(invalidNotes));
    }

    @Test
    void analyzeNotesRejectsBudgetExceedingTwelveDigits() {
        assertThrows(IllegalArgumentException.class,
                () -> scoringService.analyzeNotes("Budget is $1234567890123."));
    }

    @Test
    void rejectsNullAndOutOfBoundsScoringInputs() {
        assertThrows(NullPointerException.class, () -> scoringService.scoreLead(null));
        assertThrows(NullPointerException.class,
                () -> scoringService.scoreReviewedLead(new BigDecimal("10000"), "notes", null));
        assertThrows(IllegalArgumentException.class, () -> scoringService.scoreLead(
                new LeadScoringInput(new BigDecimal("-0.01"), "", false, null, 0)));
        assertThrows(IllegalArgumentException.class, () -> scoringService.scoreLead(
                new LeadScoringInput(new BigDecimal("100.123"), "", false, null, 0)));
        assertThrows(IllegalArgumentException.class, () -> scoringService.scoreLead(
                new LeadScoringInput(new BigDecimal("1234567890123"), "", false, null, 0)));
        assertThrows(IllegalArgumentException.class, () -> scoringService.scoreLead(
                new LeadScoringInput(null, "", false, -1, 0)));
        assertThrows(IllegalArgumentException.class, () -> scoringService.scoreLead(
                new LeadScoringInput(null, "", false, null, -1)));
    }
}
