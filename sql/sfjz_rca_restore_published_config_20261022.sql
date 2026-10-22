-- 修复本次 sfjzcms_dev 的 WF_RCA 初始化配置覆盖；只更新 config_id=102。
-- 执行前须保存原行，使用同名 rollback.sql 恢复；已有快照、实例、任务不变。
-- snapshot_id=128 是已核实的最新有效发布 v2.47；若后续发布已发生则零更新。
start transaction;
update sys_workflow_config c
inner join sys_workflow_config_snapshot s on s.config_id=c.config_id and s.snapshot_id=128
set c.version=s.version, c.config_fingerprint=s.config_fingerprint,
    c.config_json=s.config_snapshot,
    c.manager_user_id=s.manager_user_id, c.manager_user_name=s.manager_user_name,
    c.update_by='tom', c.update_time=now()
where c.config_id=102 and c.flow_code='WF_RCA' and c.del_flag='0'
  and c.version='v2.1' and c.config_fingerprint='v2.1:rca-five-node-hold-v1:1'
  and s.version='v2.47' and s.del_flag='0'
  and not exists(select 1 from sys_workflow_config_snapshot newer
                 where newer.form_key=3 and newer.del_flag='0' and newer.snapshot_id>s.snapshot_id);
select row_count() as restored_config_rows;
commit;
