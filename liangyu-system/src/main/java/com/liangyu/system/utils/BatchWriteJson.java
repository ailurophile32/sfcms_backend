package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSON;

/** 批量 Mapper 的单参数编码：日期用数据库可解析的本地时间文本，字段白名单仍由 SQL 控制。 */
public final class BatchWriteJson
{
    private BatchWriteJson() { }

    /** 固定日期格式，避免 JSON 默认毫秒时间戳被 PostgreSQL 误当成日期或时间文本。 */
    public static String rows(Object rows)
    {
        return JSON.toJSONString(rows, "yyyy-MM-dd HH:mm:ss");
    }

    /** 服务就绪前建立四类写入对象的编码元数据及日期格式器，不读取或缓存业务数据。 */
    public static void initialize()
    {
        var notice = new com.liangyu.system.domain.SfWitnessNotice();
        notice.setWitnessDate(new java.util.Date(0));
        var instance = new com.liangyu.system.domain.SysWorkflowInstance();
        instance.setCreateTime(new java.util.Date(0));
        var task = new com.liangyu.system.domain.SysWorkflowTask();
        task.setOperateTime(new java.util.Date(0));
        var log = new com.liangyu.system.domain.SysWorkflowLog();
        log.setOperateTime(new java.util.Date(0));
        rows(java.util.List.of(notice)); rows(java.util.List.of(instance));
        rows(java.util.List.of(task)); rows(java.util.List.of(log));
        // 字段白名单合并和表单审计也依赖静态规则及 Bean 元数据，预热不产生任何审计记录。
        new org.springframework.beans.BeanWrapperImpl(notice).getPropertyDescriptors();
        WorkflowBusinessFormAudit.capture(notice);
    }
}
