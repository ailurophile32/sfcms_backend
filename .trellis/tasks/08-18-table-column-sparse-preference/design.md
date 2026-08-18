# Design

## Backend

- 保留旧有效偏好 GET；新增 `/preference/{tableName}/layers` 分层 GET。
- 分层响应包含 `systemDefaults`、`userPreferences`、`effectivePreferences`，统一复用安全 VO，不暴露主键、用户 ID 和审计字段。
- Service 单次读取系统层和用户层，分别生成原始层与逐字段合并的有效层。
- SETTINGS 继续使用“清空个人设置字段 → upsert 本次完整稀疏状态 → 删除全空占位记录”的事务替换语义。
- 移除基于稀疏请求项推断最终全部隐藏的错误校验；枚举、顺序、Key、批量上限校验保留。

## Frontend

- 分层 service 读取三层数据库覆盖。
- 偏好加载模块以代码列分别生成：
  - 继承基线：代码默认 + 系统默认；
  - 最终有效列：代码默认 + 最终有效覆盖。
- MyTable 保存继承基线并传给注册表格列设置组件。
- 稀疏 builder 比较当前设置与继承基线：
  - 显隐、固定位置逐字段保存差异；
  - 顺序序列不同时，为当前业务列保存规范化全序，避免部分 order 产生冲突；
  - 无差异返回空数组。
- 三分区渲染、组内拖拽、保存刷新和重置交互保持不变。

## Compatibility

- 仅 `system-user` 使用分层读取与稀疏 SETTINGS。
- 旧有效偏好 GET 保留。
- 未注册表格继续旧 `/column/*` 链路。
- WIDTH 请求、数据库结构和管理员接口范围不变。