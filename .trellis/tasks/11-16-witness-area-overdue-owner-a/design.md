# 技术设计

## 触发与数据来源

每分钟 `NotificationDispatchQuartzJob` 调用 `dispatchDueNotifications()`。在流程任务期限阶段刷新后，新增见证通知工区逾期升级通知的创建与失效关闭步骤。

候选任务必须同时满足：

- `sys_workflow_instance.form_key` 为见证通知；
- 当前实例节点和任务轮次与任务一致；
- 实例快照对应节点的 `sectionKeys` 包含 `notice_entry`；
- 普通办理任务仍为待处理、通知已生效、`due_time` 已到且任务处于逾期阶段；
- 通知单和实例均有效。

负责人 A 优先从实例快照任一节点的 `ownerNoticeUserId` 读取；旧实例缺少该值时，通过 `sf_witness_notice.job_no` 匹配最新有效 `sf_supervision_agreement`，解析 `owner_names` 第一位。接收账号必须正常、未删除且在职。

## 通知模型

复用 `sys_business_notification`，规则编码为 `WITNESS_NOTICE_AREA_OVERDUE`，业务类型为 `WITNESS_NOTICE_AREA_OVERDUE`：

- `business_id` 保存见证通知 ID，便于邮件读取通知单号和页面跳转；
- `business_key` 使用 `instance_id:node_round`，保证一个节点轮次一条升级通知；
- `priority=3`，`trigger_time` 使用原任务 `due_time`；
- payload 保存 noticeId、instanceId、nodeRound、sourceTaskId、jobNo、workArea。

唯一键 `(rule_code, business_key, recipient_user_id)` 保证重复扫描幂等。若 A 已是当前节点 `notice_enabled=1` 的有效办理人，则普通逾期链路已经通知，不再创建升级通知。

不创建 `sys_workflow_task`，因此不改变办理权限、会签/或签人数和流程流转。

## 生命周期

每次派发和夜间全量校准均执行：

1. 创建或恢复当前仍有效的逾期升级通知。
2. 将来源任务不再逾期、流程离开节点、规则停用、A 失效或 A 已成为正常通知办理人的开放通知标记为已解决。
3. 触发已有用户通知版本刷新和邮件业务通知扫描。

## 数据脚本

正向脚本新增隐藏的内置通知规则和邮件类型 16 模板，不改表结构，并用 `create_by=migration_20261116` 标识本迁移创建的配置。回滚仅在规则带该标识时解决开放通知、删除该规则，并逻辑删除带相同标识的活动模板；目标库预先存在的同编码配置与通知保持不变，历史邮件和通知记录继续保留审计。

## 验证

- Mapper XML 契约测试验证候选范围、冻结/回退 A、幂等键、失效关闭及不写流程任务。
- 邮件 Mapper/分类/登记测试验证业务单号、业务名称和邮件类型 16。
- Service 测试验证分钟派发及夜间校准均调用新规则。
- 执行聚焦 Maven 测试和 `liangyu-admin` 依赖编译。
