# Database Guidelines

> Database patterns and conventions for this project.

---

## Overview

<!--
Document your project's database conventions here.

Questions to answer:
- What ORM/query library do you use?
- How are migrations managed?
- What are the naming conventions for tables/columns?
- How do you handle transactions?
-->

(To be filled by the team)

## Scenario: Recoverable Business-Ledger Deletion

### 1. Scope / Trigger

- Applies when an SFJZ plan or plan-detail row must be recoverable after deletion or re-import.
- Use the existing `del_flag` contract: `0` is active and `2` is deleted.
- This scenario does not apply to `sf_supervision_agreement`; that ledger follows the active-only uniqueness scenario below.

### 2. Signatures

- Normal MyBatis queries and updates include `del_flag = '0'`.
- Delete methods execute `UPDATE ... SET del_flag = '2', update_by = ?, update_time = SYSDATE()`.
- Recovery methods are explicitly named `...ForRestore` / `restore...` and reuse the original primary key.
- Migration scripts provide separate upgrade and rollback SQL files.

### 3. Contracts

- Business unique indexes remain independent of `del_flag`; one business key maps to one physical row.
- Re-import of a deleted business key restores and updates that row instead of inserting a new row.
- Dictionary-backed columns store `dict_value`; APIs and exports translate the value to `dict_label` for display.
- Attachment deletion removes only the ledger reference. It must not delete the server file.

### 4. Validation & Error Matrix

| Condition | Required behavior |
|---|---|
| Normal query reaches a deleted row | Return no row |
| Re-import finds `del_flag = '2'` | Restore the original ID and update import-managed fields |
| Dictionary label/value is disabled or missing | Reject import with a business validation error |
| Label-to-value migration creates a normalized unique-key collision | Abort before any DDL |
| Rollback sees any `del_flag = '2'` row | Abort rollback to prevent data loss or accidental resurrection |

### 5. Good/Base/Bad Cases

- Good: delete row `42`, re-import the same business key, and restore active row `42`.
- Base: import accepts either an enabled label or value and persists the value.
- Bad: add `del_flag` to the unique index and insert a second physical row for the same business key.

### 6. Tests Required

- Service test: delete/re-import restores the original ID and active state.
- Service test: label and value inputs both persist the canonical dictionary value.
- Mapper/static check: no physical `DELETE FROM` remains for recoverable tables.
- Migration check: conflict and rollback guards fail before destructive statements.

### 7. Wrong vs Correct

#### Wrong

```sql
DELETE FROM sf_component_plan_detail WHERE detail_id = ?;
```

#### Correct

```sql
UPDATE sf_component_plan_detail
SET del_flag = '2', update_by = ?, update_time = SYSDATE()
WHERE detail_id = ? AND del_flag = '0';
```

## Scenario: Supervision Agreement Active-Only Uniqueness

### 1. Scope / Trigger

- Applies to create, edit, import, soft delete, and schema migration of `sf_supervision_agreement`.
- The active business key is `factory_job_no_capacity + project_name`; `del_flag = '2'` history remains queryable for audit but does not participate in uniqueness.

### 2. Signatures

- `selectSupervisionAgreementByBusinessKey(jobNo, projectName)` must include `del_flag = '0'`.
- Soft deletion remains `UPDATE ... SET del_flag = '2'`; there is no `...ForRestore` query or `restore...` update for this ledger.
- MySQL 8 generated column and unique index:

```sql
active_unique_flag tinyint
  GENERATED ALWAYS AS (CASE WHEN del_flag = '0' THEN 1 ELSE NULL END) STORED;

UNIQUE KEY uk_sf_sa_active_job_project (
  factory_job_no_capacity,
  project_name,
  active_unique_flag
);
```

- Upgrade and rollback stay in `sql/sfjz_supervision_agreement_hardcode_upgrade.sql` and `sql/sfjz_supervision_agreement_hardcode_rollback.sql`.

### 3. Contracts

- The generated flag is `1` for active rows and `NULL` for deleted rows; application code must not write it.
- At most one active row may exist for a business key, while multiple deleted rows for that key are allowed because MySQL unique indexes permit multiple `NULL` values.
- Re-entry when only deleted history exists creates a new primary key. It must not restore, overwrite, or physically delete the historical row.
- Migration adds the new generated column and unique index before dropping the old single-job index; rollback adds the old index before dropping the new index and column.

### 4. Validation & Error Matrix

| Condition | Required behavior |
|---|---|
| Active composite key already exists during manual create/edit | Reject with the composite-key business error |
| Active composite key exists and `overwriteExisting=false` | Return row error and write zero rows for the import batch |
| Active composite key exists and `overwriteExisting=true` | Update that active row |
| Only deleted rows exist for the composite key | Insert a new active row with a new ID |
| Upgrade active-key conflict query returns rows | Stop before adding the unique index |
| Rollback single-job conflict query returns rows | Stop before restoring the legacy index |

### 5. Good/Base/Bad Cases

- Good: soft-delete ID `3`, then import the same job and project; preserve ID `3` and insert a new active ID.
- Base: the same job may have two active rows when their project names differ.
- Bad: query deleted history and restore its old ID during create or import.

