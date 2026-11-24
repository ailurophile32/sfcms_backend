package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import java.math.BigInteger;
import java.util.Comparator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** 核电来源序号解析、数字分段排序及下达前序完整性校验，不写入历史记录。 */
public final class NuclearWitnessSequence
{
    private NuclearWitnessSequence() { }

    /** 保留原序号文本，只校验边界空白及容量；调用方决定业务格式校验时机。 */
    public static String text(String value)
    {
        String result = StringUtils.trimToNull(value);
        if (result != null && result.length() > 100) throw new ServiceException("序号长度不能超过100个字符");
        return result;
    }

    /** 数字逐段比较，不把多段序号当小数；BigInteger避免较长数字溢出。 */
    public static int compare(String left, String right)
    {
        String[] a = parts(left), b = parts(right);
        for (int i = 0; i < Math.min(a.length, b.length); i++)
        {
            int result = new BigInteger(a[i]).compareTo(new BigInteger(b[i]));
            if (result != 0) return result;
        }
        return Integer.compare(a.length, b.length);
    }

    private static String[] parts(String value)
    {
        if (value == null || !value.matches("[0-9]+(?:\\.[0-9]+)*"))
            throw new ServiceException("核电序号【" + StringUtils.defaultIfBlank(value, "空") + "】格式无效，请修正来源质量计划明细");
        return value.split("\\.");
    }

    /** 历史展示的合法序号升序，空值或非法格式保留在末尾；实际取源另行校验。 */
    public static int compareForDisplay(String left, String right)
    {
        boolean a = left != null && left.matches("[0-9]+(?:\\.[0-9]+)*");
        boolean b = right != null && right.matches("[0-9]+(?:\\.[0-9]+)*");
        return a && b ? compare(left, right) : Boolean.compare(b, a);
    }

    /** 旧调用仅用于缺少工序序号的历史记录；新记录优先按保存的序号定位原版本。 */
    public static String resolveInternal(String formJson, Long sourcePlanId, String sourceRowKey)
    {
        return resolveInternal(formJson, sourcePlanId, sourceRowKey, null);
    }

    public static String resolveInternal(String formJson, Long sourcePlanId, String sourceRowKey, String serialNo)
    {
        return resolveInternal(sourceRows(formJson, false), sourcePlanId, sourceRowKey, serialNo);
    }

    private record SourceRow(String group, JSONObject row) { }

    private static String numberKey(String value)
    {
        return java.util.Arrays.stream(parts(text(value))).map(part -> new BigInteger(part).toString())
                .collect(Collectors.joining("."));
    }

    private static boolean validNumber(String value)
    {
        return value != null && value.trim().matches("[0-9]+(?:\\.[0-9]+)*");
    }

    /** 序号在原版本内唯一；忽略界面空行，草稿可暂缺序号，成为见证来源时必须补齐。 */
    private static Map<String, SourceRow> sourceRows(String formJson, boolean required)
    {
        JSONObject form = StringUtils.isBlank(formJson) ? new JSONObject() : JSON.parseObject(formJson);
        if (form == null) throw new ServiceException("原核电质量计划正文格式不正确，请核对原来源版本");
        Map<String, SourceRow> result = new LinkedHashMap<>();
        for (String group : List.of("processRows", "qualityRows"))
        {
            JSONArray rows = form.getJSONArray(group);
            for (int i = 0; rows != null && i < rows.size(); i++)
            {
                JSONObject row = rows.getJSONObject(i);
                if (row == null || row.entrySet().stream().filter(entry -> !Set.of("id", "key").contains(entry.getKey()))
                        .noneMatch(entry -> entry.getValue() != null && StringUtils.isNotBlank(String.valueOf(entry.getValue())))) continue;
                String no = text(row.getString("no"));
                if (no == null && !required)
                {
                    result.put("missing:" + group + ":" + i, new SourceRow(group, row));
                    continue;
                }
                if (result.putIfAbsent(numberKey(no), new SourceRow(group, row)) != null)
                    throw new ServiceException("核电工序序号【" + no + "】重复，请修正来源质量计划明细");
            }
        }
        return result;
    }

    public static void validateSource(String formJson, boolean required)
    {
        sourceRows(formJson, required);
    }

