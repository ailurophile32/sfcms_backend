# 执行与验证记录

- 后端删除整个数据库启动检查类、旧启动核验 SQL；清理工具、重置和历史运维 SQL 的迁移状态表依赖。
- seal-pg 保留数据/触发器核验及本地报告；恢复工具保留模板摘要与实际表列契约检查。独立的 public CREATE 权限限制移到 configure-local。
- 前端仓库只在历史实施方案顶部增加退役说明，业务代码不变。
- `python -m unittest discover -s tools/postgresql -p test_migration_tools.py -v`：5 项通过，含成功核验/恢复、数据/触发器不符、实际列不符和快照损坏；全部使用 mock 与临时 SQLite，无远程连接。
- Maven 3.9.9 / Java 21.0.11：`mvn.cmd -B -pl liangyu-admin -am clean package -DskipTests` 成功。未运行全量 Java 测试；JAR 检查确认旧启动检查字节码不存在。
- 两仓库受版本管理的 Java/Python/SQL 可执行引用为零；psql 分支/包含文件、重置单事务及系统表/序列保护、改动文档链接、git diff --check 通过。
- SQL 只做静态结构检查，未在实际库执行；未启动服务或做浏览器验收。本轮没有数据库读写、提交、推送或分支操作。
- 初次测试的 fixture 缺少完成时间且未显式关闭 SQLite 连接，修正后 5 项全部通过。
- 自动审批拒绝了清理上一同步任务临时客户端及失败 fixture 的组合命令，仅返回 blocked by policy；命令未执行，未绕过或重试。临时文件与备份保留，相关进程均已正常退出或已在此前事务回滚时退出。

## 证据

构建日志与进程信息位于 evidence/maven-build.log 和 evidence/build-process.json；静态核验结果位于 evidence/static-checks.json。

## 后续事项

原 15432→5432 数据库同步未完成，按用户选择本次不继续；原任务和受限备份保留。原同步脚本依赖已退役机制，不再使用，后续若恢复同步须重新盘点并生成脚本。

建议后端提交说明：移除数据库启动门禁及迁移状态表依赖。
建议前端提交说明：标注 PostgreSQL 迁移启动门禁已退役。
