# 全接口性能与数据准确性验收（2026-11-04）

接口清单共 **521** 条，其中本轮承接未验证接口 508 条，另对原有 13 条接口回归。当前状态：已达标 495、未验证 25、仍不达标 1。

## 关键实测

| 场景 | 样本 | 首次ms | 最大ms | P95ms | SQL范围 |
|---|---:|---:|---:|---:|---|
| 单张通知最后节点提交 | 31 | 422.7 | 522.1 | 512.1 | 10–10 |
| 6单批次最后节点提交 | 31 | 566.2 | 1166.5 | 728.5 | 13–13 |
| 6单批次提交预览 | 31 | 169.4 | 248.5 | 244.6 | 4–4 |
| 通知列表 | 31 | 314.7 | 393.3 | 371.0 | 7–7 |
| 用户下拉 | 31 | 81.7 | 110.4 | 107.8 | 2–2 |
| 通知轮询 | 31 | 47.1 | 68.5 | 60.7 | 1–1 |
| 登录 | 31 | 568.6 | 568.6 | 368.8 | 4–4 |

## 验收口径

- 所有耗时包含8000代理和完整响应体；成功与业务拒绝分开。JSON业务码200、文件完整性和代表性数据分别核对。
- 只在当前请求/事务内复用数据库事实；未以跨请求业务缓存、延迟实际写入或提前返回成功换取性能。
- SQL次数为Druid JDBC语句计数，不含数据库触发器内部SQL；未采集到时保留null，不填写0。文件早期样本和部分监控容量耗尽时段缺少SQL追踪，不能推断为零查询。
- 精确JDBC语句计数覆盖52条接口，其他接口的SQL次数未采集；HTTP耗时达标不代表其SQL追踪也已完整覆盖。核心单张/6单提交分别为10/13条SQL。
- 每个场景的firstMs是所记录场景的首次成功样本；不是为521条路由分别重启JVM所得。干净JVM启动首次登录另有568.6ms证据，后续代码由IDE DevTools重新就绪后验收。
- 仅代表当前库、所列合法数据量和正常单请求负载；不等同于所有最大文件大小、生产数据规模或并发负载验收。
- 首次发起依赖当前启用配置并会通知真实办理人的分支未作HTTP写入验收；现有冻结实例首节点推进不能替代这一覆盖。单据33保持已办结状态。
- 全局配置冲突、缺失外部集成、当前profile无映射等按用户选择保留未验证，不使用错误响应凑成功样本。
- 早期超时、失败与被中断的采样保留在原始证据中；新代码回归按同一场景全部样本判定，不删除该场景慢样本。批次反向采样曾因Windows报告文件共享锁中断，已保留成功样本续测，非接口业务失败。
- 通知列表和用户下拉曾在测试夹具较多且每次请求后写入约8MB报告的复测中分别出现1767.4/1828.5ms；后端对应277/684ms，未发生新增Full GC。清理夹具、降低记录I/O并关闭请求内线程转储后，正常单请求负载重新完整31次均达标。额外链路等待的单一根因尚未确定，不将重测解释为所有环境下该风险已消除。
- 邮件重试仅验证既有队列状态同步写入契约；不将成功排队计作SMTP投递成功。SMTP握手失败单独保留为不达标。
- 界面未做浏览器验收；GET登录跳转仅通过HTTP验证最终HTML响应。

普通接口完整响应严格小于 1000ms；明确为批量或大量合并的场景严格小于 2000ms。表中接口级 P95 是所选场景 P95 的最大值，逐场景首次、样本数、P95、数据量和适用阈值见 JSON。

## 关键优化与数据保护

- 流程办理沿用业务行、实例及任务锁定和逐单校验，将重复读取、任务/实例/日志写入及来源计划联动集中处理；成功响应仍等待事务提交。
- 完整详情使用当次SQL读取实例、任务、日志及负责人，减少重复组装；草稿创建、退回直达、历史办理人、会签和抄送按既有规则处理。
- 批量写回同时回填数据库实际更新时间、操作账号和审计ID，避免响应保留上一办理人的审计信息。
- 用户、角色、字典与导入采用当次批量读取；登录/文档/序列化仅预热解析元数据；代理和数据库连接保活不缓存业务响应。
- 已核验SQL计划。新增写SQL在当前库使用EXPLAIN估算，不执行写入型ANALYZE；临时表内另外完成字段、通知事实和失败回滚对照。

## 未达标与未验证

以下最大耗时可能来自业务拒绝或依赖失败，仅是已有尝试，不属于成功验收。

| 方法 | 接口 | 状态 | 最大ms | 原因 |
|---|---|---|---:|---|
| GET | `/api/internal/health/live` | 未验证 | 19.0 | 控制器仅在desktop profile注册；当前dev服务不提供该映射，不另启用户未要求的后端实例。 |
| GET | `/api/internal/health/ready` | 未验证 | 16.8 | 控制器仅在desktop profile注册；当前dev服务不提供该映射，不另启用户未要求的后端实例。 |
| POST | `/api/planManagement/cnncQualityPlanChange/{changeId}/terminate` | 未验证 | — | 正式终止按当前启用配置的实际负责人授权，专用冻结流程的负责人不能替代；测试身份不是实际负责人，不能改变当前配置或以无权限响应代替成功验收。 |
| POST | `/api/planManagement/componentPlan/importData` | 未验证 | 148.2 | 工序名称字典未配置、未启用或未授权给当前菜单；当前共享菜单字典配置不能由专用单据隔离，按用户选择保留未验证 |
| POST | `/api/planManagement/nuclearQualityPlan/{planId}/terminate` | 未验证 | — | 正式终止按当前启用配置的实际负责人授权，专用冻结流程的负责人不能替代；测试身份不是实际负责人，不能改变当前配置或以无权限响应代替成功验收。 |
| POST | `/api/planManagement/qualityMonitorRelease/{releaseId}/terminate` | 未验证 | — | 正式终止按当前启用配置的实际负责人授权，专用冻结流程的负责人不能替代；测试身份不是实际负责人，不能改变当前配置或以无权限响应代替成功验收。 |
| POST | `/api/planManagement/supplierWitnessPlan/importData` | 未验证 | 677.4 | 当前供方见证点选项没有符合现有“填写名称、不能填写编码”导入契约的独立展示名称；不改共享菜单字典来构造成功，保留未验证。 |
| POST | `/api/planManagement/witnessNotice/from-internal-plan/{planId}/workflow-task/submit` | 未验证 | — | 该入口首次创建通知流程后立即推进，接收人来自当前启用配置；无法保证新待办仅发给专用测试账号，按当前库隔离边界保留未验证。 |
| POST | `/api/planManagement/witnessNotice/{noticeId}/metering-report` | 未验证 | — | 使用专用执行节点通知实际调用，当前计量报告集成缺少地址/API Key；不能用错误响应作为成功性能验收 |
| POST | `/api/planManagement/witnessNotice/{noticeId}/terminate` | 未验证 | — | 正式终止按当前启用配置的实际负责人授权，专用冻结流程的负责人不能替代；测试身份不是实际负责人，不能改变当前配置或以无权限响应代替成功验收。 |
| POST | `/api/sso/login` | 未验证 | — | 当前环境没有可验证的上游可信SSO登录断言，不启用或伪造共享SSO身份；未取得完整成功登录响应。 |
| POST | `/api/system/mail/task/{mailId}/refresh-email` | 未验证 | — | 成功会从测试账号读取有效邮箱并进入当前共享SMTP发送队列；没有可隔离且可验证的测试收件箱/发送环境，按当前库边界保留未验证。 |
| PUT | `/api/system/mail/template` | 未验证 | — | 写入或重置现有全局模板、通知规则或表单/列表系统默认，专用单据不能隔离对其他用户的影响；按用户选择仅当前库，保留未验证。 |
| POST | `/api/system/mail/template/{mailType}/reset` | 未验证 | — | 写入或重置现有全局模板、通知规则或表单/列表系统默认，专用单据不能隔离对其他用户的影响；按用户选择仅当前库，保留未验证。 |
| POST | `/api/system/mail/runtime/check-connection` | 仍不达标 | 10075.5 | 当前配置的SMTP连接检查约10.08秒并返回ok=false，外部连接不可用；尚无成功握手验收，未降低成功标准或改超时结果凑指标。 |
| PUT | `/api/system/notification-setting` | 未验证 | — | 写入或重置现有全局模板、通知规则或表单/列表系统默认，专用单据不能隔离对其他用户的影响；按用户选择仅当前库，保留未验证。 |
| POST | `/api/system/notification-setting/defaults` | 未验证 | — | 写入或重置现有全局模板、通知规则或表单/列表系统默认，专用单据不能隔离对其他用户的影响；按用户选择仅当前库，保留未验证。 |
| POST | `/api/register` | 未验证 | — | 当前注册控制器固定返回未开放注册；不改变既有功能契约来构造成功响应，保留未验证。 |
| PUT | `/api/system/table-column/defaults/{tableName}` | 未验证 | — | 写入或重置现有全局模板、通知规则或表单/列表系统默认，专用单据不能隔离对其他用户的影响；按用户选择仅当前库，保留未验证。 |
| DELETE | `/api/system/table-column/defaults/{tableName}` | 未验证 | — | 写入或重置现有全局模板、通知规则或表单/列表系统默认，专用单据不能隔离对其他用户的影响；按用户选择仅当前库，保留未验证。 |
| PUT | `/api/system/table-column/form-defaults/{tableName}` | 未验证 | — | 写入或重置现有全局模板、通知规则或表单/列表系统默认，专用单据不能隔离对其他用户的影响；按用户选择仅当前库，保留未验证。 |
| DELETE | `/api/system/table-column/form-defaults/{tableName}` | 未验证 | — | 写入或重置现有全局模板、通知规则或表单/列表系统默认，专用单据不能隔离对其他用户的影响；按用户选择仅当前库，保留未验证。 |
| PUT | `/api/system/table-column/defaults/apply-current-user/all` | 未验证 | — | 写入或重置现有全局模板、通知规则或表单/列表系统默认，专用单据不能隔离对其他用户的影响；按用户选择仅当前库，保留未验证。 |
| PUT | `/api/system/table-column/defaults/{tableName}/apply-current-user` | 未验证 | — | 写入或重置现有全局模板、通知规则或表单/列表系统默认，专用单据不能隔离对其他用户的影响；按用户选择仅当前库，保留未验证。 |
| POST | `/api/workContact/internalContact/{contactId}/start` | 未验证 | — | 首次发起及下一节点从当前启用流程配置解析办理人，无法将接收人隔离到测试账号且不改变启用配置；保留未验证。 |
| POST | `/api/workContact/internalContact/{contactId}/terminate` | 未验证 | 64.0 | 正式终止按当前启用配置的实际负责人授权，专用冻结流程的负责人不能替代；测试身份不是实际负责人，不能改变当前配置或以无权限响应代替成功验收。 |

