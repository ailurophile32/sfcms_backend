package com.liangyu.system.utils;

import java.util.Map;

import com.liangyu.common.utils.StringUtils;

/**
 * 中核质量计划变更单列表排序字段白名单。
 */
public final class SfCnncQualityPlanChangeOrderBy
{
    private static final Map<String, String> ORDER_COLUMNS = Map.ofEntries(
            Map.entry("changeNo", "c.change_no"),
            Map.entry("qualityPlanName", "c.quality_plan_name"),
            Map.entry("qualityPlanNo", "c.quality_plan_no"),
            Map.entry("version", "c.version"),
            Map.entry("status", "c.status"),
            Map.entry("supplierName", "c.supplier_name"),
            Map.entry("qaGrade", "c.qa_grade"),
            Map.entry("specGrade", "c.spec_grade"),
            Map.entry("contractNo", "c.contract_no"),
            Map.entry("equipmentName", "c.equipment_name"),
            Map.entry("partName", "c.part_name"),
            Map.entry("reasonDesc", "c.reason_desc"),
            Map.entry("categoryProcess", "c.category_process"),
            Map.entry("categoryStandard", "c.category_standard"),
            Map.entry("categoryControlPoint", "c.category_control_point"),
            Map.entry("stage", "c.stage"),
            Map.entry("currentNodeName", "i.current_node_name"),
            Map.entry("currentAssigneeName", "i.current_assignee_name"),
            Map.entry("createTime", "c.create_time"),
            Map.entry("remark", "c.remark"),
            Map.entry("createBy", "c.create_by"),
            Map.entry("updateBy", "c.update_by"),
            Map.entry("updateTime", "c.update_time"));

    private SfCnncQualityPlanChangeOrderBy()
    {
    }

    /**
     * 根据前端通用表格排序字段生成安全的 SQL order by 片段。
     */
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
