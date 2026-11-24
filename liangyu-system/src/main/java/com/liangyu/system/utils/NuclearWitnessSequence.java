package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import java.math.BigInteger;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** 核电来源序号解析、数字分段排序及下达前序完整性校验，不写入历史记录。 */
public final class NuclearWitnessSequence
{
    private NuclearWitnessSequence() { }

    /** 保留原序号文本；只做边界空白和容量校验，非法数字格式留待下达时提示。 */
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

    /** 创建允许暂缺序号；合法序号升序，空值或非法格式保留在末尾，直到下达才阻断。 */
    public static int compareForDisplay(String left, String right)
    {
        boolean a = left != null && left.matches("[0-9]+(?:\\.[0-9]+)*");
        boolean b = right != null && right.matches("[0-9]+(?:\\.[0-9]+)*");
        return a && b ? compare(left, right) : Boolean.compare(b, a);
    }

    /** 按厂内稳定来源行键定位原版本明细；不能用当前行号猜测已经变化的来源。 */
    public static String resolveInternal(String formJson, Long sourcePlanId, String sourceRowKey)
    {
        JSONObject form = StringUtils.isBlank(formJson) ? null : JSON.parseObject(formJson);
        if (form != null && sourcePlanId != null && sourceRowKey != null)
        {
            for (String group : List.of("processRows", "qualityRows"))
            {
                JSONArray rows = form.getJSONArray(group);
                for (int i = 0; rows != null && i < rows.size(); i++)
                {
                    JSONObject row = rows.getJSONObject(i);
                    String identity = null;
                    for (String key : List.of("id", "key", "no"))
                        if (StringUtils.isNotBlank(row.getString(key))) { identity = row.getString(key).trim(); break; }
                    if (identity == null) identity = String.valueOf(i + 1);
                    if (sourceRowKey.startsWith(sourcePlanId + ":" + group + ":" + identity + ":"))
                        return text(row.getString("no"));
                }
            }
        }
        throw new ServiceException("无法定位原核电质量计划明细，请核对来源计划及见证点后重新创建");
    }

    /** 同工号同来源内检查所有较小候选；本次批量选择的前序视为将按序一并下达。 */
    public static void requireOrder(List<SfInternalWitnessPlan> selected, List<SfInternalWitnessPlan> candidates,
            List<SfInternalWitnessPlan> existing)
    {
        Set<Long> selectedIds = selected.stream().map(SfInternalWitnessPlan::getPlanId).collect(Collectors.toSet());
        for (SfInternalWitnessPlan point : candidates)
        {
            try { compare(point.getSerialNo(), point.getSerialNo()); }
            catch (ServiceException error)
            { throw new ServiceException("来源见证点【" + point.getWitnessPointName() + "】" + error.getMessage()); }
        }
        List<SfInternalWitnessPlan> ordered = candidates.stream()
                .sorted(Comparator.comparing(SfInternalWitnessPlan::getSerialNo, NuclearWitnessSequence::compare)).toList();
        var byKey = ordered.stream().collect(Collectors.toMap(SfInternalWitnessPlan::getSourceRowKey, row -> row, (a, b) -> a));
        for (SfInternalWitnessPlan row : existing)
            if (!byKey.containsKey(row.getSourceRowKey()))
                throw new ServiceException("计划【" + row.getPlanId() + "】无法定位原核电来源见证点，请核对后重新创建");
        var existingByKey = existing.stream().collect(Collectors.groupingBy(SfInternalWitnessPlan::getSourceRowKey));
        SfInternalWitnessPlan current = selected.stream().map(plan -> {
            SfInternalWitnessPlan point = byKey.get(plan.getSourceRowKey());
            if (point == null) throw new ServiceException("计划【" + plan.getPlanId() + "】无法定位原核电来源见证点，请核对后重新创建");
            return point;
        }).max(Comparator.comparing(SfInternalWitnessPlan::getSerialNo, NuclearWitnessSequence::compare)).orElseThrow();
        for (SfInternalWitnessPlan point : ordered)
        {
            if (compare(point.getSerialNo(), current.getSerialNo()) >= 0) break;
            List<SfInternalWitnessPlan> matches = existingByKey.getOrDefault(point.getSourceRowKey(), List.of());
            boolean missing = matches.isEmpty();
            if (missing || matches.stream().anyMatch(row -> !selectedIds.contains(row.getPlanId()) && !issued(row)))
                throw new ServiceException("工号【" + selected.get(0).getJobNo() + "】序号【" + current.getSerialNo()
                        + "】不能下达：前序号【" + point.getSerialNo() + "】见证点【" + point.getWitnessPointName()
                        + "】尚未" + (missing ? "创建，请先创建并下达" : "下达，请先下达全部前序计划"));
        }
    }

    private static boolean issued(SfInternalWitnessPlan plan)
    {
        Integer status = plan.getPlanStatus();
        // 手工关闭入口仅允许从通知已完成进入；撤回/退回首节点会重置为0，历史取消为6。
        return status != null && ((status >= 1 && status <= 5) || status == 7 || status == 8);
    }
}
