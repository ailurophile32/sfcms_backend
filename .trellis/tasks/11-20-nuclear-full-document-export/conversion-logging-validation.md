# 2026-11-24 文档转换失败诊断日志

## 范围与结果

- 后端仅修改 `NuclearQualityPlanDocumentConverter`，增加正式回归 `NuclearQualityPlanDocumentConverterTest`；本轮前端无代码修改。不改库、不改接口契约、权限或用户可见错误提示。
- 转换的启动异常、引擎非零退出、超时、中断和输出文件异常，均在临时目录清理前记录 ERROR：格式、转换引擎、操作系统、运行用户、临时目录、最后 6000 个字符的引擎输出和完整异常链。
- 引擎非零退出保留 PID、退出码；诊断日志混用编码时采用替换字符，不让日志解码异常掩盖原失败。没有引擎日志或读取失败时记录说明。
- ERROR 沿用现有 `logback.xml` 的 `file_error` 输出。当前启动脚本指定 `SFJ_LOG_DIR=%SystemDrive%\home\jzcms\logs`，通常为 `C:\home\jzcms\logs\sys-error.log`。本轮未再次修改该配置和脚本。

## 验证

```powershell
mvn.cmd -o -pl liangyu-system -am '-Dtest=NuclearQualityPlanDocumentConverterTest,SfNuclearQualityPlanDocumentServiceTest' '-Dsurefire.failIfNoSpecifiedTests=false' '-DforkCount=0' test
```

- BUILD SUCCESS：47 项，46 通过、0 失败、0 错误、1 项既有跳过。新增 6 项均通过，覆盖启动根因及嵌套异常、引擎非零退出、超时、成功退出但没有输出、混合编码及输出截断、中断标记保留。
- 测试拦截 ProcessBuilder，不运行 PowerShell、Office、LibreOffice，不连接业务库。断言 ERROR 级别、异常链、错误提示兼容及转换临时目录清理。
- 详细输出：[conversion-logging-tests.txt](conversion-logging-tests.txt)。
- 本轮 Maven Java PID 为 30032，父进程 PID 39112，命令如上，结束后确认 PID 30032 已退出；无本轮后台服务或排版引擎进程遗留。既有 IDE、后端及构建进程保留。
- 注释门禁：已检查。未进行服务器实际转换、浏览器验收或部署；需重新打包部署 JAR 后生效。

建议中文 commit message：`补充核电文档转换失败的错误日志和引擎诊断`
