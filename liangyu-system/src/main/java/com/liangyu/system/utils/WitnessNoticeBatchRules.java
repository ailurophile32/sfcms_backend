package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSON;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.BeanWrapperImpl;

/** 批次只允许见证点及工序不同，来源身份和审计字段不参与公共业务快照比较。 */
public final class WitnessNoticeBatchRules
{
    private WitnessNoticeBatchRules() { }

    /** 使用真实保存值比较，出现差异时指出具体计划和业务字段。 */
    public static void requireSamePlans(List<SfInternalWitnessPlan> plans)
    {
        if (plans.isEmpty()) throw new ServiceException("请选择厂内见证计划");
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("sourceType", "来源类型");
        fields.put("jobNo", "项目工号");
        fields.put("projectName", "项目名称");
        fields.put("productType", "产品类型");
        fields.put("planBasis", "计划依据");
        fields.put("capacityMw", "容量");
        fields.put("witnessResult", "见证结果");
        fields.put("componentName", "部件名称");
        fields.put("plannedWitnessDate", "计划见证日期");
        fields.put("noticeDays", "提前通知天数");
        fields.put("noticeDate", "提前通知日期");
        fields.put("ownerUserId", "负责人");
        if (plans.get(0).getOwnerUserId() == null) fields.put("ownerName", "负责人");
        fields.put("workAreaValue", "工区");
        fields.put("isAb", "是否AB类");
        fields.put("isNuclear", "是否核电");
        fields.put("isOverPoint", "是否越点");
        fields.put("matchOffset", "匹配修正天数");
        fields.put("onlineFlowFlag", "网上见证流程");
        fields.put("responsibleAreaJson", "责任工区/处室");
        fields.put("reason", "原因");
        fields.put("serialNo", "序号");
        fields.put("ncrNo", "NCR单号");
        fields.put("linkedWorkOrderNo", "关联工作单");
        fields.put("attachmentJson", "附件");
        fields.put("remark", "备注");
        BeanWrapperImpl first = new BeanWrapperImpl(plans.get(0));
        for (SfInternalWitnessPlan plan : plans)
        {
            BeanWrapperImpl row = new BeanWrapperImpl(plan);
            for (var field : fields.entrySet())
            {
                if (!Objects.equals(normalize(first.getPropertyValue(field.getKey()), field.getKey()),
                        normalize(row.getPropertyValue(field.getKey()), field.getKey())))
                    throw new ServiceException("厂内计划【" + plan.getPlanId() + "】的“" + field.getValue()
                            + "”与同批其他计划不同，仅工序和见证点允许不同");
            }
        }
    }

    private static Object normalize(Object value, String key)
    {
        if (value instanceof java.util.Date date)
            return com.liangyu.common.utils.DateUtils.parseDateToStr("yyyy-MM-dd", date);
        if (value instanceof String text)
        {
            if (text.isBlank()) return null;
            if (key.endsWith("Json")) return JSON.parse(text);
            return text.trim();
        }
        return value;
    }
}
