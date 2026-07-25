package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.liangyu.system.mapper.SysWorkflowTaskMapper;
import com.liangyu.system.service.ISysMenuService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 流程动态查看权限回归测试。
 *
 * 功能职责：验证已冻结实例参与人不受后续流程配置发布影响，并约束参与人查询的业务边界。
 * 输入：业务表单编码、用户 ID、历史任务或当前发布配置。
 * 输出：菜单和查询权限判定结果。
 * 约束：历史参与范围包含任务与抄送，不包含软删除任务或软删除实例。
 */
class WorkflowDynamicPermissionServiceImplTest
{
    private ISysWorkflowInstanceService workflowInstanceService;

    private ISysMenuService menuService;

    private SysWorkflowTaskMapper workflowTaskMapper;

    private WorkflowDynamicPermissionServiceImpl service;

    @BeforeEach
    void setUp()
    {
        workflowInstanceService = org.mockito.Mockito.mock(ISysWorkflowInstanceService.class);
        menuService = org.mockito.Mockito.mock(ISysMenuService.class);
        workflowTaskMapper = org.mockito.Mockito.mock(SysWorkflowTaskMapper.class);
        service = new WorkflowDynamicPermissionServiceImpl(
                workflowInstanceService, menuService, workflowTaskMapper);
    }

    @Test
    void keepsViewPermissionForHistoricalInstanceParticipant()
    {
        when(workflowTaskMapper.existsWorkflowParticipant(1, 10L, 0, 2)).thenReturn(true);

        assertTrue(service.hasWorkflowViewPermission(1, 10L));
        verifyNoInteractions(workflowInstanceService);
    }

    @Test
    void keepsPublishedConfigurationAssigneeAsDraftEntry()
    {
        when(workflowTaskMapper.existsWorkflowParticipant(1, 10L, 0, 2)).thenReturn(false);
        when(workflowInstanceService.isWorkflowAssignee(1, 10L)).thenReturn(true);

        assertTrue(service.hasWorkflowViewPermission(1, 10L));
    }

    @Test
    void rejectsUserWithoutHistoricalOrPublishedConfigurationPermission()
    {
        when(workflowTaskMapper.existsWorkflowParticipant(1, 10L, 0, 2)).thenReturn(false);

        assertFalse(service.hasWorkflowViewPermission(1, 10L));
    }

    @Test
    void participantQueryIsScopedByFormUserAndSoftDeletion() throws Exception
    {
        Path mapperPath = Path.of("src/main/resources/mapper/system/SysWorkflowTaskMapper.xml");
        String xml = Files.readString(mapperPath);

        assertTrue(xml.contains("i.form_key = #{formKey}"));
        assertTrue(xml.contains("t.assignee_user_id = #{userId}"));
        assertTrue(xml.contains("t.record_type in (#{taskRecordType}, #{ccNoticeRecordType})"));
        assertTrue(xml.contains("t.del_flag = '0'"));
        assertTrue(xml.contains("i.del_flag = '0'"));
    }

    @Test
    void rollbackStopsBeforePermissionDeletionWhenWorkflowInstanceExists() throws Exception
    {
        Path rollbackPath = Path.of("../sql/sfjz_work_contact_workflow_start_rollback.sql");
        String sql = Files.readString(rollbackPath);
        int guardPosition = sql.indexOf("FROM `sys_workflow_instance`");
        int signalPosition = sql.indexOf("SIGNAL SQLSTATE '45000'");
        int deletePosition = sql.indexOf("DELETE rm");

        assertTrue(guardPosition >= 0);
        assertTrue(sql.contains("`form_key` = 1"));
        assertTrue(sql.contains("`del_flag` = '0'"));
        assertTrue(signalPosition > guardPosition);
        assertTrue(deletePosition > signalPosition);
    }
}
