# AI Lead Copilot: Use Cases and Data Model

**Status:** Design reference for the current implementation  
**Scope:** AI-assisted lead capture, scoring, follow-up, and reminders

> The entity sample was a placeholder, so the `Lead` and `User` fields below follow the CRM fields specified in the earlier project request. `LeadInsight` and `Reminder` reflect the current implementation.

## 1. Use Case List

### Actors

| Actor | Description |
|---|---|
| Sales Executive | Captures lead notes, reviews and saves AI or local suggestions, edits a follow-up draft, and creates reminders. |
| Manager | Views authorized team lead counts and monthly reporting. |
| Admin | Manages feature access and approved integration/configuration settings. |
| AI Service | Optional external provider that extracts candidate lead details and generates recommendations and drafts, when both deployment opt-in and user consent are present. |
| Email Service | Sends due-reminder emails when SMTP delivery is enabled. |

### Use cases

| ID | Use case | Actor(s) | Description |
|---|---|---|---|
| UC-01 | Generate lead insight from notes | Sales Executive, AI Service | The Sales Executive submits call or email notes. With consent and deployment opt-in, the AI Service returns suggestions; otherwise the local scorer provides a rule-based score without inventing extracted identity fields. |
| UC-02 | Review and save lead insight | Sales Executive | The user reviews and edits the extracted fields, score, reason, next action, and email draft. On confirmation, the CRM saves the confirmed lead data and insight. |
| UC-03 | Suggest next action and draft email | Sales Executive, AI Service | The AI Service suggests a next step and drafts a follow-up email. The user can edit or discard the draft. |
| UC-04 | Send follow-up email | Sales Executive, Email Service | Planned follow-up capability: the current controller flow saves the editable draft but does not send it. |
| UC-05 | Create follow-up reminder | Sales Executive | The user chooses a follow-up due date and creates a reminder associated with the lead and recipient user. |
| UC-06 | Deliver due reminder | Email Service | At the due time, the Spring Scheduler claims the reminder. SMTP mode sends email and marks it `SENT`; log-only mode marks it `LOGGED`. |
| UC-07 | View lead dashboard and monthly report | Sales Executive, Manager | The user views Hot/Warm/Cold counts and monthly lead reporting for records they are authorized to access. |
| UC-08 | Manage feature access and configuration | Admin | The Admin manages feature access and approved provider/configuration settings using the CRM's existing administration controls. |

The AI Service and Email Service are external supporting actors. The Spring Scheduler is an internal CRM component, not a human actor.

## 2. Use Case Diagram

```mermaid
flowchart LR
    SalesExec[Sales Executive]
    Manager[Manager]
    Admin[Admin]
    AI[AI Service]
    Email[Email Service]

    subgraph CRM[Spring Boot CRM]
        UC1((Generate lead insight))
        UC2((Review and save insight))
        UC3((Suggest action and draft email))
        UC4((Send follow-up email))
        UC5((Create reminder))
        UC6((Deliver due reminder))
        UC7((View dashboard and monthly report))
        UC8((Manage feature configuration))
        Scheduler[Spring Scheduler]
        Scheduler --> UC6
    end

    SalesExec --> UC1
    AI --> UC1
    SalesExec --> UC2
    SalesExec --> UC3
    AI --> UC3
    SalesExec --> UC4
    UC4 --> Email
    SalesExec --> UC5
    UC6 --> Email
    SalesExec --> UC7
    Manager --> UC7
    Admin --> UC8
```

## 3. ER Diagram

The diagram shows the core `Lead` and `User` entities and the `LeadInsight` and `Reminder` entities. A lead can have multiple insights over time so previous AI results are retained as history. Each reminder belongs to one lead and is addressed to one user.

```mermaid
erDiagram
    USER ||--o{ LEAD : owns
    LEAD ||--o{ LEAD_INSIGHT : has_history
    USER ||--o{ REMINDER : receives
    LEAD ||--o{ REMINDER : has

    USER {
        bigint id PK
        string username
        string email
        string password
        string role
    }

    LEAD {
        bigint id PK
        bigint assigned_user_id FK
        string name
        string company
        string email
        string phone
        string need
        decimal budget
        string status
        string urgency
        datetime created_at
    }

    LEAD_INSIGHT {
        bigint id PK
        bigint lead_id FK
        int score
        string tier
        string score_reasons
        string next_action
        text email_draft
        text raw_notes
        string source
        string score_source
        datetime created_at
    }

    REMINDER {
        bigint id PK
        bigint lead_id FK
        bigint assigned_user_id FK
        datetime due_date
        text message
        string status
        datetime processing_started_at
        string processing_token
    }
```

