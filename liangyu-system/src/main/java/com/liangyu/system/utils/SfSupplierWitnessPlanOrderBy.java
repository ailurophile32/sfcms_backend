package com.liangyu.system.utils;

import com.liangyu.common.utils.StringUtils;
import java.util.Map;

/** 供方见证计划列表排序白名单，只映射主表快照字段。 */
public final class SfSupplierWitnessPlanOrderBy
{
    private static final Map<String, String> COLUMNS = Map.ofEntries(
            Map.entry("jobNo", "p.job_no"), Map.entry("projectName", "p.project_name"),
            Map.entry("planBasis", "p.plan_basis"), Map.entry("componentName", "p.component_name"),
            Map.entry("planProcess", "p.plan_process"), Map.entry("witnessPoint", "p.witness_point"),
            Map.entry("plannedWitnessDate", "p.planned_witness_date"),
            Map.entry("noticeWorkDays", "p.notice_work_days"), Map.entry("noticeDate", "p.notice_date"),
            Map.entry("ownerName", "p.owner_name"), Map.entry("supplierName", "p.supplier_name"),
            Map.entry("planStatus", "p.plan_status"), Map.entry("updateTime", "p.update_time"));

    private SfSupplierWitnessPlanOrderBy()
    {
    }

    /** 根据前端排序字段生成安全 SQL；缺少或不支持的字段沿用 Mapper 默认排序。 */
    public static String resolve(String field, String direction)
    {
        if (StringUtils.isEmpty(field))
        {
            return "";
        }
        String column = COLUMNS.get(field);
        if (StringUtils.isEmpty(column))
        {
            return "";
        }
        return column + ("descending".equals(direction) || "desc".equalsIgnoreCase(direction) ? " desc" : " asc");
    }
}
