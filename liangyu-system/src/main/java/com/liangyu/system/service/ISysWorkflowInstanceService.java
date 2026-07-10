package com.liangyu.system.service;

import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.domain.SysWorkflowConfigSnapshot;
import com.liangyu.system.domain.SysWorkflowTask;
import java.util.List;

public interface ISysWorkflowInstanceService
{
    List<SysWorkflowInstance> selectWorkflowInstanceList(SysWorkflowInstance workflowInstance);

    SysWorkflowInstance selectWorkflowInstanceById(Long instanceId);

    SysWorkflowInstance selectWorkflowInstanceByBusiness(Long formType, String businessId);

    SysWorkflowInstance selectWorkflowInstanceByBusiness(Integer formKey, String businessId);

    SysWorkflowConfigSnapshot publishWorkflowConfigSnapshot(SysWorkflowConfig config, String createBy);

    SysWorkflowConfigSnapshot ensureEnabledWorkflowSnapshot(Integer formKey, String createBy);

    boolean isCurrentAssignee(Integer formKey, Long instanceId, Long userId);

    SysWorkflowInstance startWorkflowInstance(Long formType, String businessId, String businessNo, String createBy);

    SysWorkflowInstance startWorkflowInstance(Integer formKey, String businessId, String businessNo, String createBy);

    SysWorkflowInstance advanceWorkflowInstance(Long instanceId, int expectedNodeIndex, String action, Long operatorUserId,
            String operator, String opinion, String updateBy);

    SysWorkflowInstance rollbackWorkflowInstance(Long instanceId, int expectedNodeIndex, int targetNodeIndex, String action,
            Long operatorUserId, String operator, String opinion, String updateBy);

    List<SysWorkflowTask> selectWorkflowTaskHistory(Long instanceId);

    int deleteWorkflowInstanceByIds(Long[] instanceIds);
}
