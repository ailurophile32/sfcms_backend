package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SfQualityMonitorRelease;
import java.util.ArrayList;
import java.util.List;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** 只在当前HTTP请求中收集已成功保存但无人可接替的放行单，不跨请求缓存业务结果。 */
public final class WorkflowOwnerWarnings
{
    private static final String KEY = WorkflowOwnerWarnings.class.getName();

    private WorkflowOwnerWarnings() { }

    /** 同一批导入后续行可能恢复负责人，删除此前已解除的阻断提示。 */
    public static void remove(Long releaseId)
    {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) return;
        List<JSONObject> warnings = read();
        warnings.removeIf(item -> releaseId.equals(item.getLong("businessId")));
        attributes.getRequest().setAttribute(KEY, warnings);
    }

    /** 同一单据在一次请求内只展示一次提示；事务失败响应不会输出提示。 */
    public static void add(SfQualityMonitorRelease release, String reason)
    {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) return;
        List<JSONObject> warnings = read();
        if (warnings.stream().anyMatch(item -> release.getReleaseId().equals(item.getLong("businessId")))) return;
        JSONObject item = new JSONObject();
        item.put("businessId", release.getReleaseId());
        item.put("businessNo", release.getReleaseNo());
        item.put("message", reason);
        warnings.add(item);
        attributes.getRequest().setAttribute(KEY, warnings);
    }

    /** 当前请求的结构化提示，非HTTP调用返回空列表。 */
    @SuppressWarnings("unchecked")
    public static List<JSONObject> read()
    {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) return new ArrayList<>();
        Object value = attributes.getRequest().getAttribute(KEY);
        return value instanceof List<?> ? (List<JSONObject>) value : new ArrayList<>();
    }
}
