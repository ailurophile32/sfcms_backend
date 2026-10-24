# 技术设计

## 边界与数据流

```text
通知设置页面
  → PUT /system/notification-setting
  → sys_notification_rule.advance_days / enabled_flag

RCA 发起邀请或重邀
  → appendCurrentNodeNotices(actionCode)
  → 按 actionCode 读取对应通知规则
  → 写入 sys_workflow_task.notify_time / due_time

Quartz 每分钟扫描
  → 正常工作流任务沿用原逻辑
  → RCA analysisFill / measureFill 仅按已固化 due_time 更新逾期阶段
  → 不根据当前规则回算历史任务
```

## 规则模型

- 两个新编码继续使用 `SysNotificationRuleCode` 和 `sys_notification_rule`。
- `advance_days` 在这两条规则中解释为“填写时限（自然日）”。这是规则编码级语义，不改变其他规则字段含义。
- 规则类型沿用无需固定接收人的普通提醒类型；接收人来自邀请目标用户。
- 默认值分别为 7、14，范围沿用现有通知天数校验上限。

## 截止时间计算

- 计算口径复用现有自然日截止逻辑：邀请当天不计为完整办理日，截止点落在最后一个允许自然日之后的零点。
- `due_soon_time` 保持为空；本需求只有超时提醒，没有新增临期阶段。
- 创建和重邀均使用本次 `notify_time` 计算。
- 保存通知设置产生的同步任务不回填或清空协填任务的截止时间。

## 调度兼容

- `updateDeadlineReminderStages` 扩展为：
  - 原 `record_type=0` 任务保持临期及逾期逻辑；
  - `record_type=2` 且 action 为 `analysisFill/measureFill` 时，仅在 `due_time <= now()` 后进入阶段 2。
- `reconcileWorkflowTaskDeadlines` 继续只重算 `record_type=0`，保证配置只影响新邀请。
- 协填完成后不再是 pending，现有扫描条件自然排除。

## 前端

- 扩展通知规则顺序、校验和配置卡片，不新增页面路由或表格。
- 数字输入标签对新规则显示“填写时限（自然日）”。
- `mapNotificationSettingResponse` 接受空值并返回安全默认，避免后端业务异常被二次转换成白屏；原始错误仍由统一请求层展示。

## 数据库升级与回滚

- 正向 SQL 使用 `INSERT ... SELECT ... WHERE NOT EXISTS` 初始化两条规则，避免覆盖管理员已有配置。
- 回滚只在不存在关联接收人、业务通知且版本仍为初始化状态时删除对应规则；否则主动报错或保留数据，避免丢失运行数据。
- 本任务不执行远程数据库脚本。

## 风险与回滚点

- 主要风险是把普通抄送误纳入逾期扫描；用 actionCode 白名单限制。
- 主要兼容风险是重邀复用任务时保留旧截止时间；重激活路径必须覆盖 deadline 字段。
- 代码回滚不会自动清理已写入的截止时间；SQL 回滚与代码回滚需按发布顺序执行。