## 完整接口覆盖清单

SQL列为已追踪样本的最小/最大语句数；“—”表示尚无该追踪，非零查询。

| 方法 | 接口 | 状态 | 样本 | 最大ms | 场景P95最大ms | SQL范围 |
|---|---|---|---:|---:|---:|---|
| GET | `/api/basicSettings/supervisionAgreement/meta` | 已达标 | 31 | 160.6 | 136.6 | — |
| GET | `/api/basicSettings/supervisionAgreement/product-type-options` | 已达标 | 31 | 81.9 | 75.4 | — |
| GET | `/api/basicSettings/supervisionAgreement/list` | 已达标 | 31 | 326.8 | 176.9 | — |
| POST | `/api/basicSettings/supervisionAgreement/export` | 已达标 | 31 | 187.4 | 165.8 | — |
| POST | `/api/basicSettings/supervisionAgreement/export/current-view` | 已达标 | 31 | 254.1 | 236.7 | — |
| POST | `/api/basicSettings/supervisionAgreement/importData` | 已达标 | 31 | 1106.5 | 1091.4 | — |
| POST | `/api/basicSettings/supervisionAgreement/importTemplate` | 已达标 | 31 | 657.0 | 252.9 | — |
| POST | `/api/basicSettings/supervisionAgreement/attachment/upload` | 已达标 | 31 | 76.2 | 34.7 | — |
| GET | `/api/basicSettings/supervisionAgreement/{agreementId}` | 已达标 | 31 | 107.6 | 106.9 | — |
| POST | `/api/basicSettings/supervisionAgreement` | 已达标 | 31 | 534.3 | 518.6 | — |
| PUT | `/api/basicSettings/supervisionAgreement` | 已达标 | 31 | 538.2 | 503.8 | — |
| DELETE | `/api/basicSettings/supervisionAgreement/{agreementIds}` | 已达标 | 31 | 467.0 | 314.5 | — |
| POST | `/api/basicSettings/supervisionAgreement/risks` | 已达标 | 31 | 114.9 | 108.4 | — |
| GET | `/api/basicSettings/witnessTemplate/meta` | 已达标 | 31 | 99.8 | 90.6 | — |
| GET | `/api/basicSettings/witnessTemplate/list` | 已达标 | 31 | 623.4 | 359.2 | — |
| POST | `/api/basicSettings/witnessTemplate/export` | 已达标 | 31 | 1855.0 | 930.8 | — |
| POST | `/api/basicSettings/witnessTemplate/importData` | 已达标 | 31 | 1929.0 | 1094.4 | — |
| POST | `/api/basicSettings/witnessTemplate/importTemplate` | 已达标 | 31 | 692.3 | 297.1 | — |
| GET | `/api/basicSettings/witnessTemplate/{templateId}` | 已达标 | 31 | 328.2 | 312.6 | — |
| POST | `/api/basicSettings/witnessTemplate` | 已达标 | 31 | 436.0 | 331.3 | — |
| PUT | `/api/basicSettings/witnessTemplate` | 已达标 | 31 | 340.3 | 320.1 | — |
| DELETE | `/api/basicSettings/witnessTemplate/{templateIds}` | 已达标 | 31 | 62.3 | 58.3 | — |
| GET | `/api/basicSettings/workArea/list` | 已达标 | 31 | 136.9 | 111.9 | — |
| GET | `/api/basicSettings/workArea/{configId}` | 已达标 | 31 | 110.0 | 106.8 | — |
| GET | `/api/basicSettings/workArea/user-options` | 已达标 | 31 | 117.6 | 116.4 | — |
| GET | `/api/basicSettings/workArea/work-area-options` | 已达标 | 31 | 74.5 | 73.7 | — |
| POST | `/api/basicSettings/workArea` | 已达标 | 31 | 323.8 | 296.8 | — |
| PUT | `/api/basicSettings/workArea` | 已达标 | 31 | 319.5 | 311.4 | — |
| PUT | `/api/basicSettings/workArea/status` | 已达标 | 31 | 63.9 | 63.0 | — |
| DELETE | `/api/basicSettings/workArea/{configIds}` | 已达标 | 31 | 312.8 | 308.1 | — |
| POST | `/api/common/upload/photo` | 已达标 | 31 | 248.9 | 75.1 | — |
| GET | `/api/common/download` | 已达标 | 31 | 31.1 | 30.6 | — |
| POST | `/api/common/upload` | 已达标 | 31 | 423.0 | 35.9 | — |
| POST | `/api/common/upload/attachment` | 已达标 | 31 | 116.0 | 30.2 | — |
| POST | `/api/common/uploads` | 已达标 | 31 | 171.5 | 39.1 | — |
| GET | `/api/common/download/resource` | 已达标 | 31 | 22.8 | 22.4 | — |
| GET | `/api/common/preview/text` | 已达标 | 31 | 54.6 | 52.7 | — |
| GET | `/api/internal/health/live` | 未验证 | 1 | 19.0 | 19.0 | — |
| GET | `/api/internal/health/ready` | 未验证 | 1 | 16.8 | 16.8 | — |
| GET | `/api/common/document-template/list` | 已达标 | 31 | 885.6 | 205.8 | — |
| POST | `/api/common/document-template/upload` | 已达标 | 31 | 87.8 | 48.8 | — |
| DELETE | `/api/common/document-template` | 已达标 | 31 | 20.8 | 20.7 | — |
| POST | `/api/common/document-template/export` | 已达标 | 31 | 510.0 | 498.8 | — |
| POST | `/api/knowledgeBase/documentArchive/export/current-view` | 已达标 | 31 | 609.3 | 264.6 | — |
| GET | `/api/knowledgeBase/documentArchive/meta` | 已达标 | 31 | 46.9 | 37.7 | — |
| GET | `/api/knowledgeBase/documentArchive/list` | 已达标 | 31 | 190.1 | 189.1 | — |
| GET | `/api/knowledgeBase/documentArchive/candidate-plans` | 已达标 | 31 | 109.7 | 108.7 | — |
| GET | `/api/knowledgeBase/documentArchive/{packageId}` | 已达标 | 31 | 237.0 | 234.5 | — |
| POST | `/api/knowledgeBase/documentArchive/from-internal-plan/{planId}` | 已达标 | 31 | 656.0 | 655.4 | — |
| PUT | `/api/knowledgeBase/documentArchive/{packageId}` | 已达标 | 31 | 102.5 | 102.2 | — |
| DELETE | `/api/knowledgeBase/documentArchive/{packageIds}` | 已达标 | 31 | 260.0 | 255.9 | — |
| POST | `/api/knowledgeBase/documentArchive/{packageId}/points/{pointId}/attachments/upload` | 已达标 | 31 | 391.0 | 386.9 | — |
| POST | `/api/knowledgeBase/documentArchive/{packageId}/attachments/upload` | 已达标 | 31 | 301.2 | 298.8 | — |
| POST | `/api/knowledgeBase/documentArchive/{packageId}/points/{pointId}/attachments` | 已达标 | 31 | 379.6 | 376.5 | — |
| POST | `/api/knowledgeBase/documentArchive/{packageId}/attachments` | 已达标 | 31 | 266.4 | 258.3 | — |
| DELETE | `/api/knowledgeBase/documentArchive/attachments/{attachmentId}` | 已达标 | 62 | 259.9 | 253.2 | — |
| POST | `/api/knowledgeBase/documentArchive/export` | 已达标 | 31 | 273.6 | 208.6 | — |
| POST | `/api/knowledgeBase/documentArchive/download` | 已达标 | 31 | 221.5 | 211.6 | — |
| GET | `/api/knowledgeBase/documentArchive/download` | 已达标 | 31 | 213.6 | 213.5 | — |
| GET | `/api/knowledgeBase/document/meta` | 已达标 | 31 | 240.3 | 239.2 | — |
| GET | `/api/knowledgeBase/document/rca-options` | 已达标 | 31 | 53.4 | 52.3 | — |
| GET | `/api/knowledgeBase/document/list` | 已达标 | 31 | 288.1 | 153.8 | — |
| GET | `/api/knowledgeBase/document/{documentId}` | 已达标 | 31 | 153.3 | 150.9 | — |
| GET | `/api/knowledgeBase/document/{documentId}/rca-detail` | 已达标 | 31 | 653.5 | 646.5 | — |
| GET | `/api/knowledgeBase/document/{documentId}/rca-attachment/{attachmentIndex}/preview` | 已达标 | 31 | 89.4 | 89.3 | — |
| POST | `/api/knowledgeBase/document` | 已达标 | 31 | 568.7 | 560.0 | — |
| POST | `/api/knowledgeBase/document/archive-rca` | 已达标 | 31 | 652.5 | 613.5 | — |
| PUT | `/api/knowledgeBase/document` | 已达标 | 31 | 588.7 | 574.7 | — |
| DELETE | `/api/knowledgeBase/document/{documentIds}` | 已达标 | 31 | 147.8 | 137.7 | — |
| GET | `/api/knowledgeBase/document/{documentId}/revisions` | 已达标 | 31 | 106.1 | 105.0 | — |
| GET | `/api/knowledgeBase/document/{documentId}/revisions/{revisionNo}` | 已达标 | 31 | 101.6 | 101.2 | — |
| GET | `/api/knowledgeBase/document/{documentId}/revision-diff` | 已达标 | 31 | 178.9 | 178.4 | — |
| POST | `/api/knowledgeBase/document/attachment/temp` | 已达标 | 62 | 814.0 | 108.7 | — |
| DELETE | `/api/knowledgeBase/document/attachment/temp/{attachmentId}` | 已达标 | 31 | 179.7 | 176.4 | — |
| GET | `/api/knowledgeBase/document/{documentId}/attachment/{attachmentId}/preview` | 已达标 | 31 | 215.6 | 215.6 | — |
| GET | `/api/knowledgeBase/document/{documentId}/attachment/{attachmentId}/download` | 已达标 | 31 | 219.3 | 217.9 | — |
| GET | `/api/knowledgeBase/search/hot` | 已达标 | 31 | 64.3 | 56.9 | — |
| POST | `/api/knowledgeBase/search/record` | 已达标 | 31 | 56.0 | 53.8 | — |
| GET | `/api/planManagement/cnncQualityPlanChange/list` | 已达标 | 31 | 326.2 | 325.7 | 6–6 |
| GET | `/api/planManagement/cnncQualityPlanChange/options` | 已达标 | 31 | 258.9 | 256.9 | — |
| GET | `/api/planManagement/cnncQualityPlanChange/sourcePlans` | 已达标 | 31 | 123.3 | 113.5 | — |
| GET | `/api/planManagement/cnncQualityPlanChange/{changeId}` | 已达标 | 31 | 298.6 | 297.5 | — |
| GET | `/api/planManagement/cnncQualityPlanChange/{changeId}/workflowHistory` | 已达标 | 31 | 62.8 | 62.7 | — |
| POST | `/api/planManagement/cnncQualityPlanChange` | 已达标 | 31 | 281.6 | 265.1 | — |
| PUT | `/api/planManagement/cnncQualityPlanChange` | 已达标 | 31 | 177.8 | 136.7 | — |
| GET | `/api/planManagement/cnncQualityPlanChange/{changeId}/copy` | 已达标 | 31 | 64.5 | 64.5 | — |
| POST | `/api/planManagement/cnncQualityPlanChange/{changeId}/submit` | 已达标 | 31 | 683.4 | 629.4 | — |
| GET | `/api/planManagement/cnncQualityPlanChange/{changeId}/submitPreview` | 已达标 | 31 | 348.3 | 339.5 | — |
| POST | `/api/planManagement/cnncQualityPlanChange/{changeId}/reject` | 已达标 | 31 | 590.0 | 586.4 | — |
| POST | `/api/planManagement/cnncQualityPlanChange/{changeId}/rollback` | 已达标 | 31 | 538.3 | 503.0 | — |
| POST | `/api/planManagement/cnncQualityPlanChange/{changeId}/withdraw` | 已达标 | 31 | 849.5 | 747.0 | — |
| POST | `/api/planManagement/cnncQualityPlanChange/{changeId}/terminate` | 未验证 | 0 | — | — | — |
| POST | `/api/planManagement/cnncQualityPlanChange/export` | 已达标 | 31 | 330.4 | 323.4 | — |
| DELETE | `/api/planManagement/cnncQualityPlanChange/{changeIds}` | 已达标 | 31 | 135.1 | 133.2 | — |
| GET | `/api/planManagement/componentPlan/meta` | 已达标 | 31 | 25.6 | 25.0 | — |
| GET | `/api/planManagement/componentPlan/list` | 已达标 | 31 | 113.2 | 104.9 | — |
| GET | `/api/planManagement/componentPlan/{planId}` | 已达标 | 31 | 63.4 | 62.1 | — |
| PUT | `/api/planManagement/componentPlan` | 已达标 | 31 | 103.9 | 103.3 | — |
| DELETE | `/api/planManagement/componentPlan/{planIds}` | 已达标 | 31 | 144.0 | 143.7 | — |
| GET | `/api/planManagement/componentPlan/detail/list` | 已达标 | 31 | 124.3 | 107.0 | — |
| GET | `/api/planManagement/componentPlan/detail/{detailId}` | 已达标 | 31 | 60.1 | 58.0 | — |
| PUT | `/api/planManagement/componentPlan/detail` | 已达标 | 31 | 294.1 | 288.4 | — |
| DELETE | `/api/planManagement/componentPlan/detail/{detailIds}` | 已达标 | 31 | 187.4 | 185.1 | — |
| POST | `/api/planManagement/componentPlan/importData` | 未验证 | 1 | 148.2 | 148.2 | — |
| POST | `/api/planManagement/componentPlan/importTemplate` | 已达标 | 31 | 140.8 | 138.6 | — |
| POST | `/api/planManagement/componentPlan/export` | 已达标 | 31 | 867.3 | 376.8 | — |
| POST | `/api/planManagement/componentPlan/export/current-view` | 已达标 | 31 | 321.6 | 128.6 | — |
| GET | `/api/planManagement/componentPlan/workAreaOptions` | 已达标 | 31 | 66.6 | 61.7 | — |
| GET | `/api/planManagement/productionSchedule/meta` | 已达标 | 31 | 26.3 | 24.9 | — |
| GET | `/api/planManagement/productionSchedule/list` | 已达标 | 31 | 125.9 | 105.0 | — |
| GET | `/api/planManagement/productionSchedule/{planId}` | 已达标 | 31 | 65.2 | 63.3 | — |
| POST | `/api/planManagement/productionSchedule` | 已达标 | 31 | 469.3 | 409.7 | — |
| PUT | `/api/planManagement/productionSchedule` | 已达标 | 31 | 224.0 | 221.6 | — |
| DELETE | `/api/planManagement/productionSchedule/{planIds}` | 已达标 | 31 | 219.7 | 218.6 | — |
| GET | `/api/planManagement/productionSchedule/copy/{planId}` | 已达标 | 31 | 109.2 | 109.0 | — |
| GET | `/api/planManagement/productionSchedule/detail/list` | 已达标 | 31 | 120.8 | 103.1 | — |
| GET | `/api/planManagement/productionSchedule/detail/{detailId}` | 已达标 | 31 | 63.2 | 53.8 | — |
| PUT | `/api/planManagement/productionSchedule/detail` | 已达标 | 31 | 501.2 | 352.8 | — |
| DELETE | `/api/planManagement/productionSchedule/detail/{detailIds}` | 已达标 | 31 | 273.8 | 266.1 | — |
| POST | `/api/planManagement/productionSchedule/importData` | 已达标 | 31 | 1436.1 | 1396.9 | — |
| POST | `/api/planManagement/productionSchedule/export` | 已达标 | 31 | 608.7 | 604.9 | — |
| POST | `/api/planManagement/productionSchedule/export/current-view` | 已达标 | 31 | 136.4 | 117.6 | — |
| POST | `/api/planManagement/productionSchedule/importTemplate` | 已达标 | 31 | 173.4 | 170.5 | — |
| GET | `/api/planManagement/productionSchedule/workAreaOptions` | 已达标 | 31 | 65.3 | 64.2 | — |
| GET | `/api/planManagement/internalWitnessPlan/meta` | 已达标 | 31 | 344.7 | 302.8 | — |
| GET | `/api/planManagement/internalWitnessPlan/list` | 已达标 | 31 | 710.9 | 708.6 | 15–15 |
| GET | `/api/planManagement/internalWitnessPlan/{planId}` | 已达标 | 31 | 667.6 | 641.0 | — |
| GET | `/api/planManagement/internalWitnessPlan/{planId}/workflowHistory` | 已达标 | 31 | 239.0 | 234.4 | — |
| GET | `/api/planManagement/internalWitnessPlan/issue-assignee-options` | 已达标 | 31 | 104.8 | 96.7 | — |
| GET | `/api/planManagement/internalWitnessPlan/{planId}/copy` | 已达标 | 31 | 104.7 | 103.9 | — |
| POST | `/api/planManagement/internalWitnessPlan` | 已达标 | 31 | 877.5 | 875.9 | — |
| PUT | `/api/planManagement/internalWitnessPlan` | 已达标 | 31 | 909.5 | 902.3 | — |
| POST | `/api/planManagement/internalWitnessPlan/manual-close` | 已达标 | 31 | 430.2 | 356.2 | 5–5 |
| DELETE | `/api/planManagement/internalWitnessPlan/{planIds}` | 已达标 | 31 | 864.0 | 756.8 | — |
| POST | `/api/planManagement/internalWitnessPlan/issue` | 已达标 | 31 | 1389.0 | 1218.5 | — |
| POST | `/api/planManagement/internalWitnessPlan/{planId}/issue` | 已达标 | 31 | 829.5 | 823.7 | — |
| POST | `/api/planManagement/internalWitnessPlan/{planId}/confirm` | 已达标 | 31 | 785.9 | 775.4 | 15–15 |
| POST | `/api/planManagement/internalWitnessPlan/{planId}/reject` | 已达标 | 31 | 714.6 | 700.8 | — |
| POST | `/api/planManagement/internalWitnessPlan/{planId}/rollback` | 已达标 | 31 | 844.1 | 783.4 | — |
| POST | `/api/planManagement/internalWitnessPlan/withdraw` | 已达标 | 31 | 698.6 | 690.2 | — |
| POST | `/api/planManagement/internalWitnessPlan/{planId}/attachment` | 已达标 | 31 | 140.4 | 139.6 | — |
| POST | `/api/planManagement/internalWitnessPlan/backTemplate/preview` | 已达标 | 31 | 473.0 | 465.9 | — |
| POST | `/api/planManagement/internalWitnessPlan/backTemplate` | 已达标 | 31 | 372.1 | 304.9 | — |
| POST | `/api/planManagement/internalWitnessPlan/createFromNuclear` | 已达标 | 31 | 1186.6 | 1178.3 | 24–24 |
| POST | `/api/planManagement/internalWitnessPlan/createFromAgreement` | 已达标 | 31 | 721.2 | 708.4 | 13–13 |
| POST | `/api/planManagement/internalWitnessPlan/createFromDispatch` | 已达标 | 31 | 1271.9 | 1271.5 | 26–26 |
| POST | `/api/planManagement/internalWitnessPlan/nuclear/validate-jobs` | 已达标 | 31 | 364.4 | 363.7 | 8–8 |
| GET | `/api/planManagement/internalWitnessPlan/nuclear/plans` | 已达标 | 31 | 108.5 | 106.8 | — |
| GET | `/api/planManagement/internalWitnessPlan/nuclear/{sourcePlanId}/points` | 已达标 | 31 | 348.1 | 340.4 | — |
| GET | `/api/planManagement/internalWitnessPlan/dispatch/jobs` | 已达标 | 31 | 148.9 | 148.1 | — |
| GET | `/api/planManagement/internalWitnessPlan/dispatch/{jobNo}/points` | 已达标 | 31 | 100.5 | 79.0 | — |
| GET | `/api/planManagement/internalWitnessPlan/job-options` | 已达标 | 31 | 64.8 | 64.3 | — |
| GET | `/api/planManagement/internalWitnessPlan/agreement/jobs` | 已达标 | 31 | 67.3 | 66.9 | — |
| GET | `/api/planManagement/internalWitnessPlan/agreement/records` | 已达标 | 31 | 66.5 | 59.2 | — |
| GET | `/api/planManagement/internalWitnessPlan/agreement/{agreementId}/points` | 已达标 | 31 | 201.9 | 189.3 | — |
| GET | `/api/planManagement/internalWitnessPlan/agreement-project` | 已达标 | 31 | 61.9 | 60.7 | — |
| GET | `/api/planManagement/internalWitnessPlan/template/work-areas` | 已达标 | 31 | 734.2 | 692.7 | — |
| GET | `/api/planManagement/internalWitnessPlan/template/product-type-options` | 已达标 | 31 | 77.2 | 69.0 | — |
| GET | `/api/planManagement/internalWitnessPlan/template/component-tree` | 已达标 | 31 | 486.4 | 484.2 | — |
| GET | `/api/planManagement/internalWitnessPlan/template/process-options` | 已达标 | 31 | 131.7 | 130.2 | — |
| GET | `/api/planManagement/internalWitnessPlan/template/process-options-by-component` | 已达标 | 31 | 148.7 | 148.4 | — |
| GET | `/api/planManagement/internalWitnessPlan/template/witness-point-options` | 已达标 | 31 | 220.5 | 219.3 | — |
| POST | `/api/planManagement/internalWitnessPlan/export` | 已达标 | 31 | 307.9 | 297.1 | — |
| POST | `/api/planManagement/internalWitnessPlan/export/current-view` | 已达标 | 31 | 387.3 | 369.9 | — |
| GET | `/api/statistics/monthly-report/list` | 已达标 | 31 | 63.6 | 60.9 | — |
| GET | `/api/statistics/monthly-report/{reportId}` | 已达标 | 31 | 102.3 | 101.6 | — |
| POST | `/api/statistics/monthly-report` | 已达标 | 31 | 548.7 | 457.4 | — |
| PUT | `/api/statistics/monthly-report` | 已达标 | 31 | 296.3 | 295.0 | — |
| POST | `/api/statistics/monthly-report/{reportId}/refresh` | 已达标 | 31 | 536.4 | 532.4 | — |
| POST | `/api/statistics/monthly-report/attachment/upload` | 已达标 | 31 | 28.3 | 28.0 | — |
| POST | `/api/statistics/monthly-report/{reportId}/export` | 已达标 | 31 | 391.0 | 203.1 | — |
| GET | `/api/planManagement/nuclearQualityPlan/list` | 已达标 | 31 | 370.4 | 365.1 | 7–7 |
| GET | `/api/planManagement/nuclearQualityPlan/options` | 已达标 | 31 | 403.6 | 391.0 | — |
| GET | `/api/planManagement/nuclearQualityPlan/product-type-options` | 已达标 | 31 | 70.3 | 68.8 | — |
| GET | `/api/planManagement/nuclearQualityPlan/{planId}` | 已达标 | 31 | 330.2 | 326.5 | — |
| GET | `/api/planManagement/nuclearQualityPlan/{planId}/workflowHistory` | 已达标 | 31 | 285.0 | 275.1 | — |
| GET | `/api/planManagement/nuclearQualityPlan/{planId}/editRecords` | 已达标 | 31 | 155.6 | 143.6 | — |
| GET | `/api/planManagement/nuclearQualityPlan/{planId}/editRecords/{recordId}` | 已达标 | 31 | 140.0 | 121.6 | — |
| POST | `/api/planManagement/nuclearQualityPlan` | 已达标 | 31 | 346.9 | 329.4 | — |
| PUT | `/api/planManagement/nuclearQualityPlan` | 已达标 | 31 | 200.0 | 191.6 | — |
| GET | `/api/planManagement/nuclearQualityPlan/{planId}/copy` | 已达标 | 31 | 71.5 | 67.6 | — |
| POST | `/api/planManagement/nuclearQualityPlan/{planId}/upgrade` | 已达标 | 31 | 447.9 | 417.6 | — |
| GET | `/api/planManagement/nuclearQualityPlan/{planId}/versions` | 已达标 | 31 | 184.4 | 175.0 | — |
| POST | `/api/planManagement/nuclearQualityPlan/{planId}/submit` | 已达标 | 31 | 561.5 | 534.8 | 12–12 |
| GET | `/api/planManagement/nuclearQualityPlan/{planId}/submitPreview` | 已达标 | 31 | 341.0 | 317.3 | — |
| POST | `/api/planManagement/nuclearQualityPlan/{planId}/reject` | 已达标 | 31 | 849.0 | 831.1 | — |
| POST | `/api/planManagement/nuclearQualityPlan/{planId}/rollback` | 已达标 | 31 | 655.1 | 647.1 | — |
| POST | `/api/planManagement/nuclearQualityPlan/{planId}/withdraw` | 已达标 | 31 | 998.4 | 897.9 | — |
| POST | `/api/planManagement/nuclearQualityPlan/{planId}/terminate` | 未验证 | 0 | — | — | — |
| POST | `/api/planManagement/nuclearQualityPlan/export` | 已达标 | 31 | 446.8 | 373.7 | — |
| POST | `/api/planManagement/nuclearQualityPlan/importRows` | 已达标 | 31 | 37.4 | 34.4 | — |
| POST | `/api/planManagement/nuclearQualityPlan/import/cgn` | 已达标 | 31 | 27.9 | 26.6 | — |
| POST | `/api/planManagement/nuclearQualityPlan/import/cnnc` | 已达标 | 31 | 161.6 | 61.1 | — |
| DELETE | `/api/planManagement/nuclearQualityPlan/{planIds}` | 已达标 | 31 | 124.7 | 118.3 | — |
| POST | `/api/planManagement/qualityMonitorRelease/{releaseId}/logisticsPhotos/export` | 已达标 | 31 | 142.3 | 64.5 | — |
| POST | `/api/planManagement/qualityMonitorRelease/export/current-view` | 已达标 | 31 | 346.4 | 310.1 | — |
| GET | `/api/planManagement/qualityMonitorRelease/list` | 已达标 | 31 | 330.2 | 325.7 | 6–6 |
| GET | `/api/planManagement/qualityMonitorRelease/options` | 已达标 | 31 | 397.4 | 394.8 | — |
| GET | `/api/planManagement/qualityMonitorRelease/{releaseId}` | 已达标 | 31 | 405.5 | 323.9 | — |
| GET | `/api/planManagement/qualityMonitorRelease/{releaseId}/workflowHistory` | 已达标 | 31 | 68.2 | 65.9 | — |
| POST | `/api/planManagement/qualityMonitorRelease` | 已达标 | 31 | 297.6 | 247.5 | — |
| PUT | `/api/planManagement/qualityMonitorRelease` | 已达标 | 31 | 154.2 | 153.3 | — |
| POST | `/api/planManagement/qualityMonitorRelease/{releaseId}/nodeAttachments` | 已达标 | 31 | 655.3 | 646.9 | — |
| POST | `/api/planManagement/qualityMonitorRelease/{releaseId}/nodeAttachments/remove` | 已达标 | 31 | 490.8 | 437.3 | — |
| GET | `/api/planManagement/qualityMonitorRelease/{releaseId}/copy` | 已达标 | 31 | 78.8 | 77.3 | — |
| POST | `/api/planManagement/qualityMonitorRelease/{releaseId}/submit` | 已达标 | 31 | 639.7 | 634.1 | 15–15 |
| GET | `/api/planManagement/qualityMonitorRelease/{releaseId}/submitPreview` | 已达标 | 31 | 563.6 | 560.3 | — |
| POST | `/api/planManagement/qualityMonitorRelease/{releaseId}/reject` | 已达标 | 31 | 964.1 | 941.8 | — |
| POST | `/api/planManagement/qualityMonitorRelease/{releaseId}/rollback` | 已达标 | 31 | 931.8 | 918.6 | — |
| POST | `/api/planManagement/qualityMonitorRelease/{releaseId}/withdraw` | 已达标 | 31 | 959.2 | 953.6 | — |
| POST | `/api/planManagement/qualityMonitorRelease/{releaseId}/terminate` | 未验证 | 0 | — | — | — |
| POST | `/api/planManagement/qualityMonitorRelease/export` | 已达标 | 31 | 372.5 | 328.7 | — |
| POST | `/api/planManagement/qualityMonitorRelease/importData` | 已达标 | 31 | 1597.4 | 1578.7 | — |
| POST | `/api/planManagement/qualityMonitorRelease/importTemplate` | 已达标 | 31 | 97.7 | 74.6 | — |
| DELETE | `/api/planManagement/qualityMonitorRelease/{releaseIds}` | 已达标 | 31 | 204.4 | 125.3 | — |
| POST | `/api/planManagement/rca/export/current-view` | 已达标 | 31 | 360.7 | 262.1 | — |
| GET | `/api/planManagement/rca/list` | 已达标 | 31 | 334.3 | 248.4 | 4–4 |
| GET | `/api/planManagement/rca/options` | 已达标 | 31 | 375.0 | 371.5 | — |
| GET | `/api/planManagement/rca/delete-impact` | 已达标 | 31 | 57.5 | 57.4 | — |
| GET | `/api/planManagement/rca/sourcePlanOptions` | 已达标 | 31 | 109.0 | 107.3 | — |
| GET | `/api/planManagement/rca/projectOptions` | 已达标 | 31 | 99.8 | 99.5 | — |
| GET | `/api/planManagement/rca/jobNoOptions` | 已达标 | 31 | 104.5 | 98.2 | — |
| GET | `/api/planManagement/rca/productTypeOptions` | 已达标 | 31 | 102.0 | 101.0 | — |
| GET | `/api/planManagement/rca/workContactOptions` | 已达标 | 31 | 103.5 | 99.2 | — |
| GET | `/api/planManagement/rca/{reportId}` | 已达标 | 31 | 247.3 | 180.7 | — |
| GET | `/api/planManagement/rca/{reportId}/workflowHistory` | 已达标 | 31 | 61.9 | 61.0 | — |
| POST | `/api/planManagement/rca` | 已达标 | 31 | 321.0 | 283.9 | — |
| PUT | `/api/planManagement/rca` | 已达标 | 31 | 287.5 | 199.5 | — |
| GET | `/api/planManagement/rca/{reportId}/copy` | 已达标 | 31 | 66.1 | 65.9 | — |
| POST | `/api/planManagement/rca/{reportId}/submit` | 已达标 | 31 | 866.2 | 848.8 | 20–20 |
| POST | `/api/planManagement/rca/{reportId}/draft` | 已达标 | 31 | 497.1 | 490.1 | — |
| POST | `/api/planManagement/rca/{reportId}/analysisFill` | 已达标 | 31 | 880.3 | 867.2 | 21–21 |
| POST | `/api/planManagement/rca/{reportId}/measureFill` | 已达标 | 31 | 710.8 | 704.7 | 17–17 |
| POST | `/api/planManagement/rca/{reportId}/analysisAutosave` | 已达标 | 31 | 639.4 | 631.7 | 15–15 |
| POST | `/api/planManagement/rca/{reportId}/measureExecutionAutosave` | 已达标 | 31 | 618.5 | 586.6 | 14–14 |
| POST | `/api/planManagement/rca/{reportId}/analysisInvitations` | 已达标 | 31 | 687.3 | 682.5 | 16–16 |
| POST | `/api/planManagement/rca/{reportId}/analysisInvitations/withdraw` | 已达标 | 31 | 674.4 | 670.8 | 16–16 |
| POST | `/api/planManagement/rca/{reportId}/measureInvitations` | 已达标 | 31 | 669.7 | 667.0 | 16–16 |
| POST | `/api/planManagement/rca/{reportId}/measureInvitations/withdraw` | 已达标 | 31 | 685.1 | 665.7 | 16–16 |
| GET | `/api/planManagement/rca/{reportId}/submitPreview` | 已达标 | 31 | 439.6 | 342.2 | — |
| POST | `/api/planManagement/rca/{reportId}/reject` | 已达标 | 31 | 786.0 | 779.2 | — |
| POST | `/api/planManagement/rca/{reportId}/rollback` | 已达标 | 31 | 783.7 | 777.9 | — |
| POST | `/api/planManagement/rca/{reportId}/withdraw` | 已达标 | 31 | 995.0 | 971.2 | — |
| POST | `/api/planManagement/rca/{reportId}/terminate` | 已达标 | 31 | 576.9 | 564.9 | — |
| POST | `/api/planManagement/rca/export` | 已达标 | 31 | 472.6 | 303.6 | — |
| POST | `/api/planManagement/rca/importData` | 已达标 | 31 | 684.5 | 662.8 | — |
| POST | `/api/planManagement/rca/importTemplate` | 已达标 | 31 | 61.3 | 59.7 | — |
| DELETE | `/api/planManagement/rca/{reportIds}` | 已达标 | 31 | 162.4 | 162.1 | — |
| GET | `/api/planManagement/supplierWitnessPlan/meta` | 已达标 | 31 | 110.4 | 110.1 | — |
| GET | `/api/planManagement/supplierWitnessPlan/list` | 已达标 | 31 | 324.7 | 282.5 | — |
| GET | `/api/planManagement/supplierWitnessPlan/{planId}` | 已达标 | 31 | 231.9 | 225.6 | — |
| GET | `/api/planManagement/supplierWitnessPlan/{planId}/logs` | 已达标 | 31 | 267.4 | 267.3 | — |
| POST | `/api/planManagement/supplierWitnessPlan` | 已达标 | 31 | 627.7 | 599.3 | — |
| POST | `/api/planManagement/supplierWitnessPlan/copy` | 已达标 | 31 | 601.3 | 581.8 | — |
| PUT | `/api/planManagement/supplierWitnessPlan` | 已达标 | 31 | 642.4 | 639.4 | — |
| DELETE | `/api/planManagement/supplierWitnessPlan/{planIds}` | 已达标 | 31 | 760.1 | 715.3 | — |
| GET | `/api/planManagement/supplierWitnessPlan/template/component-options` | 已达标 | 31 | 65.3 | 64.1 | — |
| GET | `/api/planManagement/supplierWitnessPlan/template/process-options` | 已达标 | 31 | 61.6 | 60.1 | — |
| GET | `/api/planManagement/supplierWitnessPlan/template/witness-point-options` | 已达标 | 31 | 66.5 | 66.2 | — |
| GET | `/api/planManagement/supplierWitnessPlan/importTemplate` | 已达标 | 31 | 251.5 | 225.3 | 4–4 |
| POST | `/api/planManagement/supplierWitnessPlan/importData` | 未验证 | 1 | 677.4 | 677.4 | — |
| POST | `/api/planManagement/supplierWitnessPlan/export` | 已达标 | 31 | 295.4 | 286.9 | — |
| GET | `/api/planManagement/witnessNotice/meta` | 已达标 | 31 | 518.5 | 507.1 | — |
| GET | `/api/planManagement/witnessNotice/list` | 已达标 | 31 | 393.3 | 371.0 | 7–7 |
| GET | `/api/planManagement/witnessNotice/candidate-plans` | 已达标 | 31 | 169.4 | 160.9 | — |
| GET | `/api/planManagement/witnessNotice/{noticeId}` | 已达标 | 31 | 285.5 | 282.8 | — |
| GET | `/api/planManagement/witnessNotice/{noticeId}/workflowHistory` | 已达标 | 31 | 224.1 | 217.3 | — |
| POST | `/api/planManagement/witnessNotice/from-internal-plan/{planId}` | 已达标 | 31 | 712.8 | 684.7 | 15–15 |
| POST | `/api/planManagement/witnessNotice/from-internal-plan/{planId}/reopen` | 已达标 | 31 | 855.3 | 717.0 | 15–15 |
| POST | `/api/planManagement/witnessNotice/from-internal-plan/{planId}/workflow-task` | 已达标 | 31 | 974.5 | 923.2 | 19–19 |
| GET | `/api/planManagement/witnessNotice/from-internal-plan/{planId}/workflow-task/prepare` | 已达标 | 31 | 898.1 | 700.1 | 14–14 |
| GET | `/api/planManagement/witnessNotice/from-internal-plan/{planId}/workflow-task/submitPreview` | 已达标 | 31 | 466.9 | 412.1 | 8–8 |
| POST | `/api/planManagement/witnessNotice/from-internal-plan/{planId}/workflow-task/submit` | 未验证 | 0 | — | — | — |
| POST | `/api/planManagement/witnessNotice/from-supplier-plan/{planId}` | 已达标 | 31 | 845.4 | 808.3 | 18–18 |
| PUT | `/api/planManagement/witnessNotice/{noticeId}` | 已达标 | 62 | 941.0 | 935.1 | 4–19 |
| POST | `/api/planManagement/witnessNotice/{noticeId}/metering-report` | 未验证 | 0 | — | — | — |
| POST | `/api/planManagement/witnessNotice/{noticeId}/site-materials` | 已达标 | 31 | 397.4 | 357.1 | 6–6 |
| POST | `/api/planManagement/witnessNotice/{noticeId}/copy` | 已达标 | 31 | 407.3 | 404.8 | 8–8 |
| POST | `/api/planManagement/witnessNotice/{noticeId}/internal-plan/{planId}` | 已达标 | 31 | 653.5 | 643.0 | 14–14 |
| POST | `/api/planManagement/witnessNotice/{noticeId}/submit` | 已达标 | 186 | 1166.5 | 728.5 | 10–13 |
| GET | `/api/planManagement/witnessNotice/{noticeId}/submitPreview` | 已达标 | 155 | 341.2 | 281.4 | 3–4 |
| POST | `/api/planManagement/witnessNotice/{noticeId}/reject` | 已达标 | 63 | 957.9 | 942.8 | 14–19 |
| POST | `/api/planManagement/witnessNotice/{noticeId}/rollback` | 已达标 | 63 | 1516.7 | 912.3 | 13–18 |
| POST | `/api/planManagement/witnessNotice/{noticeId}/withdraw` | 已达标 | 63 | 913.9 | 897.5 | 11–18 |
| POST | `/api/planManagement/witnessNotice/{noticeId}/terminate` | 未验证 | 0 | — | — | — |
| GET | `/api/planManagement/witnessNotice/{noticeId}/print` | 已达标 | 31 | 260.6 | 260.4 | — |
| GET | `/api/planManagement/witnessNotice/{noticeId}/export-document` | 已达标 | 31 | 158.5 | 137.1 | 2–2 |
| POST | `/api/planManagement/witnessNotice/export` | 已达标 | 31 | 408.3 | 318.2 | — |
| DELETE | `/api/planManagement/witnessNotice/{noticeIds}` | 已达标 | 31 | 142.8 | 140.8 | 2–2 |
| GET | `/api/planManagement/witnessNotice/from-internal-plan/{planId}/batch-prepare` | 已达标 | 31 | 62.9 | 61.7 | — |
| POST | `/api/planManagement/witnessNotice/{noticeId}/batch/transfer` | 已达标 | 31 | 928.1 | 927.7 | 19–19 |
| POST | `/api/planManagement/witnessNotice/{noticeId}/batch/communicate` | 已达标 | 31 | 1780.2 | 1691.7 | 36–36 |
| GET | `/api/statistics/internal-witness/capabilities` | 已达标 | 31 | 28.9 | 21.0 | — |
| GET | `/api/statistics/internal-witness/summary` | 已达标 | 31 | 212.8 | 212.5 | — |
| GET | `/api/statistics/internal-witness/details` | 已达标 | 31 | 233.2 | 222.6 | 2–2 |
| GET | `/api/statistics/witness/overview` | 已达标 | 31 | 252.2 | 249.7 | — |
| GET | `/api/statistics/witness/stock` | 已达标 | 31 | 185.2 | 175.6 | — |
| GET | `/api/statistics/supplier-witness/capabilities` | 已达标 | 31 | 23.5 | 22.0 | — |
| GET | `/api/statistics/supplier-witness/summary` | 已达标 | 31 | 176.3 | 173.6 | — |
| GET | `/api/statistics/supplier-witness/details` | 已达标 | 31 | 223.2 | 221.7 | 2–2 |
| GET | `/api/statistics/board/meta` | 已达标 | 31 | 23.3 | 22.4 | — |
| GET | `/api/statistics/board` | 已达标 | 31 | 431.4 | 410.6 | — |
| GET | `/api/statistics/board/witness-details` | 已达标 | 31 | 319.0 | 307.1 | 4–4 |
| GET | `/api/statistics/board/unit-details` | 已达标 | 31 | 175.0 | 174.3 | — |
| POST | `/api/system/business-dict/data/importData` | 已达标 | 31 | 1002.1 | 1000.7 | — |
| POST | `/api/system/business-dict/data/importTemplate` | 已达标 | 31 | 111.1 | 110.1 | — |
| PUT | `/api/system/business-dict/data/batch` | 已达标 | 31 | 280.6 | 249.6 | — |
| GET | `/api/system/business-dict/data/list` | 已达标 | 31 | 106.1 | 105.5 | — |
| GET | `/api/system/business-dict/data/{dictCode}` | 已达标 | 31 | 63.1 | 61.4 | — |
| GET | `/api/system/business-dict/data/type/{menuId}/{dictType}` | 已达标 | 31 | 65.5 | 65.1 | — |
| GET | `/api/system/business-dict/data/options/{menuId}/{dictType}` | 已达标 | 31 | 68.4 | 67.2 | — |
| GET | `/api/system/business-dict/data/type/{dictType}` | 已达标 | 31 | 65.9 | 65.2 | — |
| POST | `/api/system/business-dict/data` | 已达标 | 31 | 180.1 | 173.5 | — |
| PUT | `/api/system/business-dict/data` | 已达标 | 31 | 212.3 | 211.8 | — |
| DELETE | `/api/system/business-dict/data/{dictCodes}` | 已达标 | 31 | 233.5 | 215.5 | — |
| GET | `/api/system/business-dict/type/list` | 已达标 | 31 | 154.2 | 141.9 | — |
| POST | `/api/system/business-dict/type/export` | 已达标 | 31 | 158.9 | 155.8 | — |
| GET | `/api/system/business-dict/type/{dictId}` | 已达标 | 31 | 102.9 | 100.0 | — |
| GET | `/api/system/business-dict/type/ref-options` | 已达标 | 31 | 190.7 | 83.6 | — |
| POST | `/api/system/business-dict/type` | 已达标 | 31 | 333.8 | 327.0 | — |
| PUT | `/api/system/business-dict/type` | 已达标 | 31 | 449.8 | 442.8 | — |
| POST | `/api/system/business-dict/type/save` | 已达标 | 31 | 948.5 | 943.7 | — |
| PUT | `/api/system/business-dict/type/save` | 已达标 | 31 | 405.4 | 401.8 | — |
| PUT | `/api/system/business-dict/type/status` | 已达标 | 31 | 97.9 | 97.9 | — |
| DELETE | `/api/system/business-dict/type/{dictIds}` | 已达标 | 31 | 290.7 | 289.9 | — |
| GET | `/api/system/auth-audit/list` | 已达标 | 31 | 125.6 | 112.3 | — |
| GET | `/api/system/auth-audit/{auditId}` | 已达标 | 31 | 68.8 | 63.9 | — |
| GET | `/api/system/auth-audit/options` | 已达标 | 31 | 26.2 | 22.8 | — |
| POST | `/api/system/auth-audit/export` | 已达标 | 31 | 497.8 | 424.5 | — |
| GET | `/api/system/dept/list` | 已达标 | 31 | 75.1 | 65.9 | — |
| GET | `/api/system/dept/list/exclude/{deptId}` | 已达标 | 31 | 55.8 | 48.3 | — |
| GET | `/api/system/dept/{deptId}` | 已达标 | 31 | 63.4 | 63.3 | — |
| POST | `/api/system/dept` | 已达标 | 31 | 146.4 | 145.0 | — |
| PUT | `/api/system/dept` | 已达标 | 31 | 265.5 | 264.1 | — |
| PUT | `/api/system/dept/updateSort` | 已达标 | 31 | 241.3 | 105.4 | — |
| DELETE | `/api/system/dept/{deptId}` | 已达标 | 31 | 140.4 | 137.0 | — |
| POST | `/api/system/dict/data/export/current-view` | 已达标 | 31 | 181.1 | 174.2 | — |
| GET | `/api/system/dict/data/list` | 已达标 | 31 | 116.3 | 108.8 | — |
| POST | `/api/system/dict/data/export` | 已达标 | 31 | 80.2 | 76.8 | — |
| GET | `/api/system/dict/data/{dictCode}` | 已达标 | 31 | 62.2 | 62.1 | — |
| GET | `/api/system/dict/data/type/{dictType}` | 已达标 | 31 | 64.2 | 63.0 | — |
| POST | `/api/system/dict/data` | 已达标 | 31 | 101.0 | 99.0 | — |
| PUT | `/api/system/dict/data` | 已达标 | 31 | 100.5 | 97.5 | — |
| DELETE | `/api/system/dict/data/{dictCodes}` | 已达标 | 31 | 136.8 | 134.1 | — |
| GET | `/api/system/dict/type/list` | 已达标 | 31 | 111.8 | 104.4 | — |
| POST | `/api/system/dict/type/export` | 已达标 | 31 | 119.3 | 108.6 | — |
| GET | `/api/system/dict/type/{dictId}` | 已达标 | 31 | 62.7 | 61.8 | — |
| POST | `/api/system/dict/type` | 已达标 | 31 | 99.4 | 99.1 | — |
| PUT | `/api/system/dict/type` | 已达标 | 31 | 250.1 | 249.2 | — |
| DELETE | `/api/system/dict/type/{dictIds}` | 已达标 | 31 | 137.6 | 134.4 | — |
| DELETE | `/api/system/dict/type/refreshCache` | 已达标 | 31 | 61.4 | 56.7 | — |
| GET | `/api/system/dict/type/optionselect` | 已达标 | 31 | 65.0 | 64.0 | — |
| GET | `/api/system/form-code/list` | 已达标 | 31 | 128.9 | 106.9 | — |
| GET | `/api/system/form-code/{ruleId}` | 已达标 | 31 | 62.7 | 60.5 | — |
| GET | `/api/system/form-code/form-types` | 已达标 | 31 | 21.7 | 21.3 | — |
| POST | `/api/system/form-code` | 已达标 | 31 | 101.2 | 98.8 | — |
| PUT | `/api/system/form-code` | 已达标 | 31 | 112.4 | 103.0 | — |
| PUT | `/api/system/form-code/batchChangeStatus` | 已达标 | 31 | 100.1 | 97.3 | — |
| DELETE | `/api/system/form-code/{ruleIds}` | 已达标 | 31 | 100.3 | 98.5 | — |
| POST | `/api/system/form-code/preview` | 已达标 | 31 | 21.1 | 20.3 | — |
| POST | `/api/system/form-code/next` | 已达标 | 31 | 142.3 | 137.8 | — |
| POST | `/api/unlockscreen` | 已达标 | 31 | 120.2 | 118.5 | — |
| GET | `/api/login` | 已达标 | 31 | 8.8 | 5.9 | 0–0 |
| POST | `/api/login` | 已达标 | 31 | 568.6 | 368.8 | 4–4 |
| POST | `/api/sso/login` | 未验证 | 0 | — | — | — |
| GET | `/api/getInfo` | 已达标 | 31 | 343.1 | 339.8 | — |
| GET | `/api/getCurrentUserCompanyName` | 已达标 | 31 | 63.2 | 62.5 | — |
| GET | `/api/getRouters` | 已达标 | 31 | 979.0 | 732.7 | — |
| GET | `/api/system/mail/options` | 已达标 | 31 | 308.4 | 307.9 | — |
| GET | `/api/system/mail/task/list` | 已达标 | 31 | 158.0 | 141.4 | — |
| GET | `/api/system/mail/task/status-counts` | 已达标 | 31 | 114.9 | 51.6 | — |
| GET | `/api/system/mail/task/{mailId}` | 已达标 | 31 | 156.2 | 92.9 | — |
| POST | `/api/system/mail/task/retry` | 已达标 | 31 | 56.2 | 51.3 | 1–1 |
| POST | `/api/system/mail/task/cancel` | 已达标 | 31 | 79.6 | 65.6 | — |
| POST | `/api/system/mail/task/{mailId}/resolve` | 已达标 | 31 | 157.0 | 93.5 | — |
| POST | `/api/system/mail/task/{mailId}/refresh-email` | 未验证 | 0 | — | — | — |
| GET | `/api/system/mail/template/list` | 已达标 | 31 | 67.2 | 61.8 | — |
| GET | `/api/system/mail/template/{mailType}` | 已达标 | 31 | 66.0 | 63.4 | — |
| PUT | `/api/system/mail/template` | 未验证 | 0 | — | — | — |
| POST | `/api/system/mail/template/{mailType}/reset` | 未验证 | 0 | — | — | — |
| POST | `/api/system/mail/template/preview` | 已达标 | 31 | 22.3 | 18.1 | — |
| GET | `/api/system/mail/runtime` | 已达标 | 31 | 308.8 | 306.3 | — |
| POST | `/api/system/mail/runtime/check-connection` | 仍不达标 | 1 | 10075.5 | 10075.5 | — |
| GET | `/api/system/mail/entry/{entryKey}` | 已达标 | 31 | 126.0 | 110.9 | — |
| GET | `/api/system/menu/list` | 已达标 | 31 | 98.8 | 93.3 | — |
| GET | `/api/system/menu/{menuId}` | 已达标 | 31 | 62.4 | 61.0 | — |
| GET | `/api/system/menu/treeselect` | 已达标 | 31 | 74.3 | 73.2 | — |
| GET | `/api/system/menu/roleMenuTreeselect` | 已达标 | 31 | 73.8 | 73.8 | — |
| GET | `/api/system/menu/roleMenuTreeselect/{roleId}` | 已达标 | 31 | 161.0 | 155.9 | — |
| POST | `/api/system/menu` | 已达标 | 31 | 147.4 | 138.7 | — |
| PUT | `/api/system/menu` | 已达标 | 31 | 140.2 | 129.1 | — |
| PUT | `/api/system/menu/updateSort` | 已达标 | 31 | 98.0 | 96.8 | — |
| DELETE | `/api/system/menu/{menuId}` | 已达标 | 31 | 141.0 | 134.5 | — |
| GET | `/api/system/notification-setting` | 已达标 | 31 | 147.1 | 142.1 | — |
| PUT | `/api/system/notification-setting` | 未验证 | 0 | — | — | — |
| POST | `/api/system/notification-setting/defaults` | 未验证 | 0 | — | — | — |
| GET | `/api/system/notification-setting/sync/latest` | 已达标 | 31 | 61.0 | 60.3 | — |
| GET | `/api/system/user/profile` | 已达标 | 31 | 104.2 | 99.1 | — |
| PUT | `/api/system/user/profile` | 已达标 | 31 | 60.8 | 60.5 | — |
| PUT | `/api/system/user/profile/updatePwd` | 已达标 | 31 | 296.6 | 279.5 | — |
| POST | `/api/system/user/profile/avatar` | 已达标 | 31 | 68.5 | 68.0 | — |
| GET | `/api/system/user/profile/signature` | 已达标 | 31 | 61.4 | 61.2 | — |
| POST | `/api/system/user/profile/signature` | 已达标 | 31 | 111.6 | 107.0 | — |
| PUT | `/api/system/user/profile/signature` | 已达标 | 31 | 103.5 | 103.4 | — |
| POST | `/api/register` | 未验证 | 0 | — | — | — |
| GET | `/api/system/role/list` | 已达标 | 31 | 119.2 | 106.1 | — |
| POST | `/api/system/role/export` | 已达标 | 31 | 120.5 | 116.0 | — |
| POST | `/api/system/role/importData` | 已达标 | 31 | 1528.6 | 1522.4 | — |
| POST | `/api/system/role/importTemplate` | 已达标 | 31 | 86.2 | 60.8 | — |
| GET | `/api/system/role/options` | 已达标 | 31 | 64.7 | 64.2 | — |
| GET | `/api/system/role/{roleId}` | 已达标 | 31 | 60.5 | 60.2 | — |
| POST | `/api/system/role` | 已达标 | 31 | 323.1 | 230.4 | — |
| PUT | `/api/system/role` | 已达标 | 31 | 268.3 | 267.7 | — |
| PUT | `/api/system/role/dataScope` | 已达标 | 31 | 182.6 | 181.9 | — |
| PUT | `/api/system/role/changeStatus` | 已达标 | 31 | 61.0 | 60.9 | — |
| PUT | `/api/system/role/batchChangeStatus` | 已达标 | 31 | 101.0 | 100.8 | — |
| DELETE | `/api/system/role/{roleIds}` | 已达标 | 31 | 269.1 | 262.8 | — |
| GET | `/api/system/role/optionselect` | 已达标 | 31 | 69.4 | 67.6 | — |
| GET | `/api/system/role/authUser/allocatedList` | 已达标 | 31 | 90.9 | 90.7 | — |
| GET | `/api/system/role/authUser/unallocatedList` | 已达标 | 31 | 140.0 | 138.3 | — |
| PUT | `/api/system/role/authUser/cancel` | 已达标 | 31 | 60.9 | 59.7 | — |
| PUT | `/api/system/role/authUser/cancelAll` | 已达标 | 31 | 60.3 | 60.0 | — |
| PUT | `/api/system/role/authUser/selectAll` | 已达标 | 31 | 62.0 | 59.0 | — |
| GET | `/api/system/role/deptTree/{roleId}` | 已达标 | 31 | 144.7 | 140.6 | — |
| GET | `/api/system/table-column/registrations` | 已达标 | 31 | 140.9 | 102.4 | — |
| GET | `/api/system/table-column/registrations/{tableName}` | 已达标 | 31 | 27.2 | 26.2 | — |
| GET | `/api/system/table-column/defaults` | 已达标 | 31 | 68.4 | 67.8 | — |
| GET | `/api/system/table-column/defaults/{tableName}` | 已达标 | 31 | 62.0 | 61.6 | — |
| PUT | `/api/system/table-column/defaults/{tableName}` | 未验证 | 0 | — | — | — |
| DELETE | `/api/system/table-column/defaults/{tableName}` | 未验证 | 0 | — | — | — |
| GET | `/api/system/table-column/form-defaults/{tableName}` | 已达标 | 31 | 60.6 | 47.0 | — |
| PUT | `/api/system/table-column/form-defaults/{tableName}` | 未验证 | 0 | — | — | — |
| DELETE | `/api/system/table-column/form-defaults/{tableName}` | 未验证 | 0 | — | — | — |
| GET | `/api/system/table-column/preference/{tableName}/form` | 已达标 | 31 | 26.9 | 25.9 | — |
| GET | `/api/system/table-column/preference/mine/summaries` | 已达标 | 31 | 103.3 | 100.7 | — |
| PUT | `/api/system/table-column/defaults/apply-current-user/all` | 未验证 | 0 | — | — | — |
| PUT | `/api/system/table-column/defaults/{tableName}/apply-current-user` | 未验证 | 0 | — | — | — |
| GET | `/api/system/table-column/preference/{tableName}` | 已达标 | 31 | 102.3 | 100.8 | — |
| GET | `/api/system/table-column/preference/{tableName}/layers` | 已达标 | 31 | 101.3 | 100.8 | — |
| PUT | `/api/system/table-column/preference/{tableName}` | 已达标 | 31 | 141.6 | 89.8 | — |
| DELETE | `/api/system/table-column/preference/{tableName}` | 已达标 | 31 | 96.2 | 89.9 | — |
| GET | `/api/system/user/list` | 已达标 | 31 | 196.6 | 184.6 | — |
| GET | `/api/system/user/options` | 已达标 | 31 | 110.4 | 107.8 | 2–2 |
| POST | `/api/system/user/export` | 已达标 | 31 | 195.2 | 194.9 | — |
| POST | `/api/system/user/importData` | 已达标 | 62 | 1757.0 | 1500.1 | — |
| POST | `/api/system/user/importTemplate` | 已达标 | 31 | 52.6 | 41.6 | — |
| GET | `/api/system/user/` | 已达标 | 31 | 69.8 | 68.8 | — |
| GET | `/api/system/user/{userId}` | 已达标 | 31 | 111.1 | 109.1 | — |
| POST | `/api/system/user` | 已达标 | 31 | 262.3 | 258.2 | — |
| PUT | `/api/system/user` | 已达标 | 31 | 227.8 | 222.7 | — |
| DELETE | `/api/system/user/{userIds}` | 已达标 | 31 | 223.3 | 222.6 | — |
| PUT | `/api/system/user/resetPwd` | 已达标 | 31 | 129.4 | 127.1 | — |
| PUT | `/api/system/user/changeStatus` | 已达标 | 31 | 144.5 | 142.7 | — |
| PUT | `/api/system/user/changeActiveFlag` | 已达标 | 31 | 191.0 | 143.6 | — |
| GET | `/api/system/user/authRole/{userId}` | 已达标 | 31 | 152.1 | 149.8 | — |
| PUT | `/api/system/user/authRole` | 已达标 | 62 | 141.4 | 139.6 | — |
| GET | `/api/system/user/deptTree` | 已达标 | 31 | 67.8 | 67.4 | — |
| GET | `/api/system/workflow-config/list` | 已达标 | 31 | 150.7 | 107.8 | — |
| GET | `/api/system/workflow-config/actions` | 已达标 | 31 | 25.2 | 23.1 | — |
| GET | `/api/system/workflow-config/meta` | 已达标 | 31 | 26.4 | 25.1 | — |
| GET | `/api/system/workflow-config/draft` | 已达标 | 31 | 25.8 | 25.0 | — |
| GET | `/api/system/workflow-config/{configId}` | 已达标 | 31 | 63.8 | 63.3 | — |
| POST | `/api/system/workflow-config` | 已达标 | 31 | 248.7 | 247.8 | — |
| PUT | `/api/system/workflow-config` | 已达标 | 31 | 257.8 | 256.9 | — |
| POST | `/api/system/workflow-config/{configId}/copy` | 已达标 | 31 | 440.0 | 344.3 | — |
| PUT | `/api/system/workflow-config/batchChangeStatus` | 已达标 | 31 | 98.1 | 93.3 | — |
| POST | `/api/system/workflow-config/{configId}/publish` | 已达标 | 31 | 758.2 | 631.6 | — |
| DELETE | `/api/system/workflow-config/{configIds}` | 已达标 | 31 | 137.1 | 129.4 | — |
| GET | `/api/system/workflow-instance/{instanceId}/messages` | 已达标 | 31 | 340.2 | 333.4 | — |
| POST | `/api/system/workflow-instance/{instanceId}/communicate` | 已达标 | 31 | 520.3 | 507.8 | — |
| POST | `/api/system/workflow-instance/{instanceId}/communicate/validate-recipients` | 已达标 | 31 | 264.8 | 219.9 | — |
| POST | `/api/system/workflow-instance/{instanceId}/transfer` | 已达标 | 31 | 541.4 | 532.4 | — |
| GET | `/api/system/workflow-log/list` | 已达标 | 31 | 124.2 | 121.4 | — |
| GET | `/api/system/workflow-runtime/actions` | 已达标 | 31 | 104.6 | 97.6 | — |
| GET | `/api/system/workflow-task/change-version` | 已达标 | 31 | 68.5 | 60.7 | 1–1 |
| GET | `/api/system/workflow-task/business-notices` | 已达标 | 31 | 66.0 | 63.6 | — |
| PUT | `/api/system/workflow-task/banner/dismiss` | 已达标 | 31 | 193.3 | 60.1 | — |
| PUT | `/api/system/workflow-task/business-notices/{notificationId}/{readStatus}` | 已达标 | 31 | 140.3 | 138.7 | — |
| GET | `/api/system/workflow-task/notices` | 已达标 | 31 | 167.6 | 161.3 | — |
| GET | `/api/system/workflow-task/summary` | 已达标 | 31 | 109.0 | 108.3 | — |
| GET | `/api/system/workflow-task/page` | 已达标 | 31 | 198.8 | 173.6 | — |
| GET | `/api/system/workflow-task/dynamics` | 已达标 | 31 | 130.4 | 125.5 | — |
| GET | `/api/system/workflow-task/workbench-meta` | 已达标 | 31 | 292.6 | 290.0 | — |
| PUT | `/api/system/workflow-task/notices/{taskId}/read` | 已达标 | 31 | 60.9 | 60.3 | — |
| PUT | `/api/system/workflow-task/notices/{taskId}/unread` | 已达标 | 31 | 64.1 | 61.3 | — |
| PUT | `/api/system/workflow-task/notices/read` | 已达标 | 31 | 61.4 | 60.0 | — |
| PUT | `/api/system/workflow-task/notices/message/{recipientId}/read` | 已达标 | 31 | 187.0 | 145.0 | — |
| PUT | `/api/system/workflow-task/notices/message/{recipientId}/unread` | 已达标 | 31 | 141.3 | 138.5 | — |
| PUT | `/api/system/workflow-task/notices/message/read` | 已达标 | 31 | 139.4 | 137.9 | — |
| PUT | `/api/system/workflow-task/notices/read-all` | 已达标 | 31 | 193.4 | 182.7 | — |
| GET | `/api/workContact/dqtUpload/list` | 已达标 | 31 | 135.8 | 108.3 | — |
| GET | `/api/workContact/dqtUpload/{uploadId}` | 已达标 | 31 | 63.2 | 61.4 | — |
| GET | `/api/workContact/dqtUpload/pendingCount` | 已达标 | 31 | 61.3 | 60.2 | — |
| GET | `/api/workContact/dqtUpload/options` | 已达标 | 31 | 22.0 | 21.5 | — |
| POST | `/api/workContact/dqtUpload` | 已达标 | 93 | 392.3 | 317.5 | — |
| PUT | `/api/workContact/dqtUpload` | 已达标 | 93 | 365.9 | 361.9 | — |
| POST | `/api/workContact/dqtUpload/{uploadId}/internalDraft` | 已达标 | 31 | 663.4 | 661.7 | — |
| GET | `/api/workContact/dqtUpload/contactCandidates` | 已达标 | 31 | 53.9 | 51.4 | — |
| GET | `/api/workContact/dqtUpload/linkJobOptions` | 已达标 | 31 | 67.4 | 65.1 | — |
| POST | `/api/workContact/dqtUpload/{uploadId}/linkExisting` | 已达标 | 31 | 476.3 | 459.0 | — |
| POST | `/api/workContact/dqtUpload/{uploadId}/ignore` | 已达标 | 31 | 357.5 | 356.0 | — |
| GET | `/api/workContact/internalContact/meta` | 已达标 | 31 | 184.3 | 179.0 | — |
| GET | `/api/workContact/internalContact/list` | 已达标 | 31 | 332.9 | 326.5 | 6–6 |
| GET | `/api/workContact/internalContact/{contactId}` | 已达标 | 31 | 444.7 | 442.6 | — |
| GET | `/api/workContact/internalContact/{contactId}/workflowHistory` | 已达标 | 31 | 368.3 | 366.6 | — |
| GET | `/api/workContact/internalContact/internalProjectOptions` | 已达标 | 31 | 71.9 | 68.1 | — |
| GET | `/api/workContact/internalContact/internalPlanOptions` | 已达标 | 31 | 93.4 | 86.4 | — |
| POST | `/api/workContact/internalContact/attachment/upload` | 已达标 | 31 | 122.5 | 106.4 | — |
| POST | `/api/workContact/internalContact` | 已达标 | 31 | 183.3 | 180.3 | — |
| PUT | `/api/workContact/internalContact` | 已达标 | 31 | 217.8 | 217.5 | — |
| DELETE | `/api/workContact/internalContact/{contactIds}` | 已达标 | 31 | 223.4 | 219.3 | — |
| POST | `/api/workContact/internalContact/export` | 已达标 | 31 | 340.3 | 314.9 | — |
| POST | `/api/workContact/internalContact/{contactId}/start` | 未验证 | 0 | — | — | — |
| POST | `/api/workContact/internalContact/{contactId}/process` | 已达标 | 62 | 950.6 | 818.9 | — |
| GET | `/api/workContact/internalContact/{contactId}/submitPreview` | 已达标 | 31 | 286.4 | 286.0 | — |
| POST | `/api/workContact/internalContact/{contactId}/reject` | 已达标 | 31 | 549.4 | 531.9 | — |
| POST | `/api/workContact/internalContact/{contactId}/rollback` | 已达标 | 31 | 480.3 | 469.4 | — |
| POST | `/api/workContact/internalContact/{contactId}/withdraw` | 已达标 | 31 | 683.9 | 657.2 | — |
| POST | `/api/workContact/internalContact/{contactId}/terminate` | 未验证 | 1 | 64.0 | 64.0 | — |
| POST | `/api/workContact/internalContact/importData` | 已达标 | 31 | 448.8 | 332.8 | — |
| POST | `/api/workContact/internalContact/importTemplate` | 已达标 | 31 | 105.4 | 53.8 | — |

