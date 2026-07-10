package com.liangyu.system.mapper;

import com.liangyu.system.domain.SysWorkflowTask;
import java.util.List;
import org.apache.ibatis.annotations.Param;

public interface SysWorkflowTaskMapper
{
    SysWorkflowTask selectPendingWorkflowTask(@Param("instanceId") Long instanceId,
            @Param("nodeRound") Integer nodeRound, @Param("userId") Long userId);

    List<SysWorkflowTask> selectPendingWorkflowTasks(@Param("instanceId") Long instanceId,
            @Param("nodeRound") Integer nodeRound);

    List<SysWorkflowTask> selectWorkflowTaskHistory(Long instanceId);

    int countPendingWorkflowTasks(@Param("instanceId") Long instanceId, @Param("nodeRound") Integer nodeRound);

    int insertWorkflowTasks(List<SysWorkflowTask> tasks);

    int updateWorkflowTask(SysWorkflowTask task);

    int cancelPendingWorkflowTasks(@Param("instanceId") Long instanceId, @Param("nodeRound") Integer nodeRound,
            @Param("excludeTaskId") Long excludeTaskId, @Param("remark") String remark,
            @Param("updateBy") String updateBy);

    int updateCancelledWorkflowTaskTarget(@Param("instanceId") Long instanceId,
            @Param("nodeRound") Integer nodeRound, @Param("toNodeCode") String toNodeCode,
            @Param("toNodeName") String toNodeName);
}
