# 验证记录

2026-11-24 完成。主问题是徐大堡原件封面第4个正文元素（从0计）使用“内部编码：Q0.933.0413”，而预检仅接受“内部编号”。正文表格仍使用“内部编号：Q0.933.0413”，不能据此判定封面标签也相同。

## 本轮修改

- `NuclearQualityPlanCoverWord.java`：共享两种标签的匹配规则，封面裁剪与回填同步使用，输出保留原标签并继续右对齐、移除固定首行缩进。
- `NuclearQualityPlanCoverFields.java`：导入读取使用同一规则，兼容冒号、空格及分run文本。
- `NuclearQualityPlanCnncInternalNumberTest.java`：6种标签/标点组合、缺锚点拒绝及真实徐大堡原件共8项回归；验证导入字段、封面不含正文、完整文档保留正文、编号使用最新值及源文件字节不变。
- 前端生产代码无修改，导出调用和报错展示路径正常。未改库、接口、Mapper、实体、权限和流程。

## 命令及结果

在后端根目录执行：

```powershell
mvn.cmd -pl liangyu-system -am "-Dtest=NuclearQualityPlanCnncInternalNumberTest,NuclearQualityPlanDocumentWordTest,NuclearQualityPlanEngineeringCoverTest,SfNuclearQualityPlanDocumentServiceTest" "-Dsurefire.failIfNoSpecifiedTests=false" "-Dnuclear.cnnc.source=D:/liangyu/Q0.933.0413徐大堡3号机组发电机转子加工质量计划.docx" test
```

最终 `BUILD SUCCESS`：65项中64项通过，1项跳过（既有 `providedTemplatesProduceInspectableCoversAndImportCoverFields` 未提供 `nuclear.cover.templateDir`）；新8项全部通过，包括真实原件。覆盖厂内/供方、原件/内置模板与广核旧路径；Service的PDF转换使用既有mock，未实际生成PDF。

首轮真实原件检查因测试对原始XML做连续标题字符串匹配失败；实际标题被Word拆成多个run。改为读取段落文本后全部通过，未因此修改生成逻辑。首轮及最终日志分别保留在 `tests.log`、`tests-final.log`。

JDK21.0.11、Maven3.9.9、Spring Boot4.0.6、POI4.1.2；未新增依赖。两仓库 `git diff --check` 通过。已审查本轮注释与异常路径，未替换缺失边界时的拒绝行为。

## 边界及清理

- 仅启动定向Maven测试；首次Maven PID20696及其工具会话6940正常退出，最终工具会话86905以0退出。结束时已核查PID20696和含本轮测试标识的Java命令均不存在。无本轮遗留后台服务。进程快照见 `test-processes.json`；最终轮完成较快，轮询时已退出，无存活PID可记录。
- 未改用户Word原件，未连接业务数据库、未启动应用、未操作既有IDE/JVM/服务，未清理其他任务文件。期间其他任务新增的改动均保留。
- 未做浏览器验收、真实HTTP性能验收、真实Office/PDF排版、打包或部署。现有后端需加载新代码后生效。
- 后端建议提交说明：`修复中核质量计划内部编码标签导致的封面导出失败`。前端无业务代码提交内容，仅本地关联记录。
