package com.liangyu.system.utils;

import com.liangyu.common.utils.StringUtils;
import java.util.Map;

/**
 * 资料归档列表排序白名单。
 *
 * 功能职责：把前端 MyTable 的稳定列 key 映射为数据库字段排序片段。
 * 约束：未登记字段回退为创建时间倒序，禁止请求值直接拼进 SQL 标识符。
 */
public final class SfDocumentArchiveOrderBy
{
    private static final String DEFAULT_ORDER_BY = "p.create_time desc, p.package_id desc";

    private static final Map<String, String> SORT_COLUMNS = Map.ofEntries(
            Map.entry("packageId", "p.package_id"),
            Map.entry("jobNo", "p.job_no"),
            Map.entry("projectType", "p.project_type"),
            Map.entry("witnessPointSummary", "p.witness_point_count"),
            Map.entry("fileCountText", "p.uploaded_file_count"),
            Map.entry("createTime", "p.create_time"));

    private SfDocumentArchiveOrderBy()
    {
    }

    /** 返回 PageHelper 可消费的安全排序表达式。 */
    public static String resolveListOrderBy(String orderByColumn, String isAsc)
    {
        if (StringUtils.isEmpty(orderByColumn))
        {
            return DEFAULT_ORDER_BY;
        }
        String column = SORT_COLUMNS.get(orderByColumn);
        if (column == null)
        {
            return DEFAULT_ORDER_BY;
        }
        String direction = "ascending".equalsIgnoreCase(isAsc) || "asc".equalsIgnoreCase(isAsc) ? "asc" : "desc";
        return column + " " + direction + ", p.package_id desc";
    }
}
