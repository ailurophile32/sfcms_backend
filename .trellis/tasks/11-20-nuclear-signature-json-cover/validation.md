# 验证记录

日期：2026-11-20（北京时间）

## 结果

- 本轮聚焦测试 **63项全部通过，0失败、0错误、0跳过**。最后一次 Maven 已重新编译最终业务代码。
- `git diff --check` 在两个仓库通过，仅有仓库行尾转换提示。
- 本轮前端业务代码无改动；保留原有及并行任务的页面、类型、上传组件和导入说明页变更。后端共享文件仅局部修改，原有 Word 内容导入逻辑保留。

## 执行命令

在 `sfjzcms` 运行：

```powershell
mvn.cmd -q -pl liangyu-system -am test '-Dtest=NuclearQualityPlanWorkflowSignaturesTest,NuclearQualityPlanSignatureStateTest,NuclearQualityPlanEngineeringCoverTest,SfNuclearQualityPlanDocumentServiceTest,SupplierNuclearWordRowsTest,SupplierNuclearQualityPlanServiceTest,SfNuclearQualityPlanCurrentViewExportServiceTest#runningOldVersionCanSaveAndSubmitUsingItsOriginalIdentity+*upgrade*+*Upgrade*+*Copy*+*copy*+savedCgnBodyRevisionOverridesStaleAliasesAndRejectsForgedApprovalDate' '-Dsurefire.failIfNoSpecifiedTests=false' '-Dnuclear.cover.templateDir=D:/liangyu'
```

| 测试组 | 数量 |
| --- | ---: |
| 签批事实解析、持久化、供方兼容 | 5 |
| 两类模板签批刷新、失效清理及防伪 | 4 |
| 新广核模板、DOC.NO、Logo、样例清理 | 2 |
| 封面服务、真实模板、版本、签名文件及供方导出 | 32 |
| 供方Word新旧签批行、多人及外部历史版本导入 | 10 |
| 供方注册及流程隔离 | 4 |
| 厂内实际提交、复制升版和日期保护 | 6 |

## Word 排版验收

先执行 documents 技能的 `render_docx.py`，确认缺少 LibreOffice `soffice.exe`。随后用本机 Office COM 以隐藏、只读方式打开测试生成的Word，通过 `ExportAsFixedFormat(...,17)` 输出PDF，再用Poppler转PNG并逐页检查。每份示例均为A4、1页：

- [广核双版本、双人会签](../../../../sfjzcms_ui/.scratch/nuclear-signature-json-cover/cgn-final-1.png)：节点映射、批准公共日期、打印姓名、Logo及内部编码正确，无样例高亮。
- [中核实际模板](../../../../sfjzcms_ui/.scratch/nuclear-signature-json-cover/cnnc-final-1.png)：编制、审核、批准的本人日期独立，会签两人分别占用一组部门/签字/日期。
- [广核三人会签与中英文项目](../../../../sfjzcms_ui/.scratch/nuclear-signature-json-cover/multiple-final-1.png)：三人同框，无裁切；中英文分行，DOC.NO逐字符填入，内部编码与版次、Logo正确。

Word及PDF构建证据在 `liangyu-system/target/nuclear-cover-evidence/`。未启动浏览器，未做实体打印。极大量会签或版本记录可能自然续页，未承诺所有数据均限制在一页。

## 已有失败的隔离核对

曾扩展执行整个 `SfNuclearQualityPlanCurrentViewExportServiceTest`。四项说明页相关用例失败；在独立构建输出目录编译本轮前的签批服务路径及原测试，保持已有说明页逻辑后，同样四项失败：

- `runningSaveKeepsStageStatusSignaturesAndOmittedAttachmentsWithoutAdvancing`：测试缺少运行中流程实例，说明页编辑校验返回流程不存在。
- `partialRunningFormKeepsOmittedRegionsWhileExplicitEmptyArrayClearsRows`：同样缺少流程实例。
- `completeFirstSubmitDoesNotRequireFutureOpinionsAndSecondStageStillChecksRows`：第二阶段进入说明页校验路径，错误信息与原序号断言不一致。
- `draftRejectsInvalidFilledTypePointAndMalformedStorageWithoutWriting`：已有说明页格式校验先于原正文格式校验，原文案断言不一致。

参见 [隔离基线输出](baseline-failures.txt)。未修改这些用例来迁就本次检查，也未以聚焦63项通过声称全量测试全部通过。隔离探针源文件、编译类和一次性辅助脚本已清理，保留验证输出。

## 数据和进程边界

未部署、未执行数据库SQL、未批量补齐历史JSON。历史厂内版本若缺签批数据，导出会阻断并提示版本/节点；未来流程动作刷新当前版本JSON。供方数据缺失留空。

Maven、探针及Office转换均已结束；最终进程核对未发现本任务遗留Java/Office进程。用户原有服务及IDE进程保持运行。

建议后端提交说明：`修复核电签批JSON回填及中核广核封面导出`。前端无本轮业务代码提交。

## 2026-11-20 实际创建及审批复验补充

用户进一步要求真实新建中核、广核并完成流程导出。本轮已完成并保留426（中核）、427（广核），流程实例5303/5304。真实流程发现原回填位置在流程集中写入回调内部，导致延迟一个动作、遗漏最后一位会签人；已修正为回调返回后刷新，并补充时序回归。另修正中核模板固定缩进导致长内部编码折行。

修复后63项聚焦回归全部通过，10条签批与实际日志的人员和精确时间一致，两份实际接口下载的Word均为A4单页并完成渲染检查。原始HDT2签名是一张表格扫描图，未改用户资料。初轮失败测试424/425已通过业务接口删除，仅保留最终通过的两条测试记录。

详见 [完整实际验收记录](../../../../sfjzcms_ui/.scratch/nuclear-signature-json-cover/runtime-20261120/ACCEPTANCE.md)。临时18080后端及关联控制台已关闭，8080用户原实例未动；页面直接下载新效果须重启8080加载当前代码。
