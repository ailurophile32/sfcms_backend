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
            Map.entry("serialNo", "p.serial_no"),
            Map.entry("plannedWitnessDate", "p.planned_witness_date"),
            Map.entry("noticeDays", "p.notice_work_days"), Map.entry("noticeDate", "p.notice_date"),
            Map.entry("ownerName", "p.owner_name"), Map.entry("supplierName", "p.supplier_name"),
            Map.entry("planStatus", "p.plan_status"), Map.entry("witnessResult", "p.witness_result"),
            Map.entry("supplierContact", "p.supplier_contact"), Map.entry("supplierPhone", "p.supplier_phone"),
            Map.entry("supervisionUnit", "p.supervision_unit"),
            Map.entry("supervisionRepresentative", "p.supervision_representative"),
            Map.entry("supervisionPhone", "p.supervision_phone"),
            Map.entry("purchaseOwnerName", "p.purchase_owner_name"),
            Map.entry("productStorageDate", "p.product_storage_date"), Map.entry("mqcpFlag", "p.mqcp_flag"),
            Map.entry("isNuclear", "p.is_nuclear"), Map.entry("currentNoticeNo", "p.current_notice_no"),
            Map.entry("actualWitnessDate", "p.actual_witness_date"), Map.entry("exceptionNote", "p.exception_note"),
            Map.entry("remark", "p.remark"), Map.entry("createBy", "p.create_by"),
            Map.entry("createTime", "p.create_time"), Map.entry("updateBy", "p.update_by"),
            Map.entry("updateTime", "p.update_time"));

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
        return column + ("descending".equals(direction) || "desc".equalsIgnoreCase(direction) ? " desc NULLS LAST" : " asc NULLS FIRST");
    }
}
