# Knowledge Hot Search Contract

## 1. Scope / Trigger

Approved on 2026-10-20: expose real popular keywords below the knowledge search input. Keep document browsing heat, list filtering, attachments and personal search history separate. 数据库迁移按[公共数据库操作边界](../../../docs/engineering/project-rules.md#数据库操作边界)执行，测试任务本身不授权迁移。

## 2. Signatures

- `GET /knowledgeBase/search/hot` returns `AjaxResult.data: string[]`, at most eight keywords.
- `POST /knowledgeBase/search/record` accepts `{ "keyword": string }`, with no client-supplied date, user or increment.
- Both methods require `knowledgeBase:document:list` through `@PreAuthorize`.
- 当前 PostgreSQL 快照的 `sf_kb_search_daily` 使用 `stat_date date`、`keyword varchar(100)`、`search_count numeric(20,0) DEFAULT 1` 和 `last_search_time timestamp(0) without time zone`，均非空；计数保留原无符号范围的 CHECK，键为 `(stat_date, keyword)`，关键字沿用 `public.sfjz_ai_ci` 排序规则。执行迁移前核对目标库，不能仅依赖快照。

## 3. Contracts

- Trim leading/trailing whitespace only. Validate nonblank and at most 100 Java string characters at DTO and Service boundaries; preserve internal whitespace.
- Count explicit submit actions (button, Enter, hot-keyword activation), including searches with no results. Initial loading, typing, paging, sorting, refresh, scope/filter changes and view changes must not call the record endpoint.
- Use an atomic PostgreSQL `INSERT ... ON CONFLICT (stat_date, keyword) DO UPDATE SET search_count = sf_kb_search_daily.search_count + 1`; never read then overwrite a count.
- Query today and the preceding 29 calendar dates using server-side `LocalDate`. Group by keyword and order by `SUM(search_count) DESC, MAX(last_search_time) DESC, keyword ASC`, with a server-fixed limit of eight.
- Do not join document/user tables or persist users, IPs or event-level logs. This is shared per-keyword popularity, not personal history.
- `KnowledgeBaseSchedulingConfiguration.cleanupExpiredSearchStatistics` runs at 02:40 daily. Delete only rows strictly before today minus 29 days; physical removal is appropriate for these expiring aggregates and is idempotent across instances.
- Frontend hot GET/POST use `skipErrorHandler: true` and catch their own failures. A failed auxiliary request must not block or replace the main search.

## 4. Validation & Error Matrix

| Condition | Behavior |
|---|---|
| Missing list permission | Reject both endpoints before Service |
| Null/blank keyword | Reject before persistence |
| Trimmed keyword longer than 100 | Reject statistics; frontend still executes the original search |
| Auxiliary storage read failure | Log failure and return an empty hot list |
| Auxiliary storage write failure | Log failure; main search remains independent |
| No data | Return an empty array; hide the entire hot row |
| Rollback ownership not declared | Abort without dropping an existing table |
| Owned table contains any rows | Abort deletion; require backup and separate data-disposal review |

## 5. Good / Base / Bad Cases

- Good: activating a hot word retains scope/product/type/time/tag, resets the page to one, and submits again even if the same word is already active.
- Base: two searches for one word on the same day atomically produce count two. The oldest included day remains visible until the next date boundary.
- Bad: incrementing inside `selectKnowledgeDocumentList` counts pagination and filter changes as new searches.

## 6. Verification

- Verify normalized input, window boundaries, top-eight ordering, atomic increments, expiry idempotence and storage failure isolation.
- Verify permissions through a real method-security proxy and DTO Bean Validation.
- Verify upgrade repetition and rollback guards in an isolated schema; never use a business schema for destructive script checks.
- Exercise existing frontend search tests plus hot-row placement, empty/error hiding, keyboard activation, scope/filter retention, same-word reload and absence of counts during paging/refresh.
- 测试保留遵循[测试与临时资产](../../../docs/engineering/project-rules.md#测试与临时资产)。

## 7. Wrong vs Correct

Wrong: record a keyword from the document list loader or on each keystroke; use a one-row all-time counter for a rolling window; drop a populated table during rollback.

Correct: call the dedicated record endpoint only from explicit submit actions, aggregate by day, bound the query date window, 并按已确认目标编写 PostgreSQL 正向/回滚 SQL，保留 ownership 和 nonempty-table guards。`sql/sfjz_knowledge_hot_search_upgrade.sql` / `sql/sfjz_knowledge_hot_search_rollback.sql` 为历史 MySQL 材料，不直接用于当前库。
