package com.liangyu.system.service;

import java.util.List;
import com.liangyu.system.domain.SysWorkflowConfig;

public interface ISysWorkflowConfigService
{
    List<SysWorkflowConfig> selectWorkflowConfigList(SysWorkflowConfig workflowConfig);

    SysWorkflowConfig selectWorkflowConfigById(Long configId);

    int insertWorkflowConfig(SysWorkflowConfig workflowConfig);

    int updateWorkflowConfig(SysWorkflowConfig workflowConfig);

    SysWorkflowConfig copyWorkflowConfig(Long configId, String createBy);

    int updateWorkflowConfigStatus(Long[] configIds, String status, String updateBy);

    int publishWorkflowConfig(Long configId, String updateBy);

    int deleteWorkflowConfigByIds(Long[] configIds);
}
