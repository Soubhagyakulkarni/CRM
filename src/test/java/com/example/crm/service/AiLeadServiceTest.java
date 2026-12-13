package com.example.crm.service;

import com.example.crm.config.OpenAiProperties;
import com.example.crm.config.RuleBasedScoringProperties;
import com.example.crm.dto.LeadAnalysisOutcome;
import com.example.crm.dto.LeadAnalysisResult;
import com.example.crm.dto.UrgencyLevel;
import com.example.crm.entity.InsightSource;
import com.example.crm.entity.LeadTier;
import com.example.crm.service.llm.LlmClient;
import com.example.crm.service.llm.LlmClientException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.net.SocketTimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit, negative, and validation tests for {@link AiLeadService}.
 */
@ExtendWith(MockitoExtension.class)
class AiLeadServiceTest {

    @Mock
    private LlmClient llmClient;

    private ValidatorFactory validatorFactory;
    private OpenAiProperties openAiProperties;
    private AiLeadService aiLeadService;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper();
        RuleBasedScoringService fallback = new RuleBasedScoringService(new RuleBasedScoringProperties());
        openAiProperties = new OpenAiProperties();
        openAiProperties.setExternalProcessingEnabled(true);
        validatorFactory = Validation.buildDefaultValidatorFactory();
        Validator validator = validatorFactory.getValidator();
        PromptTemplate promptTemplate = new PromptTemplate(objectMapper);
        aiLeadService = new AiLeadService(
                llmClient,
                promptTemplate,
                fallback,
                openAiProperties,
                new AiRequestGuard(),
                validator,
                objectMapper);
    }

    @AfterEach
    void tearDown() {
        validatorFactory.close();
    }

    @Test
    void returnsValidatedAiResultForValidJson() {
        when(llmClient.complete(anyString())).thenReturn("""
                {
                  "name": "Ava Stone",
                  "company": "Northwind",
                  "need": "CRM seats",
                  "budget": 25000,
                  "urgency": "HIGH",
                  "score": 82,
                  "tier": "HOT",
                  "scoreReasons": ["Budget is stated", "Decision is urgent"],
                  "nextAction": "Schedule a discovery call this week.",
                  "draftEmail": "Hello Ava, thank you for the conversation."
                }
                """);

        LeadAnalysisOutcome outcome = aiLeadService.analyzeNotesWithSource(
                "Ava at Northwind needs CRM seats.", true, "sales-user");

        assertEquals(InsightSource.AI, outcome.source());
        LeadAnalysisResult result = outcome.analysis();
        assertEquals("Ava Stone", result.name());
        assertEquals("Northwind", result.company());
        assertEquals("CRM seats", result.need());
        assertEquals(new BigDecimal("25000"), result.budget());
        assertEquals(UrgencyLevel.HIGH, result.urgency());
        assertEquals(82, result.score());
        assertEquals(LeadTier.HOT, result.tier());
        verify(llmClient).complete(anyString());
    }

    @Test
    void usesLocalScoringWithoutExplicitUserConsent() {
        LeadAnalysisOutcome outcome = aiLeadService.analyzeNotesWithSource(
                "Urgent this week; budget $50,000.", false, "sales-user");

        assertEquals(InsightSource.RULE_BASED, outcome.source());
        assertEquals(45, outcome.analysis().score());
        verify(llmClient, never()).complete(anyString());
    }

    @Test
    void usesLocalScoringWhenDeploymentDisablesExternalProcessing() {
        openAiProperties.setExternalProcessingEnabled(false);

        LeadAnalysisOutcome outcome = aiLeadService.analyzeNotesWithSource(
                "Urgent this week; budget $50,000.", true, "sales-user");

        assertEquals(InsightSource.RULE_BASED, outcome.source());
        assertEquals(45, outcome.analysis().score());
        verify(llmClient, never()).complete(anyString());
    }

    @Test
    void localConvenienceOverloadsNeverCallExternalLlm() {
        LeadAnalysisResult directResult = aiLeadService.analyzeNotes("Budget $10,000. No rush.");
        LeadAnalysisOutcome directOutcome = aiLeadService.analyzeNotesWithSource("Budget $10,000. No rush.");

        assertEquals(10, directResult.score());
        assertEquals(InsightSource.RULE_BASED, directOutcome.source());
        assertEquals(10, directOutcome.analysis().score());
        verify(llmClient, never()).complete(anyString());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    void rejectsNullEmptyAndBlankNotesWithoutCallingTheModel(String invalidNotes) {
        assertThrows(IllegalArgumentException.class,
                () -> aiLeadService.analyzeNotesWithSource(invalidNotes, true, "sales-user"));
        verify(llmClient, never()).complete(anyString());
    }

    @Test
    void rejectsNotesExceedingMaximumCharacterLimitWithoutCallingTheModel() {
        String oversizedNotes = "a".repeat(12_001);

        assertThrows(IllegalArgumentException.class,
                () -> aiLeadService.analyzeNotesWithSource(oversizedNotes, true, "sales-user"));
        verify(llmClient, never()).complete(anyString());
    }

    @Test
    void rejectsBlankUsernameWhenExternalProcessingIsAuthorized() {
        assertThrows(IllegalArgumentException.class,
                () -> aiLeadService.analyzeNotesWithSource("Urgent budget $50,000.", true, " "));
        verify(llmClient, never()).complete(anyString());
    }

    @Test
    void fallsBackWhenTheModelReturnsInvalidJson() {
        when(llmClient.complete(anyString())).thenReturn("Here is the result: not JSON");
        String notes = "Urgent this week; ready to buy. Budget: $50,000. Needs a CRM.";

        LeadAnalysisOutcome outcome = aiLeadService.analyzeNotesWithSource(notes, true, "sales-user");

        assertEquals(InsightSource.RULE_BASED, outcome.source());
        LeadAnalysisResult result = outcome.analysis();
        assertNull(result.name());
        assertEquals(new BigDecimal("50000"), result.budget());
        assertEquals(UrgencyLevel.HIGH, result.urgency());
        assertEquals(45, result.score());
        assertEquals(LeadTier.WARM, result.tier());
    }

    @Test
    void fallsBackWhenProviderTimesOut() {
        when(llmClient.complete(anyString())).thenThrow(new LlmClientException(
                "OpenAI request timed out or could not connect.",
                new SocketTimeoutException("Read timed out")));

        LeadAnalysisOutcome outcome = aiLeadService.analyzeNotesWithSource(
                "Urgent this week; budget $100,000; CEO approved.", true, "sales-user");

        assertEquals(InsightSource.RULE_BASED, outcome.source());
        assertEquals(75, outcome.analysis().score());
        assertEquals(LeadTier.HOT, outcome.analysis().tier());
    }

    @Test
    void fallsBackWhenTheProviderFails() {
        when(llmClient.complete(anyString()))
                .thenThrow(new LlmClientException("Provider unavailable."));

        LeadAnalysisOutcome outcome = aiLeadService.analyzeNotesWithSource(
                "No rush; looking for a CRM.", true, "sales-user");

        assertEquals(InsightSource.RULE_BASED, outcome.source());
        assertNull(outcome.analysis().name());
        assertEquals(UrgencyLevel.LOW, outcome.analysis().urgency());
        assertEquals(LeadTier.COLD, outcome.analysis().tier());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void fallsBackWhenModelReturnsBlankResponse(String blankResponse) {
        when(llmClient.complete(anyString())).thenReturn(blankResponse);

        LeadAnalysisOutcome outcome = aiLeadService.analyzeNotesWithSource(
                "Budget $50,000.", true, "sales-user");

        assertEquals(InsightSource.RULE_BASED, outcome.source());
        assertEquals(20, outcome.analysis().score());
    }

    @Test
    void fallsBackWhenModelResponseExceedsSizeLimit() {
        String oversizedJson = "{\"nextAction\":\"" + "x".repeat(20_000) + "\"}";
        when(llmClient.complete(anyString())).thenReturn(oversizedJson);

        LeadAnalysisOutcome outcome = aiLeadService.analyzeNotesWithSource(
                "Budget $50,000.", true, "sales-user");

        assertEquals(InsightSource.RULE_BASED, outcome.source());
    }

    @Test
    void fallsBackWhenModelReturnsUnknownJsonPropertiesOrTrailingTokens() {
        when(llmClient.complete(anyString())).thenReturn("""
                {
                  "name": "Ava Stone",
                  "company": "Northwind",
                  "need": "CRM",
                  "budget": 25000,
                  "urgency": "HIGH",
                  "score": 82,
                  "tier": "HOT",
                  "scoreReasons": ["Urgent"],
                  "nextAction": "Call now.",
                  "draftEmail": "",
                  "unexpectedField": "ignored"
                }
                """);

        LeadAnalysisOutcome unknownPropertyOutcome = aiLeadService.analyzeNotesWithSource(
                "Budget $10,000.", true, "sales-user");
        assertEquals(InsightSource.RULE_BASED, unknownPropertyOutcome.source());

        when(llmClient.complete(anyString())).thenReturn("""
                {
                  "name": "Ava Stone",
                  "company": "Northwind",
                  "need": "CRM",
                  "budget": 25000,
                  "urgency": "HIGH",
                  "score": 82,
                  "tier": "HOT",
                  "scoreReasons": ["Urgent"],
                  "nextAction": "Call now.",
                  "draftEmail": ""
                } trailing-text
                """);

        LeadAnalysisOutcome trailingTokenOutcome = aiLeadService.analyzeNotesWithSource(
                "Budget $10,000.", true, "sales-user");
        assertEquals(InsightSource.RULE_BASED, trailingTokenOutcome.source());
    }

    @Test
    void fallsBackWhenModelOutputViolatesBeanValidationOrTierThresholds() {
        when(llmClient.complete(anyString())).thenReturn("""
                {
                  "name": "Ava Stone",
                  "company": "Northwind",
                  "need": "CRM",
                  "budget": 25000,
                  "urgency": "HIGH",
                  "score": 105,
                  "tier": "HOT",
                  "scoreReasons": ["Too high"],
                  "nextAction": "Call now.",
                  "draftEmail": ""
                }
                """);

        LeadAnalysisOutcome invalidScoreOutcome = aiLeadService.analyzeNotesWithSource(
                "Budget $10,000.", true, "sales-user");
        assertEquals(InsightSource.RULE_BASED, invalidScoreOutcome.source());

        when(llmClient.complete(anyString())).thenReturn("""
                {
                  "name": "Ava Stone",
                  "company": "Northwind",
                  "need": "CRM",
                  "budget": 25000,
                  "urgency": "HIGH",
                  "score": 85,
                  "tier": "COLD",
                  "scoreReasons": ["Mismatched tier"],
                  "nextAction": "Call now.",
                  "draftEmail": ""
                }
                """);

        LeadAnalysisOutcome mismatchedTierOutcome = aiLeadService.analyzeNotesWithSource(
                "Budget $10,000.", true, "sales-user");
        assertEquals(InsightSource.RULE_BASED, mismatchedTierOutcome.source());
    }

    @Test
    void throwsRateLimitExceptionAfterTwelveConsentedRequestsPerMinute() {
        when(llmClient.complete(anyString())).thenReturn("""
                {
                  "name": "Ava Stone",
                  "company": "Northwind",
                  "need": "CRM",
                  "budget": 25000,
                  "urgency": "HIGH",
                  "score": 82,
                  "tier": "HOT",
                  "scoreReasons": ["Urgent"],
                  "nextAction": "Call now.",
                  "draftEmail": ""
                }
                """);

        for (int attempt = 0; attempt < 12; attempt++) {
            assertEquals(InsightSource.AI,
                    aiLeadService.analyzeNotesWithSource("Budget $25,000.", true, "rate-limited-user").source());
        }

        assertThrows(AiRequestLimitException.class,
                () -> aiLeadService.analyzeNotesWithSource("Budget $25,000.", true, "rate-limited-user"));
    }
}
