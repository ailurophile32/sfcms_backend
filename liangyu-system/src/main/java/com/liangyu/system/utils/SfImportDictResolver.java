package com.liangyu.system.utils;

import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.enums.BusinessTextMode;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.text.BusinessTextNormalizer;
import com.liangyu.system.domain.SfDictData;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Excel 业务字典显示名称解析器。
 *
 * 仅接受当前导入入口提供的候选项显示名称，并返回稳定存储值；页面新增和编辑不使用本解析器。
 */
public final class SfImportDictResolver
{
    private static final String NOT_DELETED = "0";

    private SfImportDictResolver()
    {
    }

    /**
     * 按去除首尾空格后的显示名称精确且唯一匹配启用字典项。
     *
     * @param input Excel 单元格内容
     * @param candidates 当前菜单允许使用的候选字典项
     * @param fieldName 业务列名
     * @param allowBlank 是否允许空白
     * @return 字典存储值；允许空白时返回空字符串
     */
    public static String resolveValueByLabel(String input, List<SfDictData> candidates, String fieldName,
            boolean allowBlank)
    {
        SfDictData matched = resolveItemByLabel(input, candidates, fieldName, allowBlank);
        return matched == null ? "" : StringUtils.trimToEmpty(matched.getDictValue());
    }

    /**
     * 按显示名称返回完整字典项，供同时保存 value 和 label 的导入使用。
     *
     * @param input Excel 单元格内容
     * @param candidates 当前菜单允许使用的候选字典项
     * @param fieldName 业务列名
     * @param allowBlank 是否允许空白
     * @return 唯一启用字典项；允许空白时返回 null
     */
    public static SfDictData resolveItemByLabel(String input, List<SfDictData> candidates, String fieldName,
            boolean allowBlank)
    {
        String label = normalizeLabel(input, fieldName);
        if (StringUtils.isBlank(label))
        {
            if (allowBlank)
            {
                return null;
            }
            throw new ServiceException(fieldName + "不能为空");
        }
        SfDictData matched = findActiveItemByLabel(label, candidates, fieldName);
        if (matched != null)
        {
            return matched;
        }
        String available = availableLabels(candidates);
        String suffix = StringUtils.isBlank(available) ? "，当前没有可填写项" : "，可填写：" + available;
        throw new ServiceException(fieldName + "[" + label + "]不是有效显示名称，可能不存在、已停用或未授权" + suffix);
    }

    /**
     * 查找唯一启用显示名称；没有匹配返回 null，停用或重名时拒绝继续导入。
     *
     * @param input Excel 单元格内容
     * @param candidates 当前菜单允许使用的候选字典项
     * @param fieldName 业务列名
     * @return 唯一启用字典项；没有匹配时返回 null
     */
    public static SfDictData findActiveItemByLabel(String input, List<SfDictData> candidates, String fieldName)
    {
        String label = normalizeLabel(input, fieldName);
        List<SfDictData> enabled = new ArrayList<>();
        boolean disabledMatch = false;
        for (SfDictData item : safe(candidates))
        {
            if (item == null || !notDeleted(item)
                    || !label.equals(normalizeLabel(item.getDictLabel(), fieldName)))
            {
                continue;
            }
            if (UserConstants.DICT_NORMAL.equals(item.getStatus()))
            {
                enabled.add(item);
            }
            else
            {
                disabledMatch = true;
            }
        }
        if (enabled.size() > 1)
        {
            throw new ServiceException(fieldName + "[" + label + "]对应多个启用字典项，请先维护唯一显示名称");
        }
        if (enabled.size() == 1)
        {
            return enabled.get(0);
        }
        if (disabledMatch)
        {
            throw new ServiceException(fieldName + "[" + label + "]已停用，请先维护数据字典");
        }
        return null;
    }

    /**
     * 判断未匹配显示名称的输入是否占用了现有存储值，防止允许新增名称的导入把编码建成新 label。
     *
     * @param input Excel 单元格内容
     * @param candidates 当前菜单允许使用的候选字典项
     * @return 输入与任一未删除字典项存储值相同时返回 true
     */
    public static boolean isExistingStoredValue(String input, List<SfDictData> candidates)
    {
        String value = StringUtils.trimToEmpty(input);
        return safe(candidates).stream()
                .filter(item -> item != null && notDeleted(item))
                .anyMatch(item -> value.equals(StringUtils.trimToEmpty(item.getDictValue())));
    }

    private static String availableLabels(List<SfDictData> candidates)
    {
        LinkedHashSet<String> labels = new LinkedHashSet<>();
        for (SfDictData item : safe(candidates))
        {
            if (item != null && notDeleted(item) && UserConstants.DICT_NORMAL.equals(item.getStatus())
                    && StringUtils.isNotBlank(item.getDictLabel()))
            {
                labels.add(StringUtils.trim(item.getDictLabel()));
            }
        }
        return String.join("、", labels);
    }

    private static boolean notDeleted(SfDictData item)
    {
        return StringUtils.isBlank(item.getDelFlag()) || NOT_DELETED.equals(item.getDelFlag());
    }

    private static List<SfDictData> safe(List<SfDictData> candidates)
    {
        return candidates == null ? List.of() : candidates;
    }

    private static String normalizeLabel(String value, String fieldName)
    {
        BusinessTextMode mode = fieldName != null && (fieldName.contains("工区") || fieldName.contains("工序")
                || fieldName.contains("见证点")) ? BusinessTextMode.COMPACT : BusinessTextMode.TEXT;
        return StringUtils.defaultString(BusinessTextNormalizer.normalize(value, mode));
    }
}
