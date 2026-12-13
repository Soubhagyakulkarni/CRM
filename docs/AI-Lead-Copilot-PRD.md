# Product Requirements Document: AI Lead Copilot

**Status:** Draft  
**Product:** Existing Spring Boot CRM  
**Feature:** AI Lead Copilot  
**Primary users:** Sales Executive, Sales Manager, Admin

## 1. Executive Summary

AI Lead Copilot helps sales teams turn unstructured call or email notes into useful CRM data and timely follow-up. A sales user pastes notes, reviews extracted lead details, sees an explainable 0–100 score and Hot/Warm/Cold tag, and receives a suggested next action and editable follow-up email. The CRM can remind the user by email when the follow-up is due. A dashboard summarizes lead counts by temperature and provides a monthly lead report.

AI output is a recommendation, not a substitute for user review. The user remains responsible for confirming extracted data and deciding whether to save or send a draft.

## 2. Problem Statement

Sales notes often arrive as free text in emails or call summaries. Manually copying details into CRM fields takes time, creates inconsistent records, and makes it easy to miss buying signals or follow-up dates. Managers also lack a quick, consistent view of lead priority and monthly lead trends.

The CRM needs a guided way to convert notes into reviewable lead data, prioritize leads transparently, and support timely follow-up without silently sending AI-generated messages.

## 3. Business Objectives

1. Reduce manual effort required to create or update a lead from notes.
2. Improve consistency and completeness of lead records.
3. Help sales users prioritize leads using a score with a clear reason.
4. Encourage timely follow-up with suggested actions and due reminders.
5. Give sales managers a useful view of lead temperature and monthly lead activity.

**Success measures to baseline and validate in a pilot:**

- Time from opening the note to saving a reviewed lead.
- Percentage of extracted fields accepted without edits.
- Percentage of suggested follow-ups completed by their due date.
- Lead distribution and conversion trends by temperature.
- User-reported usefulness of scores and next-action suggestions.

No numerical targets are set until a baseline and pilot cohort are agreed.

## 4. User Personas

### Sales Executive

Works calls and email conversations, records lead information, and owns follow-up. Needs fast data entry, understandable prioritization, and help composing relevant follow-ups.

### Sales Manager

Monitors team pipeline and coaching opportunities. Needs a reliable overview of lead temperature and monthly activity, with enough context to understand prioritization.

### Admin

Manages CRM configuration and access. Needs the feature to respect existing roles, data access rules, and operational settings.

## 5. Functional Requirements

### FR-1: Paste and process notes

- Provide a text input for call or email notes on the lead create/edit workflow.
- Let the user request extraction explicitly.
- Send notes to the external provider only when both the deployment setting and the user consent checkbox are enabled.
- If external AI is disabled, unavailable, or returns invalid data, use local rule-based scoring and leave extracted identity fields unset rather than inventing them.
- Show the result source so users can distinguish provider analysis from local scoring.

### FR-2: Extract lead details

- Extract lead name, company, need, budget, and urgency when present in the notes.
- Populate a reviewable form; do not silently overwrite existing lead values.
- Mark missing or uncertain values for user review instead of inventing details.
- Let the user edit fields before saving.

### FR-3: Score and classify a lead

- Provide a score from 0 to 100 and a Hot, Warm, or Cold label.
- Show a concise, one-line reason grounded in the supplied notes and available lead data.
- Use fixed tiers: Hot at 70–100, Warm at 40–69, and Cold at 0–39.
- Local scoring uses configurable budget, urgency, decision-maker, contact-age, and interaction weights; show a reason for each factor.
- Allow the user to view the result before saving and to correct lead data that affects it.
- Recalculate locally if the user edits fields used by scoring; preserve separate provenance for analysis and final score.

### FR-4: Suggest a next best action

- Suggest one practical next action based on the notes and lead context.
- Identify a suggested due date when the source provides enough information; otherwise ask the user to choose one.
- Let the user edit or dismiss the suggestion.

