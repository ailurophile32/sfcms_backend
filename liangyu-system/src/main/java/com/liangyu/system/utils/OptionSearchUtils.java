package com.liangyu.system.utils;

import java.util.Arrays;
import java.util.List;
import com.liangyu.common.enums.BusinessTextMode;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.text.BusinessTextNormalizer;

/**
 * 远程下拉候选查询的输入规范化工具。
 *
 * <p>候选数据在写入时已统一为英文半角符号；搜索词是独立字符串参数，不经过业务文本切面，
 * 必须在这里按同一规则规范化，否则用户输入中文符号时无法命中已规范化的数据。</p>
 */
public final class OptionSearchUtils
{
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 50;

    private OptionSearchUtils()
    {
    }

    /** 去除全部空白并统一中英文符号，供按去空白列匹配的下拉搜索词使用。 */
    public static String normalizeKeyword(String keyword)
    {
        return StringUtils.defaultString(BusinessTextNormalizer.normalize(keyword, BusinessTextMode.COMPACT));
    }

    /** 仅去除首尾空白并统一中英文符号，保留中间空白，供按原列模糊匹配的筛选词使用。 */
    public static String normalizeFilter(String filter)
    {
        return StringUtils.defaultString(BusinessTextNormalizer.normalize(filter, BusinessTextMode.TEXT));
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
