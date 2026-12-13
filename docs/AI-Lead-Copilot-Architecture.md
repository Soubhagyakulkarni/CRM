# AI Lead Copilot: Simple Architecture

**Context:** Add-on feature for an existing Spring Boot MVC CRM  
**Goal:** Keep the design understandable, testable, and consistent with the CRM's existing layers.

## 1. High Level Architecture

The feature uses the existing MVC application and database. The browser never calls the LLM or database directly.

1. **Presentation:** Thymeleaf pages show the notes form, extracted lead fields, score, suggestions, editable email draft, and dashboard. Standard form posts go to Spring MVC controllers.
2. **Web layer:** `LeadCopilotController` validates requests and returns the appropriate Thymeleaf view. Spring Security checks login, role, and record access.
3. **Application layer:** `AiLeadService` returns validated suggestions or local scoring; `LeadCopilotWorkflowService` saves the user's reviewed fields, insight, and optional reminder in one transaction.
4. **AI integration:** `LlmClient` hides provider details. The current adapter is `OpenAiLlmClient`; it applies timeouts, bounded retries, a completion-token limit, and a 64 KiB response-body limit. External processing requires both a deployment setting and the user's per-analysis consent.
5. **Scoring:** `RuleBasedScoringService` provides deterministic, explainable scoring. When reviewed scoring inputs differ from the analysis, the final score is recalculated locally. `source` records the analysis source, while `score_source` records the score source.
6. **Persistence:** Spring Data JPA repositories store leads, lead-insight history, and reminders in the existing MySQL database. AI output is a draft and is not saved as confirmed lead data until the user confirms.
7. **Email and reminders:** The current workflow stores an editable draft; sending that follow-up draft is not part of this controller flow. The `@Scheduled` reminder worker atomically claims due rows, sends through `JavaMailSender` in explicit SMTP mode, or marks them `LOGGED` in demo mode.
8. **Dashboard:** A dashboard service requests authorized aggregate counts and monthly report data from repositories; Thymeleaf renders the results.

### Current package structure

```text
com.example.crm
  config/            OpenAiProperties, RuleBasedScoringProperties
  controller/        LeadCopilotController, ManagerDashboardController
  dto/               LeadCopilotForm, LeadAnalysisResult, report projections
  entity/            Lead, LeadInsight, Reminder, User
  repository/        LeadRepository, LeadInsightRepository, ReminderRepository
  scheduler/         ReminderEmailScheduler
  security/          CrmUserDetailsService
  service/           AiLeadService, LeadCopilotWorkflowService,
                     RuleBasedScoringService, ManagerDashboardService
  service/llm/       LlmClient, OpenAiLlmClient
```

Use the CRM's existing `Lead`, user, security, and service classes rather than creating duplicate versions.

Reminder claims use an atomic database update with a unique worker token. A stale claim is released after 15 minutes. This prevents concurrent sends by multiple scheduler instances, but SMTP cannot guarantee exactly-once delivery if the process crashes after the mail server accepts a message and before the database status is committed.

## 2. Component Diagram

```mermaid
flowchart LR
    User[Sales user or manager]
    Browser[Browser]
    View[Thymeleaf views]
    Security[Spring Security]
    Controller[LeadCopilotController]
    Copilot[AiLeadService]
    Workflow[LeadCopilotWorkflowService]
    Scoring[RuleBasedScoringService]
    LlmClient[LlmClient interface]
    Provider[OpenAiLlmClient]
    LeadRepo[LeadRepository]
    InsightRepo[LeadInsightRepository]
    ReminderScheduler[ReminderEmailScheduler]
    ReminderRepo[ReminderRepository]
    Dashboard[ManagerDashboardService]
    Mail[JavaMailSender]
    Email[Configured mail server]
    DB[(MySQL)]
    LLM[LLM API]

    User --> Browser
    Browser --> View
    View --> Security
    Security --> Controller
    Controller --> Copilot
    Copilot --> LlmClient
    LlmClient --> Provider
    Provider --> LLM
    Copilot --> Scoring
    Controller --> Workflow
    Workflow --> LeadRepo
    Workflow --> InsightRepo
    Workflow --> ReminderRepo
    LeadRepo --> DB
    InsightRepo --> DB
    ReminderRepo --> DB
    ReminderScheduler --> ReminderRepo
    ReminderScheduler --> Mail
    Controller --> Dashboard
    Dashboard --> LeadRepo
```

