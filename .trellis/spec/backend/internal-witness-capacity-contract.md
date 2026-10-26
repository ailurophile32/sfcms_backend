# Internal Witness Plan Capacity Contract

## 1. Scope / Trigger

Use this contract when the internal witness plan API or current-view export needs a capacity derived from `jobNo`. Capacity is display-only: it must not change the stored job number, plan workflow, or database schema.

## 2. Signatures

- Parser: `JobNoCapacityParser.parse(String jobNo) -> Integer | null`
- Response field: `SfInternalWitnessPlan.capacityMw: Integer | null`
- Current-view column: `capacityMw`, title `容量值`
- Database: no column or migration; `capacityMw` is not mapped for insert or update.

## 3. Contracts

- Normalize input with NFKC, trim, and uppercase conversion.
- Strip the exact SAP prefix `Z-1307` before matching a standard code.
- Standard codes own parsing priority. Confirmed `AB/AN/AS`, `BB/BN/BS`, `NE`, and `NF` prefixes use a three-digit capacity; supported ordinary codes use a four-digit capacity.
- Only after standard matching fails, accept an explicit positive `1-4 digit + MW` suffix.
- List/detail JSON exposes a numeric MW value. The UI and current-view export format it as `<value>MW`; `null` is displayed as `未分类`.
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
- Production frontend build and the related backend reactor compile must pass.

## 7. Wrong vs Correct

### Wrong

Parse arbitrary digits in the UI, persist a guessed value, or add the derived field to the fixed complete export implicitly.

### Correct

Parse once in the backend service boundary with `JobNoCapacityParser`, expose a nullable numeric field, and let UI/export formatting consume that shared result.
