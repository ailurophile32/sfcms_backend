# Database Guidelines

> Database patterns and conventions for this project.

---

## PostgreSQL 与迁移

当前工作区使用 PostgreSQL。所需版本以 `PostgresqlDatabaseVerifier` 和部署配置为准，连接目标以本次方案及实际连接为准；配置文件不能代替已连接环境的核验。

- 使用 PostgreSQL 类型、标识符、`COMMENT ON`、`ON CONFLICT` 和对应系统目录。历史 MySQL 脚本只用于追溯，不能原样用于当前数据库。
- JDK、Maven 和框架版本读取实际 POM 与部署环境；查询沿现有 MyBatis Mapper 维护。
- 迁移目标、执行授权、正向/回滚脚本和核验见[数据库操作边界](../../../docs/engineering/project-rules.md#数据库操作边界)。本文中的示例不是自动执行指令。

## 逻辑删除标记

- 主数据、业务、系统及流程主表使用字符串 `del_flag`：`'0'` 表示未删除；删除时按每行主键写入其字符串，例如 `CAST(agreement_id AS text)`。字段须能容纳主键，现行建模为 `varchar(20) NOT NULL DEFAULT '0'`。
- 有效查询、重复校验、导入导出及关联使用 `del_flag = '0'`；已删除查询使用 `del_flag <> '0'`，恢复操作按主键和业务契约定位，不依赖固定 `'1'/'2'`。
- 多次删除或删除后重建的唯一约束须保留多条历史的能力。使用业务键与删除标记组合还是有效行索引，以当前模块结构和已确认契约为准；不能仅改 Entity 或静默更换业务唯一键。
- 纯关联解除、偏好/默认值清理、授权的回滚、已逻辑删除临时附件最终清理，以及有明确保留周期的派生统计清理可采用物理删除。主表没有删除标记时，先确认结构和迁移方案。热搜统计例外见[热搜契约](knowledge-hot-search.md)。

## Scenario: Recoverable Business-Ledger Deletion

### 1. Scope / Trigger

- Applies when an SFJZ plan or plan-detail row must be recoverable after deletion or re-import.
- 删除值及历史查询统一遵循上文“逻辑删除标记”；本节只定义恢复行为。
- This scenario does not apply to `sf_supervision_agreement`; that ledger follows the active-only uniqueness scenario below.

### 2. Signatures

- Normal MyBatis queries and updates include `del_flag = '0'`.
- Delete methods execute `UPDATE ... SET del_flag = CAST(<primary_key> AS text), update_by = ?, update_time = current_timestamp`.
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
| Re-import finds `del_flag <> '0'` | Restore the original ID and update import-managed fields |
| Dictionary label/value is disabled or missing | Reject import with a business validation error |
| Label-to-value migration creates a normalized unique-key collision | Abort before any DDL |
| Rollback sees any `del_flag <> '0'` row | Abort rollback to prevent data loss or accidental resurrection |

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
SET del_flag = CAST(detail_id AS text), update_by = ?, update_time = current_timestamp
WHERE detail_id = ? AND del_flag = '0';
```

## Scenario: Supervision Agreement Active-Only Uniqueness

### 1. Scope / Trigger

- Applies to create, edit, import, soft delete, and schema migration of `sf_supervision_agreement`.
- 应用层既有业务键口径为 `factory_job_no_capacity + project_name`；删除历史不参与有效数据查询。下列复合键用例描述应用层预期，实际数据库是否支持须先核验，不能视为已上线保证。

### 2. Signatures

- `selectSupervisionAgreementByBusinessKey(jobNo, projectName)` must include `del_flag = '0'`.
- Soft deletion uses `UPDATE ... SET del_flag = CAST(agreement_id AS text)`; there is no `...ForRestore` query or `restore...` update for this ledger.
- 当前 Mapper 的业务键查询使用工号与项目名；PostgreSQL 重置快照中的索引为 `uk_sf_sa_job_del_flag(factory_job_no_capacity, del_flag)`。两者范围不同，不能把旧生成列方案描述为当前结构。
- [Mapper](../../../liangyu-system/src/main/resources/mapper/system/SfSupervisionAgreementMapper.xml)和[PostgreSQL 快照](../../../sql/sfjz_business_reset_pg18_20261106.sql)是核对入口；快照不证明某个运行库已经同步。修改该模块唯一性前，核验目标库实际索引并确认业务唯一键。本轮规范整理不改变索引或导入行为。
- `sql/sfjz_supervision_agreement_hardcode_upgrade.sql` 与 rollback 是历史 MySQL 迁移材料，不是当前 PostgreSQL 执行入口。

### 3. Contracts

- 有效数据与删除历史继续隔离；当前字段、索引和应用校验存在上述待核对差异，不新增或写入旧 `active_unique_flag`。
- 业务键唯一性与当前索引覆盖范围必须分别核对；确定目标规则后再提交 PostgreSQL 迁移及回滚方案。
- Re-entry when only deleted history exists creates a new primary key. It must not restore, overwrite, or physically delete the historical row.
- 新迁移须在更换唯一约束前检查冲突，回滚也须检查旧约束是否仍能容纳新增数据；不能照搬历史生成列迁移顺序。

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
- 待核对场景：应用层允许同工号、不同项目名，但现有 PostgreSQL 快照的工号/删除标记索引会阻止该组合；单独核验目标库并确认取舍后再修改。
- Bad: query deleted history and restore its old ID during create or import.

### 6. Tests Required

- Service test: manual create with no active match calls insert and never calls restore logic.
- Service test: import with no active match reports `inserted = 1`, `updated = 0`.
- Service test: active match rejects no-overwrite import and updates overwrite import.
- Schema check: 核对目标库的索引及应用层业务键；正向与回滚均先检查冲突，按已确认的迁移方案验证约束替换。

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

## 迁移与命名核对

迁移执行遵循本文开头及项目协作规则。表、列和索引命名沿用目标模块；变更前读取现有 DDL、Mapper、枚举和接口类型，数据回填与约束修改必须提供回滚及验证说明。
