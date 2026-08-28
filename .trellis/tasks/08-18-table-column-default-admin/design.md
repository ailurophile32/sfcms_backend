# 设计

- 后端 GET /system/table-column/defaults 只返回数据库覆盖摘要和审计信息。
- 前端注册清单提供菜单元数据与代码默认列，并与数据库摘要合并。
- PUT /defaults/{tableName} 使用独立 DTO，一次事务内删除后批量 upsert 四类覆盖字段。
- DELETE /defaults/{tableName} 不触碰 sys_user_table_column_preference。
- 动态路由组件为 system/TableColumn/index，不修改 config/routes.ts。
