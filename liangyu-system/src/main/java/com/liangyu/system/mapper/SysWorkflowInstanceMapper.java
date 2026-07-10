package com.liangyu.system.mapper;

import com.liangyu.system.domain.SysWorkflowInstance;
import java.util.List;
import org.apache.ibatis.annotations.Param;

public interface SysWorkflowInstanceMapper
{
    List<SysWorkflowInstance> selectWorkflowInstanceList(SysWorkflowInstance workflowInstance);

    SysWorkflowInstance selectWorkflowInstanceById(Long instanceId);

    SysWorkflowInstance selectWorkflowInstanceByIdForUpdate(Long instanceId);

    SysWorkflowInstance selectWorkflowInstanceByBusiness(@Param("formKey") Integer formKey, @Param("businessId") String businessId);

    int insertWorkflowInstance(SysWorkflowInstance workflowInstance);

    int updateWorkflowInstance(SysWorkflowInstance workflowInstance);

    int deleteWorkflowInstanceByIds(Long[] instanceIds);
}
