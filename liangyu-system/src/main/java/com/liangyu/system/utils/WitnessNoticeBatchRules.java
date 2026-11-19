package com.liangyu.system.utils;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.enums.BusinessYesNo;
import com.liangyu.system.enums.SfInternalWitnessPlanSourceType;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.BeanWrapperImpl;

/** 同批仅要求见证对象、核电分类、工区及通知时间一致，其他来源信息按成员保留。 */
public final class WitnessNoticeBatchRules
{
    /** 签订情况“核电MQCP”编码（监造协议 agreement_status / 计划 plan_basis 同源）。 */
    private static final int NUCLEAR_PLAN_BASIS = 4;

    private WitnessNoticeBatchRules() { }

    /** 使用真实保存值比较，出现差异时指出具体计划和业务字段。 */
    public static void requireSamePlans(List<SfInternalWitnessPlan> plans)
    {
        if (plans.isEmpty()) throw new ServiceException("请选择厂内见证计划");
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("jobNo", "项目工号");
        fields.put("componentName", "部件名称");
        fields.put("isNuclear", "是否核电");
        fields.put("workAreaValue", "工区");
        fields.put("plannedWitnessDate", "计划见证日期");
        fields.put("noticeDate", "提前通知日期");
        BeanWrapperImpl first = new BeanWrapperImpl(plans.get(0));
        for (SfInternalWitnessPlan plan : plans)
        {
            BeanWrapperImpl row = new BeanWrapperImpl(plan);
            for (var field : fields.entrySet())
            {
                if (!Objects.equals(batchValue(first, field.getKey()), batchValue(row, field.getKey())))
                    throw new ServiceException("厂内计划【" + plan.getPlanId() + "】的“" + field.getValue()
                            + "”与同批其他计划不同，请选择该字段一致的计划");
            }
        }
    }

    /** 与通知草稿分类共用：显式标记优先，历史空值按核电来源或核电MQCP推导。 */
    public static boolean isNuclearSource(SfInternalWitnessPlan source)
    {
        if (source.getIsNuclear() != null)
            return Objects.equals(source.getIsNuclear(), BusinessYesNo.YES.getCode());
        return Objects.equals(source.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode())
                || Objects.equals(source.getPlanBasis(), NUCLEAR_PLAN_BASIS);
    }

    private static Object batchValue(BeanWrapperImpl row, String key)
    {
        if ("isNuclear".equals(key)) return isNuclearSource((SfInternalWitnessPlan) row.getWrappedInstance());
        Object value = row.getPropertyValue(key);
        if (value instanceof java.util.Date date)
            return com.liangyu.common.utils.DateUtils.parseDateToStr("yyyy-MM-dd", date);
        if (value instanceof String text)
        {
            if (text.isBlank()) return null;
            return text.trim();
        }
        return value;
    }
}
