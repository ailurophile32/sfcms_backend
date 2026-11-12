# 第一批修复与验证记录

2026-11-12，用户确认后实施。后端基线 `ba0e2dbdd95cbbd47d4362f59fcd9aa12af1769c`，修改未提交、未部署。这里只记录第一批修复，不表示扫描报告的全部条目均已修复。

## 已完成的修改

| 范围 | 最终行为 | 主要代码 |
| --- | --- | --- |
| 通用文件访问 | 通用下载、匿名文本预览、静态资源均拒绝 `electronicSignature` 和 `download` 目录；静态解析还核验实际文件路径 | `CommonController`、`SecurityConfig`、`ResourcesConfig`、`ProfileResourceResolver` |
| 临时文件授权 | 文件型 Excel 导出和导入错误副本写入完成后登记生成用户，60 分钟有效；读取和删除必须属于当前用户；登记失败清理文件 | `TemporaryDownloadService`、`ExcelUtil`、`ExcelImportErrorFileUtils` |
| 文件边界 | 拒绝上跳、绝对路径、ADS、控制字符、Windows 保留名及尾随点/空格；检查实际路径和目录链接；头像只清理头像目录 | `SafeFilePaths`、`FileUploadUtils`、`SysProfileController` |
| 异常保护 | 未知技术异常使用安全文案；保留明确业务、密码/账号状态、模板和行级校验；用户、角色、协议、意见整改单错误副本不接收原始技术消息 | `ExceptionMessages`、`ExcelImportException`、`GlobalExceptionHandler`、相关导入控制器/服务、`SysLoginService` |
| 日志和 Referer | HTTP 日志只记目标源、长度和异常类型，不记录凭据、参数或响应内容；Referer 精确比较 host/port，拒绝时不回显输入 | `LogSanitizer`、`HttpUtils`、`AddressUtils`、`RefererFilter` |

当前 `RedisCache` 使用进程内 `MyCache`，传入 TTL 不会自动生效，所以下载授权以记录中的 `expiresAt` 为准。没有更改全局缓存实现。普通流式导出不创建授权记录；无 Spring 容器的离线生成保留，在线接口拒绝未登记文件。

未更改数据库、SQL、接口路径或参数、正常响应形状、HRP 协议及其他业务附件公开规则。下载校验失败增加实际 HTTP 错误状态，避免前端将错误 JSON 保存为文件。

## 验证结果

运行环境：Microsoft JDK 21.0.10、Maven 3.9.15、项目 Spring Boot 4.0.6。

`mvn -pl liangyu-admin -am -DskipTests compile` 成功；后续聚焦 Maven `test` 生命周期也完成受影响模块编译。最终路径边界补充后，36 项受影响文件回归再次全部通过。`git diff --check` 通过。

依据最终 Surefire XML，按测试类去重汇总：

| 模块 | 用例数 | 通过 | 失败/错误 | 跳过 |
| --- | ---: | ---: | ---: | ---: |
| liangyu-system | 99 | 98 | 0 | 1 |
| liangyu-framework | 31 | 31 | 0 | 0 |
| liangyu-admin | 10 | 10 | 0 | 0 |
| 合计 | 140 | 139 | 0 | 1 |

唯一跳过项为 `SfDispatchPlanImportRegressionTest.confirmedImportMapperExecutesOnPostgresAndRollsBack`，原因是未设置 `sfj.planImportDatabaseCheck`。本次没有连接数据库，也未执行该测试内的事务写入。

新增安全测试覆盖：

- A/B 用户隔离、未登记及过期下载、删除和撤销、登记失败清理；单表、多表、错误工作簿生成链路。
- 通用资源、静态资源和匿名文本入口的私有目录旁路，以及真实 HTTP 错误状态。
- 中文原始文件名正常上传、头像旧值污染、目录上跳、Windows 路径别名和真实 junction 逃逸；同时拒绝 profile 根外跳转和根内跨目录跳转。
- API、有效错误工作簿中的技术异常保护；业务提示、认证包装异常和历史消息码保留。
- 使用本机 HTTP 测试服务验证日志不含参数、凭据及响应；Referer 的合法来源、子串伪装、userinfo、错误端口和控制字符。

