package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONException;
import com.alibaba.fastjson2.JSONObject;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/** 统计查询的实际执行日期入口；只读取执行正文，不接受预填计划日期作为后备来源。 */
public final class SfWitnessExecutionDate
{
    private SfWitnessExecutionDate() { }

    /**
     * 从通知 executionJson 中读取明确保存的 executionDate（yyyy-MM-dd）。
     * 缺失和损坏的历史数据分别返回原因，调用方必须呈现缺口，不能将其当作零数据。
     */
    public static Value read(String executionJson)
    {
        if (executionJson == null || executionJson.isBlank())
        {
            return new Value(null, "执行日期未登记");
        }
        try
        {
            JSONObject execution = JSON.parseObject(executionJson);
            Object raw = execution == null ? null : execution.get("executionDate");
            if (raw == null || raw instanceof String text && text.isBlank())
            {
                return new Value(null, "执行日期未登记");
            }
            if (!(raw instanceof String text) || !text.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))
            {
                return new Value(null, "执行日期格式无效");
            }
            // 严格验证日历日期，禁止把二月三十日滚动到三月而改变统计归属。
            return new Value(LocalDate.parse(text), null);
        }
        catch (DateTimeParseException exception)
        {
            return new Value(null, "执行日期格式无效");
        }
        catch (JSONException exception)
        {
            return new Value(null, "执行记录格式无效");
        }
    }

    /** date 与缺口原因互斥；不包含通知上的计划日期或客户出席计划日期。 */
    public record Value(LocalDate date, String issue)
    {
    }
}
