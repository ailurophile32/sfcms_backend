package com.liangyu.system.utils;

import java.util.Arrays;
import java.util.List;

/**
 * 远程下拉候选查询的输入规范化工具。
 */
public final class OptionSearchUtils
{
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 50;

    private OptionSearchUtils()
    {
    }

    public static String normalizeKeyword(String keyword)
    {
        return keyword == null ? "" : keyword.replaceAll("\\s+", "");
    }

    public static int normalizePageSize(Integer pageSize)
    {
        if (pageSize == null)
        {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(Math.max(pageSize, 1), MAX_PAGE_SIZE);
    }

    /** 将空值或非法页码统一为第一页。 */
    public static int normalizePageNum(Integer pageNum)
    {
        return pageNum == null ? 1 : Math.max(pageNum, 1);
    }

    /** 按统一后的页码和页大小计算数据库偏移量。 */
    public static long pageOffset(Integer pageNum, Integer pageSize)
    {
        return (long) (normalizePageNum(pageNum) - 1) * normalizePageSize(pageSize);
    }

    public static List<Long> parseIds(String ids)
    {
        if (ids == null || ids.isBlank())
        {
            return List.of();
        }
        return Arrays.stream(ids.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .map(Long::valueOf)
                .distinct()
                .toList();
    }
}