### Relationship and field notes

- `LEAD.assigned_user_id` identifies the Sales user responsible for the lead.
- `LEAD_INSIGHT` stores a snapshot of the score, tier, explanation, next action, email draft, source, and raw notes. The final confirmed lead fields remain on `LEAD`.
- Raw notes are stored because this implementation request requires them. Apply strict access controls and define encryption, retention, and deletion rules before production use.
- `LEAD_INSIGHT.source` describes analysis provenance; `score_source` separately describes the final score provenance (`AI` or `RULE_BASED`). Never store provider credentials in this table.
- `REMINDER.status` is `PENDING`, `PROCESSING`, `SENT`, `FAILED`, or `LOGGED`. A unique processing token prevents a stale worker from completing another worker's claim.
- Choose `DECIMAL` precision and enum/string mappings to match the actual application and MySQL conventions.

## 4. Sequence Diagram: Notes to Insight and Reminder

This flow assumes the user is creating a new lead. For an existing lead, the CRM updates that record instead. The analysis snapshot is held server-side for 15 minutes; if the user edits scoring inputs, the final score is recalculated locally before saving.

```mermaid
sequenceDiagram
    actor SE as Sales Executive
    participant UI as Thymeleaf UI
    participant C as LeadCopilotController
    participant S as AiLeadService
    participant AI as AI Service
    participant Store as LeadAnalysisSessionStore
    participant Workflow as LeadCopilotWorkflowService
    participant Score as RuleBasedScoringService
    participant DB as MySQL

    SE->>UI: Paste call/email notes
    UI->>C: Submit notes (authenticated request)
    C->>S: Analyze notes with consent and deployment policy
    alt External AI is enabled and user consented
        S->>AI: Extract fields and return score recommendation
        AI-->>S: Candidate fields, score, reason, action, email draft
        S->>S: Validate response; fall back locally on provider/schema failure
    else No consent or external AI disabled
        S->>Score: Analyze notes locally
        Score-->>S: Rule-based score; extracted identity fields remain unset
    end
    S-->>C: Return reviewable insight
    C->>Store: Store tokenized analysis snapshot (15-minute TTL)
    C-->>UI: Show fields, score, action, and editable email draft
    SE->>UI: Review and confirm lead details
    UI->>C: Confirm save with due date
    C->>Store: Retrieve snapshot by per-analysis token
    C->>Workflow: Save reviewed lead, insight, and optional reminder
    Workflow->>Score: Recalculate if reviewed scoring fields changed
    Workflow->>DB: Save lead, insight, and optional reminder in one transaction
    DB-->>Workflow: Commit successful
    C-->>UI: Show saved lead and reminder status
    UI-->>SE: Confirmation
```

The lead, insight, and optional reminder are saved in one transaction so a partial save is rolled back.

## 5. Activity Diagram: Lead Score Workflow

```mermaid
flowchart TD
    Start([Start]) --> Notes[User pastes notes]
    Notes --> Validate{Notes valid and within limit?}
    Validate -- No --> InputError[Show validation error; retain entered notes]
    InputError --> Notes
    Validate -- Yes --> Consent{Deployment enabled and user consented?}
    Consent -- Yes --> Request[Call AI Service with bounded request]
    Consent -- No --> Local[Use local rule-based scoring]
    Request --> AIResult{AI response available and valid?}
    AIResult -- Yes --> Extract[Validate candidate extracted fields]
    AIResult -- No --> Local
    Extract --> Classify[Assign tier using fixed score thresholds]
    Local --> Classify
    Classify --> Explain[Prepare factor-by-factor score reasons]
    Explain --> Review[Show result and analysis source for review]
    Review --> Confirm{User confirms save?}
    Confirm -- No --> Edit[Edit fields or discard]
    Edit --> Review
    Confirm -- Yes --> EditScore{Did the user edit scoring inputs?}
    EditScore -- Yes --> Recalculate[Recalculate the score with local rules]
    EditScore -- No --> Save[Save reviewed Lead and LeadInsight]
    Recalculate --> Save
    Save --> Done([Complete])
```

The workflow must not save unreviewed AI fields as confirmed facts. Local scoring remains available when the external AI is unavailable or not approved; it does not invent missing lead identity fields. The reminder scheduler claims due rows, then records `SENT`, `FAILED`, or `LOGGED` according to the configured mode.
