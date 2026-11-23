# 核电质量计划五页签导入回填后端接缝

主需求及验收统一维护于 [前端PRD](../../../../sfjzcms_ui/.scratch/nuclear-five-tabs/PRD.md)。

复用 `sf_nuclear_quality_plan.form_json` 和 `attachment_json`，不改表，不执行数据库迁移；原导入接口增量返回 `ddpExplanation` 与中核 `revisionRows`。厂内和供方详情、供方列表预览确认共用原文内容解析。

按真实Word格式读取，核对中核/广核明细表头，拒绝错类型及混合类型。中核标题段落提取7项说明、原升版表提取有效行；广核提取原文说明并映射现有页面结构。空内容不生成，不推断工艺卡；广核修改记录保留空列位置。

定向测试覆盖两份用户原模板的四种组合、说明及升版、错类型、说明必填旧规则，以及供方列表导入确认保存说明。测试命令与结果见 [前端验证记录](../../../../sfjzcms_ui/.scratch/nuclear-five-tabs/validation.md)。
