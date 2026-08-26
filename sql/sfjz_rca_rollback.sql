-- RCA 安全回滚：停用新入口与流程，但保留表和业务数据，避免不可恢复的数据删除。
update sys_workflow_config
set status = 1, update_by = 'admin', update_time = sysdate(), remark = 'RCA业务能力已安全回滚停用，历史快照与业务数据保留'
where flow_code = 'WF_RCA' and del_flag = '0';

-- sys_role_menu 没有逻辑删除字段；回滚时撤销 RCA 菜单及按钮授权，但保留 sys_menu 定义便于审计和重新升级。
delete rm from sys_role_menu rm
inner join sys_menu m on m.menu_id=rm.menu_id
where m.menu_id=156 or m.perms like 'planManagement:rca:%';

update sys_menu
set status = '1', visible = '1', update_by = 'admin', update_time = sysdate()
where perms like 'planManagement:rca:%';

update sys_menu
set component = 'system/WorkflowConfig/index', perms = '', update_by = 'admin', update_time = sysdate(),
    remark = 'RCA业务入口已安全回滚；sf_rca_report 数据表保留'
where menu_id = 156;

-- sf_rca_report、流程实例/任务/日志和 sys_form_code 故意保留；确认无业务数据后如需物理清理应另行人工审批。
