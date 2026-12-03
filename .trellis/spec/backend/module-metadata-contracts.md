# Module Metadata and Supervision Agreement Contracts

## 标准工序模板与见证点模板名称同步（2026-12-03）

- 标准工序模板菜单的独立按钮权限为`basicSettings:standardProcessTemplate:sync`；`GET /basicSettings/standardProcessTemplate/sync/preview`、`POST /sync/check`、`POST /sync`均要求该权限，最后两项路径沿同一基础路径。普通新增、列表或字典权限不能替代同步权限；真实操作人取登录会话。只添加按钮菜单，不自动授权普通角色。
- 复用`sf_witness_point_template`和`sf_dict_data/sf_dict_type/sf_dict_ref`，不新增业务表或字段。按用户最新确认，仅统一四种字段的叫法：四字段独立去重、独立统计；下拉只取标准模板的对应字段，既不拼接也不级联，不再校验四字段是否属于同一条标准记录。工区/工序来源以实际字典label显示，不把历史错误快照当字典编码。
- 预览返回`version/fields/affectedTemplates/sharedMenus`；`fields`按产品类型、部件、工区、工序排列，每项含`key/label/sources/options`。来源含`source/templateCount/blockedReason`，列出该字段尚不同名或该字段快照待修复的名称；选项含`value`（代表该名称的有效标准模板ID）与`label`（仅该字段值）。同名目标只保留一个代表ID；已经同名且快照一致的字段不要求再选择。
- 预检及确认请求改为`{version,mappings:[{field,source,standardTemplateId}]}`，至少一项即可，最多10000项；每项字段限定`productType/componentName/workArea/processName`，同字段来源不能重复，目标由服务端从有效标准记录相应字段提取，不接受任意目标文本。旧`matches/groupId`请求不再有效，空请求/非法字段由Bean校验与Service双层拒绝；前后端须同步发布。只预检和应用本次选择，未选名称、未选字段及其旧快照保持原样；未选的缺失字典或未统一名称不阻断本次单项。
- 产品类型、部件按所选原名称批量写回所有同名有效模板；工区/工序按可被见证点菜单引用的稳定dict_code改label，value始终保持不变，且只更新这一个所选字段在所有相关有效模板的名称快照。维护已被引用停用项保留停用状态，不恢复删除字典、不猜测dict_code代替value。标准库、见证点、核电标志、修正天数、创建审计和历史删除模板不变；真实更新字典label时更新字典类型审计，使现有版本通知生效。
- 预览与预检只读重复读事务，确认时仍按类型→引用→字典项/模板→标准库锁定并重读版本；保留来源/目标存在、字典可见且无歧义、同一code目标一致、最终label重名及长度、最终六项唯一键校验。仅保留实际数据约束，不要求补齐其他映射，不校验四字段组合或共享名称是否对应同一条标准。全部选中项先预检再写入，任一异常全批回滚；直接名称交换在事务内暂存，避免非延迟唯一索引误报。
- 前端使用公共Modal/Select/Table恢复四组左右对照，四列清单之间独立、同行无业务关联；每列显示待统一项数/已选项数，完整清单虚拟上下滚动，无页签、分页或组合例外页。下拉打开才提供完整选项，关闭保留所选label。临时名称录入网格按弹层列偏好排除条款不注册台账偏好。只选一项就自动预检，通过后可确认；请求失败保留选择，取消不写库，重复点击只发一次写入，过期预检响应丢弃，成功后保留列表刷新回调。
- 已授权开发库执行权限迁移`sfjz_standard_process_name_sync_permission_pg_20261203.sql`，回滚/核验同名后缀文件。用户补充要求删除缺失工序字典引用的模板，已逻辑删除明确的726个ID并保留快照和`sfjz_witness_template_orphan_process_cleanup_20261203_192523_*`恢复资产；停用但存在项保留。功能交付不自动替用户选择真实匹配或执行名称同步。

## 标准工序模板库（2026-12-03）

