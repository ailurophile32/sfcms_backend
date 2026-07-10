package com.liangyu.system.mapper;

import com.liangyu.system.domain.SysWorkflowConfig;
import java.util.List;
import org.apache.ibatis.annotations.Param;

public interface SysWorkflowConfigMapper
{
    List<SysWorkflowConfig> selectWorkflowConfigList(SysWorkflowConfig workflowConfig);

    SysWorkflowConfig selectWorkflowConfigById(Long configId);

    SysWorkflowConfig selectWorkflowConfigByFlowCode(String flowCode);

    SysWorkflowConfig selectEnabledWorkflowConfigByFormType(@Param("formType") Long formType, @Param("excludeConfigId") Long excludeConfigId);

    SysWorkflowConfig selectEnabledWorkflowConfigByFormKey(@Param("formKey") Integer formKey, @Param("excludeConfigId") Long excludeConfigId);

    int insertWorkflowConfig(SysWorkflowConfig workflowConfig);

    int updateWorkflowConfig(SysWorkflowConfig workflowConfig);

    int updateWorkflowConfigStatus(@Param("configIds") Long[] configIds, @Param("status") String status, @Param("updateBy") String updateBy);

    int updateWorkflowConfigPublishInfo(SysWorkflowConfig workflowConfig);

    int deleteWorkflowConfigByIds(Long[] configIds);
}
