package com.liangyu.system.mapper;

import com.liangyu.system.domain.SysWorkflowLog;
import java.util.List;

/** 流程日志只提供追加和查询能力，不暴露更新或删除入口。 */
public interface SysWorkflowLogMapper
{
    /** 按日志中心筛选条件分页查询。 */
    List<SysWorkflowLog> selectWorkflowLogList(SysWorkflowLog workflowLog);

    /** 按实例时间顺序查询业务详情中的完整流程日志。 */
    List<SysWorkflowLog> selectWorkflowLogsByInstanceId(Long instanceId);

    /** 在流程事务中追加一条不可变审计日志。 */
    int insertWorkflowLog(SysWorkflowLog workflowLog);
}
