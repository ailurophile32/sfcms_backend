# 2026-11-24 Word/PDF 无 Office 导出交付

## 结果与范围

- 后端 `NuclearQualityPlanDocumentConverter` 保留既有调用接口：Word 直接返回已完整填充的 DOCX；PDF 使用新增 `NuclearQualityPlanDocumentPdf`，全程 JVM 内生成，不执行 PowerShell、Office COM、LibreOffice 或外部转换命令。
- 复用已有 POI 4.1.2、PDFBox 2.0.31；无新增 Maven 依赖。中文字体随 JAR 分发，附 OFL 许可证与来源/派生说明；不需要服务器安装 Office 或中文字体。
- PDF 从同一份已填充文档读取实际段落、表格和图片，保留原件路线内容；支持横竖页、文字换行、长行跨页、重复表头、等比例图片、独立目录和页码。Word 保留 `enforceUpdateFields`，目录/页码最终由客户端 Word/WPS 更新；两者允许不同分页和细节版式。
- 既有权限、审批、签批快照、缺项校验、原件解析和只读边界保持。不改库、不改接口、不改前端页面或导出按钮，不部署、不重启用户服务。
- 更新原转换器诊断回归为无外部进程生成契约，保留原测试路径；旧排版实物验收改为 JVM 输出，并修正中核 3 张、广核 4 张业务表的断言。同步后端唯一契约来源。本轮开始前已有其他未跟踪证据与脚本保留。

## 验证

在后端根目录执行：

```powershell
mvn.cmd -o -pl liangyu-system -am '-Dtest=NuclearQualityPlanDocumentPdfTest,NuclearQualityPlanDocumentConverterTest,SfNuclearQualityPlanDocumentServiceTest,NuclearQualityPlanDocumentWordTest,NuclearQualityPlanFullDocumentRenderTest' '-Dsurefire.failIfNoSpecifiedTests=false' '-DforkCount=0' '-Dnuclear.document.outputDir=D:/liangyu/code/sfjzcms/.trellis/tasks/11-20-nuclear-full-document-export/office-free-evidence' test
```

- **BUILD SUCCESS：66 项，65 通过、0 失败、0 错误、1 项既有环境用例跳过。** 输出：[office-free-final-tests.txt](office-free-final-tests.txt)。最终通过后仅补充注释与验收文档，未改变运行逻辑。
- 新增 PDF 回归 7 项：中核/广核 × 原件/空模板四种组合；单行 1400 次正文与 100 道后续工序完整保留并重复表头；长流程图与原件额外正文；不支持字符明确报错。PDF 中中文可精确提取、字体内嵌、图片存在、目录/页码存在，Word 字节不被转换器改写。
- 转换器 3 项：Word 直出不调用 PDF/ProcessBuilder、非法格式/输入拒绝、PDF 异常保留根因且 Word 仍能导出。服务层既有 41 项（其中 1 项环境跳过）及 Word 14 项回归无失败；实物输出 1 项通过。
- 实物为 10 份 PDF（含四条实物路径及正式回归样例），共 **69 页**。逐页检查文字/图片边界、内嵌字体、页码及目录目标页，0 项异常；渲染并查看两套模板、原件/空模板、续表和长流程图联系表，未见裁切或乱码。证据：[layout-verification.json](office-free-evidence/layout-verification.json)、[逐页图与联系表](office-free-evidence/render/)。黑色签名块与蓝色长图是正式测试 fixture，不是实际人员签名或业务图片。
- 修复验证中发现的 Unicode 复用字形问题：Noto 部首与汉字的共用 glyph 使 PDFBox 2 的 ToUnicode 误选部首；打包字体为 497 个 Unicode 别名分配独立字形。已逐字验证“工、日”等汉字与签批文字。字体再生成脚本：[build-pdf-font.py](build-pdf-font.py)，源文件 SHA-256 与许可见字体目录 README。
- 正式字体与 `target/classes/fonts` 的 SHA-256 一致，验证 Maven 资源过滤未破坏二进制字体。未做浏览器验收、服务器实际导出或部署。
- `git diff --check` 通过。注释门禁：已检查。

## 进程与临时资产

- Maven 在调用前核查既有进程后按需运行；已记录的本轮 Java PID 40924、16348、16724 均结束，无关联测试子进程遗留。既有 IDE 编译进程 30840 和用户服务 19896 保留。
- 两个字体下载探针 Python PID 39808、39868 因上游连接无进展，核对创建时间、命令与归属后仅按这两个 PID 终止，随后确认退出；改用限定超时的下载完成字体获取。无排版引擎进程启动。
- 仅清理本轮一次性 Python 工具依赖目录、下载字体源文件及早期失败检查日志；正式测试、最终验证日志、字体许可证、再生成脚本与验收文件保留。

## 两仓差异与提交建议

- 后端：替换文档转换器；新增 PDF 工具、字体、正式回归；更新服务注释、实物验收及导出契约。建议中文 commit message：`移除核电文档导出的Office依赖并独立生成PDF`。
- 前端：无本轮代码修改；原有 `.scratch/nuclear-witness-sequence/validation.md` 保留。无需前端提交。

部署仍按既有后端打包流程；本轮不执行提交、推送或部署。重新打包部署后生效，无需配置原 `liangyu.document-converter.command`。

后续按用户指定两文件补充的版式修正、字体及最新回归结果见 [Word/PDF 版式对比](pdf-template-layout/validation.md)。以上原测试数字保留为历史记录。
