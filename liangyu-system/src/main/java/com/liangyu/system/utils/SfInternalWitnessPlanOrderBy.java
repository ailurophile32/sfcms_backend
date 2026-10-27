package com.liangyu.system.utils;

import java.util.Map;
import com.liangyu.common.utils.StringUtils;

/** 厂内见证计划列表排序字段白名单，只允许映射主表快照字段。 */
public final class SfInternalWitnessPlanOrderBy
{
    private static final Map<String, String> ORDER_COLUMNS = Map.ofEntries(
            Map.entry("jobNo", "p.job_no"),
            Map.entry("capacityMw", "p.capacity_mw"),
            Map.entry("projectName", "p.project_name"),
            Map.entry("productType", "p.product_type"),
            Map.entry("planBasis", "p.plan_basis"),
            Map.entry("componentName", "p.component_name"),
            Map.entry("planProcessValue", "p.plan_process_value"),
            Map.entry("witnessPointValue", "p.witness_point_value"),
            Map.entry("witnessPointType", "p.witness_point_type"),
            Map.entry("sourcePointName", "p.source_point_name"),
            Map.entry("plannedWitnessDate", "p.planned_witness_date"),
            Map.entry("noticeDays", "p.notice_work_days"),
            Map.entry("noticeDate", "p.notice_date"),
            Map.entry("ownerName", "p.owner_name"),
            Map.entry("planStatus", "p.plan_status"),
            Map.entry("sourceType", "p.source_type"),
            Map.entry("isAb", "p.is_ab"),
            Map.entry("isNuclear", "p.is_nuclear"),
            Map.entry("workAreaValue", "p.work_area_value"),
            Map.entry("planFinishDate", "p.plan_finish_date"),
            Map.entry("witnessResult", "p.witness_result"),
            Map.entry("isOverPoint", "p.is_over_point"),
            Map.entry("matchOffset", "p.match_offset"),
            Map.entry("matchStatus", "p.match_status"),
            Map.entry("serialNo", "p.serial_no"),
            Map.entry("witnessNoticeDate", "p.witness_notice_date"),
            Map.entry("ncrNo", "p.ncr_no"),
            Map.entry("linkedNoticeNo", "p.linked_notice_no"),
            Map.entry("linkedWorkOrderNo", "p.linked_work_order_no"),
            Map.entry("reason", "p.reason"),
            Map.entry("onlineFlowFlag", "p.online_flow_flag"),
            Map.entry("remark", "p.remark"),
            Map.entry("createBy", "p.create_by"),
            Map.entry("createTime", "p.create_time"),
            Map.entry("updateBy", "p.update_by"),
            Map.entry("updateTime", "p.update_time"));

    private SfInternalWitnessPlanOrderBy()
    {
    }

    /** 根据前端排序字段生成安全 SQL order by 片段。 */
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