## 证据与收尾

- [逐场景验收摘要](api-performance-verification-20261104.json)
- [完整测量及历史失败记录](api-audit-continuation-20261103.json)
- [聚焦回归、编译与清理核验](api-validation-and-cleanup-20261104.json)
- [保留测试历史ID及清理登记](api-test-history-20261104.json)
- [SQL执行计划](api-sql-plans-20261104.json)
- 聚焦回归：104 项，失败 0；未声称整个仓库测试全绿。
- 未修改表结构、索引或当前启用配置；原33号单据保持办结。20个本轮临时测试已删除，清理后编译与代理类型检查通过，未做浏览器验收。

46张含逻辑删除标记的表已核验本轮活动行数为0，累计逻辑清理39758行；不带删除标记的31条搜索统计、62条附件访问记录、288条供方计划日志及邮件尝试等按项目审计规则保留，明细ID见测试历史登记。业务、流程和日志历史未伪造终止事实。

登记的818个测试文件路径已核验全部不存在（本次删除541个，277个此前已删除），20个临时测试源文件和60个对应编译/报告产物已清理。复用用户已有8080/8000服务，未保留本轮后台进程。

## 残留诊断目录

自动审批拒绝了递归删除本轮诊断目录的操作，仅返回 `blocked by policy`，未给出更具体原因。该目录仍保留：`C:\Users\User\AppData\Local\Temp\codex-api-full-audit-20261103-c3ll0ewp`。已清除34个脚本中的已知本机测试密码、8个相关字节码文件及本轮令牌日志；源码中的20个临时测试、818个业务附件路径和本轮后台进程的清理结果不受此拦截影响。完整收尾证据见 `api-validation-and-cleanup-20261104.json`。
