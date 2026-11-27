package com.liangyu.system.service;

import com.liangyu.system.domain.SysMailTask;
import com.liangyu.system.domain.SysMailTemplate;
import com.liangyu.system.domain.dto.MailTaskBatchRequest;
import com.liangyu.system.domain.dto.MailTaskQuery;
import com.liangyu.system.domain.vo.MailBatchResult;
import com.liangyu.system.domain.vo.MailEntryResult;
import com.liangyu.system.domain.vo.MailRuntimeView;
import com.liangyu.system.domain.vo.MailStatusCount;
import com.liangyu.system.domain.vo.MailTaskDetail;
import com.liangyu.system.domain.vo.MailTemplatePreview;
import com.liangyu.system.domain.vo.MailTemplateSummary;
import com.liangyu.system.domain.vo.MailTemplateView;
import java.util.List;
import java.util.Map;

/**
 * 邮件管理（投递记录、模板、运行状态）和邮件链接入口。
 * 人工操作只改邮件表，不影响站内消息和待办；operator 写入 update_by，operatorName 写入处理原因供详情展示。
 */
public interface ISysMailService
{
    /** 页面下拉、标签和卡片字段等选项，全部由后端枚举提供。 */
    Map<String, Object> options();

    /** 补齐默认时间区间并清理空白条件；列表和状态数量必须用同一份条件。 */
    MailTaskQuery normalizeQuery(MailTaskQuery query);

    List<SysMailTask> selectMailTaskList(MailTaskQuery query);

    List<MailStatusCount> countMailTasksByStatus(MailTaskQuery query);

    MailTaskDetail selectMailTaskDetail(Long mailId);

    /** 重试“发送失败”；confirmUnknown 为 true 时也重试“结果未知”。其他状态跳过。 */
    MailBatchResult retryMailTasks(MailTaskBatchRequest request, String operator, String operatorName);

    /** 取消“待发送”“发送失败”“邮箱缺失”，其他状态跳过。 */
    MailBatchResult cancelMailTasks(MailTaskBatchRequest request, String operator, String operatorName);

    /** “结果未知”经人工核实后标记为已处理（已取消），不再重发。 */
    void resolveUnknownMailTask(Long mailId, String operator, String operatorName);

    /** “邮箱缺失”重新读取收件人当前邮箱，读到有效邮箱就重新排队；返回读到的邮箱。 */
    String refreshRecipientEmail(Long mailId, String operator, String operatorName);

    List<MailTemplateSummary> listTemplates();

    MailTemplateView getTemplate(Integer mailType);

    MailTemplateView saveTemplate(SysMailTemplate template, String operator);

    MailTemplateView resetTemplate(Integer mailType, Integer version, String operator);

    MailTemplatePreview previewTemplate(SysMailTemplate template);

    /** 预览邮件模板；dueSoonOnNotify 为 true 时，待办临期模板按“发出即临期流程待办”规则渲染。 */
    MailTemplatePreview previewTemplate(SysMailTemplate template, boolean dueSoonOnNotify);

    MailRuntimeView getRuntime(int dispatchIntervalSeconds);

    /** 只连接 SMTP 并认证，不发送邮件；结果同时记为“最近连接检测”。 */
    MailRuntimeView.ConnectionCheck checkConnection();

    /** 邮件链接落地：只允许收件人本人打开，返回与通知待办列表同口径的入口数据。 */
    MailEntryResult resolveEntry(String entryKey, Long userId);
}
