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

    /** 同次整批详情集中读取实例，仍按原规则过滤逻辑删除。 */
    List<SysWorkflowInstance> selectWorkflowInstancesByIds(@Param("instanceIds") List<Long> instanceIds);

    /** 一次读取本次详情所需实例、任务、撤回历史及当前管理员，不跨请求复用。 */
    String selectWorkflowReadContext(@Param("instanceIds") List<Long> instanceIds);

    /** 按固定实例顺序锁定整批，后续只能在当前事务内复用这些可写对象。 */
    List<SysWorkflowInstance> selectWorkflowInstancesByIdsForUpdate(@Param("instanceIds") List<Long> instanceIds);

    /** 已完成整批校验后一次更新实例，保留原更新字段及空值语义。 */
    int updateWorkflowInstances(@Param("rows") List<SysWorkflowInstance> rows);

    /** 同一提交事务一次读取日志操作者、当前流程管理员和临期规则，不在逐单处理中重复往返。 */
    String selectSubmitRuntimeContext(@Param("formKey") Integer formKey, @Param("userId") Long userId);

    /** 办理前加行锁读取实例，串行化同一节点的并发操作。 */
    SysWorkflowInstance selectWorkflowInstanceByIdForUpdate(Long instanceId);

    /** 按业务表单编码和业务主键查询唯一实例。 */
    SysWorkflowInstance selectWorkflowInstanceByBusiness(@Param("formKey") Integer formKey, @Param("businessId") Long businessId);

    /** 新增实例并回填主键。 */
    int insertWorkflowInstance(SysWorkflowInstance workflowInstance);

    /** 更新当前节点和实例状态。 */
    int updateWorkflowInstance(SysWorkflowInstance workflowInstance);

    /** 批量逻辑删除实例。 */
    int deleteWorkflowInstanceByIds(Long[] instanceIds);
}
