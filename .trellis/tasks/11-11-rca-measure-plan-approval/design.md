# 技术方案

复用 sf_rca_report，form_json.measurePlan.measures 保存四个方案业务字段与稳定行ID；combined.measures 仅在审批实际推进至执行时生成。阶段统一0..6，新增两节点独立配置办理人。全部保存入口服务端白名单保证执行时方案不可修改；回退重审取消旧协填并清空结果。复用通用审批、回退、签字和列偏好，新增表名 overlay-rca-measure-plan。PostgreSQL 脚本只交付，配置待补办理人后正式发布；不修改实例/快照/日志。
