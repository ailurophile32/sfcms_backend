package com.liangyu.system.utils;

import java.util.Map;

import com.liangyu.common.utils.StringUtils;

/**
 * 基础台账、计划台账与工作联系业务主列表的安全排序字段映射。
 *
 * 输入：前端列键和排序方向。
 * 输出：仅由固定白名单组成的 SQL order by 片段。
 * 约束：不接受原始 SQL 列名，未注册字段不参与排序。
 */
public final class SfBusinessListOrderBy
{
    private static final Map<String, String> SUPERVISION_AGREEMENT_COLUMNS = Map.ofEntries(
            Map.entry("factoryJobNoCapacity", "factory_job_no_capacity"),
            Map.entry("scheduleP1", "schedule_p1"),
            Map.entry("productType", "product_type"),
            Map.entry("isNuclear", "is_nuclear"),
            Map.entry("projectName", "project_name"),
            Map.entry("agreementStatus", "agreement_status"),
            Map.entry("supervisorParty", "supervisor_party"),
            Map.entry("supervisors", "supervisors"),
            Map.entry("decomposeStatus", "decompose_status"),
            Map.entry("ownerNames", "owner_names"),
            Map.entry("hasAbWitness", "has_ab_witness"),
            Map.entry("focusContent", "focus_content"),
            Map.entry("internalWitnessCount", "internal_witness_count"),
            Map.entry("supplierWitnessCount", "supplier_witness_count"),
            Map.entry("sourceFileName", "source_file_name"),
            Map.entry("remindStatus", "remind_status"),
            Map.entry("createTime", "create_time"),
            Map.entry("updateTime", "update_time"),
            Map.entry("remark", "remark"),
            Map.entry("createBy", "create_by"),
            Map.entry("updateBy", "update_by"));

    private static final Map<String, String> WITNESS_POINT_TEMPLATE_COLUMNS = Map.ofEntries(
            Map.entry("productType", "product_type"),
            Map.entry("isNuclear", "is_nuclear"),
            Map.entry("workAreaValue", "work_area_value"),
            Map.entry("componentName", "component_name"),
            Map.entry("witnessPointValue", "witness_point_value"),
            Map.entry("planProcessValue", "plan_process_value"),
            Map.entry("matchOffset", "match_offset"),
            Map.entry("updateTime", "update_time"),
            Map.entry("createTime", "create_time"),
            Map.entry("remark", "remark"),
            Map.entry("createBy", "create_by"),
            Map.entry("updateBy", "update_by"));

    private static final Map<String, String> WORK_AREA_STAFF_COLUMNS = Map.ofEntries(
            Map.entry("workArea", "work_area_label"),
            Map.entry("staffNames", "staff_names"),
            Map.entry("staffCount", "staff_count"),
            Map.entry("status", "w.status"),
            Map.entry("updateTime", "w.update_time"),
            Map.entry("sortOrder", "w.sort_order"),
            Map.entry("remark", "w.remark"),
            Map.entry("createTime", "w.create_time"),
            Map.entry("createBy", "w.create_by"),
            Map.entry("updateBy", "w.update_by"));

    private static final Map<String, String> DISPATCH_PLAN_COLUMNS = Map.ofEntries(
            Map.entry("planCycle", "plan_cycle"),
            Map.entry("meetingTitle", "meeting_title"),
            Map.entry("sourceFileName", "source_file_name"),
            Map.entry("manufacturingPlanCount", "manufacturing_plan_count"),
            Map.entry("createTime", "create_time"),
            Map.entry("meetingDate", "meeting_date"),
            Map.entry("remark", "remark"),
            Map.entry("updateTime", "update_time"),
            Map.entry("createBy", "create_by"),
            Map.entry("updateBy", "update_by"));

    private static final Map<String, String> COMPONENT_PLAN_COLUMNS = Map.ofEntries(
            Map.entry("planMonth", "plan_month"),
            Map.entry("detailCount", "detail_count"),
            Map.entry("jobNoCount", "job_no_count"),
            Map.entry("sourceFileName", "source_file_name"),
            Map.entry("remark", "remark"),
            Map.entry("updateTime", "update_time"),
            Map.entry("createTime", "create_time"),
            Map.entry("createBy", "create_by"),
            Map.entry("updateBy", "update_by"));

    private static final Map<String, String> DQT_UPLOAD_COLUMNS = Map.ofEntries(
            Map.entry("externalSupervisorName", "u.external_supervisor_name"),
            Map.entry("sourceProjectName", "u.source_project_name"),
            Map.entry("problemDescription", "u.problem_description"),
            Map.entry("uploaderName", "u.uploader_name"),
            Map.entry("createTime", "u.create_time"),
            Map.entry("processStatus", "u.process_status"),
            Map.entry("linkedContactNo", "linked_contact_no"),
            Map.entry("ignoreReason", "u.ignore_reason"),
            Map.entry("remark", "u.remark"),
            Map.entry("updateTime", "u.update_time"));

    private SfBusinessListOrderBy()
    {
    }

    public static String resolveSupervisionAgreement(String column, String direction)
    {
        return resolve(SUPERVISION_AGREEMENT_COLUMNS, column, direction);
    }

    public static String resolveWitnessPointTemplate(String column, String direction)
    {
        return resolve(WITNESS_POINT_TEMPLATE_COLUMNS, column, direction);
    }

    public static String resolveWorkAreaStaff(String column, String direction)
    {
        return resolve(WORK_AREA_STAFF_COLUMNS, column, direction);
    }

    public static String resolveDispatchPlan(String column, String direction)
    {
        return resolve(DISPATCH_PLAN_COLUMNS, column, direction);
    }

    public static String resolveComponentPlan(String column, String direction)
    {
        return resolve(COMPONENT_PLAN_COLUMNS, column, direction);
    }

    public static String resolveDqtUpload(String column, String direction)
    {
        return resolve(DQT_UPLOAD_COLUMNS, column, direction);
    }

    private static String resolve(Map<String, String> columns, String column, String direction)
    {
        if (StringUtils.isEmpty(column))
        {
            return "";
        }
        String sqlColumn = columns.get(column);
        if (StringUtils.isEmpty(sqlColumn))
        {
            return "";
        }
        return sqlColumn + " " + normalizeDirection(direction);
    }

    private static String normalizeDirection(String direction)
    {
        return "descending".equalsIgnoreCase(direction) || "desc".equalsIgnoreCase(direction) ? "desc NULLS LAST" : "asc NULLS FIRST";
    }
}
