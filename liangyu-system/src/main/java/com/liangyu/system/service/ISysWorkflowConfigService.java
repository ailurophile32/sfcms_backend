package com.liangyu.system.service;

import java.util.List;
import java.util.Map;
import com.liangyu.system.domain.SysWorkflowConfig;

public interface ISysWorkflowConfigService
{
    List<SysWorkflowConfig> selectWorkflowConfigList(SysWorkflowConfig workflowConfig);

    Map<String, Object> selectWorkflowConfigMeta();

    SysWorkflowConfig buildWorkflowConfigDraft(Long formType);

    SysWorkflowConfig selectWorkflowConfigById(Long configId);

    int insertWorkflowConfig(SysWorkflowConfig workflowConfig);

    int updateWorkflowConfig(SysWorkflowConfig workflowConfig);

    SysWorkflowConfig copyWorkflowConfig(Long configId, String createBy);

    int updateWorkflowConfigStatus(Long[] configIds, String status, String updateBy);

    int publishWorkflowConfig(Long configId, String updateBy);

    int deleteWorkflowConfigByIds(Long[] configIds);
}
