# Design

## Backend

- 请求列项扩展为通用覆盖项，Service 按 `WIDTH` 与 `SETTINGS` 分支校验。
- WIDTH 继续批量 upsert `column_width`。
- SETTINGS 在同一事务中先清空当前作用域的设置字段，再 upsert 本次非空设置，最后删除所有覆盖字段均为空的记录。
- SETTINGS SQL 不写入或更新 `column_width`；个人重置仍调用现有作用域物理删除。

## Frontend

- 偏好合并模块将数据库规范值映射为 MyTable 现有 `显示/隐藏`、`左侧/中间/右侧` 数据模型。
- `MyColumnSetting` 根据注册状态分流：注册表格使用新 SETTINGS/DELETE；未注册表格维持旧逻辑。
- 已注册表格列设置复用 `columnsDatas`，不复制用户页面的基础列定义。
- 使用单个可拖拽有序清单，每项包含显隐勾选和固定位置选择；保存前校验至少一个业务列可见。
- 保存或重置成功后通过 MyTable 回调重新加载有效偏好。

## Compatibility

- 仅 `system-user` 命中新 SETTINGS 链路。
- 旧 `/column/getByTableName`、`/column/updateList` 保留。
- 管理员默认、其他菜单主表、Ant Table、ProTable 不在本工单范围。
