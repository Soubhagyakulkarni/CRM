package com.example.crm.service;

import com.example.crm.config.RuleBasedScoringProperties;
import com.example.crm.dto.LeadAnalysisResult;
import com.example.crm.dto.LeadScoringInput;
import com.example.crm.dto.UrgencyLevel;
import com.example.crm.entity.LeadTier;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Scores a lead using explainable rules, so offline demos need no AI provider.
 */
@Service
public class RuleBasedScoringService {

    private static final int MAX_SCORE = 100;
    private static final int MAX_BUDGET_PRECISION = 12;
    private static final int MAX_BUDGET_SCALE = 2;
    private static final String NEXT_ACTION_HIGH_URGENCY =
            "Contact the lead promptly to confirm requirements and timing.";
    private static final String NEXT_ACTION_DEFAULT =
            "Confirm the lead's requirements, budget, and preferred follow-up date.";

    private static final Pattern BUDGET_PATTERN = Pattern.compile(
            "(?i)(?:\\$\\s*|\\b(?:budget|usd)\\s*(?:is|of|:)?\\s*\\$?\\s*)"
                    + "((?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d{1,2})?)(?![\\d,]|[A-Za-z]|\\.\\d)");
    private static final Pattern URGENCY_PATTERN = Pattern.compile(
            "\\b(this\\s+week|urgent|asap)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern DECISION_MAKER_PATTERN = Pattern.compile(
            "\\b(decision[- ]maker|budget owner|approver|ceo|cfo|vp|director|founder)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LOW_URGENCY_PATTERN = Pattern.compile(
            "\\b(no rush|not urgent|no immediate timeline)\\b", Pattern.CASE_INSENSITIVE);

    private final RuleBasedScoringProperties scoringProperties;

    /**
     * Creates the rule scorer using weights loaded from application properties.
     *
     * @param scoringProperties configured scoring bands and weights
     */
    public RuleBasedScoringService(RuleBasedScoringProperties scoringProperties) {
        this.scoringProperties = scoringProperties;
    }

    /**
     * Scores a lead using the facts available to the CRM. Unknown facts earn no points.
     *
     * @param input budget, notes, decision-maker flag, contact age, and interaction count
     * @return bounded score, tier, and a reason for every scoring factor
     * @throws NullPointerException when {@code input} is {@code null}
     * @throws IllegalArgumentException when numeric input values are out of range
     */
    public LeadAnalysisResult scoreLead(LeadScoringInput input) {
        return scoreLead(input, null);
    }

    /**
     * Recalculates a reviewed lead using the final user-edited scoring fields.
     *
     * @param budget final budget entered in the form
     * @param notes original notes used for decision-maker evidence
     * @param urgency final urgency selected in the form
     * @return deterministic score for the saved lead values
     * @throws NullPointerException when {@code urgency} is {@code null}
     * @throws IllegalArgumentException when {@code budget} violates precision, scale, or non-negative bounds
     */
    public LeadAnalysisResult scoreReviewedLead(BigDecimal budget, String notes, UrgencyLevel urgency) {
        String safeNotes = notes == null ? "" : notes;
        return scoreLead(new LeadScoringInput(
                budget,
                safeNotes,
                containsDecisionMakerSignal(safeNotes),
                null,
                0), Objects.requireNonNull(urgency, "Urgency must be provided."));
    }

    /**
     * Preserves the AI fallback entry point while scoring the signals available in free-text notes.
     *
     * @param notes call or email notes
     * @return rule-based lead analysis
     * @throws IllegalArgumentException when {@code notes} is blank or contains an invalid budget
     */
    public LeadAnalysisResult analyzeNotes(String notes) {
        if (notes == null || notes.isBlank()) {
            throw new IllegalArgumentException("Notes must not be blank.");
        }
        return scoreLead(new LeadScoringInput(
                extractBudget(notes),
                notes,
                containsDecisionMakerSignal(notes),
                null,
                0));
    }

    private LeadAnalysisResult scoreLead(LeadScoringInput input, UrgencyLevel urgencyOverride) {
        Objects.requireNonNull(input, "Scoring input must not be null.");
        validateInput(input);

        String notes = input.notes() == null ? "" : input.notes();
        List<String> reasons = new ArrayList<>();
        int weightedScore = 0;

        // Each factor adds only its configured points; missing evidence contributes zero.
        ScoreFactor budgetFactor = evaluateBudget(input.budget());
        weightedScore += budgetFactor.points();
        reasons.add(budgetFactor.reason());

        UrgencyEvaluation urgency = evaluateUrgency(notes, urgencyOverride);
        weightedScore += urgency.points();
        reasons.add(urgency.reason());

        ScoreFactor decisionMakerFactor = evaluateDecisionMaker(input.decisionMakerMentioned());
        weightedScore += decisionMakerFactor.points();
        reasons.add(decisionMakerFactor.reason());

        ScoreFactor contactAgeFactor = evaluateContactAge(input.daysSinceLastContact());
        weightedScore += contactAgeFactor.points();
        reasons.add(contactAgeFactor.reason());

        ScoreFactor interactionFactor = evaluateInteractions(input.previousInteractions());
        weightedScore += interactionFactor.points();
        reasons.add(interactionFactor.reason());

        // The cap keeps a lead score within the promised 0–100 range.
        int score = Math.min(weightedScore, MAX_SCORE);
        if (weightedScore > MAX_SCORE) {
            reasons.add("Weighted total " + weightedScore + " was capped at " + MAX_SCORE + ".");
        }

        String nextAction = urgency.level() == UrgencyLevel.HIGH
                ? NEXT_ACTION_HIGH_URGENCY
                : NEXT_ACTION_DEFAULT;

        return new LeadAnalysisResult(
                null,
                null,
                null,
                input.budget(),
                urgency.level(),
                score,
                LeadTier.fromScore(score),
                List.copyOf(reasons),
                nextAction,
                "");
    }