### FR-5: Draft a follow-up email

- Generate a draft based on the notes and known lead details.
- Clearly mark it as a draft and allow the user to edit it.
- Do not send the email automatically.
- Send only after an authorized user explicitly reviews and confirms sending, using the CRM's configured email integration.
- If no email address or email integration is available, explain what is missing and retain the draft for editing.

### FR-6: Create and deliver a reminder

- Allow the user to confirm a follow-up due date and create a reminder for that date and time.
- Email the assigned sales user when the follow-up is due.
- Show the reminder status and due date in the CRM.
- Prevent duplicate reminders for the same lead and follow-up unless the user intentionally creates another.
- Distinguish SMTP delivery (`SENT`) from demo log-only processing (`LOGGED`); do not include reminder bodies in logs by default.
- Atomically claim reminders before delivery and recover abandoned claims; document that SMTP cannot guarantee exactly-once delivery across a process crash.

### FR-7: Dashboard and monthly report

- Show counts of Hot, Warm, and Cold leads.
- Provide a monthly lead report with its date range and a clear definition of which leads are counted.
- Respect existing user access rules when aggregating or displaying lead data.
- Make empty states and report-generation errors understandable.
- Report measures beyond temperature counts require product-owner approval before implementation.

### FR-8: Roles and permissions

- Sales Executives can work with leads they are authorized to access, review AI output, create reminders, and send approved follow-up emails.
- Sales Managers can view the lead summaries and monthly report for the teams or records they are authorized to access.
- Admins can manage access and relevant feature configuration according to existing CRM policy.
- The feature must not grant access beyond the CRM's existing authorization model.

## 6. Non Functional Requirements

- **Security:** Apply the CRM's authenticated access control to every feature action and data query; protect notes and lead data in transit and at rest according to existing CRM policy.
- **Privacy:** Require deployment opt-in and per-request user consent before sending customer notes to the external model; do not use notes for model training unless separately approved.
- **Data minimization:** Send only the information needed for the requested AI operation to the configured AI service.
- **Reliability:** A processing, email, or reminder failure must be visible and must not be reported as success.
- **Performance:** Agree on response-time targets with the team and validate them under expected usage before release.
- **Explainability:** Show the score and concise reason together; do not imply that a score is guaranteed to predict conversion.
- **Accessibility:** Forms, statuses, validation, and dashboard summaries must be usable with keyboard navigation and assistive technology.
- **Auditability:** Record who created or changed a lead, reminder, or sent email using the CRM's existing audit approach. Avoid storing unnecessary copies of raw notes.
- **Compatibility:** Integrate with the existing Spring Boot CRM, persistence layer, authentication, and email facilities rather than introducing a second source of truth.

## 7. User Stories

1. **As a Sales Executive,** I want to paste call notes and see likely lead details filled in, so I can create a lead with less manual typing.
2. **As a Sales Executive,** I want to review and edit extracted values, so inaccurate guesses do not become CRM facts.
3. **As a Sales Executive,** I want to see a lead score, temperature, and short reason, so I can prioritize my work.
4. **As a Sales Executive,** I want a suggested next action, so I know what follow-up may be useful.
5. **As a Sales Executive,** I want an editable email draft, so I can personalize it before sending.
6. **As a Sales Executive,** I want a reminder email at the follow-up due time, so I do not lose track of an agreed next step.
7. **As a Sales Manager,** I want to see Hot/Warm/Cold counts and monthly lead reporting for records I can access, so I can monitor pipeline activity.
8. **As an Admin,** I want the feature to follow existing CRM roles and configuration, so sensitive lead data remains appropriately restricted.

## 8. Acceptance Criteria

