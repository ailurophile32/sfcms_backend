# 实施记录

当前状态：已完成。

## 实现内容

- 后端新增管理员默认覆盖列表、事务性替换和恢复代码默认接口，并补齐 `system:tableColumn:list/edit/reset` 权限与管理员操作日志。
- 前端新增“系统管理 → 表格默认设置”页面，合并代码注册清单与数据库覆盖，支持筛选、显隐、排序、固定位置、宽度、保存确认和恢复代码默认。
- 配置菜单自身注册为 `system-table-column`，可继续使用用户个人列偏好。
- 新增幂等菜单/按钮升级 SQL 和对应回滚 SQL，不初始化列配置数据，不给普通角色授权。
- 审查修复管理员拖拽索引、重复刷新、失败提示、筛选未生效及 SQL NULL-safe 冲突识别问题。

## 验证结果

- 后端 JDK 21 聚焦测试：`SysTableColumnPreferenceServiceImplTest` 15 项、`SysTableColumnControllerTest` 1 项通过，Maven `BUILD SUCCESS`。
- 前端 Jest：3 suites / 13 tests 通过。
- 前端 Umi build：Webpack 编译成功。
- MySQL 8.0.45：隔离临时库中升级首次执行、重复执行幂等、权限记录计数、回滚清理均通过。
- 前后端 `git diff --check` 通过，仅后端存在 Git 的 LF/CRLF 提示。

## 数据库与回滚

- 升级：`sql/sfjz_table_column_default_admin_upgrade.sql`。
- 回滚：`sql/sfjz_table_column_default_admin_rollback.sql`。
- 回滚只删除本工单菜单、按钮及关联授权，不删除两张列配置表或用户配置数据。

## 提交约束

- 前后端按实际改动分别做本地提交。
- 不 push，不混入用户现有工作联系单改动和未跟踪文档。
