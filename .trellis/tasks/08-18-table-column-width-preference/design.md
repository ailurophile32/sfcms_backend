# Design

## Data flow

代码静态列定义 → 根据注册表识别 tableName → 查询系统默认和当前用户宽度覆盖 → 前端按 columnKey 合并 → MyTable 渲染 → onResizeStop 提交 WIDTH → 用户偏好表 upsert。

## Backend boundary

- Controller 负责从登录上下文取得用户 ID并返回统一响应。
- Service 负责请求校验、系统默认/个人覆盖合并、WIDTH 写入和重置事务。
- Mapper 负责按 tableName/userId 查询、批量 upsert 和作用域删除。
- 数据表采用稀疏覆盖；NULL 表示本层没有覆盖。

## Frontend boundary

- 注册表负责稳定 tableName 和可配置列元数据。
- 统一列偏好模块负责请求、宽度合并、加载失败回退和保存入口。
- MyTable 只在注册表命中时使用新链路；其他调用维持旧实现。
- 系统用户页面与注册表复用现有 columnData 的业务列定义，不复制渲染逻辑。

## Compatibility

- 不修改或删除旧 `/column/getByTableName`、`/column/updateList` 调用。
- 不接入未注册页面、内嵌表格、选择器或详情临时表。