## 3. Data Flow Diagram

```mermaid
flowchart TD
    A[User enters call or email notes] --> B[POST to MVC controller]
    B --> C{Authenticated and authorized?}
    C -- No --> D[Show login or access denied]
    C -- Yes --> E[Validate input and retain it in the form]
    E --> F{Deployment enabled and user consented?}
    F -- Yes --> G[Call OpenAI through LlmClient]
    F -- No --> H[Use local rule-based analysis]
    G --> I{Provider response valid and available?}
    I -- Yes --> J[Parse and validate structured suggestions]
    I -- No --> H
    H --> K[Return local score without inventing extracted identity fields]
    J --> L[Return fields, score, reason, action, and email draft]
    K --> L
    L --> M[Store a short-lived, per-analysis server-side snapshot]
    M --> N[User reviews and edits the suggestions]
    N --> O{User confirms save?}
    O -- No --> P[Continue editing or discard]
    O -- Yes --> Q[Reconcile score if scoring inputs changed]
    Q --> R[Workflow service saves lead, insight, and optional reminder]
    R --> S[(MySQL)]
    T["@Scheduled job selects due pending reminders"] --> U[Atomically claim with worker token]
    U --> V{SMTP mode?}
    V -- Yes --> W[Send reminder using JavaMailSender]
    V -- No --> X[Record reminder as LOGGED]
    W --> Y{SMTP accepted?}
    Y -- Yes --> Z[Mark SENT if worker still owns claim]
    Y -- No --> AA[Mark FAILED if worker still owns claim]
    X --> S
    Z --> S
    AA --> S
```

## 4. Design Patterns Used

- **MVC:** The controller handles web requests, the service handles feature logic, and Thymeleaf renders pages.
- **Service layer:** `AiLeadService` and `LeadCopilotWorkflowService` coordinate analysis and persistence without putting business logic in the controller.
- **Repository:** Spring Data JPA repositories isolate persistence operations from services.
- **Rule service:** `RuleBasedScoringService` keeps local scoring deterministic and independently testable. It is not currently an interchangeable scoring-strategy interface.
- **Adapter:** `OpenAiLlmClient` adapts the provider API to the `LlmClient` interface. `AiLeadService` does not depend on the provider API shape.
- **DTO:** Request and response DTOs carry only the fields needed by the web and AI layers; database entities are not sent directly to the LLM.

Keep the first version to these patterns; avoid adding extra layers unless the existing CRM already uses them.

## 5. Security Considerations

- Require authentication and enforce role and record-level authorization on every controller and service operation. A hidden button is not access control.
- Keep Spring Security CSRF protection enabled for Thymeleaf form submissions.
- Do not send notes to OpenAI unless the deployment has enabled external processing and the user consents for that analysis. The local rule-based path remains available without either gate.
- Limit per-user and concurrent provider calls; cap model completion tokens and response-body bytes. Current in-memory request limits are per application instance, not cluster-wide.
- Validate and length-limit notes and other user input. Encode values when rendering them; treat LLM output as untrusted text.
- Send only necessary fields to the configured LLM provider. Do not send internal IDs, credentials, unrelated lead records, or secrets.
- Store provider API keys and mail credentials in environment-backed secrets or the deployment secret store, not source control or committed `application.properties`.
- Use TLS for browser, database, mail, and LLM connections where supported.
- Do not allow the LLM to choose recipients or send email. The user must review and confirm the recipient and email before sending.
- Restrict dashboard queries to the records the current user is permitted to see.
- Apply the CRM's data-retention and deletion rules to notes, drafts, and AI request metadata.

