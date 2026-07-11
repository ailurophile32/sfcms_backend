package com.liangyu.system.mapper;

import com.liangyu.system.domain.SysWorkflowInstance;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 流程实例当前状态的数据访问接口。 */
public interface SysWorkflowInstanceMapper
{
    /** 查询实例列表。 */
    List<SysWorkflowInstance> selectWorkflowInstanceList(SysWorkflowInstance workflowInstance);

    /** 按主键查询实例。 */
    SysWorkflowInstance selectWorkflowInstanceById(Long instanceId);

    /** 办理前加行锁读取实例，串行化同一节点的并发操作。 */
    SysWorkflowInstance selectWorkflowInstanceByIdForUpdate(Long instanceId);

    /** 按业务表单编码和业务主键查询唯一实例。 */
    SysWorkflowInstance selectWorkflowInstanceByBusiness(@Param("formKey") Integer formKey, @Param("businessId") String businessId);

    /** 新增实例并回填主键。 */
    int insertWorkflowInstance(SysWorkflowInstance workflowInstance);

    /** 更新当前节点和实例状态。 */
    int updateWorkflowInstance(SysWorkflowInstance workflowInstance);

    /** 批量逻辑删除实例。 */
    int deleteWorkflowInstanceByIds(Long[] instanceIds);
}
