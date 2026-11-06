package com.liangyu.system.utils;

import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.enums.BusinessTextMode;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.text.BusinessTextNormalizer;
import com.liangyu.system.domain.SfDictData;
import java.util.ArrayList;
import java.util.AbstractList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * Excel 业务字典显示名称解析器。
 *
 * 导入时按显示名称返回稳定存储值；字典维护复用相同的名称规范化规则。
 */
public final class SfImportDictResolver
{
    private static final String NOT_DELETED = "0";
    private static final Map<String, String> IMPORT_FIELD_NAMES = Map.of(
        "agreement_status", "监造协议/ITP/MQCP签订情况",
        "supervisor_party", "监理方",
        "plan_process", "工序名称",
        "work_area", "工区",
        "customer_witness_process", "工序名称",
        "customer_witness_point", "见证点");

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
        List<SfDictData> matches = candidates instanceof IndexedCandidates indexed && indexed.fieldName.equals(fieldName)
            ? indexed.byLabel.getOrDefault(label, List.of()) : safe(candidates);
        for (SfDictData item : matches)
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

    /** 为本次导入的只读字典快照建立名称索引；保留全部同名项，仍由解析器校验停用和歧义。 */
    public static List<SfDictData> indexCandidates(List<SfDictData> candidates, String fieldName)
    {
        return fieldName == null ? safe(candidates) : new IndexedCandidates(safe(candidates), fieldName);
    }

    /** 仍按 List 供既有调用方遍历；解析匹配按名称定位，避免每个 Excel 单元格重新规范化整张字典。 */
    private static final class IndexedCandidates extends AbstractList<SfDictData>
    {
        private final List<SfDictData> items;
        private final String fieldName;
        private final Map<String, List<SfDictData>> byLabel = new HashMap<>();

        private IndexedCandidates(List<SfDictData> candidates, String fieldName)
        {
            this.items = new ArrayList<>(candidates);
            this.fieldName = fieldName;
            for (SfDictData item : items)
                if (item != null && notDeleted(item))
                    byLabel.computeIfAbsent(normalizeLabel(item.getDictLabel(), fieldName), ignored -> new ArrayList<>()).add(item);
        }

        @Override
        public SfDictData get(int index) { return items.get(index); }

        @Override
        public int size() { return items.size(); }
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

    /** 供导入预检、确认新增和字典维护复用同一显示名称匹配口径。 */
    public static String normalizeLabel(String value, String fieldName)
    {
        BusinessTextMode mode = fieldName != null && (fieldName.contains("工区") || fieldName.contains("工序")
                || fieldName.contains("见证点")) ? BusinessTextMode.COMPACT : BusinessTextMode.TEXT;
        return StringUtils.defaultString(BusinessTextNormalizer.normalize(value, mode));
    }

    /** 返回需要按导入显示名称保证启用项唯一的业务字段名。 */
    public static String importFieldName(String dictType)
    {
        return IMPORT_FIELD_NAMES.get(dictType);
    }
}
