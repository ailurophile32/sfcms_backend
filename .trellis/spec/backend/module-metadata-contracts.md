# Module Metadata and Supervision Agreement Contracts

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

```sql
active_unique_flag tinyint
  GENERATED ALWAYS AS (CASE WHEN del_flag = '0' THEN 1 ELSE NULL END) STORED;

UNIQUE KEY uk_sf_sa_active_job_project (
  factory_job_no_capacity,
  project_name,
  active_unique_flag
)
```

Upgrade and rollback scripts must remain separate:

```text
sql/sfjz_supervision_agreement_hardcode_upgrade.sql
sql/sfjz_supervision_agreement_hardcode_rollback.sql
```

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
| Same agreement job number with different project names | Allow both records |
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
UNIQUE KEY uk_sf_sa_job_no_capacity (factory_job_no_capacity)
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

```sql
active_unique_flag tinyint
  GENERATED ALWAYS AS (CASE WHEN del_flag = '0' THEN 1 ELSE NULL END) STORED;

UNIQUE KEY uk_sf_sa_active_job_project (
  factory_job_no_capacity,
  project_name,
  active_unique_flag
)
```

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