1. Given notes containing lead details, when the user requests extraction, then the form displays extracted name, company, need, budget, and urgency for review.
2. Given a field is absent or ambiguous in the notes, when extraction completes, then the field is left unset or clearly marked uncertain rather than filled with invented information.
3. Given the form contains existing values, when extraction runs, then those values are not silently overwritten.
4. Given enough lead context is available, when scoring completes, then the user sees a score from 0–100, a Hot/Warm/Cold tag, and a one-line reason.
5. Given the score falls on a configured boundary, when classification runs, then the approved score-to-tag mapping returns exactly one tag.
6. Given external AI is disabled or fails, when analysis completes, then local scoring is clearly labeled, missing extracted identity fields remain unset, and no fabricated provider result is saved.
7. Given a follow-up draft is generated, when the user edits it, then the edited text is retained for review; no message is sent without explicit confirmation.
8. Given an authorized user confirms sending and the CRM has a valid recipient and email integration, when the send action succeeds, then the CRM reports success and records the outcome.
9. Given the user confirms a due date, when a reminder is created, then it is associated with the lead and assigned user and appears in the CRM.
10. Given a reminder reaches its due time, when SMTP accepts it, then the reminder is marked `SENT`; in log-only mode it is marked `LOGGED`; on SMTP failure it is marked `FAILED`.
11. Given a user views the dashboard, when counts are displayed, then Hot, Warm, and Cold counts use the same documented definition and respect that user's record access.
12. Given a monthly report is displayed, then its reporting period and included lead definition are visible.
13. Given a user lacks access to a lead, when they attempt any AI Lead Copilot action for it, then the CRM denies the action using its established authorization behavior.

## 9. Risks

| Risk | Impact | Mitigation |
|---|---|---|
| Incorrect extraction or fabricated values | CRM data becomes unreliable | Mark uncertain/missing values; require review; test on representative notes |
| Scores are biased or mistaken for certainty | Poor prioritization and reduced trust | Document signals; show reasons; measure outcomes; provide feedback and recalibration process |
| Sensitive notes are sent to an unapproved AI provider | Privacy or compliance exposure | Require deployment opt-in and user consent; minimize payload; document data handling and retention |
| Email draft is sent without adequate review | Customer confusion or reputational damage | Require explicit send confirmation; keep AI generation separate from send |
| Reminder emails fail or arrive at the wrong time | Missed follow-up | Agree on time zone, retries, delivery monitoring, and visible status |
| Dashboard totals do not match user expectations | Loss of manager trust | Define reporting periods, lead inclusion rules, and access scope |
| AI provider or email service is unavailable | Workflow interruption | Surface errors; preserve user-entered data; define operational fallback |
| Existing CRM permissions are bypassed by summaries | Unauthorized data disclosure | Enforce authorization in server-side queries and aggregation paths |

## 10. Future Enhancements

- Support importing notes from approved email and call integrations.
- Add configurable scoring criteria and calibration using CRM outcomes.
- Provide team-level trends, conversion reporting, and filters once metric definitions are agreed.
- Support multiple languages and organization-specific tone for follow-up drafts.
- Add feedback controls to improve extraction and recommendation quality.
- Suggest meeting times or create calendar tasks through approved integrations.
- Allow managers to configure reminder policies and escalation rules.

## Open Decisions Before Production

- The current adapter is OpenAI; confirm the provider's data-retention terms and organizational approval before enabling external processing.
- The current score thresholds are Hot 70+, Warm 40–69, and Cold below 40; validate these against pilot outcomes before treating the score as predictive.
- The current report groups leads by creation month and counts their current Won/Lost status; decide whether historical status-change reporting is needed.
- The current workflow saves an editable follow-up draft but does not send it. Decide whether to add a user-confirmed send flow and which service to use.
- Define a business time zone and delivery/retry policy before production reminder use; current due times use the server's local `LocalDateTime`.
- Set performance, availability, and accuracy targets for the pilot.
- Confirm which lead records each role can view and whether the CRM has team boundaries in its authorization model.
