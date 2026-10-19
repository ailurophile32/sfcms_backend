package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.vo.WorkflowFormFieldChange;
import com.liangyu.system.enums.WorkflowFormChangeKind;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntFunction;

/**
 * 流程表单保存前后的字段级比对，结果写入流程日志供事后追溯。
 *
 * 各业务把表单整理成 JSONObject 视图（主表字段 + 拆开的表单 JSON）后交给本类比对；字段中文名、
 * 忽略字段和值格式由业务通过 {@link Rules} 声明，规则路径中的表格行统一写作 []。
 * 表格行按稳定行标识对齐，插入或删除一行不会被误判为后续每一行都被修改。
 */
public final class WorkflowFormDiff
{
    private static final String LABEL_SEPARATOR = " / ";
    private static final int SUMMARY_LABEL_LIMIT = 3;

    private WorkflowFormDiff()
    {
    }

    /** 一类表单的比对规则；同一表单的规则无状态，可声明为常量复用。 */
    public static final class Rules
    {
        private final Map<String, String> labels = new HashMap<>();
        private final Set<String> ignored = new HashSet<>();
        private final Map<String, Function<Object, String>> formatters = new HashMap<>();
        private final List<String> rowKeys = new ArrayList<>(List.of("rowId"));

        /** 声明字段或表格的中文名；未声明的字段仍会记录，展示时退回字段名，保证不漏记。 */
        public Rules label(String pattern, String label) { labels.put(pattern, label); return this; }

        /** 忽略系统回填或流程状态字段，避免它们混入人工修改记录。 */
        public Rules ignore(String... patterns) { ignored.addAll(Arrays.asList(patterns)); return this; }

        /** 把枚举编码等原始值转换为保存当时的展示文本。 */
        public Rules format(String pattern, Function<Object, String> formatter) { formatters.put(pattern, formatter); return this; }

        /** 覆盖表格行标识字段，按顺序取第一个非空值；都为空时按行序号对齐。 */
        public Rules rowKeys(String... keys) { rowKeys.clear(); rowKeys.addAll(Arrays.asList(keys)); return this; }
    }

    /** 当前比对位置：规则路径用于匹配 Rules，字段路径和中文名写入日志。 */
    private record Node(String pattern, String field, String label)
    {
        static final Node ROOT = new Node("", "", "");

        Node child(String key, Rules rules)
        {
            String childPattern = join(pattern, key);
            String name = rules.labels.getOrDefault(childPattern, key);
            return new Node(childPattern, join(field, key), label.isEmpty() ? name : label + LABEL_SEPARATOR + name);
        }

        Node row(String rowId, int ordinal)
        {
            return new Node(pattern + "[]", field + "[" + rowId + "]", label + "第" + ordinal + "行");
        }

        private static String join(String parent, String key) { return parent.isEmpty() ? key : parent + "." + key; }
    }

    /** 返回 after 相对 before 的全部变化；两边都为空或展示值相同的字段不计入。 */
    public static List<WorkflowFormFieldChange> diff(JSONObject before, JSONObject after, Rules rules)
    {
        List<WorkflowFormFieldChange> changes = new ArrayList<>();
        compareObject(before, after, Node.ROOT, rules, changes);
        return changes;
    }

    /** 生成流程日志 process_content 摘要，只列前几项字段名，完整明细在 detail_json。 */
    public static String summarize(String source, List<WorkflowFormFieldChange> changes)
    {
        List<String> labels = new ArrayList<>();
        for (int i = 0; i < changes.size() && i < SUMMARY_LABEL_LIMIT; i++)
        {
            WorkflowFormFieldChange change = changes.get(i);
            Integer kind = change.getChangeKind();
            String prefix = Objects.equals(kind, WorkflowFormChangeKind.ADD_ROW.getCode()) ? "新增"
                    : Objects.equals(kind, WorkflowFormChangeKind.REMOVE_ROW.getCode()) ? "删除" : "";
            labels.add(prefix + change.getLabel());
        }
        String summary = source + "，变更 " + changes.size() + " 项：" + String.join("、", labels)
                + (changes.size() > SUMMARY_LABEL_LIMIT ? " 等" : "");
        // process_content 列宽 2000，超长字段名链只截断摘要，不影响明细。
        return summary.length() > 2000 ? summary.substring(0, 2000) : summary;
    }

    /** 按整数编码转换展示文本的格式器；无法识别的编码原样保留，避免留痕因脏数据失败。 */
    public static Function<Object, String> codeLabel(IntFunction<String> labelOf)
    {
        return value -> labelOf.apply(Integer.parseInt(String.valueOf(value).trim()));
    }

    /** 0/1、true/false 统一显示为 否/是。 */
    public static Function<Object, String> yesNo()
    {
        return value -> {
            if (value instanceof Boolean flag) return flag ? "是" : "否";
            String text = String.valueOf(value).trim();
            if ("1".equals(text) || "true".equalsIgnoreCase(text)) return "是";
            if ("0".equals(text) || "false".equalsIgnoreCase(text)) return "否";
            return text;
        };
    }

    private static void compareObject(Map<?, ?> before, Map<?, ?> after, Node node, Rules rules,
            List<WorkflowFormFieldChange> changes)
    {
        Set<Object> keys = new LinkedHashSet<>();
        if (after != null) keys.addAll(after.keySet());
        if (before != null) keys.addAll(before.keySet());
        for (Object key : keys)
        {
            Node child = node.child(String.valueOf(key), rules);
            if (rules.ignored.contains(child.pattern())) continue;
            compareValue(before == null ? null : before.get(key), after == null ? null : after.get(key),
                    child, rules, changes);
        }
    }

