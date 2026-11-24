# Database Guidelines

> Database patterns and conventions for this project.

---

## PostgreSQL 与迁移

当前工作区使用 PostgreSQL。所需版本以部署配置和实际使用的 SQL 能力为准，连接目标以本次方案及实际连接为准；配置文件不能代替已连接环境的核验。应用不再设置数据库启动门禁，迁移核验由显式执行的工具及报告承担。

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

#### 1. 适用范围与身份

- 核电质量计划列表、当前视图导出、详情及子资源、提交预览和复制准备共用草稿归属边界。
- `status = 0` 只允许创建人读取，包括退回首节点且展示为“待重新分发”的记录；管理员没有例外。
- 当前 Controller 使用 `selectNuclearQualityPlanList(plan, currentUserId)`，Service 覆盖可信用户 ID 并删除客户端用户名上下文；兼容用户名调用时反向覆盖用户名并删除用户 ID 上下文。身份必须来自服务端登录会话。
- 创建人优先按稳定 `create_user_id` 判断；用户名重载保留既有 `create_by` 比较。归属缺失或不匹配时拒绝暴露草稿。

#### 2. 厂内台账的最新可见版本

- `plan_scope = 0` 每个账号对同一系列最多显示一行。系列为 `coalesce(version_root_id, plan_id)`，版本新旧沿用现有历史查询的 `plan_id` 顺序。
- 先排除已删除记录与他人草稿，再选择系列内最新可见版本，最后应用业务筛选、排序、分页及导出所选 ID。筛选不匹配不得再翻出旧版。
- 创建人看到自己的升版草稿 B，其他人看到最近非草稿版 A；B 离开 `status = 0` 后所有原有查询权限账号看到 B，退回首节点后其他账号重新看到 A。
- 无历史版本的新草稿仍仅创建人可见。不同创建人连续升版按当前最新草稿归属选择，不固定使用首版创建人。
- 返回所选版本真实 ID、正文、版次、状态和历史标记，不把旧版伪装成最新版。旧版升版/编辑资格及下游候选来源规则不变。
- 供方 `plan_scope = 1` 保留原有链尾查询规则，不套用厂内回退展示。
- 列表、原生 COUNT 和当前视图导出复用 [Mapper 查询主体](../../../liangyu-system/src/main/resources/mapper/system/SfNuclearQualityPlanMapper.xml)；不得在前端或分页后补旧版。使用同系列更晚可见版本的 `NOT EXISTS` 条件，版本判断不包含用户业务筛选或所选 ID。

#### 3. 读取、导出及兼容性

- `selectNuclearQualityPlanById`、`checkNuclearQualityPlanReadAccess` 及提交预览仍拒绝非创建人直接读取草稿，提示 `无权查看该核电质量计划草稿`；历史摘要继续只返回历史版本，不暴露链尾草稿。
- `exportCurrentView` 使用受保护的列表查询，展示 A 的账号可导出 A；夹带他人草稿或因状态变化已失效的所选 ID 时整体失败，不静默替换成另一版。
- 已授权流程动作退回首节点后的返回值不重复执行草稿读权限校验；后续新的读取请求仍受保护。
- 不改数据库结构或历史数据，不新增 API 参数或响应字段。

#### 历史版本分页接缝

- 历史来源存在性、读取权限等详情查询必须在开启 PageHelper 前完成；否则详情查询会消费历史页码，并触发正文 JSON 版次表达式的通用 COUNT 解析。
- 历史分页使用 `selectVersionHistoryPage` 与同范围的原生 `selectVersionHistoryPage_COUNT`；COUNT 只计计划行，不投影正文版次或执行不必要的关联。
- 排序使用现有白名单解析器和 Mapper 固定分支，不向 PageHelper 传入需重写 JSON 投影的排序 SQL，不使用客户端原始 SQL 拼接。非分页历史读取保留原调用。
- 回归必须经过真实 Service + Mapper + PageHelper，验证非首页、总数、排序和来源不存在时的分页上下文；仅调用 Mapper 无法发现来源检查提前消费分页的问题。

#### 4. 必需验证

- 真实 Mapper/H2 覆盖广核、中核，独立草稿、创建人/其他账号、B 草稿与提交/审批/退回、换人连续升版、归属缺失、逻辑删除和供方隔离。
- 核对选择版本后才执行搜索、状态筛选、排序和所选 ID 条件，列表、COUNT、分页总数一致且一系列一行。
- 真实 Service 与 Excel 导出覆盖创建人导出 B、其他人导出 A、夹带草稿及失效选择整体失败，旧版身份与历史入口保持正确。
- 保留可信身份覆盖、草稿详情/子资源/复制/预览拒绝，以及授权流程动作退回草稿的 Service 回归；重跑导出、Controller、供方与下游来源相关测试。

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
