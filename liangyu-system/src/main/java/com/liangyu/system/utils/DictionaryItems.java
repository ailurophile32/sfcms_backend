package com.liangyu.system.utils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.liangyu.common.core.domain.entity.SysDictData;
import com.liangyu.common.core.domain.entity.SysDictType;
import com.liangyu.common.enums.BusinessTextMode;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.text.BusinessTextNormalizer;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDictType;

/** 两类字典共用的最终集合校验；调用方须先持有所属字典类型行锁。 */
public final class DictionaryItems
{
    private DictionaryItems() { }

    /** 按业务导入既有名称规则规范化，并校验全部未删除项（包含停用项）。 */
    public static void validateBusiness(SfDictType dict, List<SfDictData> items)
    {
        List<Item> normalized = new ArrayList<>();
        for (SfDictData item : items)
        {
            if (item == null) throw new ServiceException("字典项不能为空");
            item.setDictLabel(SfImportDictResolver.normalizeLabel(item.getDictLabel(),
                SfImportDictResolver.importFieldName(dict.getDictType())));
            item.setDictValue(StringUtils.trimToEmpty(item.getDictValue()));
            normalized.add(new Item(item.getDictCode(), item.getDictLabel(), item.getDictValue()));
        }
        validate(dict.getDictName(), normalized);
    }

    /** 系统存储值保留大小写和前导零，显示名称沿用统一业务文本规范化。 */
    public static void validateSystem(SysDictType dict, List<SysDictData> items)
    {
        List<Item> normalized = new ArrayList<>();
        for (SysDictData item : items)
        {
            if (item == null) throw new ServiceException("字典项不能为空");
            item.setDictLabel(BusinessTextNormalizer.normalize(item.getDictLabel(), BusinessTextMode.TEXT));
            item.setDictValue(StringUtils.trimToEmpty(item.getDictValue()));
            normalized.add(new Item(item.getDictCode(), item.getDictLabel(), item.getDictValue()));
        }
        validate(dict.getDictName(), normalized);
    }

    /** 线性扫描而非逐项查库；一次收集冲突，供导入映射真实行号与错误单元格。 */
    private static void validate(String dictName, List<Item> items)
    {
        Map<String, Integer> labels = new HashMap<>();
        Map<String, Integer> values = new HashMap<>();
        List<Conflict> conflicts = new ArrayList<>();
        for (int index = 0; index < items.size(); index++)
        {
            Item item = items.get(index);
            if (StringUtils.isBlank(item.label()) || StringUtils.isBlank(item.value()))
                throw new ServiceException("显示名称和存储值不能为空");
            if (item.label().length() > 100 || item.value().length() > 100)
                throw new ServiceException("显示名称和存储值不能超过100个字符");
            addConflict(dictName, items, index, "dictLabel", "显示名称（label）", item.label(), labels, conflicts);
            addConflict(dictName, items, index, "dictValue", "存储值（value）", item.value(), values, conflicts);
        }
        if (!conflicts.isEmpty())
        {
            DuplicateException detail = new DuplicateException(conflicts);
            ServiceException failure = new ServiceException(detail.getMessage());
            failure.initCause(detail);
            throw failure;
        }
    }

    private static void addConflict(String dictName, List<Item> items, int index, String field,
            String title, String value, Map<String, Integer> seen, List<Conflict> conflicts)
    {
        Integer previous = seen.putIfAbsent(value, index);
        if (previous == null) return;
        Item other = items.get(previous);
        String target = other.code() == null ? "第" + (previous + 1) + "项" : "字典项［" + other.code() + "］";
        String message = "字典“" + dictName + "”的" + title + "“" + value + "”与" + target + "重复，未保存。";
        conflicts.add(new Conflict(field, value, index, previous, message));
    }

    private record Item(Long code, String label, String value) { }

    /** 字段、规范化后的冲突内容及最终集合下标；只用于反馈，不持久化。 */
    public record Conflict(String field, String value, int index, int previousIndex, String message) { }

    /** 业务异常的内部明细，外层仍沿用 ServiceException，导入可转换为原文件行列标注。 */
    public static final class DuplicateException extends RuntimeException
    {
        private final List<Conflict> conflicts;

        /** 页面摘要最多显示前20项，完整冲突集合仍供错误工作簿使用。 */
        public DuplicateException(List<Conflict> conflicts)
        {
            super(conflicts.stream().limit(20).map(Conflict::message).collect(java.util.stream.Collectors.joining("\n")));
            this.conflicts = List.copyOf(conflicts);
        }

        /** 返回全部冲突，避免展示摘要截断导致错误工作簿遗漏。 */
        public List<Conflict> getConflicts() { return conflicts; }
    }
}
