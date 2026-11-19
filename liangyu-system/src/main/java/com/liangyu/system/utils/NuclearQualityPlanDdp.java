package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import java.util.List;

/** DDP说明页与原正文共用JSON保存；必填策略由服务端创建版本时确定。 */
public final class NuclearQualityPlanDdp
{
    private NuclearQualityPlanDdp() { }
    public static final String CONTENT = "ddpExplanation";
    public static final String REQUIRED = "ddpExplanationRequired";
    private static final List<String> TEXT_KEYS = List.of("basis", "purpose", "scope", "management",
            "implementation", "witness", "revision", "supplement");
    private static final List<String> LIST_KEYS = List.of("inspectionPoints", "executionNotes", "references", "processCards");
    private static final List<String> LIST_LABELS = List.of("检查点说明", "执行说明", "所需规范和记录表", "工艺卡");

    public static boolean factory(SfNuclearQualityPlan plan)
    {
        return !Integer.valueOf(1).equals(plan.getPlanScope());
    }

    /** 新建、复制与升版只在厂内启用；暂存仍允许说明页不完整。 */
    public static void initialize(SfNuclearQualityPlan plan)
    {
        if (!factory(plan)) return;
        JSONObject form = read(plan);
        form.put(REQUIRED, true);
        plan.setFormJson(form.toJSONString());
    }

    /** 客户端不能关闭必填标记；部分正文或旧导入未携带说明页时保留原内容。 */
    public static void preserve(SfNuclearQualityPlan incoming, SfNuclearQualityPlan current, boolean editable)
    {
        if (!factory(current)) return;
        JSONObject previous = read(current);
        JSONObject next = read(incoming);
        next.remove(REQUIRED);
        if (previous.containsKey(REQUIRED)) next.put(REQUIRED, previous.get(REQUIRED));
        if (!editable || !next.containsKey(CONTENT))
        {
            next.remove(CONTENT);
            if (previous.containsKey(CONTENT)) next.put(CONTENT, previous.get(CONTENT));
        }
        incoming.setFormJson(next.toJSONString());
    }

    /** 非对象、非文本、非列表明确拒绝，不能在读取时吞掉错误或隐式转换。 */
    public static void validateStructure(JSONObject form)
    {
        Object value = form.get(CONTENT);
        if (value == null)
        {
            if (form.containsKey(CONTENT)) throw invalid();
            return;
        }
        if (!(value instanceof JSONObject explanation)) throw invalid();
        for (String key : TEXT_KEYS)
            if (explanation.containsKey(key) && !(explanation.get(key) instanceof String)) throw invalid();
        for (String key : LIST_KEYS)
        {
            if (!explanation.containsKey(key)) continue;
            if (!(explanation.get(key) instanceof JSONArray rows)) throw invalid();
            for (Object item : rows)
            {
                if (!(item instanceof JSONObject row)) throw invalid();
                for (String field : List.of("name", "description"))
                    if (row.containsKey(field) && !(row.get(field) instanceof String)) throw invalid();
            }
        }
    }

    public static void validateSubmission(SfNuclearQualityPlan plan)
    {
        if (!factory(plan) || plan.getHistorical()) return;
        JSONObject form = read(plan);
        if (!Boolean.TRUE.equals(form.get(REQUIRED))) return;
        JSONObject explanation = form.getJSONObject(CONTENT);
        if (explanation == null) explanation = new JSONObject();
        if (Integer.valueOf(1).equals(plan.getTemplateType()))
        {
            if (blank(explanation.getString("basis"))) throw new ServiceException("请填写说明页的编制依据");
            if (blank(explanation.getString("purpose"))) throw new ServiceException("请填写说明页的编制目的");
            return;
        }
        for (int i = 0; i < LIST_KEYS.size(); i++)
        {
            String key = LIST_KEYS.get(i);
            String label = LIST_LABELS.get(i);
            JSONArray rows = explanation.getJSONArray(key);
            boolean present = false;
            if (rows != null) for (int index = 0; index < rows.size(); index++)
            {
                JSONObject row = rows.getJSONObject(index);
                if (blank(row.getString("name")) && blank(row.getString("description"))) continue;
                present = true;
                if (blank(row.getString("description")) || ("inspectionPoints".equals(key) && blank(row.getString("name"))))
                    throw new ServiceException("请补全" + label + "第" + (index + 1) + "条" + ("inspectionPoints".equals(key) ? "名称及说明" : "内容"));
            }
            if (!present) throw new ServiceException("请至少填写一条" + label);
        }
    }

    private static JSONObject read(SfNuclearQualityPlan plan)
    {
        try
        {
            JSONObject form = blank(plan.getFormJson()) ? new JSONObject() : JSON.parseObject(plan.getFormJson());
            if (form == null) throw invalid();
            validateStructure(form);
            return form;
        }
        catch (ServiceException exception) { throw exception; }
        catch (RuntimeException exception) { throw invalid(); }
    }
    private static boolean blank(String value) { return value == null || value.isBlank(); }
    private static ServiceException invalid() { return new ServiceException("质量计划说明页格式不正确"); }
}
