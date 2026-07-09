package com.liangyu.system.service;

import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.domain.SysWorkflowConfigSnapshot;
import java.util.List;

public interface ISysWorkflowInstanceService
{
    List<SysWorkflowInstance> selectWorkflowInstanceList(SysWorkflowInstance workflowInstance);

    SysWorkflowInstance selectWorkflowInstanceById(Long instanceId);

    SysWorkflowInstance selectWorkflowInstanceByBusiness(Long formType, String businessId);

    SysWorkflowInstance selectWorkflowInstanceByBusiness(String formKey, String businessId);

    SysWorkflowConfigSnapshot publishWorkflowConfigSnapshot(SysWorkflowConfig config, String createBy);

    SysWorkflowInstance startWorkflowInstance(Long formType, String businessId, String businessNo, String createBy);

    SysWorkflowInstance startWorkflowInstance(String formKey, String businessId, String businessNo, String createBy);

    SysWorkflowInstance advanceWorkflowInstance(Long instanceId, String action, String operator, String updateBy);

    SysWorkflowInstance rollbackWorkflowInstance(Long instanceId, int targetNodeIndex, String action, String operator, String updateBy);

    int deleteWorkflowInstanceByIds(Long[] instanceIds);
}
