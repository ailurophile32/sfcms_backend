# Internal Witness Plan Capacity Contract

## 1. Scope / Trigger

Use this contract when the internal witness plan API, sorting, or current-view export needs a capacity derived from `jobNo`. Capacity is a persisted read-only derivative: it must not change the stored job number or plan workflow.

## 2. Signatures

- Parser: `JobNoCapacityParser.parse(String jobNo) -> Integer | null`
- Response field: `SfInternalWitnessPlan.capacityMw: Integer | null`
- Current-view column: `capacityMw`, title `容量值`
- Database: `sf_internal_witness_plan.capacity_mw bigint NULL` (PostgreSQL; see `sql/sfjz_business_reset_pg18_20261106.sql`); writes are derived from `job_no` before insert or update.

## 3. Contracts

- Normalize input with NFKC, trim, and uppercase conversion.
- Strip the exact SAP prefix `Z-1307` before matching a standard code.
- Standard codes own parsing priority. Confirmed `AB/AN/AS`, `BB/BN/BS`, `NE`, and `NF` prefixes use a three-digit capacity; supported ordinary codes use a four-digit capacity.
- Only after standard matching fails, accept an explicit positive `1-4 digit + MW` suffix.
- List/detail JSON exposes the persisted numeric MW value. The UI and current-view export format it as `<value>MW`; `null` is displayed as `未分类`.
- Every insert or update that writes `job_no` recalculates `capacity_mw` through `JobNoCapacityParser`; clients cannot submit an independent capacity value.
- The fixed complete export remains unchanged because the derived field has no `@Excel` annotation.

## 4. Validation & Error Matrix

| Input condition | Result |
| --- | --- |
| Confirmed standard code | Parsed positive MW integer |
| Standard SAP-prefixed code | Strip prefix, then parse |
| Full-width or lower-case characters | Normalize, then parse |
| Explicit trailing `数字 + MW` legacy text | Parse the suffix |
| Empty, zero-capacity, malformed, or custom code | `null`; do not throw or block the plan flow |

## 5. Good / Base / Bad Cases

- Good: `B1000W30C164 -> 1000`, `BN050A30J001 -> 50`.
- Base: `A123 1000MW -> 1000` through the legacy fallback.
- Bad: `SPECIAL-2026-001 -> null`; never infer capacity from arbitrary digits.

## 6. Tests Required

- Parser tests cover ordinary four-digit codes, all confirmed three-digit prefix families, SAP prefix, NFKC normalization, legacy suffixes, zero, empty, malformed, and custom inputs.
- `TableConfigurationRegistryTest` asserts `capacityMw` is present for `plan-internal-witness-plan` while auxiliary columns remain excluded.
- Current-view export asserts both `<value>MW` and `未分类` output.
- Frontend registry tests assert the shared column definition contains `capacityMw` immediately after `jobNo`.
- Frontend and backend sorting whitelists both accept `capacityMw` and resolve it to `capacity_mw`.
- Production frontend build and the related backend reactor compile must pass.

## 7. Wrong vs Correct

### Wrong

Parse arbitrary digits in the UI, accept a client-supplied capacity independently from `job_no`, or add the field to the fixed complete export implicitly.

### Correct

Parse in the backend save boundary with `JobNoCapacityParser`, persist the nullable numeric result, and let list sorting/UI/export consume that shared value.
