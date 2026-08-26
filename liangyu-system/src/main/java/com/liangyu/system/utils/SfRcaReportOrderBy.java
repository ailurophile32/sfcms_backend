package com.liangyu.system.utils;

import com.liangyu.common.utils.StringUtils;
import java.util.Map;

/** RCA 列表排序白名单，保证排序先于 PageHelper 分页执行。 */
public final class SfRcaReportOrderBy
{
    private static final Map<String, String> COLUMNS = Map.of(
            "reportNo", "r.report_no", "projectName", "r.project_name", "issueCategory", "r.issue_category",
            "issueLevel", "r.issue_level", "stage", "r.stage", "compilerUserName", "r.compiler_user_name",
            "compileDate", "r.compile_date", "updateTime", "r.update_time");
    private SfRcaReportOrderBy() {}

    /** 把前端字段和方向转换为固定 SQL；未知字段统一回退主键倒序。 */
    public static String resolve(String property, String direction)
    {
        String column = COLUMNS.get(StringUtils.trim(property));
        if (column == null) return "r.report_id desc";
        return column + ("ascending".equalsIgnoreCase(direction) || "asc".equalsIgnoreCase(direction)
                ? " asc" : " desc");
    }
}
