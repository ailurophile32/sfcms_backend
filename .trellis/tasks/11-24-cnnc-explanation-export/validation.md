# 中核说明页导出验收

日期：2026-11-24。用户已明确授权实施，无分支、worktree、提交、推送或部署操作。

## 实现范围

仅后端完整文档生成分支修改。中核 Word 与 PDF 共用生成结果，原件和内置模板两条路径均从当前已保存版本读取以下字段：

| 模板章节 | 系统字段 |
| --- | --- |
| 1 编制目的 | `ddpExplanation.purpose` |
| 2 编制依据 | `ddpExplanation.basis` |
| 3 适用范围 | `ddpExplanation.scope` |
| 4 管理部门 | `ddpExplanation.management` |
| 5 实施要求 | `ddpExplanation.implementation` |
| 6 见证要求 | `ddpExplanation.witness` |

正文按换行拆段，保留已有段落及对应字体、字号、缩进、行距、对齐和自动编号；新增段落复制末段样式，超出需要的旧正文移除。空值清空模板示例。第七项版次说明、广核导出、前端、数据库和接口契约不变。

WPS 排版验证发现：重建段落若缺少 `w14:paraId`，短正文可能与上一标题挤行。最终实现保留原段落标识，为新增或缺少标识的段落分配本正文内唯一标识，已用实际 WPS 渲染复验。

## 自动化验证

在任务内的普通临时文件副本中运行以下命令，避免与其他正在运行的 Maven 任务争用原仓库 `target`；副本不是 git worktree。最终源码一致性见 [validation.json](evidence/validation.json)。验证后清理 `isolated-validation` 的两次操作均被自动审批策略拒绝（`blocked by policy`），因此该副本仍保留在本任务目录；未使用其他工具绕过拒绝。

```powershell
mvn.cmd -pl liangyu-system -am '-Dtest=NuclearQualityPlanCnncExplanationExportTest,NuclearQualityPlanDocumentWordTest,SfNuclearQualityPlanDocumentServiceTest' '-Dsurefire.failIfNoSpecifiedTests=false' test
```

- 最终结果：64 项，63 通过，0 失败，0 错误，1 跳过；见 [最终日志](tests-delivery.txt)。
- 跳过原有 `providedTemplatesProduceInspectableCoversAndImportCoverFields`，因为未指定 `nuclear.cover.templateDir`。本次实际内置模板与模拟原件路径另外执行成功，不以跳过项替代验证。
- 新增 9 项覆盖两种来源、六项映射、段落和字体 XML、增减段、CRLF、空值与字段缺省、显式编号、空行后的编号、长文本、模板缺失反馈，以及广核两条路径生成 XML 不变。
- 服务回归覆盖厂内/供方及原件/内置模板，核对 Word 正文和传给 PDF 转换器的正文均包含六项已保存内容；原件字节保持不变。
- 修改前新增回归先出现 4 项预期失败，证明旧逻辑未读取说明页。
- `git diff --check` 通过。注释门禁：已检查。

## 实际文档排版

默认 `render_docx.py` 因本机缺少 LibreOffice 无法转换，已按其错误日志确认原因，随后使用项目现有 `nuclear-document-render.ps1` 调用隔离 WPS COM 完成 DOCX 刷新及 PDF 生成，并用捆绑 Python 的 pdf2image 转为 PNG。

| 用例 | 页数 | 说明正文页 | 结果 |
| --- | --- | --- | --- |
| 内置模板、多段增减 | 6 | 3 | 六项准确，2.1–2.4 和 5.1/6.1/6.2 正常，无挤行 |
| 原件、多段增减 | 12 | 3 | 六项准确，原件明细保留，版式正常 |
| 长文本跨页 | 8 | 3–5 | 长正文完整，后续章节位置正常，目录页码更新 |

核对了三份文档的全页概览，并放大检查说明正文页和长文本续页。最终测试生成 DOCX 的每个 ZIP part 与实际渲染输入相同。证据见 [排版摘要](evidence/layout-summary.json)、[内置模板说明页](evidence/manual/page-3.png)、[原件说明页](evidence/source/page-3.png)、[长文本续页](evidence/long/page-4.png)。

临时 WPS 实例全部退出，最终排版状态见 [进程清理](evidence/process-cleanup.json)，所有对照探针 PID 状态见 [全部进程退出核对](evidence/all-process-cleanup.json)。本次 Maven 会话均已结束；未启动开发服务器或后端常驻服务。其他任务和用户进程未关闭。

## 交付边界

本轮只修改后端生成器和正式回归测试，前端无本轮 diff。不改数据库、不改接口请求响应及权限。未做浏览器验收，未调用运行环境下载接口或执行接口性能验收，未部署。

后端建议提交说明：`fix: 中核导出回填说明页六项正文并保留模板格式`。
