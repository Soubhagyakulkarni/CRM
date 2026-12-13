package com.example.crm.service;

import com.example.crm.config.OpenAiProperties;
import com.example.crm.dto.LeadAnalysisOutcome;
import com.example.crm.dto.LeadAnalysisResult;
import com.example.crm.dto.LeadCopilotForm;
import com.example.crm.entity.InsightSource;
import com.example.crm.entity.LeadTier;
import com.example.crm.service.llm.LlmClient;
import com.example.crm.service.llm.LlmClientException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Set;

/**
 * Coordinates AI lead analysis, validates the response, and provides a rule-based fallback.
 */
@Service
public class AiLeadService {

    private static final Logger log = LoggerFactory.getLogger(AiLeadService.class);
    private static final int MAX_NOTES_CHARACTERS = LeadCopilotForm.MAX_RAW_NOTES_LENGTH;
    private static final int MAX_RESPONSE_CHARACTERS = 20_000;
    private static final String DEFAULT_LOCAL_USERNAME = "local";

    private final LlmClient llmClient;
    private final PromptTemplate promptTemplate;
    private final RuleBasedScoringService ruleBasedScoringService;
    private final OpenAiProperties openAiProperties;
    private final AiRequestGuard aiRequestGuard;
    private final Validator validator;
    private final ObjectReader resultReader;

    /**
     * Creates the analysis service with its provider, prompt, and validation dependencies.
     *
     * @param llmClient configured LLM provider client
     * @param promptTemplate prompt builder
     * @param ruleBasedScoringService fallback scorer
     * @param openAiProperties external processing policy and model limits
     * @param aiRequestGuard per-user rate limit and concurrency guard
     * @param validator Bean Validation validator
     * @param objectMapper Jackson mapper
     */
    public AiLeadService(
            LlmClient llmClient,
            PromptTemplate promptTemplate,
            RuleBasedScoringService ruleBasedScoringService,
            OpenAiProperties openAiProperties,
            AiRequestGuard aiRequestGuard,
            Validator validator,
            ObjectMapper objectMapper) {
        this.llmClient = llmClient;
        this.promptTemplate = promptTemplate;
        this.ruleBasedScoringService = ruleBasedScoringService;
        this.openAiProperties = openAiProperties;
        this.aiRequestGuard = aiRequestGuard;
        this.validator = validator;
        this.resultReader = objectMapper.readerFor(LeadAnalysisResult.class)
                .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    /**
     * Analyzes notes with local rule-based scoring and returns only the analysis payload.
     *
     * @param notes call or email notes supplied by the user
     * @return rule-based analysis result
     * @throws IllegalArgumentException when the input is blank or exceeds the supported size
     */
    public LeadAnalysisResult analyzeNotes(String notes) {
        return analyzeNotesWithSource(notes, false, DEFAULT_LOCAL_USERNAME).analysis();
    }

    /**
     * Analyzes notes locally and reports the rule-based source.
     *
     * @param notes call or email notes supplied by the user
     * @return validated analysis and trusted source
     * @throws IllegalArgumentException when the input is blank or exceeds the supported size
     */
    public LeadAnalysisOutcome analyzeNotesWithSource(String notes) {
        return analyzeNotesWithSource(notes, false, DEFAULT_LOCAL_USERNAME);
    }

    /**
     * Analyzes notes only when both the user and deployment allow external processing.
     *
     * @param notes call or email notes supplied by the user
     * @param userConsent whether the user authorized sending notes to the provider
     * @param username authenticated user for rate limiting
     * @return validated analysis and trusted source
     * @throws IllegalArgumentException when {@code notes} is blank or exceeds the character limit,
     *         or when {@code username} is blank during consented external processing
     * @throws AiRequestLimitException when the user or instance AI request limit is reached
     */
    public LeadAnalysisOutcome analyzeNotesWithSource(String notes, boolean userConsent, String username) {
        validateInput(notes);
        if (!userConsent || !openAiProperties.isExternalProcessingEnabled()) {
            return ruleBasedOutcome(notes);
        }

        return aiRequestGuard.execute(username, () -> analyzeWithProvider(notes));
    }

    private LeadAnalysisOutcome analyzeWithProvider(String notes) {
        try {
            String prompt = promptTemplate.createPrompt(notes);
            String response = llmClient.complete(prompt);
            return new LeadAnalysisOutcome(parseAndValidate(response), InsightSource.AI);
        } catch (LlmClientException | JsonProcessingException | InvalidLeadAnalysisResponseException exception) {
            log.warn("AI lead analysis failed validation or provider processing ({}); using rule-based fallback.",
                    exception.getClass().getSimpleName());
            return ruleBasedOutcome(notes);
        }
    }

    private LeadAnalysisOutcome ruleBasedOutcome(String notes) {
        return new LeadAnalysisOutcome(
                ruleBasedScoringService.analyzeNotes(notes),
                InsightSource.RULE_BASED);
    }

    private void validateInput(String notes) {
        if (notes == null || notes.isBlank()) {
            throw new IllegalArgumentException("Notes must not be blank.");
        }
        if (notes.length() > MAX_NOTES_CHARACTERS) {
            throw new IllegalArgumentException(
                    "Notes must not exceed " + MAX_NOTES_CHARACTERS + " characters.");
        }
    }

    private LeadAnalysisResult parseAndValidate(String response) throws JsonProcessingException {
        if (response == null || response.isBlank() || response.length() > MAX_RESPONSE_CHARACTERS) {
            throw new InvalidLeadAnalysisResponseException("AI response was empty or exceeded the size limit.");
        }

        LeadAnalysisResult result = resultReader.readValue(response);
        Set<ConstraintViolation<LeadAnalysisResult>> violations = validator.validate(result);
        if (!violations.isEmpty()) {
            throw new InvalidLeadAnalysisResponseException("AI response did not satisfy the result constraints.");
        }

        LeadTier expectedTier = LeadTier.fromScore(result.score());
        if (result.tier() != expectedTier) {
            throw new InvalidLeadAnalysisResponseException("AI tier did not match the fixed score thresholds.");
        }
        return result;
    }
}
