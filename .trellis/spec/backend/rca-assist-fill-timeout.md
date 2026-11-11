# RCA Assist Fill Timeout

## 1. Scope / Trigger

Use this contract when changing RCA `analysisFill` or `measureFill` invitations, notification settings, workflow task deadlines, or deadline-stage scheduling.

## 2. Signatures

- Rule codes: `RCA_ANALYSIS_FILL_TIMEOUT`, `RCA_MEASURE_FILL_TIMEOUT`.
- Storage: `sys_notification_rule.advance_days`, with defaults `7` and `14`.
- Task actions: `analysisFill`, `measureFill`; records remain `WorkflowTaskRecordType.CC_NOTICE`.
- Deadline fields: `sys_workflow_task.notify_time`, `due_time`, `due_soon_time`, `deadline_remind_stage`.

## 3. Contracts

- Read and save the rules through the existing notification-setting API; no new endpoint or recipient field is introduced.
- A new invitation freezes `due_time` from the rule active at invitation time. Existing invitations are never recalculated after a settings change.
- Withdraw and reinvite reuses the task slot within the same invitation batch and recalculates its deadline from the latest rule. A new analysis batch creates independent tasks and deadlines; completed earlier batches remain unchanged.
- A disabled rule gives new invitations no `due_time`; existing task deadlines stay unchanged.
- `due_soon_time` is always `NULL` for these invitations. Only normal and overdue stages apply.
- The invited user remains the sole recipient; the setting must not grant workflow-handler authority.

## 4. Validation & Error Matrix

| Condition | Required behavior |
|---|---|
| Rule enabled or disabled with missing `advanceDays` | Reject: fill timeout is required |
| `advanceDays < 1` or `advanceDays > 365` | Reject: fill timeout must be an integer from 1 to 365 |
| Rule missing in the database | Create the invitation without a deadline; do not fail the RCA flow |
| Rule disabled | Create the invitation without a deadline |
| Invitation reaches `due_time` while pending | Set `deadline_remind_stage = 2`; filling remains allowed |
| Notification-setting response data is absent | Normalize to version `0` and an empty rule list; do not throw in the page mapper |

## 5. Good / Base / Bad Cases

- Good: an analysis invitation sent on October 22 with a 7-day setting becomes overdue at October 30 00:00, because the send day is not counted.
- Base: changing 7 days to 5 days affects only later invitations.
- Bad: reusing `TODO_DUE_SOON`, a workflow node `deadlineDays`, or a configurable recipient list for RCA assist fill.

## 6. Tests Required

- Assert enum defaults are 7 and 14 and validation rejects missing, zero, negative, and values over 365.
- Assert first invite and reinvite persist the expected frozen `due_time`; disabled rules persist no deadline.
- Assert the scheduler updates pending normal workflow tasks plus only `analysisFill` and `measureFill` CC records.
- Assert settings mapping tolerates absent response data and the page submits both rule codes.

## 7. Wrong vs Correct

### Wrong

```java
WorkflowTaskDeadline deadline = resolveTaskDeadline(currentNode, new Date());
```

### Correct

```java
WorkflowTaskDeadline deadline = resolveRcaAssistFillDeadline(actionCode, new Date());
```

The action-specific resolver freezes the independent administrator setting without changing the RCA main workflow deadline.
