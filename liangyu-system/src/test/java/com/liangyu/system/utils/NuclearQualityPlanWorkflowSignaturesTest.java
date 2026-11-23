package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;
import com.alibaba.fastjson2.JSON;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowLog;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.enums.WorkflowLogEventType;
import com.liangyu.system.enums.WorkflowLogResultType;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

public class NuclearQualityPlanWorkflowSignaturesTest
{
    @Test
    void reversalInvalidatesOldDownstreamSignaturesAndIncludesAllNewCountersigners()
    {
        SysWorkflowInstance instance = instance();
        SysWorkflowLog old = log(1, NuclearQualityPlanWorkflowSignatures.REVIEW, 2, 1);
        SysWorkflowLog reverse = log(2, NuclearQualityPlanWorkflowSignatures.APPROVAL, 3, 2);
        reverse.setEventType(WorkflowLogEventType.ROLLBACK.getCode());
        reverse.setToNodeCode(NuclearQualityPlanWorkflowSignatures.REVIEW);
        SysWorkflowLog current = log(3, NuclearQualityPlanWorkflowSignatures.REVIEW, 2, 3);
        SysWorkflowLog qc1 = log(4, NuclearQualityPlanWorkflowSignatures.COUNTERSIGN, 4, 4);
        SysWorkflowLog qc2 = log(5, NuclearQualityPlanWorkflowSignatures.COUNTERSIGN, 4, 4);
        var facts = NuclearQualityPlanWorkflowSignatures.resolve(instance, List.of(), List.of(qc2, old, reverse, current, qc1));
        assertEquals(3L, facts.get(NuclearQualityPlanWorkflowSignatures.REVIEW).get(0).userId());
        assertEquals(List.of(4L, 5L), facts.get(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN).stream().map(f -> f.userId()).toList());
        assertFalse(facts.containsKey(NuclearQualityPlanWorkflowSignatures.APPROVAL));
    }

    @Test
    void rejectsCancelledTasksMigrationCcAndDeletedLogs()
    {
        SysWorkflowLog cancelled = log(1, NuclearQualityPlanWorkflowSignatures.PREPARATION, 1, 1);
        cancelled.setTaskId(9L);
        SysWorkflowTask task = new SysWorkflowTask(); task.setTaskId(9L); task.setRecordType(0); task.setTaskStatus(3);
        SysWorkflowLog cc = log(2, NuclearQualityPlanWorkflowSignatures.PREPARATION, 1, 1); cc.setRecordType(2);
        SysWorkflowLog migration = log(3, NuclearQualityPlanWorkflowSignatures.PREPARATION, 1, 1); migration.setRecordType(1);
        SysWorkflowLog deleted = log(4, NuclearQualityPlanWorkflowSignatures.PREPARATION, 1, 1); deleted.setDelFlag("4");
        assertTrue(NuclearQualityPlanWorkflowSignatures.resolve(instance(), List.of(task), List.of(cancelled, cc, migration, deleted)).isEmpty());
    }

    @Test
    void bodyFieldsUseSameFourNodesAndApprovalDateInShanghai()
    {
        var logs = List.of(log(1, "IMPORT_DISTRIBUTION", 0, 1),
                log(2, NuclearQualityPlanWorkflowSignatures.PREPARATION, 1, 2),
                log(3, NuclearQualityPlanWorkflowSignatures.REVIEW, 2, 3),
                log(4, NuclearQualityPlanWorkflowSignatures.APPROVAL, 3, 4),
                log(5, NuclearQualityPlanWorkflowSignatures.COUNTERSIGN, 4, 5));
        var facts = NuclearQualityPlanWorkflowSignatures.resolve(instance(), List.of(), logs);
        var data = JSON.parseObject(NuclearQualityPlanWorkflowSignatures.displayForm("{\"data\":{\"draftedBy\":\"错误原值\"}}", facts)).getJSONObject("data");
        assertEquals("人员2", data.getString("draftedBy")); assertEquals("人员3", data.getString("checkedBy"));
        assertEquals("人员5", data.getString("reviewedBy")); assertEquals("人员4", data.getString("approvedBy"));
        assertEquals("2026-11-12", data.getString("coverDate"));
    }

