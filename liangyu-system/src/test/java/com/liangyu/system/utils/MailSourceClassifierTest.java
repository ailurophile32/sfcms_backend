package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.liangyu.system.domain.vo.MailSourceCandidate;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.MailType;
import org.junit.jupiter.api.Test;

/** 流程任务到邮件类型的判定，口径与铃铛文案一致。 */
class MailSourceClassifierTest
{
    @Test
    void todoTransferAndRcaLegacyAssist()
    {
        assertEquals(MailType.WORKFLOW_TODO, classify(0, "", "", BusinessFormKey.WORK_CONTACT.code(), false));
        assertEquals(MailType.WORKFLOW_TRANSFER, classify(0, "", "由张三转办", BusinessFormKey.WORK_CONTACT.code(), true));
        assertEquals(MailType.RCA_ASSIST, classify(0, "", "当前节点追加办理人", BusinessFormKey.RCA.code(), false));
        // 备注相同但不是 RCA 表单，仍是普通待办。
        assertEquals(MailType.WORKFLOW_TODO, classify(0, "", "当前节点追加办理人", BusinessFormKey.WORK_CONTACT.code(), false));
    }

    @Test
    void noticeRecordsByActionAndTiming()
    {
        assertEquals(MailType.RCA_ASSIST, classify(2, "analysisFill", "", BusinessFormKey.RCA.code(), false));
        assertEquals(MailType.RCA_ASSIST, classify(2, "measureFill", "", BusinessFormKey.RCA.code(), false));
        assertEquals(MailType.ATTACHMENT_COOPERATION,
                classify(2, "attachmentUpload", "", BusinessFormKey.QUALITY_RELEASE.code(), false));
        assertEquals(MailType.ISSUE_NOTICE, classify(2, "issueNotice", "", BusinessFormKey.INTERNAL_WITNESS_PLAN.code(), false));
        assertEquals(MailType.WORK_CONTACT_DEPT_HEAD_NOTICE,
                classify(2, "deptHeadNotice", "关于【J-001】的工作联系单", BusinessFormKey.WORK_CONTACT.code(), false));
        assertEquals(MailType.WORKFLOW_CC, classify(2, "cc", "cc:node_entered", 1, false));
        assertEquals(MailType.WORKFLOW_CC, classify(2, "cc", "cc:node_completed", 1, false));
        assertEquals(MailType.WORKFLOW_FINISHED, classify(2, "cc", "cc:flow_finished", 1, false));
        assertEquals(MailType.WORKFLOW_CC, classify(2, null, null, 1, false));
    }

    @Test
    void otherRecordTypesAreNotMailed()
    {
        assertNull(classify(1, "", "", 1, false));
        assertNull(classify(null, "", "", 1, false));
    }

    @Test
    void reminderBusinessNames()
    {
        assertEquals("厂内见证计划", MailSourceClassifier.reminderBusinessName("INTERNAL_WITNESS_PLAN"));
        assertEquals("监造协议台账", MailSourceClassifier.reminderBusinessName("SUPERVISION_AGREEMENT"));
        assertEquals("电气通上传", MailSourceClassifier.reminderBusinessName("DQT_UPLOAD"));
        assertEquals("见证通知管理", MailSourceClassifier.reminderBusinessName("WITNESS_NOTICE_AREA_OVERDUE"));
        assertEquals("意见整改单", MailSourceClassifier.reminderBusinessName("RCA_ANALYSIS_FILL_COMPLETED"));
        assertEquals("意见整改单", MailSourceClassifier.reminderBusinessName("RCA_MEASURE_FILL_COMPLETED"));
        assertEquals(1L, MailSourceClassifier.reminderBusinessNames().stream().filter("意见整改单"::equals).count());
        assertEquals("", MailSourceClassifier.reminderBusinessName("UNKNOWN"));
        assertEquals("", MailSourceClassifier.reminderBusinessName(null));
    }

    private static MailType classify(Integer recordType, String action, String remark, Integer formKey,
            boolean transferred)
    {
        MailSourceCandidate candidate = new MailSourceCandidate();
        candidate.setRecordType(recordType);
        candidate.setActionCode(action);
        candidate.setRemark(remark);
        candidate.setFormKey(formKey);
        candidate.setTransferred(transferred);
        return MailSourceClassifier.classifyWorkflowTask(candidate);
    }
}
