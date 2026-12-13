package com.example.crm.service.llm;

/**
 * Provider-independent interface for completing a prompt with an LLM.
 */
public interface LlmClient {

    /**
     * Sends a prompt to the configured language model.
     *
     * @param prompt prompt text to complete
     * @return model response text
     * @throws LlmClientException when the provider cannot return a usable response
     */
    String complete(String prompt);
}