    private static void compareValue(Object before, Object after, Node node, Rules rules,
            List<WorkflowFormFieldChange> changes)
    {
        if (isMapOrNull(before) && isMapOrNull(after) && (before != null || after != null))
        {
            compareObject((Map<?, ?>) before, (Map<?, ?>) after, node, rules, changes);
            return;
        }
        if (isRowsOrNull(before) && isRowsOrNull(after) && (before != null || after != null))
        {
            compareRows(rows(before), rows(after), node, rules, changes);
            return;
        }
        String oldText = display(before, node.pattern(), rules);
        String newText = display(after, node.pattern(), rules);
        if (!Objects.equals(oldText, newText))
        {
            changes.add(new WorkflowFormFieldChange(node.field(), node.label(),
                    WorkflowFormChangeKind.MODIFY.getCode(), oldText, newText));
        }
    }

    /** 表格行按行标识对齐后逐字段比对；新增和删除的行各记一条整行摘要。 */
    private static void compareRows(List<Map<?, ?>> before, List<Map<?, ?>> after, Node node, Rules rules,
            List<WorkflowFormFieldChange> changes)
    {
        Map<String, Map<?, ?>> remaining = new LinkedHashMap<>();
        Map<String, Integer> beforeOrdinals = new HashMap<>();
        for (int i = 0; i < before.size(); i++)
        {
            String id = rowId(before.get(i), i, rules);
            remaining.put(id, before.get(i));
            beforeOrdinals.put(id, i + 1);
        }
        for (int i = 0; i < after.size(); i++)
        {
            Map<?, ?> row = after.get(i);
            String id = rowId(row, i, rules);
            Node rowNode = node.row(id, i + 1);
            Map<?, ?> previous = remaining.remove(id);
            if (previous != null)
            {
                compareObject(previous, row, rowNode, rules, changes);
                continue;
            }
            String summary = rowSummary(row, rowNode, rules);
            if (summary != null)
            {
                changes.add(new WorkflowFormFieldChange(rowNode.field(), rowNode.label(),
                        WorkflowFormChangeKind.ADD_ROW.getCode(), null, summary));
            }
        }
        for (Map.Entry<String, Map<?, ?>> entry : remaining.entrySet())
        {
            Node rowNode = node.row(entry.getKey(), beforeOrdinals.get(entry.getKey()));
            String summary = rowSummary(entry.getValue(), rowNode, rules);
            if (summary != null)
            {
                changes.add(new WorkflowFormFieldChange(rowNode.field(), rowNode.label(),
                        WorkflowFormChangeKind.REMOVE_ROW.getCode(), summary, null));
            }
        }
    }

    /** 行摘要优先只列已声明中文名的字段，避免把 uid、url 等技术字段展示给业务人员。 */
    private static String rowSummary(Map<?, ?> row, Node rowNode, Rules rules)
    {
        List<String> labelled = new ArrayList<>();
        List<String> unlabelled = new ArrayList<>();
        for (Map.Entry<?, ?> entry : row.entrySet())
        {
            Node child = rowNode.child(String.valueOf(entry.getKey()), rules);
            if (rules.ignored.contains(child.pattern()) || entry.getValue() instanceof Map) continue;
            String text = display(entry.getValue(), child.pattern(), rules);
            if (text == null) continue;
            String name = rules.labels.get(child.pattern());
            if (name != null) labelled.add(name + "：" + text);
            else unlabelled.add(entry.getKey() + "：" + text);
        }
        List<String> parts = labelled.isEmpty() ? unlabelled : labelled;
        return parts.isEmpty() ? null : String.join("；", parts);
    }

    private static String rowId(Map<?, ?> row, int index, Rules rules)
    {
        for (String key : rules.rowKeys)
        {
            Object value = row.get(key);
            if (value != null && !String.valueOf(value).isBlank()) return String.valueOf(value).trim();
        }
        return String.valueOf(index);
    }

    /** 统一转换为展示文本；null 与空白视为同一"未填写"，避免前端空串和 null 来回切换产生噪音。 */
    private static String display(Object value, String pattern, Rules rules)
    {
        if (value == null) return null;
        if (value instanceof List<?> list)
        {
            List<String> parts = new ArrayList<>();
            for (Object item : list)
            {
                String text = display(item, pattern + "[]", rules);
                if (text != null) parts.add(text);
            }
            return parts.isEmpty() ? null : String.join("、", parts);
        }
        String text;
        Function<Object, String> formatter = rules.formatters.get(pattern);
        if (formatter != null && !String.valueOf(value).isBlank())
        {
            try
            {
                text = formatter.apply(value);
            }
            catch (RuntimeException e)
            {
                text = String.valueOf(value);
            }
        }
        else if (value instanceof Boolean flag) text = flag ? "是" : "否";
        else if (value instanceof BigDecimal number) text = number.stripTrailingZeros().toPlainString();
        else text = String.valueOf(value);
        text = text == null ? null : text.trim();
        return text == null || text.isEmpty() ? null : text;
    }

    private static boolean isMapOrNull(Object value) { return value == null || value instanceof Map; }

    /** 只有全部元素都是对象的数组（含空数组）才按表格行比对；标量数组按整体文本比较。 */
    private static boolean isRowsOrNull(Object value)
    {
        if (value == null) return true;
        if (!(value instanceof List<?> list)) return false;
        for (Object item : list) if (!(item instanceof Map)) return false;
        return true;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<?, ?>> rows(Object value) { return value == null ? List.of() : (List<Map<?, ?>>) value; }
}
