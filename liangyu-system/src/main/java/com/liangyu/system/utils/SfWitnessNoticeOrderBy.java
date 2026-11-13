package com.liangyu.system.utils;

import com.liangyu.common.utils.StringUtils;
import java.util.Map;

public final class SfWitnessNoticeOrderBy
{
    private static final String DEFAULT_ORDER_BY = "n.notice_id desc NULLS LAST";
    private static final Map<String, String> ORDER_COLUMNS = Map.ofEntries(
            Map.entry("noticeId", "n.notice_id"),
            Map.entry("noticeNo", "n.notice_no"),
            Map.entry("categoryType", "n.category_type"),
            Map.entry("productType", "n.product_type"),
            Map.entry("componentName", "n.component_name"),
            Map.entry("supplierName", "n.supplier_name"),
            Map.entry("customerWitness", "n.customer_witness"),
            Map.entry("isNuclear", "coalesce(n.product_type, 0)"),
            Map.entry("witnessDate", "n.witness_date"),
            Map.entry("progress", "n.progress"),
            Map.entry("stage", "n.stage"),
            Map.entry("status", "n.status"),
            Map.entry("jobNo", "n.job_no"),
            Map.entry("projectName", "n.project_name"),
            Map.entry("planBasis", "n.plan_basis"),
            Map.entry("planProcess", "n.plan_process"),
            Map.entry("witnessPoint", "n.witness_point"),
            Map.entry("plannedWitnessDate", "n.planned_witness_date"),
            Map.entry("noticeDays", "n.notice_work_days"),
            Map.entry("noticeDate", "n.notice_date"),
            Map.entry("workArea", "n.work_area"),
            Map.entry("serialNo", "n.serial_no"),
            Map.entry("supplierWitness", "coalesce(n.category_type, 0)"),
            Map.entry("supplierContact", "n.supplier_contact"),
            Map.entry("supplierPhone", "n.supplier_phone"),
            Map.entry("customerAttendDate", "n.customer_attend_date"),
            Map.entry("witnessResult", "n.witness_result"),
            Map.entry("auditResult", "n.audit_result"),
            Map.entry("currentNodeName", "i.current_node_name"),
            Map.entry("currentAssigneeName", "i.current_assignee_name"),
            Map.entry("createBy", "n.create_by"),
            Map.entry("createTime", "n.create_time"),
            Map.entry("remark", "n.remark"),
            Map.entry("updateBy", "n.update_by"),
            Map.entry("updateTime", "n.update_time"));

    private SfWitnessNoticeOrderBy()
    {
    }

    public static String resolveListOrderBy(String orderByColumn, String isAsc)
    {
        if (StringUtils.isEmpty(orderByColumn))
        {
            return DEFAULT_ORDER_BY;
        }
        String column = ORDER_COLUMNS.get(orderByColumn);
        if (StringUtils.isEmpty(column))
        {
            return DEFAULT_ORDER_BY;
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
