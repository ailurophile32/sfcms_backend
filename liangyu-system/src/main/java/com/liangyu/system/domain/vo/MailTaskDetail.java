package com.liangyu.system.domain.vo;

import com.liangyu.system.domain.SysMailAttempt;
import com.liangyu.system.domain.SysMailTask;
import java.util.List;

/** 投递详情：任务（含正文快照）和全部发送尝试，处理过程由前端按时间合并展示。 */
public record MailTaskDetail(SysMailTask task, List<SysMailAttempt> attempts)
{
}
