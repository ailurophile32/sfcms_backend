package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.SysWorkflowLog;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.WorkflowLogEventType;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/** 仅在已完成整批锁定与校验的服务调用内开放单单流程原语，禁止公共接口拆批写入。 */
public final class WitnessNoticeBatchContext
{
    private static final ThreadLocal<Boolean> ACTIVE = new ThreadLocal<>();
    private static final ThreadLocal<Operation> OPERATION = new ThreadLocal<>();
    private static final EnumSet<WorkflowLogEventType> AUDITED_EVENTS = EnumSet.of(
            WorkflowLogEventType.START, WorkflowLogEventType.SAVE, WorkflowLogEventType.SUBMIT,
            WorkflowLogEventType.APPROVE, WorkflowLogEventType.REJECT, WorkflowLogEventType.WITHDRAW,
            WorkflowLogEventType.TRANSFER, WorkflowLogEventType.ROLLBACK, WorkflowLogEventType.TERMINATE,
            WorkflowLogEventType.COMMUNICATE);

    /** 操作发生时的稳定单据身份及编号，不能在查历史时按当前批次补算。 */
    public record Notice(Long noticeId, String noticeNo) { }

    /** 一次原子操作的不可变审计快照；同批不同次办理使用不同 operationId。 */
    public record Operation(String operationId, String batchId, List<Notice> notices) { }

    private WitnessNoticeBatchContext() { }

    /** 当前线程是否正在执行受保护的整批事务。 */
    public static boolean active() { return Boolean.TRUE.equals(ACTIVE.get()); }

    /** 保留嵌套调用状态并在成功、失败时均清理，不能泄漏至线程池的下一次请求。 */
    public static <T> T run(Supplier<T> work)
    {
        boolean previous = active();
        ACTIVE.set(true);
        try { return work.get(); }
        finally
        {
            if (previous) ACTIVE.set(true);
            else ACTIVE.remove();
        }
    }

    /** 所有单号齐备后再进入审计上下文；嵌套操作与异常均恢复原快照。 */
    public static <T> T run(String batchId, List<SfWitnessNotice> notices, Supplier<T> work)
    {
        List<Notice> members = notices.stream().map(notice -> new Notice(notice.getNoticeId(), notice.getNoticeNo())).toList();
        if (batchId == null || members.size() < 2 || members.stream().anyMatch(member ->
                member.noticeId() == null || member.noticeNo() == null || member.noticeNo().isBlank())
                || members.stream().map(Notice::noticeId).distinct().count() != members.size())
            throw new IllegalArgumentException("批处理日志必须包含完整通知单身份和编号");
        Operation previous = OPERATION.get();
        OPERATION.set(new Operation(UUID.randomUUID().toString(), batchId, members));
        try { return run(work); }
        finally
        {
            if (previous == null) OPERATION.remove();
            else OPERATION.set(previous);
        }
    }

    /** 仅给本次操作内成员的人工日志追加信息，保留原有 changes、转办目标等扩展。 */
    public static String logDetail(SysWorkflowLog log)
    {
        Operation operation = OPERATION.get();
        if (operation == null || !Objects.equals(log.getFormKey(), BusinessFormKey.WITNESS_NOTICE.code())
                || !Integer.valueOf(0).equals(log.getOperatorType())
                || AUDITED_EVENTS.stream().noneMatch(event -> Objects.equals(event.getCode(), log.getEventType()))
                || operation.notices().stream().noneMatch(member -> Objects.equals(member.noticeId(), log.getBusinessId())))
            return log.getDetailJson();
        JSONObject detail = log.getDetailJson() == null || log.getDetailJson().isBlank()
                ? new JSONObject() : JSON.parseObject(log.getDetailJson());
        detail.put("batchOperation", operation);
        return detail.toJSONString();
    }
}