    public static SysWorkflowInstance instance()
    {
        SysWorkflowInstance value = new SysWorkflowInstance();
        value.setConfigSnapshot("{\"nodes\":[{\"nodeCode\":\"IMPORT_DISTRIBUTION\"},{\"nodeCode\":\"PROCESS_PREPARATION\"},{\"nodeCode\":\"PROCESS_INTERNAL_REVIEW\"},{\"nodeCode\":\"PROCESS_INTERNAL_APPROVAL\"},{\"nodeCode\":\"QUALITY_COUNTERSIGN\"}]}");
        return value;
    }

    @Test void persistsEachCountersignerAndDateAndClearsReversedFactsForBothTemplates()
    {
        var facts = NuclearQualityPlanWorkflowSignatures.resolve(instance(), List.of(), List.of(
                log(2, NuclearQualityPlanWorkflowSignatures.PREPARATION, 1, 1),
                log(4, NuclearQualityPlanWorkflowSignatures.APPROVAL, 3, 1),
                log(5, NuclearQualityPlanWorkflowSignatures.COUNTERSIGN, 4, 1),
                log(6, NuclearQualityPlanWorkflowSignatures.COUNTERSIGN, 4, 1)));
        var data = JSON.parseObject(NuclearQualityPlanWorkflowSignatures.persistForm("{}", facts, id -> {
            var user = new com.liangyu.common.core.domain.entity.SysUser(); user.setDeptId(9L);
            var dept = new com.liangyu.common.core.domain.entity.SysDept(); dept.setDeptName("质控部"); user.setDept(dept); return user;
        })).getJSONObject("data");
        var rows = data.getJSONObject("workflowSignatures").getJSONArray(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN);
        assertEquals(2, rows.size()); assertEquals(5L, rows.getJSONObject(0).getLong("userId"));
        assertEquals("质控部", rows.getJSONObject(1).getString("deptName"));
        assertEquals("2026-11-12", rows.getJSONObject(1).getString("handledDate"));
        assertEquals("人员5、人员6", data.getString("reviewedBy"));
        var cleared = JSON.parseObject(NuclearQualityPlanWorkflowSignatures.persistForm(
                "{\"data\":" + data + "}", java.util.Map.of(), id -> null)).getJSONObject("data");
        assertTrue(cleared.getJSONObject("workflowSignatures").getJSONArray(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN).isEmpty());
        assertEquals("", cleared.getString("coverDate")); assertEquals("", cleared.getString("reviewedBy"));
    }

    @Test void supplierCnncReviewIsNodeThreeAndDoesNotBorrowOtherDates()
    {
        var records = NuclearQualityPlanWorkflowSignatures.supplierRecords(
                JSON.parseObject("{\"reviewedBy\":\"外部审核\",\"reviewedDate\":\"2026-11-20\",\"draftedBy\":\"外部编制\"}"), true);
        assertEquals("外部审核", records.getJSONArray(NuclearQualityPlanWorkflowSignatures.REVIEW).getJSONObject(0).getString("userName"));
        assertTrue(records.getJSONArray(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN).isEmpty());
        assertEquals("", records.getJSONArray(NuclearQualityPlanWorkflowSignatures.PREPARATION).getJSONObject(0).getString("handledDate"));
    }

    public static SysWorkflowLog log(long id, String node, int index, int round)
    {
        SysWorkflowLog log = new SysWorkflowLog(); log.setLogId(id); log.setNodeCode(node); log.setNodeIndex(index);
        log.setNodeRound(round); log.setRecordType(0); log.setOperatorType(0); log.setOperatorUserId(id); log.setOperatorUserName("人员" + id);
        log.setEventType(WorkflowLogEventType.SUBMIT.getCode()); log.setResultType(WorkflowLogResultType.ADVANCED.getCode());
        log.setOperateTime(java.util.Date.from(Instant.parse("2026-11-11T17:00:00Z").plusSeconds(id)));
        return log;
    }
}
