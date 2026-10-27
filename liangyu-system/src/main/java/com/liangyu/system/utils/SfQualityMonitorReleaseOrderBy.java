package com.liangyu.system.utils;

import com.liangyu.common.utils.StringUtils;
import java.util.Map;

/** 质量监装放行列表排序字段白名单。 */
public final class SfQualityMonitorReleaseOrderBy
{
    private static final Map<String, String> ORDER_COLUMNS = Map.ofEntries(
            Map.entry("releaseNo", "r.release_no"),
            Map.entry("projectName", "r.project_name"),
            Map.entry("contractNo", "r.contract_no"),
            Map.entry("purchasePackageNo", "r.purchase_package_no"),
            Map.entry("boxNo", "r.box_no"),
            Map.entry("supplier", "r.supplier"),
            Map.entry("releaseConclusion", "r.release_conclusion"),
            Map.entry("enableMonitor", "r.enable_monitor"),
            Map.entry("status", "business_status_order"),
            Map.entry("manufacturer", "r.manufacturer"),
            Map.entry("monitorStatus", "r.monitor_status"),
            Map.entry("stage", "r.stage"),
            Map.entry("initiator", "r.initiator"),
            Map.entry("currentAssigneeName", "i.current_assignee_name"),
            Map.entry("createTime", "r.create_time"),
            Map.entry("remark", "r.remark"),
            Map.entry("createBy", "r.create_by"),
            Map.entry("updateBy", "r.update_by"),
            Map.entry("updateTime", "r.update_time"));

    private SfQualityMonitorReleaseOrderBy()
    {
    }

    /** 根据前端通用表格排序字段生成安全的 SQL order by 片段。 */
    public static String resolveListOrderBy(String orderByColumn, String isAsc)
    {
        if (StringUtils.isEmpty(orderByColumn))
        {
            return "";
        }
        String column = ORDER_COLUMNS.get(orderByColumn);
        if (StringUtils.isEmpty(column))
        {
            return "";
        }
        return column + " " + normalizeDirection(isAsc);
    }

    private static String normalizeDirection(String isAsc)
    {
        if ("descending".equals(isAsc) || "desc".equalsIgnoreCase(isAsc))
        {
            return "desc NULLS LAST";
        }
        return "asc NULLS FIRST";
    }
}
