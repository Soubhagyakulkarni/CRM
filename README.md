# CRM

This is the Spring Boot CRM project and its AI Lead Copilot product documentation.

## Project Setup

The CRM application uses Maven, Java 17, and Spring Boot 3.5.16.

### Spring Initializr settings

- Project: Maven
- Language: Java
- Spring Boot: 3.5.16
- Group: `com.example`
- Artifact and name: `crm`
- Package name: `com.example.crm`
- Packaging: Jar
- Java: 17
- Dependencies: Spring Web, Thymeleaf, Spring Data JPA, MySQL Driver, Spring Security, Validation
- Additional dependencies in `pom.xml`: Spring Boot Starter Mail, Spring Boot Starter Test, and Spring Security Test
- Bootstrap: loaded by the UI templates from the Bootstrap CDN; it is not a Spring Initializr dependency

The current Spring Initializr endpoint no longer generates Spring Boot 3 projects, so this project uses the same settings in a manually pinned Maven POM.

### Package structure

```text
com.example.crm
  config/
  controller/
  dto/
  entity/
  repository/
  scheduler/
  service/
  security/
```

### Local database settings

Set `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` in the environment before starting the application. The local URL defaults to `localhost:3306/crm_db`; `DB_PASSWORD` has no hardcoded default.

```powershell
$env:DB_URL = "jdbc:mysql://localhost:3306/crm_db?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
$env:DB_USERNAME = "crm_app"
$env:DB_PASSWORD = "<your local MySQL password>"
.\mvnw.cmd spring-boot:run
```

The initial skeleton uses Spring Security's temporary generated login until the custom user and role configuration is added.

### Offline scoring rule

The score is the sum of these independent, explainable factors, capped at 100. Missing information earns zero points.

| Factor | Default points |
|---|---:|
| Budget at least 10,000 / 50,000 / 100,000 | 10 / 20 / 30 (highest matching band only) |
| Notes include “this week”, “urgent”, or “ASAP” | 25 |
| A decision-maker is mentioned | 20 |
| Last contact was within 7 days / within 30 days | 15 / 8 |
| Previous interactions | 4 each, up to 20 |

Scores map to Hot at 70+, Warm at 40–69, and Cold below 40. Change the weights and budget/contact boundaries in `application.properties`; tier boundaries stay fixed.

### AI analysis configuration

OpenAI processing is off by default. To use it, set `OPENAI_API_KEY`, set `AI_EXTERNAL_PROCESSING_ENABLED=true`, and have the sales user select the consent checkbox for that analysis. If any gate is off, or the provider fails or returns invalid data, the service uses local rule-based scoring and does not invent a name, company, or need.

External requests are limited to 12 per user per minute and four concurrent requests per application instance. The provider completion is capped at 800 tokens by default, and response bodies are capped at 64 KiB. These request limits are in-memory and are not shared across multiple app instances. Each browser session can retain up to 10 analyses for 15 minutes; each analysis is tied to its exact notes and is removed after a successful save. If the user edits scoring inputs before saving, the saved score is recalculated locally. `source` records how the analysis was produced; `score_source` records how the saved score was calculated.

The offline scorer's budget, urgency, decision-maker, contact-age, and interaction weights are configurable under `crm.lead-scoring`; tiers are fixed at Hot 70+, Warm 40–69, and Cold below 40.

### Reminder delivery configuration and quick test

The reminder scheduler checks due reminders once an hour by default. Change `REMINDER_POLL_INTERVAL_MS` to adjust the interval while testing. The default `REMINDER_MODE=LOG_ONLY` does not send email; it marks reminders `LOGGED`. Message bodies are not written to logs unless `REMINDER_LOG_BODY=true` is explicitly set.

To test without an SMTP account, start the app with:

```powershell
$env:SMTP_HOST = ""
$env:REMINDER_MODE = "LOG_ONLY"
$env:REMINDER_POLL_INTERVAL_MS = "10000"
.\mvnw.cmd spring-boot:run
```

In the Lead Copilot form, create a reminder for a time about one minute ahead. After it becomes due, the next scheduler poll logs the reminder ID. Set `REMINDER_LOG_BODY=true` only when you want the full reminder email content in logs. `LOGGED` means the demo reminder was processed, not that an email was transmitted.

For real email, set `REMINDER_MODE=SMTP`, `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, and `SMTP_PASSWORD`. `SMTP_AUTH` and `SMTP_STARTTLS` default to `true`; optionally set `REMINDER_FROM` to control the sender address. Configure these values through environment variables rather than committing credentials. SMTP mode refuses to start without `SMTP_HOST`.

The current Copilot flow saves the editable follow-up email draft; the scheduler sends reminder notifications only. It does not send the follow-up draft to the lead.

Reminder states are `PENDING`, `PROCESSING`, `SENT`, `FAILED`, and `LOGGED`. Database claims prevent concurrent scheduler instances from sending the same pending row. If a worker crashes, its claim is released after 15 minutes; as with most SMTP systems, a crash after the mail server accepts a message but before the database update can still result in a duplicate on retry.

For an existing database, run the SQL migrations in `src/main/resources/sql` once and in order: `migrate_lead_insight_score_source.sql`, `migrate_reminder_delivery_claims.sql`, and `migrate_reminder_processing_token.sql`. New databases receive these columns through the schema script / local Hibernate update.

New leads are assigned to sales users in ascending user-id round-robin order. The assignment locks sales-user rows and reads the most recently assigned sales lead, so rotation continues after restarts and concurrent app instances.

### Manager dashboard

Users with the `MANAGER` or `ADMIN` role can open `/manager/dashboard`. The tier cards and chart use each lead's latest saved insight. The monthly report covers the current month and previous eleven months, groups leads by creation month, and uses each lead's current status for Won/Lost counts and `Won / New leads` conversion. Since the CRM does not store status-change history, these figures are current cohort outcomes rather than the month each lead was won or lost. Use **Export CSV** to download the same report.

## Documents

- [AI Lead Copilot PRD](docs/AI-Lead-Copilot-PRD.md) — product scope, requirements, user stories, acceptance criteria, risks, and future enhancements.
- [AI Lead Copilot Architecture](docs/AI-Lead-Copilot-Architecture.md) — application components, request/data flows, patterns, security, operations, error handling, and testing.
- [AI Lead Copilot Use Cases and Data Model](docs/AI-Lead-Copilot-Use-Cases-and-Data-Model.md) — actors, use cases, Mermaid diagrams, and proposed entity relationships.

The entity model is a starting point for this student CRM. AI analysis requires both deployment opt-in and per-request user consent, then falls back to rule-based scoring when unavailable. Reminder delivery uses SMTP only in explicit SMTP mode; otherwise local demos record reminders as `LOGGED`.
