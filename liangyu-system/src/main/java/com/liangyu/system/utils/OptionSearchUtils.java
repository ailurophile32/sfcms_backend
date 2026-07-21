package com.liangyu.system.utils;

import java.util.Arrays;
import java.util.List;

/**
 * 远程下拉候选查询的输入规范化工具。
 */
public final class OptionSearchUtils
{
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 20;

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