同时执行 Excel 表头/文本归一化、字典错误标注重导、意见整改单导入、现场照片、派工计划导入、SSO 及工作联系单导入的相关既有回归。

实际成功的聚焦命令：

```powershell
mvn -o -pl liangyu-admin -am '-Dtest=TemporaryDownloadSecurityTest,SafeFilePathsTest,ProfileResourceResolverTest,GlobalExceptionHandlerSecurityTest,RefererFilterSecurityTest,HttpUtilsLogSecurityTest,CommonControllerSecurityTest,ImportErrorSecurityTest,SysLoginServiceExceptionTest,SysLoginServiceSsoTest,ExcelUtilBusinessTextNormalizationTest,SfDictDataImportSupportTest,SfRcaDraftRequiredFieldsTest,QualityReleasePhotosTest,SfDispatchPlanImportRegressionTest' '-Dsurefire.failIfNoSpecifiedTests=false' test
mvn -o -pl liangyu-admin -am '-Dtest=ImportErrorSecurityTest,SfWorkContactServiceImplTest#importRejectsEntireBatchAndMarksInvalidCell+importTreatsPoiZipBombAsResourceLimitWithoutGeneratingErrorWorkbook+importAcceptsRealOle2XlsWithoutZipPreflight+importErrorFileExplainsMissingSheetAndCorrection+importRemovesExistingResultSheetAndCreatesErrorMarkSheet' '-Dsurefire.failIfNoSpecifiedTests=false' test
mvn -o -pl liangyu-admin -am '-Dtest=SafeFilePathsTest,TemporaryDownloadSecurityTest,ProfileResourceResolverTest,CommonControllerSecurityTest,QualityReleasePhotosTest,ImportErrorSecurityTest' '-Dsurefire.failIfNoSpecifiedTests=false' test
```

首次沙箱运行不能创建 junction，且 Mockito 动态附加后无进展，已终止该次测试及诊断进程。随后在宿主环境离线重跑成功，junction 用例实际执行，未以跳过代替验证。保留 Maven 正常 `target/surefire-reports` 证据，清理任务目录内的一次性执行日志。

## 复核与限制

两路只读复核覆盖文件访问和异常/日志边界。复核发现的在线登记失败文件残留已修正，并补测试；认证异常包装和消息码兼容也已修正并验证。

- BLOCKER：本批范围内未发现剩余阻断项。
- WARN：原厂复扫、部署环境验收及下述既有专用存储边界未完成，按已确认范围留待后续；不作为已通过项。
- NIT：构建仍有既有 Lombok、弃用 API 等提示，本批未做无关调整。

上线后旧的未登记临时链接、到期链接、应用重启前生成的链接需要重新生成。Referer 开关保持关闭；若以后启用，非默认端口须明确写入允许域名配置。

此次为代码核验、单元/MockMvc/文件系统回归，未运行原厂漏洞扫描器、浏览器验收或生产环境探测。可在测试环境用两个账号复验错误副本下载，并重新运行原扫描器完成正式闭环；不能将本记录当成原扫描器的复扫报告。

专用签名及知识库存储对具有本机目录写权限者的链接替换仍属于既有边界风险，本批只封堵其通用入口旁路；未扩展到全部业务附件授权或专用存储改造。路径检查也不承诺防御本机攻击者并发替换目录的全部竞态。HRP 摘要协议、档案服务目标白名单等继续按原方案留待后续。

前端并发修改完整保留：开始时的登录/404 变更已由其他会话提交为 `fdc0284`，本次未编辑前端文件；现有 `dist.tar.gz` 保留。后端 HEAD 保持基线，未删除业务文件，无数据库迁移需求。
