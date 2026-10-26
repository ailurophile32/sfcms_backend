# RCA 远程 sfjzcms SQL 适用性核查

时间：2026-10-22 23:21（UTC+8）。用户授权在远程 sfjzcms 执行本轮对应 SQL。

## 结果

使用 application-release.yml 对应连接，仅对 sfjzcms 执行只读查询，没有执行 DDL、INSERT、UPDATE、DELETE 或回滚脚本。

- 数据库 MySQL 8.0.46，RCA 报告 43 条。
- WF_RCA：config_id=102，启用，版本 v2.53；最新有效快照 snapshot_id=127，同为 v2.53。
- 配置与最新快照的指纹、流程管理员一致。JSON 仅相差 5 个业务节点的空 assignees 数组；该字段由 freezeAssigneeSnapshot 发布时生成。
- ensurePublishedSnapshot 的 RCA 配置变化判断使用 config_id 和 config_fingerprint；上述结果不触发开发库所见的重复发布路径。
- 历史有效快照中 v2.1 有 2 条，未删除或修改历史快照。当前版本不是 v2.1。
- sfjz_rca_upgrade.sql 新增的发布快照保护条件命中 0 行。
- sfjz_rca_restore_published_config_20261022.sql 的完整恢复条件命中 0 行。该脚本针对 sfjzcms_dev 的 v2.1、snapshot_id=128/v2.47，不能作为远程库迁移。

## 执行决策

本轮字段调整、协填通知和 NCR 手工关闭代码没有新增数据库迁移。远程库不符合开发库配置恢复条件，跳过恢复脚本及其回滚脚本。完整初始化脚本会重置菜单和角色授权，因此不为应用一处保护谓词而重跑初始化脚本。

本次无数据库变更，无需回滚；未改变远程流程版本、办理人、权限、历史实例或业务数据。没有进行远程页面端到端验收，不能把数据库核查视为功能部署验收。

## 本轮文件范围

- sfjzcms/master：仅新增本记录，未自动提交。
- 未修改 SQL、Java、前端代码、配置或依赖；未运行构建。
