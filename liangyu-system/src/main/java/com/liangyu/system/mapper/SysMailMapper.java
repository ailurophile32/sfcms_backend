package com.liangyu.system.mapper;

import com.liangyu.system.domain.SysMailAttempt;
import com.liangyu.system.domain.SysMailScanCursor;
import com.liangyu.system.domain.SysMailTask;
import com.liangyu.system.domain.SysMailTemplate;
import com.liangyu.system.domain.dto.MailCancelQuery;
import com.liangyu.system.domain.dto.MailEntryQuery;
import com.liangyu.system.domain.dto.MailScanQuery;
import com.liangyu.system.domain.dto.MailTaskQuery;
import com.liangyu.system.domain.vo.MailEntryNotice;
import com.liangyu.system.domain.vo.MailRecipient;
import com.liangyu.system.domain.vo.MailSourceCandidate;
import com.liangyu.system.domain.vo.MailStatusCount;
import java.util.Date;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 邮件任务、发送尝试、模板和扫描游标的数据访问。只读写邮件表，不修改任何站内消息表。 */
public interface SysMailMapper
{
    List<SysMailTemplate> selectMailTemplates();

    SysMailTemplate selectMailTemplateByType(@Param("mailType") Integer mailType);

    /** 按版本号乐观锁保存模板；返回 0 表示模板已被他人修改。 */
    int updateMailTemplate(SysMailTemplate template);

    /** 把模板恢复为 default_* 默认值，同样按版本号乐观锁；返回 0 表示模板已被他人修改。 */
    int resetMailTemplate(@Param("mailType") Integer mailType, @Param("version") Integer version,
            @Param("updateBy") String updateBy);

    List<SysMailScanCursor> selectScanCursors();

    /** 首次启用时写入初始水位；已存在的游标保持不变，重复调用无副作用。 */
    int insertScanCursorIfAbsent(@Param("scanType") Integer scanType, @Param("watermarkTime") Date watermarkTime);

    /** 只向后推进水位，防止并发或时钟回拨把水位拉回去导致重复扫描范围变大。 */
    int advanceScanCursor(@Param("scanType") Integer scanType, @Param("watermarkTime") Date watermarkTime);

    /**
     * 批量登记邮件任务；与已有批次重复的行由唯一键忽略。
     * 返回值受 JDBC useAffectedRows 设置影响（默认把重复行也计入），不能当作新增行数使用。
     */
    int insertMailTasks(@Param("tasks") List<SysMailTask> tasks);

    /** 扫描 0/1/2：已生效的流程待办、流程通知，以及进入临期、逾期的待办；每页按（生效时间, task_id）升序。 */
    List<MailSourceCandidate> selectWorkflowTaskMailCandidates(MailScanQuery query);

    /** 扫描 3：已生效的业务提醒；每页按（active_time, notification_id）升序。 */
    List<MailSourceCandidate> selectBusinessNotificationMailCandidates(MailScanQuery query);

    /** 扫描 4：沟通留言接收人；每页按（notify_time, recipient_id）升序。 */
    List<MailSourceCandidate> selectWorkflowMessageMailCandidates(MailScanQuery query);

    SysMailTask selectMailTaskById(@Param("mailId") Long mailId);

    /** 把来源已失效的未发邮件改为已取消，返回取消的封数。 */
    int cancelInvalidMailTasks(MailCancelQuery query);

    /** 生成早于 createdBefore 且仍在等待自动发送的任务改为发送失败，不再自动发送。 */
    int expireMailTasks(@Param("statuses") List<Integer> statuses, @Param("createdBefore") Date createdBefore,
            @Param("failedStatus") Integer failedStatus, @Param("reason") String reason);

    /** 领取到期待发的邮件并打上本批令牌，返回领取封数。 */
    int claimMailTasks(@Param("statuses") List<Integer> statuses, @Param("sendingStatus") Integer sendingStatus,
            @Param("lockToken") String lockToken, @Param("leaseUntil") Date leaseUntil, @Param("now") Date now,
            @Param("limit") int limit);

    List<SysMailTask> selectClaimedMailTasks(@Param("lockToken") String lockToken,
            @Param("sendingStatus") Integer sendingStatus);

    List<SysMailTask> selectExpiredSendingTasks(@Param("sendingStatus") Integer sendingStatus, @Param("now") Date now,
            @Param("limit") int limit);

    /** 写入发送结果；任务需仍处于发送中且令牌一致，返回 0 表示已被接管或人工处理。 */
    int finishMailTask(@Param("mailId") Long mailId, @Param("lockToken") String lockToken,
            @Param("sendingStatus") Integer sendingStatus, @Param("mailStatus") Integer mailStatus,
            @Param("attemptCount") Integer attemptCount, @Param("nextAttemptTime") Date nextAttemptTime,
            @Param("recipientEmail") String recipientEmail, @Param("statusReason") String statusReason,
            @Param("smtpMessageId") String smtpMessageId, @Param("acceptedTime") Date acceptedTime);

    /** 把本批中尚未尝试的邮件放回待发送，不计尝试次数。 */
    int releaseMailTasks(@Param("mailIds") List<Long> mailIds, @Param("lockToken") String lockToken, @Param("sendingStatus") Integer sendingStatus,
            @Param("pendingStatus") Integer pendingStatus);

    MailRecipient selectMailRecipient(@Param("userId") Long userId);

    int insertMailAttempt(SysMailAttempt attempt);

    List<SysMailAttempt> selectMailAttempts(@Param("mailId") Long mailId);

    /** 投递记录分页查询，不含正文快照。 */
    List<SysMailTask> selectMailTaskList(MailTaskQuery query);

    /** 与列表相同条件（忽略状态）下各状态的数量。 */
    List<MailStatusCount> countMailTasksByStatus(MailTaskQuery query);

    SysMailTask selectMailTaskByEntryKey(@Param("entryKey") String entryKey);

    /** 把指定状态的邮件重新排队；recipientEmail 非空时同时更新邮箱。返回实际处理的封数，状态不符的跳过。 */
    int requeueMailTasks(@Param("mailIds") List<Long> mailIds, @Param("statuses") List<Integer> statuses,
            @Param("pendingStatus") Integer pendingStatus, @Param("now") Date now,
            @Param("recipientEmail") String recipientEmail, @Param("reason") String reason,
            @Param("operator") String operator);

    /** 人工取消指定状态的邮件，返回实际处理的封数，状态不符的跳过。 */
    int cancelMailTasksManually(@Param("mailIds") List<Long> mailIds, @Param("statuses") List<Integer> statuses,
            @Param("cancelledStatus") Integer cancelledStatus, @Param("reason") String reason,
            @Param("operator") String operator);

    List<MailStatusCount> countOpenMailTasks(@Param("statuses") List<Integer> statuses);

    long countAcceptedSince(@Param("acceptedStatus") Integer acceptedStatus, @Param("acceptedAfter") Date acceptedAfter,
            @Param("createdAfter") Date createdAfter);

    Date selectOldestPendingTime(@Param("pendingStatus") Integer pendingStatus);

    List<MailStatusCount> selectMailAnomalies(@Param("statuses") List<Integer> statuses,
            @Param("createdAfter") Date createdAfter);

    List<String> selectRecentNoEmailRecipients(@Param("noEmailStatus") Integer noEmailStatus,
            @Param("createdAfter") Date createdAfter, @Param("limit") int limit);

    MailEntryNotice selectMailEntryWorkflowTask(MailEntryQuery query);

    MailEntryNotice selectMailEntryBusinessNotification(MailEntryQuery query);

    MailEntryNotice selectMailEntryWorkflowMessage(MailEntryQuery query);
}
