# 技术设计

## 数据与持久化

- 三张表新增非空 `del_flag` 和必要索引，保留现有唯一索引且不包含 `del_flag`，确保同一业务键只有一个物理记录。
- 列表、详情、更新、删除和统计 SQL 固定过滤 `del_flag='0'`；恢复和跨状态唯一校验使用显式命名的内部查询。
- 软删除更新 `del_flag`、`update_by`、`update_time`；恢复保留创建审计字段和主键。
- 部套件替换导入先软删正常明细，再按唯一键恢复或新增；统计只计算正常明细。
- 协议导入和手工新增可恢复软删记录；Excel 不管理附件，因此导入更新保留原附件引用。

## 字典与导出

- `matchWorkArea` 在边界接受 label/value，返回 `dict_value`。
- 页面 Select 继续以 value 提交、label 展示；导出前按启用字典把 value 转为 label。
- 升级 SQL 使用字典关系迁移存量 label；迁移前检查归一化后唯一键冲突。

## 前端公共交互

- `MyMultipleAction` 对单记录操作允许缺省 `myTableData`；`MyTableDelete` 沿用现有 props，不新增替代组件。
- `MyTableBatchActions` 的删除项使用 `MyTableDelete`，非删除项保持现状。
- 页面删除按钮传入明确的 `recordKey` 和现有 `updateData`，统一公共确认 class。
- 附件弹窗使用 `Modal + MyUpload` 管理草稿；确认时上传新增文件，附件移除只更新草稿，主抽屉保存时写回 `attachment_json`。

## 兼容与回滚

- HTTP 接口不变；协议删除 Service 增加操作人参数，Mapper 方法改为软删除/恢复。
- 回滚脚本在任何表存在 `del_flag='2'` 时用 SQL 异常中止，防止数据丢失或复活。
