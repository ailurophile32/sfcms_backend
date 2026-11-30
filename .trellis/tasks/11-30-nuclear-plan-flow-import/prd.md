# 核电质量计划明细导入流程图

主任务及用户确认的业务规则维护于[前端主任务](../../../../sfjzcms_ui/.scratch/nuclear-plan-flow-import/PRD.md)，后端与前端作为同一交付单元。

后端仅扩展厂内/供方详情页 `/import/cgn`、`/import/cnnc`：在现有明细校验后读取Word尾部最后一张图片，返回临时Base64或补图提示。供方列表预览和确认建单不消费此数据。复用POI和既有 form_json 图片附件，不改数据库。验证命令和结果归档于前端主任务。
