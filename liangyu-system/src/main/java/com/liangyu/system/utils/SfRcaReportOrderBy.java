package com.liangyu.system.utils;

import com.liangyu.common.utils.StringUtils;
import java.util.Map;

/** RCA 列表排序白名单，保证排序先于 PageHelper 分页执行。 */
public final class SfRcaReportOrderBy
{
    private static final Map<String, String> COLUMNS = Map.ofEntries(
            Map.entry("reportNo", "r.report_no"), Map.entry("projectName", "r.project_name"),
            Map.entry("issueCategory", "r.issue_category"), Map.entry("issueLevel", "r.issue_level"),
            Map.entry("stage", "r.stage"), Map.entry("progress", "r.stage"),
            Map.entry("compilerUserName", "r.compiler_user_name"), Map.entry("compileDate", "r.compile_date"),
            Map.entry("status", "r.status"), Map.entry("componentName", "r.component_name"),
            Map.entry("productType", "r.product_type"), Map.entry("currentNodeName", "i.current_node_name"),
            Map.entry("jobNo", "r.job_no"), Map.entry("hasNcr", "r.has_ncr"),
            Map.entry("ncrNo", "r.ncr_no"), Map.entry("workContactNo", "r.work_contact_no"),
            Map.entry("problemDescription", "r.problem_description"), Map.entry("processName", "r.process_name"),
            Map.entry("witnessPointName", "r.witness_point_name"),
            Map.entry("currentAssigneeName", "i.current_assignee_name"), Map.entry("updateTime", "r.update_time"),
            Map.entry("createTime", "r.create_time"), Map.entry("remark", "r.remark"),
            Map.entry("createBy", "r.create_by"), Map.entry("updateBy", "r.update_by"));
    private SfRcaReportOrderBy() {}

    /** 把前端字段和方向转换为固定 SQL；未知字段统一回退主键倒序。 */
    public static String resolve(String property, String direction)
    {
        String column = COLUMNS.get(StringUtils.trim(property));
        if (column == null) return "r.report_id desc NULLS LAST";
        return column + ("ascending".equalsIgnoreCase(direction) || "asc".equalsIgnoreCase(direction)
                ? " asc NULLS FIRST" : " desc NULLS LAST");
    }
}
