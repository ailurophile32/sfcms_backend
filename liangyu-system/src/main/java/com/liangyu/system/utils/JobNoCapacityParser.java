package com.liangyu.system.utils;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 项目工号容量解析器。
 *
 * 功能职责：按项目工号制度从标准工号或历史“工号 + 容量”文本中提取 MW 数值。
 * 输入：厂内见证计划工号快照，可包含 SAP 前缀、全角字符或历史容量后缀。
 * 输出：正整数容量；无法可靠识别时返回 {@code null}。
 * 约束：标准编码优先于历史文本兜底，不修改原始工号，也不猜测事业部自定义编码。
 */
public final class JobNoCapacityParser
{
    private static final String SAP_PREFIX = "Z-1307";

    private static final Pattern THREE_DIGIT_STANDARD = Pattern.compile(
            "^(?:[AB][BNS]|NE|NF)(\\d{3})[A-Z]\\d{2}[A-Z]\\d{3}$");

    private static final Pattern FOUR_DIGIT_PRODUCT_OR_SERVICE = Pattern.compile(
            "^[ABCDEFX](\\d{4})[A-Z]\\d{2}[A-Z]\\d{3}$");

    private static final Pattern FOUR_DIGIT_OTHER = Pattern.compile(
            "^[YJZ](\\d{4})\\d{7}$");

    private static final Pattern LEGACY_MW_SUFFIX = Pattern.compile(
            "^(?:.*\\s)?(\\d{1,4})\\s*MW\\s*$");

    private JobNoCapacityParser()
    {
    }

    /**
     * 解析项目工号中的容量。
     *
     * @param jobNo 项目工号或历史组合文本
     * @return MW 容量；格式不属于已确认规则或容量不大于零时返回 {@code null}
     */
    public static Integer parse(String jobNo)
    {
        String normalized = normalize(jobNo);
        if (normalized.isEmpty())
        {
            return null;
        }
        String standardJobNo = stripSapPrefix(normalized);
        Integer capacity = firstCapacity(standardJobNo,
                THREE_DIGIT_STANDARD,
                FOUR_DIGIT_PRODUCT_OR_SERVICE,
                FOUR_DIGIT_OTHER);
        if (capacity != null)
        {
            return capacity;
        }
        return matchedCapacity(LEGACY_MW_SUFFIX.matcher(normalized));
    }

    private static String normalize(String value)
    {
        if (value == null)
        {
            return "";
        }
        return Normalizer.normalize(value, Normalizer.Form.NFKC).trim().toUpperCase(Locale.ROOT);
    }

    private static String stripSapPrefix(String value)
    {
        return value.startsWith(SAP_PREFIX) ? value.substring(SAP_PREFIX.length()).trim() : value;
    }

    private static Integer firstCapacity(String value, Pattern... patterns)
    {
        for (Pattern pattern : patterns)
        {
            Integer capacity = matchedCapacity(pattern.matcher(value));
            if (capacity != null)
            {
                return capacity;
            }
        }
        return null;
    }

    private static Integer matchedCapacity(Matcher matcher)
    {
        if (!matcher.matches())
        {
            return null;
        }
        try
        {
            int capacity = Integer.parseInt(matcher.group(1));
            return capacity > 0 ? capacity : null;
        }
        catch (NumberFormatException ex)
        {
            return null;
        }
    }
}
