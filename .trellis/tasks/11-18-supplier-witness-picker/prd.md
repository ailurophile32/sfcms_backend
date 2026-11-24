# 后端实施关联

主任务、已确认范围及验收：[前端PRD](../../../../sfjzcms_ui/.scratch/supplier-witness-picker/PRD.md)。

后端范围：供方通知新建/复制/重发核电分类、历史分类保护、文档预览分类一致性，以及供方候选和创建预览列显式注册。无SQL或历史迁移。验证结果统一记录在前端主任务，避免双份业务结论。

## 追加需求已完成

供方两步窗口调整为只读预览及可空产品类型模板关联，版本列及原文创建已同步处理。结果详见[主任务本轮验证](../../../../sfjzcms_ui/.scratch/supplier-witness-picker/readonly/verification.md)。前轮通知分类及文件编号优化保留。

## 创建预览及严格字典规则

创建预览只保留4列。未匹配模板直接保留原文、工序留空；匹配模板但供方字典无效必须报错，创建时重查，不允许已匹配模板降级为原文。详情及通知字段保留。结果见[本轮验证](../../../../sfjzcms_ui/.scratch/supplier-witness-picker/strict-template/verification.md)。本地开发实例已热重载，未远程部署。

## 当前开发库字典补齐

用户后续明确授权对415、416、417三份供方质量计划的W/H原文补齐供方两类字典，已执行。正式正向/回滚/核验SQL保留于sql/sfjz_supplier_witness_dictionary_fill_pg_20261118*.sql。此追加替代先前“无SQL”范围，业务表和模板未变。详见[主任务执行记录](../../../../sfjzcms_ui/.scratch/supplier-witness-picker/dictionary-fill/verification.md)。

## 2026-11-24 通知草稿对齐厂内设计

用户已确认实施供方通知草稿分阶段校验，本轮不改表、不迁移历史数据。主任务及验证统一维护于 [前端 Issue 05](../../../../sfjzcms_ui/.scratch/supplier-witness-picker/issues/05-notice-draft.md)。
