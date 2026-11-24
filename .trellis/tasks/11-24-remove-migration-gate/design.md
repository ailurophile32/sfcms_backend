# 实现设计

删除整个 PostgresqlDatabaseVerifier，不增加开关或替代 Bean。seal-pg 维持命令兼容，只输出数据与触发器核验报告；公共 schema 的 CREATE 权限限制移到已有 configure-local 角色配置。snapshot-pg 继续验证模板 SHA-256 和实际 public 表列契约，移除数据库标记查询。

重置脚本移除标记相关检查、锁定和快照项，保留其余范围与事务保护。历史运维批次 1 改为纯权限/会话设置补齐，其余业务批次不变；删除专用启动核验脚本及标记回滚分支，拒绝旧启动核验清单以免发生不完整回滚。

历史文档保留日期和执行事实，顶部标明机制退役。数据库已有 schema、业务数据、连接配置以及上次同步备份均不变。本次使用不连接数据库的 mock/SQLite 回归和 Maven clean package 验证，不启动服务。
