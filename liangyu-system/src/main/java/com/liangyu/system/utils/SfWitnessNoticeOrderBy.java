package com.liangyu.system.utils;

import com.liangyu.common.utils.StringUtils;
import java.util.Map;

public final class SfWitnessNoticeOrderBy
{
    private static final String DEFAULT_ORDER_BY = "n.notice_id desc";
    private static final Map<String, String> ORDER_COLUMNS = Map.ofEntries(
            Map.entry("noticeId", "n.notice_id"),
            Map.entry("noticeNo", "n.notice_no"),
            Map.entry("categoryType", "n.category_type"),
            Map.entry("productType", "n.product_type"),
            Map.entry("componentName", "n.component_name"),
            Map.entry("supplierName", "n.supplier_name"),
            Map.entry("customerWitness", "n.customer_witness"),
            Map.entry("isNuclear", "n.is_nuclear"),
            Map.entry("witnessDate", "n.witness_date"),
            Map.entry("progress", "n.progress"),
            Map.entry("stage", "n.stage"),
            Map.entry("status", "n.status"),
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
            return "desc";
        }
        return "asc";
    }
}
