# 完整复制结果

两个源库按各自一致性快照完整复制到5432同名空库，均已提交并完成独立复核。

| 数据库 | 全部非系统表 | 快照行数 | public函数/存储过程/序列 | public索引/用户触发器 |
| --- | ---: | ---: | --- | --- |
| sfjzcms | 85 | 17,902 | 10/2/63 | 306/136 |
| sfjzcms_dev | 90 | 96,877 | 10/2/63 | 304/136 |

sfjzcms_dev包含public的85表及历史备份schema的5表；没有从另一源库混用数据。已退役的迁移schema在源中不存在，因此未重建。

## 核验依据

- 源端只读REPEATABLE READ导出snapshot_id，pg_dump与预期元数据/数据哈希计算使用同一快照。
- 每库一个目标事务；实例/库OID与空库前置检查通过，原生SQL按依赖恢复，verify.sql逐项检查后才COMMIT。
- 所有schema、表/列及注释、函数/存储过程定义与权限、索引、约束、用户触发器、序列配置/绑定、自定义排序规则属性、扩展、策略及规则指纹均与源快照一致。
- 全部85/90表的行数和逐行完整内容聚合SHA-256一致，包含主键、业务流水号、历史与软删记录，不仅比较数量。
- 63个序列的last_value和is_called按原生归档精确核验，没有重复的未绑定序列。
- 提交后使用新的只读连接核验，逻辑对象指纹无差异；两库已执行ANALYZE。未做浏览器/前后端业务验收，也未启动或重启服务。

## 用户确认的运行变化

用户明确选择“服务保持运行，接受复制快照一致、运行表后续变化”。复制前未暂停目标后端；提交后心跳、调度、邮件扫描及登录行为对目标的合法更新保留，不做覆盖式二次同步。如下变化均出现在提交前全量核验通过之后：

- sfjzcms：qrtz_fired_triggers、qrtz_scheduler_state、qrtz_triggers、sys_auth_audit、sys_mail_scan_cursor、sys_user；后续序列变化：sys_auth_audit_audit_id_seq。
- sfjzcms_dev：qrtz_scheduler_state；后续序列变化：无。

## 平台差异

- 源为Windows PostgreSQL18.6，数据库默认locale为Chinese (Simplified)_China.936；目标为Linux PostgreSQL18.7，默认locale为en_US.UTF-8。平台相关信息不可能逐字一致，没有重建数据库或伪造该配置。
- 自定义sfjz_ai_ci的provider/locale/deterministic及字段绑定一致；实际ICU排序版本源为153.128、目标153.121，均匹配各自平台实际版本。逻辑元数据核验不将平台版本号当成业务对象差异。

## 备份与回退

受限目录：D:/liangyu/code/.codex-backups/sfjzcms-full-copy/20261124-fresh-5432/。每库保存复制前空库完整备份、源一致性归档、SHA-256清单、正向SQL、提交前verify.sql、人工回滚至空库SQL、客户端PID及日志。回滚会删除复制后新增数据，必须先停写并保全现状，不自动执行。

## 工作区与进程

未修改应用代码或数据库连接配置，用户已有的后端application-dev.yml、前端Login/index.tsx及历史文档改动保留；没有分支、提交、推送或PR操作。原局部修复计划被本次完整复制替代，旧SQL不再执行。所有本轮客户端进程与源快照连接均已退出/关闭。
