# 执行与核验

- 仅在 47.120.64.188:15432/sfjzcms 执行已授权的退役迁移 schema 清理；已核对实例 7703571848586916136、库 OID 16388。
- schema 中仅有 state 表及其主键索引，未发现业务对象依赖。已使用 PostgreSQL 原生工具保存 schema 备份及恢复 SQL，SHA-256 见受限目录 backup-manifest.json。
- 正向 SQL 以 RESTRICT 在单个事务内删除表及 schema；未使用 CASCADE。提交前和提交后的独立只读核验均确认 public 结构、数据摘要及序列值完全一致。
- public 保持85表、17,902行、10函数、2存储过程、63序列、306索引、136用户触发器。其他schema保留，5432端只读查询未修改。
- 执行资产：D:/liangyu/code/.codex-backups/sfjzcms-retired-schema/20261124-15432-sfjzcms/。含 schema-before.dump、forward.sql、rollback.sql、verify.sql、execution-report.json 和四库只读对象对比。
- 所有本轮客户端进程正常退出，数据库连接关闭；没有启动服务、结束用户进程、修改应用代码或进行Git分支/提交/推送操作。

## 用户中途对象数量问题

当前完整结构基准为10函数、2存储过程、63序列（62个identity和1个普通自增序列）。15432两库一致；5432两库均2函数、2存储过程、125序列，缺同样8函数且各有62个未绑定序列；不以残缺库数量反向删除完整库业务对象。
