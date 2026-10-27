package com.liangyu.system.utils;

import com.liangyu.common.utils.StringUtils;
import java.util.Map;

/** 流程任务和流程日志列表的排序字段白名单。 */
public final class SysWorkflowOrderBy
{
    private static final Map<String, String> TASK_COLUMNS = Map.ofEntries(
            Map.entry("formName", "form_name"),
            Map.entry("businessNo", "business_no"),
            Map.entry("projectName", "project_name"),
            Map.entry("jobNo", "job_no"),
            Map.entry("nodeName", "node_name"),
            Map.entry("createBy", "create_by"),
            Map.entry("notifyTime", "notify_time"),
            Map.entry("operateTime", "operate_time"),
            Map.entry("dueTime", "due_time"));

    private static final Map<String, String> LOG_COLUMNS = Map.ofEntries(
            Map.entry("flowName", "flow_name"),
            Map.entry("businessNo", "business_no"),
            Map.entry("nodeName", "node_name"),
            Map.entry("operatorUserName", "operator_user_name"),
            Map.entry("eventType", "event_type"),
            Map.entry("resultType", "result_type"),
            Map.entry("operateTime", "operate_time"),
            Map.entry("createTime", "create_time"));

    private SysWorkflowOrderBy()
    {
    }

    /** 根据前端字段生成安全的流程任务排序片段。 */
    public static String resolveTaskOrderBy(String orderByColumn, String isAsc)
    {
        return resolve(TASK_COLUMNS, orderByColumn, isAsc);
    }

    /** 根据前端字段生成安全的流程日志排序片段。 */
    public static String resolveLogOrderBy(String orderByColumn, String isAsc)
    {
        return resolve(LOG_COLUMNS, orderByColumn, isAsc);
    }

    private static String resolve(Map<String, String> columns, String orderByColumn, String isAsc)
    {
        if (StringUtils.isEmpty(orderByColumn))
        {
            return "";
        }
        String column = columns.get(orderByColumn);
        if (StringUtils.isEmpty(column))
        {
            return "";
        }
        String direction = "descending".equalsIgnoreCase(isAsc) || "desc".equalsIgnoreCase(isAsc)
                ? "desc NULLS LAST" : "asc NULLS FIRST";
        return column + " " + direction;
    }
}