    private void validateInput(LeadScoringInput input) {
        if (input.budget() != null && input.budget().signum() < 0) {
            throw new IllegalArgumentException("Budget must not be negative.");
        }
        if (input.budget() != null
                && (input.budget().precision() > MAX_BUDGET_PRECISION
                || input.budget().scale() > MAX_BUDGET_SCALE)) {
            throw new IllegalArgumentException("Budget must fit a 12-digit value with at most two decimals.");
        }
        if (input.daysSinceLastContact() != null && input.daysSinceLastContact() < 0) {
            throw new IllegalArgumentException("Days since last contact must not be negative.");
        }
        if (input.previousInteractions() < 0) {
            throw new IllegalArgumentException("Previous interactions must not be negative.");
        }
    }

    private ScoreFactor evaluateBudget(BigDecimal budget) {
        if (budget == null) {
            return new ScoreFactor(0, "No budget was supplied: +0 points.");
        }

        int points;
        String band;
        if (budget.compareTo(scoringProperties.getLargeBudgetThreshold()) >= 0) {
            points = scoringProperties.getLargeBudgetPoints();
            band = "large";
        } else if (budget.compareTo(scoringProperties.getMediumBudgetThreshold()) >= 0) {
            points = scoringProperties.getMediumBudgetPoints();
            band = "medium";
        } else if (budget.compareTo(scoringProperties.getSmallBudgetThreshold()) >= 0) {
            points = scoringProperties.getSmallBudgetPoints();
            band = "small";
        } else {
            points = 0;
            band = "below the first threshold";
        }

        String reason = "Budget " + budget.toPlainString() + " is in the " + band
                + " band: +" + points + " points.";
        return new ScoreFactor(points, reason);
    }

    private UrgencyEvaluation evaluateUrgency(String notes, UrgencyLevel urgencyOverride) {
        String urgencyKeyword = findUrgencyKeyword(notes);
        UrgencyLevel level;
        if (urgencyOverride != null) {
            level = urgencyOverride;
        } else if (urgencyKeyword != null) {
            level = UrgencyLevel.HIGH;
        } else {
            level = hasLowUrgencySignal(notes) ? UrgencyLevel.LOW : UrgencyLevel.UNKNOWN;
        }

        int points = level == UrgencyLevel.HIGH ? scoringProperties.getUrgentPoints() : 0;
        String reason;
        if (urgencyOverride != null) {
            reason = "Reviewed urgency marked " + level + ": +" + points + " points.";
        } else if (urgencyKeyword != null) {
            reason = "Urgency keyword \"" + urgencyKeyword + "\": +" + points + " points.";
        } else {
            reason = "No urgent keyword (this week, urgent, ASAP) found: +0 points.";
        }
        return new UrgencyEvaluation(level, points, reason);
    }

    private ScoreFactor evaluateDecisionMaker(boolean decisionMakerMentioned) {
        if (!decisionMakerMentioned) {
            return new ScoreFactor(0, "No decision-maker is mentioned: +0 points.");
        }
        int points = scoringProperties.getDecisionMakerPoints();
        return new ScoreFactor(points, "A decision-maker is mentioned: +" + points + " points.");
    }

    private ScoreFactor evaluateContactAge(Integer daysSinceLastContact) {
        if (daysSinceLastContact == null) {
            return new ScoreFactor(0, "Last-contact date is unknown: +0 points.");
        }
        if (daysSinceLastContact <= scoringProperties.getRecentContactDays()) {
            int points = scoringProperties.getRecentContactPoints();
            return new ScoreFactor(points,
                    "Last contact was " + daysSinceLastContact + " days ago (recent): +" + points + " points.");
        }
        if (daysSinceLastContact <= scoringProperties.getAgingContactDays()) {
            int points = scoringProperties.getAgingContactPoints();
            return new ScoreFactor(points,
                    "Last contact was " + daysSinceLastContact + " days ago: +" + points + " points.");
        }
        return new ScoreFactor(0,
                "Last contact was " + daysSinceLastContact + " days ago (stale): +0 points.");
    }

    private ScoreFactor evaluateInteractions(int previousInteractions) {
        long rawPoints = (long) previousInteractions * scoringProperties.getInteractionPointsEach();
        int points = (int) Math.min(rawPoints, scoringProperties.getInteractionPointsCap());
        return new ScoreFactor(points,
                "Previous interactions (" + previousInteractions + "): +" + points + " points.");
    }

    private boolean containsDecisionMakerSignal(String notes) {
        return DECISION_MAKER_PATTERN.matcher(notes).find();
    }

    private String findUrgencyKeyword(String notes) {
        Matcher matcher = URGENCY_PATTERN.matcher(notes);
        return matcher.find() ? matcher.group(1).toLowerCase(Locale.ROOT) : null;
    }

    private boolean hasLowUrgencySignal(String notes) {
        return LOW_URGENCY_PATTERN.matcher(notes).find();
    }

    private BigDecimal extractBudget(String notes) {
        Matcher matcher = BUDGET_PATTERN.matcher(notes);
        if (!matcher.find()) {
            return null;
        }
        try {
            BigDecimal amount = new BigDecimal(matcher.group(1).replace(",", ""));
            if (amount.precision() > MAX_BUDGET_PRECISION) {
                throw new IllegalArgumentException("Budget in notes exceeds the supported precision.");
            }
            return amount;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Budget in notes has an invalid number format.", exception);
        }
    }

    private record ScoreFactor(int points, String reason) {
    }

    private record UrgencyEvaluation(UrgencyLevel level, int points, String reason) {
    }
}
