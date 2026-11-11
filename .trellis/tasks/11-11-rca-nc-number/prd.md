# 意见整改单 NC 编号及简化处理必填联动

主任务及唯一业务需求来源：[前端 PRD](../../../../sfjzcms_ui/.scratch/rca-nc-number/PRD.md)。

## 后端实施

- 在 `SfRcaReportServiceImpl` 接入现有 `sf_rca_report.form_json.ncNo`；字符串去首尾空白，空值及缺省兼容。
- 新增和问题登记更新使用显式字段白名单；草稿不执行 NC 必填，正式简化提交必填，在写入和流程事件前拦截。
- 后续节点不能覆盖问题登记 NC 编号，复制重置为空，流程留痕使用“NC编号”。
- 不修改表结构、Mapper、接口路径或响应外层结构；不部署、不执行数据库脚本。

## 验证

定向执行 `SfRcaNcNumberTest`、`SfRcaDraftRequiredFieldsTest`，共 50 项通过（新增 13 项、既有 37 项）。未连接业务数据库做真实事务回滚或接口性能测量，未部署。命令、进程清理与前端静态检查阻塞结果统一记录到[前端 Issue](../../../../sfjzcms_ui/.scratch/rca-nc-number/issues/01-nc-number.md)。
