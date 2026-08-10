package com.liangyu.system.mapper;

import java.util.Map;
import org.apache.ibatis.annotations.Param;

/** 查询流程关联业务表的范围字段，表名和列名必须来自 BusinessFormKey 白名单。 */
public interface SysWorkflowBusinessScopeMapper
{
    /** 判断当前库中指定业务表是否存在某个范围字段。 */
    int countBusinessTableColumn(@Param("tableName") String tableName, @Param("columnName") String columnName);

    /** 读取单据当前部门和工区字段，用于部门/工区办理人匹配。 */
    Map<String, Object> selectBusinessScope(@Param("tableName") String tableName,
            @Param("businessIdColumn") String businessIdColumn, @Param("businessId") Long businessId,
            @Param("hasDeptId") boolean hasDeptId, @Param("hasWorkArea") boolean hasWorkArea);
}