### 6. Tests Required

- Service test: manual create with no active match calls insert and never calls restore logic.
- Service test: import with no active match reports `inserted = 1`, `updated = 0`.
- Service test: active match rejects no-overwrite import and updates overwrite import.
- Schema check: the active-conflict precheck filters `del_flag = '0'`, and upgrade/rollback DDL uses the required index ordering.

### 7. Wrong vs Correct

#### Wrong

```java
selectSupervisionAgreementByBusinessKeyForRestore(jobNo, projectName);
```

#### Correct

```sql
SELECT ...
FROM sf_supervision_agreement
WHERE factory_job_no_capacity = ?
  AND project_name = ?
  AND del_flag = '0';
```

---

## Query Patterns

### Scenario: Nuclear Quality Plan Draft Owner Visibility

#### 1. Scope / Trigger

- Applies to nuclear quality plan list, current-view export, detail-derived reads, submit preview, and copy preparation.
- A row with `status = 0` is a draft and is visible only when `create_by` equals the authenticated username. Roles, including administrators, do not bypass this rule.

#### 2. Signatures

- `selectNuclearQualityPlanList(plan, currentUsername)` must receive the username from the authenticated server context.
- `selectNuclearQualityPlanById(planId, userId, currentUsername)` must reject a non-owner draft after loading it.
- `previewNuclearQualityPlanSubmit(planId, userId, hasDraftSubmitPermission, currentUsername)` must apply the same draft visibility assertion before reading workflow preview data.
- `exportCurrentView(response, request, currentUsername)` must reuse the protected list query.
- Mapper predicate: `AND (p.status != 0 OR p.create_by = #{params.currentUsername})`.

#### 3. Contracts

- The controller supplies `getUsername()`; request parameters must never select the effective username.
- The service overwrites `params.currentUsername` before invoking the Mapper, preventing caller spoofing.
- Non-draft visibility, pagination, status filtering, and version rules remain unchanged.
- An already-authorized workflow action may return its transition result without re-running draft-read authorization after it moves the record back to the first node; fresh read requests remain protected.
- No database schema or stored-data migration is required.

#### 4. Validation & Error Matrix

| Condition | Required behavior |
|---|---|
| Current user owns the draft | Include it in lists and allow detail-derived reads |
| Current user does not own the draft | Exclude it from list/export and throw `ServiceException("无权查看该核电质量计划草稿")` for direct reads |
| Draft has no matching `create_by` | Fail closed; do not expose it |
| Row is not a draft | Preserve the existing visibility and workflow behavior |
| Request contains a forged `params.currentUsername` | Ignore it and replace it with the authenticated username |

#### 5. Good/Base/Bad Cases

- Good: Alice sees Alice's draft and shared non-draft rows, but not Bob's draft.
- Base: filtering by draft status still returns only the current user's drafts.
- Bad: trusting a username supplied in query parameters or adding an administrator bypass.

#### 6. Tests Required

- Execute the real Mapper XML against H2 and assert own draft plus non-draft visibility, foreign draft exclusion, and draft-status filtering.
- Verify the service overwrites a forged username parameter with the authenticated username.
- Verify detail and copy reject a foreign draft while own-draft and non-draft detail behavior remains available.
- Verify submit preview rejects a foreign draft and an authorized workflow action can complete when its result transitions back to draft.
- Re-run current-view export and controller contract tests.

#### 7. Wrong vs Correct

#### Wrong

```sql
WHERE p.del_flag = '0' AND p.next_plan_id IS NULL
```

#### Correct

```sql
WHERE p.del_flag = '0'
  AND p.next_plan_id IS NULL
  AND (p.status != 0 OR p.create_by = #{params.currentUsername})
```

### Knowledge document attachment search

- `SfKnowledgeDocumentMapper.selectKnowledgeDocumentList` accepts `filter` and `searchScope=full|title|attachment`.
- With the same keyword and filters, attachment-search document IDs must be a subset of full-search document IDs. Title search remains title-only.
- Reuse `attachmentKeywordMatch` for full and attachment search: correlate `sf_kb_attachment.document_id` to `d.document_id`, require `bind_status = 1` and `del_flag = '0'`, then match `original_name` or `description` using bound `#{filter}` parameters.
- Put the attachment `EXISTS` inside the full-search OR group; product, document type, tag, time and document deletion conditions remain outside that group as AND predicates.
- Use `EXISTS`, not a one-to-many attachment join, so multiple matching attachments do not duplicate documents or inflate pagination totals. Do not parse attachment contents or search historical-only attachments.
- `SfKnowledgeDocumentSearchMapperTest` executes the real Mapper XML with H2 and PageHelper. It covers filename/description-only hits, original text fields, invalid attachments, AND filters, unique document counts and pagination.

---

## Migrations

<!-- How to create and run migrations -->

(To be filled by the team)

---

## Naming Conventions

<!-- Table names, column names, index names -->

(To be filled by the team)

---

## Common Mistakes

<!-- Database-related mistakes your team has made -->

(To be filled by the team)
