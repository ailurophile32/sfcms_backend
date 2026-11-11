package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import java.util.Objects;

/** 分析邀请的业务批次；人员仍平铺保存，批次不等同于流程节点轮次。 */
public final class RcaAnalysisBatches
{
    private RcaAnalysisBatches() { }

    /** 旧单据只还原为批次 0，不猜测此前已被覆盖的邀请历史。 */
    public static void normalize(JSONObject analysis)
    {
        if (analysis.getJSONArray("participants") == null) analysis.put("participants", new JSONArray());
        if (analysis.getJSONArray("invitationBatches") == null)
        {
            JSONArray batches = new JSONArray();
            if (!analysis.getJSONArray("participants").isEmpty())
            {
                batches.add(new JSONObject().fluentPut("batchId", 0L)
                        .fluentPut("status", Boolean.TRUE.equals(analysis.getBoolean("analysisInvited")) ? 1 : 0));
                for (Object value : analysis.getJSONArray("participants"))
                    ((JSONObject) value).put("invitationBatchId", 0L);
            }
            analysis.put("invitationBatches", batches);
        }
        analysis.put("analysisInvited", active(analysis) != null);
    }

    /** 返回唯一进行中批次，完成批次不再授权协填。 */
    public static JSONObject active(JSONObject analysis)
    {
        return batchWithStatus(analysis, 1);
    }

    /** 返回未发出的当前批次，撤回后仍沿用其 ID。 */
    public static JSONObject draft(JSONObject analysis)
    {
        return batchWithStatus(analysis, 0);
    }

    private static JSONObject batchWithStatus(JSONObject analysis, int status)
    {
        JSONArray batches = analysis.getJSONArray("invitationBatches");
        if (batches != null) for (int i = 0; i < batches.size(); i++)
            if (batches.getJSONObject(i).getIntValue("status") == status) return batches.getJSONObject(i);
        return null;
    }

    /** 读取服务端维护的稳定批次 ID。 */
    public static long id(JSONObject batch)
    {
        return batch.getLongValue("batchId");
    }

    /** 历史兼容行的批次 ID 缺省为 0。 */
    public static long rowBatch(JSONObject row)
    {
        return row.getLongValue("invitationBatchId");
    }

    /** 按批次提取行引用，保持原始新增顺序。 */
    public static JSONArray rows(JSONObject analysis, long batchId)
    {
        JSONArray result = new JSONArray();
        for (Object value : analysis.getJSONArray("participants"))
        {
            JSONObject row = (JSONObject) value;
            if (row.containsKey("invitationBatchId") && rowBatch(row) == batchId) result.add(row);
        }
        return result;
    }

    /** 历史行不能被请求携带的批次状态或行权限重新解锁。 */
    public static boolean completed(JSONObject analysis, JSONObject row)
    {
        if (!row.containsKey("invitationBatchId")) return false;
        for (Object value : analysis.getJSONArray("invitationBatches"))
        {
            JSONObject batch = (JSONObject) value;
            if (Objects.equals(batch.getLong("batchId"), row.getLong("invitationBatchId")))
                return batch.getIntValue("status") == 2;
        }
        return false;
    }

    /** 新增人员复用未邀批次；没有未邀批次时分配递增 ID。 */
    public static JSONObject ensureDraft(JSONObject analysis)
    {
        JSONObject draft = draft(analysis);
        if (draft != null) return draft;
        long next = 1;
        for (Object value : analysis.getJSONArray("invitationBatches"))
            next = Math.max(next, Math.addExact(id((JSONObject) value), 1L));
        draft = new JSONObject().fluentPut("batchId", next).fluentPut("status", 0);
        analysis.getJSONArray("invitationBatches").add(draft);
        return draft;
    }
}
