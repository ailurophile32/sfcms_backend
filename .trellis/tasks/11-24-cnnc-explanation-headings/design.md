# 设计

- 修改唯一解析责任方 `NuclearQualityPlanWordContent`，中核独立分段，广核既有 `sections` 保留。
- DOCX 按 body element 原顺序递归读取段落及表格单元格；DOC 保持 POI 原文读取。说明范围优先由总标题确定，无总标题保留兼容。
- 标题匹配只宽容标题的排版差异，不改写正文字句；支持编号、标题内空白和冒号后同行正文。按明确章节/表格边界停止。
- 复用 `sf_nuclear_quality_plan.form_json.ddpExplanation` 的七个既有 key。导入返回草稿，用户保存后沿既有路径落库；不改表、不改契约、不迁移历史数据。
- 公共调用方：厂内与供方中核导入、供方 Word 预览；前端继续直接合并解析结果，不改 UI 与权限。
