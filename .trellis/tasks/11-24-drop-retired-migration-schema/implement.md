# 执行与验收

- 用户授权清理 47.120.64.188:15432/sfjzcms_dev 中前文已退役的迁移 schema。本次仅清理该 schema 和 state 表，未连接 5432。
- 已核对实例 system_identifier=7703571848586916136，schema 中只有 state 表及其主键索引，没有业务对象依赖。
- 先以原生 pg_dump 备份该 schema，生成恢复 SQL 并校验 SHA-256；资产保存在 Git 外受限目录 D:/liangyu/code/.codex-backups/sfjzcms-retired-schema/20261124-15432/。
- 正向事务采用 DROP TABLE RESTRICT 和 DROP SCHEMA RESTRICT，未使用 CASCADE。事务内核对范围和 public 前后结构、数据摘要及序列值，全部一致后提交。
- 提交后使用独立只读连接再次核验 schema 不存在，public 指纹仍完全一致。
- public 保持 85 表、96,819 行、10 函数、2 存储过程、63 序列、304 索引、136 用户触发器；另一个历史备份 schema 保持原样。
- 备份与恢复 SQL 生成进程均正常退出，数据库连接均已关闭；没有启动服务、结束用户进程或修改应用代码。没有分支、提交、推送或 PR 操作。
- 人工回退入口为受限目录内 rollback.sql；仅当 schema 不存在且实例身份匹配时才允许恢复，不覆盖现有对象。本次未执行回退。

执行结果详见 evidence/execution-report.json；当前后端原有跟踪文件未新增修改，前端原有历史文档改动继续保留。
