# 清理 15432 开发库退役迁移 schema

## 已授权范围

用户明确要求继续清理截图中的不需要对象。沿用前文定义，仅删除 47.120.64.188:15432/sfjzcms_dev 的退役迁移 schema 及 state 表；不修改 public 或其他 schema，不连接 5432 目标，不恢复此前同步。

## 验收

- 目标实例 system_identifier 必须为 7703571848586916136，库名 sfjzcms_dev。
- 删除前保存原生 schema 备份、SHA-256、正向/回滚/验证 SQL。
- 使用 RESTRICT 删除，禁止 CASCADE，出现范围外依赖则事务失败。
- 删除后用新只读连接确认 schema 不存在，public 结构、数据摘要和序列值与删除前相同。

## 验证资产

Git 外受限目录 D:/liangyu/code/.codex-backups/sfjzcms-retired-schema/20261124-15432/。本任务只记录操作证据，不引入应用对退役 schema 的新依赖。