    private static String resolveInternal(Map<String, SourceRow> rows, Long sourcePlanId, String sourceRowKey, String serialNo)
    {
        if (sourcePlanId != null && validNumber(serialNo))
        {
            SourceRow row = rows.get(numberKey(serialNo));
            if (row != null) return text(row.row().getString("no"));
        }
        // 有合法业务序号却找不到原工序时不得退回行键，防止把已改号的另一工序当作原来源。
        else if (sourcePlanId != null && sourceRowKey != null)
        {
            List<SourceRow> matches = rows.values().stream().filter(source -> {
                JSONObject row = source.row();
                if (StringUtils.isBlank(row.getString("no"))) return false;
                String identity = null;
                for (String key : List.of("id", "key", "no"))
                    if (StringUtils.isNotBlank(row.getString(key))) { identity = row.getString(key).trim(); break; }
                return identity != null && sourceRowKey.startsWith(sourcePlanId + ":" + source.group() + ":" + identity + ":");
            }).toList();
            if (matches.size() == 1) return text(matches.get(0).row().getString("no"));
        }
        throw new ServiceException("无法定位原核电质量计划工序【" + StringUtils.defaultIfBlank(serialNo, "序号缺失")
                + "】，请核对原来源版本及工序序号");
    }

    /** 被引用版本的工序身份及控制要求不随导入覆盖；行ID、行位置和说明字段不参与比较。 */
    public static Map<String, List<String>> sourceDefinition(String formJson)
    {
        Map<String, List<String>> result = new LinkedHashMap<>();
        sourceRows(formJson, false).forEach((no, source) -> {
            JSONObject row = source.row();
            String process = "";
            for (String key : List.of("processRows".equals(source.group()) ? "desc" : "procedure",
                    "processName", "process", "processContent", "processDescription", "procedureName", "operationName",
                    "工序名称", "工序描述", "制造工序/物料"))
                if (StringUtils.isNotBlank(row.getString(key))) { process = row.getString(key).trim(); break; }
            String points = StringUtils.trimToEmpty(row.getString("processRows".equals(source.group()) ? "notificationPoint2" : "pointB"))
                    .toUpperCase(java.util.Locale.ROOT);
            result.put(no, List.of(source.group(), process, (points.contains("W") ? "W" : "") + (points.contains("H") ? "H" : "")));
        });
        return result;
    }

    /** 同工号同来源内检查所有较小候选；本次批量选择的前序视为将按序一并下达。 */
    public static Map<Long, String> requireOrder(List<SfInternalWitnessPlan> selected, List<SfInternalWitnessPlan> candidates,
            List<SfInternalWitnessPlan> existing, String formJson)
    {
        Map<String, SourceRow> rows = sourceRows(formJson, true);
        Map<String, List<SfInternalWitnessPlan>> byNumber = candidates.stream()
                .collect(Collectors.groupingBy(point -> numberKey(point.getSerialNo())));
        Set<Long> selectedIds = selected.stream().map(SfInternalWitnessPlan::getPlanId).collect(Collectors.toSet());
        Map<Long, String> sequences = new LinkedHashMap<>();
        for (SfInternalWitnessPlan plan : selected)
        {
            try
            {
                String no = resolveInternal(rows, plan.getSourcePlanId(), plan.getSourceRowKey(), plan.getSerialNo());
                matchCandidate(plan, no, byNumber.getOrDefault(numberKey(no), List.of()));
                sequences.put(plan.getPlanId(), no);
            }
            catch (ServiceException error)
            { throw new ServiceException("所选计划【" + plan.getPlanId() + "】" + error.getMessage()); }
        }
        String current = sequences.values().stream().max(NuclearWitnessSequence::compare).orElseThrow();
        List<SfInternalWitnessPlan> ordered = candidates.stream()
                .sorted(Comparator.comparing(SfInternalWitnessPlan::getSerialNo, NuclearWitnessSequence::compare)).toList();
        Map<String, List<SfInternalWitnessPlan>> existingByKey = new LinkedHashMap<>();
        for (SfInternalWitnessPlan row : existing)
        {
            // 可靠的已存业务序号足以排除本次不需要的同序/后序；未知序号仍需唯一回溯原来源。
            if (!selectedIds.contains(row.getPlanId()) && validNumber(row.getSerialNo())
                    && compare(row.getSerialNo().trim(), current) >= 0) continue;
            try
            {
                String no = resolveInternal(rows, row.getSourcePlanId(), row.getSourceRowKey(), row.getSerialNo());
                if (!selectedIds.contains(row.getPlanId()) && compare(no, current) >= 0) continue;
                SfInternalWitnessPlan point = matchCandidate(row, no, byNumber.getOrDefault(numberKey(no), List.of()));
                existingByKey.computeIfAbsent(taskKey(point), key -> new ArrayList<>()).add(row);
            }
            catch (ServiceException error)
            { throw new ServiceException("前序或顺序未知计划【" + row.getPlanId() + "】" + error.getMessage()); }
        }
        for (SfInternalWitnessPlan point : ordered)
        {
            if (compare(point.getSerialNo(), current) >= 0) break;
            List<SfInternalWitnessPlan> matches = existingByKey.getOrDefault(taskKey(point), List.of());
            boolean missing = matches.isEmpty();
            if (missing || matches.stream().anyMatch(row -> !selectedIds.contains(row.getPlanId()) && !issued(row)))
                throw new ServiceException("工号【" + selected.get(0).getJobNo() + "】序号【" + current
                        + "】不能下达：前序号【" + point.getSerialNo() + "】见证点【" + point.getWitnessPointName()
                        + "】尚未" + (missing ? "创建，请先创建并下达" : "下达，请先下达全部前序计划"));
        }
        return sequences;
    }

