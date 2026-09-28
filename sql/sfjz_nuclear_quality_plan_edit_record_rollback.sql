-- 完整结构回滚：先回退配套前后端代码，并导出、校验本表全部记录备份。
-- 仅回滚代码时建议保留历史表，无需执行本脚本；旧代码不会访问该表。
-- 执行以下语句会物理删除所有修改历史，不删除主表正文及原附件文件。
-- 恢复：重跑升级 SQL 后导入备份，保留原 record_id 与快照。
DROP TABLE IF EXISTS sf_nuclear_quality_plan_edit_record;