- 独立接口 `/basicSettings/standardProcessTemplate` 提供 `list/meta/{templateId}`、新增、编辑、删除、`importData` 和 `importTemplate`。权限前缀相同；导入只要求 `import`，不要求 `edit`，不自动授权普通角色。
- `sf_standard_process_template` 的产品类型、部件、工序、工区均保存文本，不使用或新增字典。部件固定为定子、转子、定子线圈、转子线圈、集电环/励磁机；`meta.components` 提供选项。标准周期单位天，新增/编辑/导入均选填，空白保存NULL、不补0；标准周期使用PostgreSQL `varchar`（不使用text），Java `String`、前端 `string`，文本输入，不再做数值范围或两位小数校验。保留字符串中的小数位和末尾0，仅去首尾空白；Excel数值读取实际值的字符串，避免显示格式舍入。编辑传null可清空旧周期，重复导入仍不覆盖已有值；meta以cycleType=string替代cycleScale。
- 用户确认的固定版式是表头名称匹配通则的明确例外：第1行标题，第2行数据；A列产品类型，五组列分别为B/F/K、M/Q/V、X/AB/AG、AI/AM/AR、AT/AX/BC。仅真正纵向合并的A格读取区域首格，普通空格不继承，各分组独立校验。
- 全文件先聚合分组错误、提示及原行列坐标。产品类型、工序或工区缺失时，该组无效并跳过，仅返回“未填写，该组已跳过”的提示，不带长度要求，也不阻断其他完整组；标准周期选填，留空保存NULL且不产生提示或错误。完全空组不报错。其他必需字段非空超长、无法读取的周期单元格及公式结果错误仍阻断本次全部业务写入。四项文本为有效记录唯一键，库内已有及文件内后续重复均正常跳过，即使周期不同也不更新。分块增量新增在同一事务中执行，并发由部分唯一索引和 `ON CONFLICT DO NOTHING` 保证，任一写入异常整体回滚。
- 导入仅接受 `.xlsx`、10MB；只按名称读取“标准周期”Sheet，最多5000个非空数据行，其他Sheet全部忽略，不限制业务Sheet数量。缺少目标页时明确提示，不回退读取其他页。拒绝宏、外部链接和加密文件。本模块只读取固定业务列；业务字段公式只取Excel已保存的文本/数字结果，禁止服务端重算。缺少缓存或Excel单元格结果错误属于错误，不能把POI默认的无缓存0当成有效周期。原工作簿副本沿用公共标注与安全下载，本菜单业务Sheet追加列名及“导入错误标注”Sheet信息列均使用“导入结果提示”；兼容旧“额外提示”标注文件重新导入。缺项及文件内重复通过warningFileName返回文件，不计错误，补全后可完整重导。下载模板只含“标准周期”Sheet，不追加填写说明，文件名为“标准工序模板库导入模板_v2.xlsx”；上传弹窗不附加长篇格式说明。
- `total/success/skipped` 统计原表物理业务行，`created/existingCount/invalidGroupCount/incompleteGroupCount` 独立统计新增、已有、错误与不完整分组；`errorCount/errorRowCount` 只统计错误，`warningCount/warningRowCount/warnings` 独立返回缺项提示。仅有提示时status=partial、failed=false、failedCount=0，完整组继续新增，弹窗保留提示，新增后刷新列表；全部不完整时不写入。真正校验失败统一 `status=failed, failed=true, success=0, created=0, skipped=0, failedCount=total`；文件保留完整原文件，修正后重新上传。
- 重复提示明确区分`fileDuplicateCount`（文件内后续重复）与`databaseExistingCount`（有效唯一候选与库内已有冲突），摘要分别写“文件内重复跳过”“库内已有跳过”，兼容字段existingCount保留两者合计。文件内每个后续重复组均定位原工序单元格，标注原行号、部件及首次出现行号；不完整计数独立，不因重复提示增加。全部文件内重复明细与缺项提示均写入“导入错误标注”Sheet，不受API前100项展示上限影响；重复仍不覆盖首条或已有周期。
- 每条重复提示正文必须同时明确两端实际坐标，例如“第125行（M125，转子）与第38行（M38，转子）重复”，逐条对应其自身业务键的首次出现行；第三次重复仍指向第一条，不能统一引用一个行号。该正文同时进入业务Sheet的“导入结果提示”列与“导入错误标注”Sheet，不要求用户自行拼接行号列和原因。
- 列偏好 `basic-standard-process-template` 按本次已确认展示范围仅注册五个业务字段；审计字段入库但不加入本列表，操作及辅助列排除。迁移、回滚和核验脚本位于 `sql/sfjz_standard_process_template*_pg_20261203.sql`，仅本次明确授权的开发库执行。