    /** 序号定位工序，控制点和模板区分其下独立任务；一条旧计划不能抵扣多个新候选。 */
    private static SfInternalWitnessPlan matchCandidate(SfInternalWitnessPlan plan, String no, List<SfInternalWitnessPlan> candidates)
    {
        String[] key = StringUtils.defaultString(plan.getSourceRowKey()).split(":");
        String source = StringUtils.defaultIfBlank(plan.getSourcePointName(), key.length >= 6 ? key[key.length - 3] : "");
        String type = StringUtils.defaultIfBlank(plan.getSourcePointType(),
                StringUtils.defaultIfBlank(plan.getWitnessPointType(), key.length >= 6 ? key[key.length - 1] : ""));
        Long templateId = plan.getTemplateId();
        if (templateId == null && key.length >= 6 && key[key.length - 2].matches("[0-9]+"))
        {
            try { templateId = Long.valueOf(key[key.length - 2]); }
            catch (NumberFormatException error) { throw new ServiceException("工序【" + no + "】的历史模板标识无效，请核对模板匹配关系"); }
        }
        Long template = templateId;
        List<SfInternalWitnessPlan> matches = candidates.stream().filter(point -> Objects.equals(source, point.getSourcePointName())
                && Objects.equals(type, point.getSourcePointType())).toList();
        List<SfInternalWitnessPlan> exact = matches.stream().filter(point -> Objects.equals(template, point.getTemplateId())).toList();
        if (exact.size() == 1) return exact.get(0);
        if (matches.size() == 1)
        {
            SfInternalWitnessPlan point = matches.get(0);
            if (template == null || point.getTemplateId() == null || sameTask(plan, point)) return point;
            throw new ServiceException("工序【" + no + "】的模板任务已变化，请确认该计划的模板匹配关系");
        }
        if (matches.size() > 1)
            throw new ServiceException("工序【" + no + "】存在多个模板候选，请确认该计划的模板匹配关系");
        throw new ServiceException("无法定位原核电来源见证点，工序【" + no + "】的控制点【" + source + "/" + type
                + "】已变化，请核对原来源版本");
    }

    private static String taskKey(SfInternalWitnessPlan point)
    {
        return numberKey(point.getSerialNo()) + ":" + point.getSourcePointName() + ":" + point.getSourcePointType() + ":" + point.getTemplateId();
    }

    private static boolean sameTask(SfInternalWitnessPlan left, SfInternalWitnessPlan right)
    {
        return Objects.equals(StringUtils.trimToEmpty(left.getComponentName()), StringUtils.trimToEmpty(right.getComponentName()))
                && Objects.equals(StringUtils.trimToEmpty(left.getPlanProcessValue()), StringUtils.trimToEmpty(right.getPlanProcessValue()))
                && Objects.equals(StringUtils.trimToEmpty(left.getWitnessPointValue()), StringUtils.trimToEmpty(right.getWitnessPointValue()))
                && Objects.equals(StringUtils.trimToEmpty(left.getWorkAreaValue()), StringUtils.trimToEmpty(right.getWorkAreaValue()));
    }

    private static boolean issued(SfInternalWitnessPlan plan)
    {
        Integer status = plan.getPlanStatus();
        // 手工关闭入口仅允许从通知已完成进入；撤回/退回首节点会重置为0，历史取消为6。
        return status != null && ((status >= 1 && status <= 5) || status == 7 || status == 8);
    }
}
