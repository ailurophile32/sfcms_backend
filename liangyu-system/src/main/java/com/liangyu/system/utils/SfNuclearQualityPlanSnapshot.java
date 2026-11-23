package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import java.util.Comparator;
import java.util.List;

/** 只提取质量计划正文和附件，排除流程签字与上传控件临时状态，避免无变化保存产生记录。 */
public final class SfNuclearQualityPlanSnapshot
{
    private SfNuclearQualityPlanSnapshot() { }

    /** 服务端自动写入的封面签字不参与业务内容比较，也不允许客户端覆盖。 */
    public static final List<String> COVER_SIGNATURES = List.of(
            "draftedBy", "draftedById", "checkedBy", "checkedById",
            "reviewedBy", "reviewedById", "approvedBy", "approvedById",
            "draftedDate", "checkedDate", "reviewedDate", "approvedDate", "coverDate", "workflowSignatures");

    /** 返回可按结构比较的完整业务快照；非法 JSON 阻止保存而非静默丢失历史。 */
    public static JSONObject capture(SfNuclearQualityPlan plan)
    {
        try
        {
            JSONObject form = plan.getFormJson() == null ? new JSONObject() : JSON.parseObject(plan.getFormJson());
            if (form == null) form = new JSONObject();
            JSONObject data = form.getJSONObject("data");
            data = data == null ? new JSONObject() : new JSONObject(data);
            if (!Integer.valueOf(1).equals(plan.getPlanScope())) COVER_SIGNATURES.forEach(data::remove);
            if (Integer.valueOf(1).equals(plan.getTemplateType()) && (data.getString("qaGrade") == null || data.getString("qaGrade").isBlank()))
            {
                data.put("qaGrade", data.get("qapGradeTable"));
            }
            JSONObject result = new JSONObject();
            result.put("data", clean(data));
            if (NuclearQualityPlanDdp.factory(plan)) result.put(NuclearQualityPlanDdp.CONTENT, clean(form.get(NuclearQualityPlanDdp.CONTENT)));
            JSONObject flowImage = form.getJSONObject(NuclearQualityPlanFlowImage.FIELD);
            if (flowImage != null)
            {
                JSONObject file = new JSONObject();
                for (String key : List.of("name", "originalFilename", "fileName", "size"))
                    if (flowImage.containsKey(key)) file.put(key, flowImage.get(key));
                result.put(NuclearQualityPlanFlowImage.FIELD, clean(file));
            }
            for (String key : List.of("modRows", "processRows", "revisionRows", "qualityRows"))
            {
                JSONArray rows = form.getJSONArray(key) == null ? new JSONArray() : form.getJSONArray(key);
                if ("processRows".equals(key)) normalizeNotificationPoints(rows);
                result.put(key, clean(rows));
            }
            JSONArray attachments = plan.getAttachmentJson() == null || plan.getAttachmentJson().isBlank()
                    ? new JSONArray() : JSON.parseArray(plan.getAttachmentJson());
            JSONArray files = new JSONArray();
            if (attachments != null)
            {
                for (int i = 0; i < attachments.size(); i++)
                {
                    JSONObject source = attachments.getJSONObject(i);
                    JSONObject file = new JSONObject();
                    for (String key : List.of("name", "originalFilename", "fileName", "previewFileName", "size", "kind"))
                    {
                        if (source.get(key) != null) file.put(key, source.get(key));
                    }
                    // 历史附件可能只有 URL；有稳定文件路径时不比较临时生成的 URL。
                    if (!source.containsKey("fileName")) file.put("url", source.get("url"));
                    files.add(clean(file));
                }
            }
            files.sort(Comparator.comparing(item -> {
                JSONObject file = (JSONObject) item;
                return String.valueOf(file.getOrDefault("fileName", file.get("url")))
                        + String.valueOf(file.get("name"));
            }));
            result.put("attachments", files);
            return result;
        }
        catch (RuntimeException exception)
        {
            throw new ServiceException("质量计划正文或附件格式不正确，请刷新后重试");
        }
    }

    /** 与表单读取时的历史通知点兼容规则一致，避免打开后原样保存生成伪修改。 */
    private static void normalizeNotificationPoints(JSONArray rows)
    {
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            row.put("notificationPoint1", firstValue(row, "notificationPoint1", "notificationI", "notification"));
            row.put("notificationPoint2", firstValue(row, "notificationPoint2", "notificationII"));
            row.remove("notification");
            row.remove("notificationI");
            row.remove("notificationII");
        }
    }

    private static String firstValue(JSONObject row, String... keys)
    {
        for (String key : keys)
        {
            String value = row.getString(key);
            if (value != null && !value.isEmpty()) return value.trim();
        }
        return "";
    }

    /** 空字段和空占位行与缺省值等价，正文行顺序保留，附件顺序另行按文件标识归一。 */
    private static Object clean(Object value)
    {
        if (value instanceof JSONObject source)
        {
            JSONObject result = new JSONObject();
            source.forEach((key, item) -> {
                Object normalized = clean(item);
                if (normalized != null) result.put(key, normalized);
            });
            return result;
        }
        if (value instanceof JSONArray source)
        {
            JSONArray result = new JSONArray();
            for (Object item : source)
            {
                Object normalized = clean(item);
                if (normalized != null && !(normalized instanceof JSONObject object && object.isEmpty()))
                {
                    result.add(normalized);
                }
            }
            return result;
        }
        return value instanceof String text && text.isBlank() ? null : value;
    }
}