## Scenario: Five-Menu Hard-Code Governance

### 1. Scope / Trigger

- Apply this contract when changing dictionary-backed options, Excel import schemas, status semantics, or attachment rules in:
  - Work Area Settings
  - Witness Point Template
  - Production Schedule
  - Component Plan
  - Supervision Agreement Ledger
- The backend owns technical contracts through module `/meta` endpoints. The frontend consumes them and must not inject static fallback business options.
- This scenario does not implement supervision-agreement reminders, witness-plan creation, or auxiliary production-schedule detail persistence.

### 2. Signatures

#### Metadata APIs

```text
GET /basicSettings/supervisionAgreement/meta
GET /basicSettings/witnessTemplate/meta
GET /planManagement/productionSchedule/meta
GET /planManagement/componentPlan/meta
```

#### Supervision Agreement APIs

```text
POST /basicSettings/supervisionAgreement/importData
multipart: file, overwriteExisting=false

POST /basicSettings/supervisionAgreement/risks
body: [{ factoryJobNoCapacity, projectName }]

POST /basicSettings/supervisionAgreement/attachment/upload
multipart: file

POST /planManagement/productionSchedule/importData
multipart: file, planCycle, meetingTitle
```

#### Database Contract

数据库方言、删除标记及监造协议唯一性现状见[数据库规范](database-guidelines.md#scenario-supervision-agreement-active-only-uniqueness)。旧生成列和 MySQL 升级脚本仅用于历史追溯；修改该模块前核对 Mapper 的工号/项目查询与目标库实际索引，确认后再生成 PostgreSQL 正向及回滚 SQL。

### 3. Contracts

- `supervisionAgreement/meta` returns:
  - stable dictionary types for agreement status, supervisor party, decomposition status, and yes/no;
  - attachment extensions;
  - single-file, count, and total-size limits.
- `witnessTemplate/meta` returns:
  - sheet name;
  - ordered standard headers and aliases;
  - four unique fields;
  - match-offset default/min/max;
  - dictionary types.
- `productionSchedule/meta` returns:
  - witness-plan and import status options;
  - yes/no dictionary type;
  - five recognized template sheets with per-sheet `required` flags;
  - `行动项跟踪` as the only required sheet;
  - `制造作业计划`, `外部服务`, `设备修理`, and `人员能力` as optional sheets;
  - standard sheet names and compatibility aliases;
  - manufacturing-plan headers and aliases.
- The formal action-item sheet name is `行动项跟踪`; legacy `行动项` remains an accepted alias.
- The downloadable production-schedule template still contains all five recognized sheets even though four are optional during import.
- Production-schedule import uses `planCycle` and `meetingTitle` from the multipart request as authoritative values; workbook titles must not overwrite them.
- The manufacturing sheet is resolved in this order:
  1. exact sheet name `制造作业计划`;
  2. a sheet whose first nonblank row has cell A text containing `制造作业计划`, allowing month names such as `11月`.
- Manufacturing header compatibility includes `计划开始` for `planStartDate`.
- `监造协议` is the canonical import header for `isSupervised`: blank maps to the enabled yes/no dictionary value for `否`, and any nonblank text maps to the enabled value for `是`. Legacy `是否监造`/`监造` headers continue to require a valid yes/no dictionary label or value.
- `执行工区` is optional. A missing header or blank cell stores `null`; a nonblank value must match an enabled `work_area` label or value.
- Workbook `见证计划状态` is not imported. New details use status `0` (`-`).
- Production-schedule import responses include `fileName` and nullable `remark`; `remark` carries the file-level failure reason when import status is failed.
- Production-schedule import is atomic. If any business row fails validation, the transaction writes no plan or detail data and the response reports:

```text
success = 0
skipped = 0
failedCount = total
failed = true
```

  `failed` remains a required boolean compatibility field. A limited `errors` array may describe only the first errors, but its length must not replace the full `failedCount`.
- Row-level error workbooks are generated from a copy of the uploaded workbook. Preserve the original sheets, values, order, and business columns; mark the whole error row light yellow, mark the concrete error cells with red font, and append an `错误说明` column at the end of each affected detail sheet.
- When one workbook contains multiple plans, use one detail sheet and add an explicit plan-identifier column. Do not split equivalent detail structures into one sheet per plan.
- A fatal template error that cannot be mapped to reliable row/cell coordinates returns a copy of the original workbook with exactly one final `导入错误标注` sheet appended. Do not rename, delete, reorder, clear, or rebuild the original sheets.
- Structured error locations are transient technical feedback for the response and error-file generation. They are not persisted to business tables or newly introduced database columns/tables.
- An error workbook must remain importable after the user corrects the business values. Import parsing must explicitly ignore the appended `错误说明` column and final `导入错误标注` sheet under this compatibility contract.
- Error files are exposed through the existing temporary download identifier/lifecycle; clients must not receive or construct a server physical path.
- `componentPlan/meta` returns:
  - API/picker/display month formats;
  - sheet name;
  - standard headers and aliases;
  - work-area dictionary type.
- The supervision-agreement business key is always:

```text
factoryJobNoCapacity + projectName
```

  It applies to create, edit, copy, import, uniqueness checks, and risk queries; all runtime lookups filter `del_flag = '0'`.
- Soft-deleted agreement rows remain historical records and do not participate in uniqueness. Re-entering the same business key inserts a new ID instead of restoring the old row.
- `overwriteExisting=false` is all-or-nothing: any existing active business key causes zero writes for the batch; deleted-only matches are treated as new records.
- Agreement attachments allow only:

```text
pdf, doc, docx, xls, xlsx, jpg, jpeg, png
```

  Limits are 10 MB per file, 20 files per ledger row, and 100 MB total.
- Attachment save validation must read the server file under the configured upload root, use its real size, and ensure the display extension matches the stored-file extension.
- Dictionary or metadata loading failure keeps list/query available but disables dependent write operations.

### 4. Validation & Error Matrix

| Condition | Required behavior |
|---|---|
| Required `/meta` response is missing or invalid | Frontend shows an actionable error and disables dependent writes |
| Required dictionary has no enabled items | Do not inject static options; reject or disable the write path |
| Required dictionary default is missing | Reject creation when that field requires a dictionary default |
| Same agreement job number with different project names | 应用层预期允许；数据库索引存在待核对差异，见 Database Contract，不作为已验证结果 |
| Duplicate agreement composite key in one import file | Return row errors and write zero rows |
| Existing active agreement composite key with `overwriteExisting=false` | Return row errors and write zero rows |
| Existing active agreement composite key with `overwriteExisting=true` | Update the existing active row |
| Agreement composite key has deleted history only | Insert a new active row with a new ID; do not restore history |
| Production workbook misses `行动项跟踪` and its legacy alias | Reject the file and list `行动项跟踪` as missing |
| Production workbook misses any of the four optional sheets | Do not raise a missing-sheet error; parse the sheets that are present |
| Production workbook misses `制造作业计划` | Keep the existing `制造作业计划无可导入数据` result after sheet-presence validation passes |
| Production workbook uses legacy sheet `行动项` | Accept it as the alias of `行动项跟踪` |
| Sheet name is a month and first nonblank cell A contains `制造作业计划` | Parse it as the manufacturing sheet |
| Neither exact name nor title-based manufacturing sheet matches | Return `制造作业计划无可导入数据` after required-sheet validation |
| `监造协议` cell is blank / nonblank | Map to enabled yes/no dictionary value `否` / `是` |
| `执行工区` header or cell is blank | Store `null` and do not reject the row |
| Nonblank `执行工区` is absent from enabled `work_area` data | Reject the row with an actionable dictionary error |
| Import fails at file level | Return original `fileName` and the failure summary in `remark` |
| Any production-schedule business row is invalid | Roll back all business writes; return `success=0`, `skipped=0`, `failedCount=total`, and `failed=true` |
| Row-level errors have reliable coordinates | Copy the original workbook, mark error rows light yellow and concrete error cells red, then append `错误说明` as the last column of each affected detail sheet |
| One workbook contains multiple plans | Keep one detail sheet and use an explicit plan-identifier column; do not create one detail sheet per plan |
| Fatal template error has no reliable row/cell coordinate | Copy the original workbook and append one final `导入错误标注` sheet without changing the original sheets |
| Structured row/cell locations are produced | Use them in the response and error-file generation only; do not persist them as business data |
| User corrects and re-uploads an error workbook | Ignore the compatible explanation column/sheet and import the corrected business data normally |
| Client downloads an error workbook | Return the existing temporary download identifier; never expose a server physical path |
| String date cell is valid | Parse it as a date instead of calling numeric date APIs |
| Attachment display extension differs from stored extension | Reject the save request |
| Attachment path escapes the upload root or file does not exist | Reject the save request |
| Attachment exceeds a type, file-size, count, or total-size limit | Reject with the violated limit |
| Composite-key migration conflict query returns rows | Stop before DDL |
| Rollback single-job conflict query returns rows | Stop rollback until business data is merged or cleaned |

### 5. Good / Base / Bad Cases

- Good: import `GJ-001 + Project A` and `GJ-001 + Project B`; both are saved.
- Good: soft-delete `GJ-001 + Project A`, then import it again; preserve the deleted row and create a new active ID.
- Base: load the production-schedule metadata, display all five formal sheet names, mark only `行动项跟踪` as required, and download a template containing all five sheets.
- Good: import a workbook containing `制造作业计划` and `行动项跟踪` without requiring `外部服务`, `设备修理`, or `人员能力`.
- Bad: report `制造作业计划`, `外部服务`, `设备修理`, or `人员能力` as missing required sheets.
- Good compatibility: import a historical workbook containing `行动项`; treat it as `行动项跟踪`.
- Good compatibility: import a workbook whose sheet is named `11月`, whose A1 title contains `制造作业计划`, and whose headers include `计划开始` and `监造协议`.
- Base: keep missing/blank `执行工区` as `null`, map blank `监造协议` to `N`, and keep witness-plan status at `0`.
- Good: one invalid production row causes zero writes and returns `success=0`, `skipped=0`, `failedCount=total`, and `failed=true` even when only part of the structured error list is returned.
- Good: preserve the uploaded workbook, append `错误说明` after the business columns, mark the row light yellow and only the concrete error cells red, then allow the corrected file to be imported again.
- Good: for a multi-plan workbook, keep one detail sheet and identify each row with a plan-identifier column.
- Good: for a fatal missing-sheet/header error, preserve every original sheet and append `导入错误标注` as the final sheet.
- Bad: infer `planCycle` or `meetingTitle` from workbook text instead of using modal request values.
- Bad: treat a nonblank `监造协议` cell as a yes/no literal and reject values such as `已签订`.
- Bad: check agreement uniqueness only by `factoryJobNoCapacity`.
- Bad: report partial success or retain successful rows when any production-schedule row fails an atomic import.
- Bad: set `failedCount` to a truncated `errors.size()` or drop the compatibility field `failed`.
- Bad: generate a new workbook containing only invalid rows, overwrite original values, insert the explanation column between business columns, or create one detail sheet per plan.
- Bad: rebuild or replace the user's workbook for a fatal template error, rename/reorder original sheets, or put `导入错误标注` before the original sheets.
- Bad: persist structured row/cell coordinates as new business-table fields or expose a server physical download path.
- Bad: show hard-coded yes/no or status options after a dictionary request fails.
- Bad: trust attachment size or extension supplied only by the browser.

### 6. Tests Required

- Service test: dictionary defaults populate decomposition and AB fields while agreement status stays blank.
- Service test: agreement manual create and import ignore deleted history and insert a new row.
- Service test: default import rejects an existing composite key without calling insert/update.
- Service test: overwrite import updates the existing active composite key.
- Service test: forged attachment display/stored extension mismatch is rejected.
- Service test: production metadata marks only `行动项跟踪` as required while listing all five sheets.
- Service test: production template download still contains all five sheets.
- Service test: production import rejects a missing `行动项跟踪` sheet.
- Service test: production import succeeds when the three optional auxiliary sheets are absent and valid manufacturing rows exist.
- Service test: production import without `制造作业计划` does not report a missing sheet and retains the `制造作业计划无可导入数据` result.
- Service test: production import accepts header-only auxiliary sheets.
- Service test: production import accepts the legacy `行动项` alias.
- Service test: production import recognizes a month-named sheet by its A1 manufacturing title and accepts `计划开始`.
- Service test: modal `planCycle` and `meetingTitle` are persisted unchanged; workbook text does not override them.
- Service test: blank/nonblank `监造协议` maps to `N`/`Y`, optional `执行工区` maps through the dictionary, and witness-plan status stays `0`.
- Service test: file-level failure returns the original `fileName` and an actionable `remark`.
- Service test: one invalid production row rolls back all plan/detail writes and returns `success=0`, `skipped=0`, `failedCount=total`, and `failed=true`.
- Service test: a truncated structured error list does not reduce `failedCount`.
- Service test: row-level error output preserves original workbook data, marks error rows light yellow and concrete error cells red, and appends `错误说明` after all business columns.
- Service test: a multi-plan workbook keeps one detail sheet and includes a plan-identifier column.
- Service test: a fatal template error preserves all original sheets and appends exactly one final `导入错误标注` sheet.
- Service test: structured error coordinates are not persisted, and the returned error file uses the existing temporary download identifier rather than a physical path.
- Service test: after correcting the marked values, the generated error workbook can be imported again; the compatible explanation column/sheet is ignored.
- Frontend check: selected upload keeps its explicit `name`, and the result modal displays response `fileName` and `remark`.
- Service test: witness-template match offsets `-30`, `0`, and `30` pass; `-31` and `31` fail.
- Frontend test: configuration failure leaves static fallback options absent and write controls disabled.
- Build checks:

```powershell
mvn -pl liangyu-admin -am -DskipTests compile
.\node_modules\.bin\biome.cmd lint <changed-files>
.\node_modules\.bin\tsc.cmd --noEmit --pretty false
npm run build
```

### 7. Wrong vs Correct

#### Wrong

```typescript
const options = dictResponse.length
  ? dictResponse
  : [{ label: '启用', value: '0' }];
```

```sql
-- 错误示例：未经契约核对就假定只有工号唯一。
CREATE UNIQUE INDEX uk_sf_sa_job_no_capacity ON sf_supervision_agreement (factory_job_no_capacity);
```

```java
sheet.put("required", true);
```

#### Correct

```typescript
if (!dictResponse.length) {
  setConfigurationReady(false);
  return;
}
setOptions(dictResponse);
```

数据库结构以[数据库规范](database-guidelines.md#scenario-supervision-agreement-active-only-uniqueness)的现状核对为准；不复制历史生成列 DDL。

```java
sheet.put("required", REQUIRED_SHEET_NAMES.contains(sheetName));
```

```java
Sheet sheet = findSheet(workbook, List.of("制造作业计划"));
if (sheet == null) {
    sheet = findManufacturingSheet(workbook);
}
```

```typescript
setFileList([{ uid: file.uid, name: file.name, originFileObj: file }]);
```
