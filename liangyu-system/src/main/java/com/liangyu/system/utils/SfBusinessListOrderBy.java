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
    private static final Map<String, String> ROLE_COLUMNS = Map.ofEntries(
            Map.entry("roleId", "r.role_id"),
            Map.entry("roleName", "r.role_name"),
            Map.entry("roleKey", "r.role_key"),
            Map.entry("roleSort", "r.role_sort"),
            Map.entry("dataScope", "r.data_scope"),
            Map.entry("userCount", "user_count"),
            Map.entry("status", "r.status"),
            Map.entry("remark", "r.remark"),
            Map.entry("createTime", "r.create_time"),
            Map.entry("updateTime", "r.update_time"));

    private static final Map<String, String> BUSINESS_DICT_COLUMNS = Map.ofEntries(
            Map.entry("dictId", "d.dict_id"),
            Map.entry("menuId", "d.menu_id"),
            Map.entry("menuName", "m.menu_name"),
            Map.entry("dictName", "d.dict_name"),
            Map.entry("dictType", "d.dict_type"),
            Map.entry("refPages", "ref_pages"),
            Map.entry("dataCount", "data_count"),
            Map.entry("enabledDataCount", "enabled_data_count"),
            Map.entry("status", "d.status"),
            Map.entry("remark", "d.remark"),
            Map.entry("createBy", "d.create_by"),
            Map.entry("updateBy", "d.update_by"),
            Map.entry("createTime", "d.create_time"),
            Map.entry("updateTime", "d.update_time"));

    private static final Map<String, String> SUPERVISION_AGREEMENT_COLUMNS = Map.ofEntries(
            Map.entry("factoryJobNoCapacity", "factory_job_no_capacity"),
            Map.entry("maintenanceStatusLabel", "maintenance_status"),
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
            Map.entry("qualityNames", "quality_names"),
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
            Map.entry("processStatus", "display_status"),
            Map.entry("linkedContactNo", "linked_contact_no"),
            Map.entry("ignoreReason", "u.ignore_reason"),
            Map.entry("remark", "u.remark"),
            Map.entry("updateTime", "u.update_time"));

    private SfBusinessListOrderBy()
    {
    }

    /** 角色分页保留既有列键及下划线字段参数，只输出登记的 SQL 表达式。 */
    public static String resolveRole(String column, String direction)
    {
        return resolveSystemColumns(ROLE_COLUMNS, column, direction);
    }

    /** 业务字典的数量展示列按总数、启用数排序，与现有导出列语义一致。 */
    public static String resolveBusinessDict(String column, String direction)
    {
        if ("dataCountText".equals(column) || "data_count_text".equals(column))
        {
            String order = normalizeDirection(direction);
            return "data_count " + order + ", enabled_data_count " + order;
        }
        return resolveSystemColumns(BUSINESS_DICT_COLUMNS, column, direction);
    }

    /** 系统页旧接口接受下划线字段；先还原固定列键，不能把原请求拼进 SQL。 */
    private static String resolveSystemColumns(Map<String, String> columns, String column, String direction)
    {
        for (String key : columns.keySet())
        {
            if (key.equals(column) || StringUtils.toUnderScoreCase(key).equals(column))
            {
                return resolve(columns, key, direction);
            }
        }
        return "";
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
