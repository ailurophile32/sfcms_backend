package com.liangyu.web.controller.system;

import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.config.HrpQuartzConfig;
import com.liangyu.system.integration.hrp.HrpProperties;
import com.liangyu.system.integration.hrp.HrpSyncService;
import com.liangyu.system.integration.hrp.HrpSyncWriter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.quartz.JobDataMap;
import org.quartz.Scheduler;
import org.quartz.SchedulerException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** HRP管理入口仅限超级管理员；预检和补跑使用服务端配置，不接受客户端指定远端URL。 */
@RestController
@RequestMapping("/system/hrp")
@PreAuthorize("T(com.liangyu.common.utils.SecurityUtils).isAdmin()")
public class SysHrpController
{
    private final HrpProperties properties;
    private final HrpSyncService service;
    private final Scheduler scheduler;

    public SysHrpController(HrpProperties properties, HrpSyncService service, Scheduler scheduler)
    {
        this.properties = properties; this.service = service; this.scheduler = scheduler;
    }

    /** 返回无凭据的配置就绪状态，不访问远端或业务数据库。 */
    @GetMapping("/config-status")
    public AjaxResult configStatus()
    {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("enabled", properties.isEnabled());
        value.put("writeEnabled", properties.isWriteEnabled());
        value.put("cron", HrpQuartzConfig.CRON);
        value.put("timeZone", HrpProperties.ZONE.getId());
        try
        {
            var range = properties.queryRange();
            properties.validateOrganization();
            value.put("ready", true);
            value.put("startDate", range.start().toString());
            value.put("endDate", range.end().toString());
            value.put("message", properties.isWriteEnabled() ? "可同步，建议先预检" : "可预检，写入尚未启用");
        }
        catch (ServiceException e) { value.put("ready", false); value.put("message", e.getMessage()); }
        return AjaxResult.success(value);
    }

    /** 拉取完整HRP快照并模拟变更，不写本地数据。 */
    @PostMapping("/preview")
    @Log(title = "HRP同步预检", businessType = BusinessType.OTHER)
    public AjaxResult preview()
    {
        return AjaxResult.success(service.synchronize(true, actor()));
    }

    /** 手动补跑进入现有Quartz任务通道，避免全量同步超过网关请求超时；结果按执行标识查应用日志。 */
    @PostMapping("/sync")
    @Log(title = "HRP人员组织同步", businessType = BusinessType.IMPORT)
    public AjaxResult sync()
    {
        properties.queryRange();
        properties.validateOrganization();
        if (!properties.isWriteEnabled()) throw new ServiceException("HRP写入尚未启用，请先完成预检");
        try
        {
            if (!scheduler.isStarted() || scheduler.isInStandbyMode() || scheduler.isShutdown())
                throw new ServiceException("Quartz尚未运行，无法提交HRP补跑");
            String executionId = UUID.randomUUID().toString();
            JobDataMap data = new JobDataMap();
            data.put("hrpExecutionId", executionId);
            data.put("hrpActorId", SecurityUtils.getUserId());
            data.put("hrpActorAccount", SecurityUtils.getUsername());
            scheduler.triggerJob(HrpQuartzConfig.JOB_KEY, data);
            return AjaxResult.success(Map.of("executionId", executionId, "message", "已提交HRP补跑，执行结果请按标识查询应用日志"));
        }
        catch (SchedulerException e) { throw new ServiceException("HRP补跑提交失败，请检查Quartz状态"); }
    }

    private static HrpSyncWriter.Actor actor()
    {
        return new HrpSyncWriter.Actor(SecurityUtils.getUsername(), SecurityUtils.getUserId());
    }
}
