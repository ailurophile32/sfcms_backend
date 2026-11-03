package com.liangyu.system.mapper;

import com.liangyu.system.domain.SysWorkflowLog;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 流程日志只提供追加和查询能力，不暴露更新或删除入口。 */
public interface SysWorkflowLogMapper
{
    /** 逐事件保留审计内容，在整批业务事务提交前集中追加，不合并或省略事件。 */
    int insertWorkflowLogs(@org.apache.ibatis.annotations.Param("rows") java.util.List<SysWorkflowLog> rows);
    /** 按日志中心筛选条件分页查询。 */
    List<SysWorkflowLog> selectWorkflowLogList(SysWorkflowLog workflowLog);

    /** 按实例时间顺序查询业务详情中的完整流程日志。 */
    List<SysWorkflowLog> selectWorkflowLogsByInstanceId(Long instanceId);

    /** 同批撤回判权集中读取历史，复用原日志筛选与顺序。 */
    List<SysWorkflowLog> selectWorkflowLogsByInstanceIds(@Param("instanceIds") List<Long> instanceIds);

    /** 在流程事务中追加一条不可变审计日志。 */
    int insertWorkflowLog(SysWorkflowLog workflowLog);
}