## 6. Logging Strategy

Use SLF4J with the application's configured logging backend.

- Log operation start/end with a correlation ID, authenticated user ID, lead ID when available, provider name, duration, and outcome.
- Log error category and safe provider status/code for failures; do not log API keys or full provider responses.
- Do not log raw call/email notes, prompts, extracted personal data, or full email drafts by default.
- Reminder body logging is disabled by default; enabling it can place lead details in application logs and should be restricted to disposable demo data.
- Record important business events (lead saved, reminder created/sent/failed, email send confirmed) using the existing audit mechanism.
- Use `INFO` for completed operations, `WARN` for recoverable provider or email issues, and `ERROR` for unexpected failures requiring investigation. Keep routine polling logs at `DEBUG`.

## 7. Error Handling and AI Fallback

- **Invalid input:** Return field-level validation messages and keep the user's form values.
- **LLM timeout, rate limit, or service error:** Apply short timeouts and bounded retries for transient failures. If still unavailable, use deterministic local scoring and leave extracted identity fields unset rather than fabricating values.
- **Invalid or unsafe LLM output:** Validate the response against the expected structure and field lengths. Reject malformed output; do not store it as a valid suggestion.
- **Scoring fallback:** `RuleBasedScoringService` provides deterministic local scoring when the LLM is unavailable or not authorized. Label the source and explain when information is missing. Do not fabricate extracted values.
- **Email draft:** If generation fails, leave the draft blank or preserve the user's existing draft and allow manual composition. Never auto-send a generated message.
- **Follow-up send failure:** Show the send status and retain the draft. Do not silently retry an ambiguous send result, which could send a duplicate; let the user check status before retrying.
- **Database failure:** Roll back the transaction, show a generic retry message, and log the correlation ID. Do not show SQL details to the user.
- **Reminder email failure:** Mark the reminder `FAILED` after the send attempt; log a safe failure with its reminder ID. Expired `PROCESSING` claims return to `PENDING` after 15 minutes. Log-only demo processing uses `LOGGED`, not `SENT`.
- **Unexpected failure:** Use a global exception handler for safe user-facing errors and structured server-side diagnostics; never silently return success.

## 8. Testing Strategy

### Unit tests — JUnit and Mockito

- Test `AiLeadService` with a mocked `LlmClient`: valid response, provider exception, timeout-like exception, malformed response, and consent/config gates.
- Test `RuleBasedScoringService` for score boundaries, missing fields, and each Hot/Warm/Cold threshold.
- Test reminder selection, state transitions, retry limits, and duplicate prevention in `ReminderService`.
- Verify that the service does not save unreviewed AI suggestions or send email without explicit confirmation.

### MVC and security tests

- Use Spring MVC test support (`MockMvc`) to test form validation, success/error views, and preservation of entered notes after AI failure.
- Verify unauthenticated access is rejected and each role can only use authorized actions and records.
- Verify CSRF-protected form submissions behave as expected.

### Persistence and integration tests

- Use `@DataJpaTest` for reminder claim/release, monthly lead report, and latest-tier repository queries; use MySQL for final verification of database-specific behavior.
- Test against MySQL (for example, a dedicated test database) for queries whose behavior may differ from an in-memory database.
- Test provider adapters with mocked HTTP responses or a local test stub; never call a paid production LLM from automated tests.
- Test `JavaMailSender` interactions with a mock and verify success/failure state transitions.

### End-to-end smoke test

Manually verify the main flow in a test environment: paste notes, review/edit suggestions, save, schedule a reminder, confirm reminder delivery, and view dashboard counts. Also verify the manual-entry path while the AI provider is unavailable.
