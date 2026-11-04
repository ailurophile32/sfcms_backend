package com.liangyu.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.SysWorkflowLog;

/** 合并已锁定流程的既有写入，权限、节点与业务事务仍由原服务负责。 */
public interface SysWorkflowTransitionMapper
{
    /** 同一 SQL 完成任务、实例、新待办和日志写入；任一约束失败使整条语句失败。 */
    int applyChanges(@Param("tasks") List<SysWorkflowTask> tasks,
            @Param("instances") List<SysWorkflowInstance> instances,
            @Param("insertedTasks") List<SysWorkflowTask> insertedTasks,
            @Param("logs") List<SysWorkflowLog> logs);
}
