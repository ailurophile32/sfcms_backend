package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.enums.SfInternalWitnessPlanStatus;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.service.ISysFormCodeService;
import com.liangyu.system.service.ISysNotificationService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 放宽成批字段后，准备、创建和后续公共填写仍保留各成员来源事实。 */
class SfWitnessNoticeBatchConsistencyTest
{
    private final SfWitnessNoticeServiceImpl service = spy(new SfWitnessNoticeServiceImpl());
    private final SfInternalWitnessPlanMapper plans = mock(SfInternalWitnessPlanMapper.class);
    private final SfWitnessNoticeMapper notices = mock(SfWitnessNoticeMapper.class);
    private final ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
    private final ISysFormCodeService formCode = mock(ISysFormCodeService.class);
    private final Map<Long, SfWitnessNotice> saved = new LinkedHashMap<>();
    private SfInternalWitnessPlan first;
    private SfInternalWitnessPlan second;

    @BeforeEach
    void setUp()
    {
        ReflectionTestUtils.setField(service, "internalBatchMapper", plans);
        ReflectionTestUtils.setField(service, "witnessNoticeMapper", notices);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
        ReflectionTestUtils.setField(service, "formCodeService", formCode);
        ReflectionTestUtils.setField(service, "notificationService", mock(ISysNotificationService.class));
        first = plan(1L);
        second = plan(2L);
        when(plans.selectInternalWitnessPlanById(1L)).thenReturn(first);
        when(plans.selectBatchPlans("source-batch")).thenReturn(List.of(first, second));
        when(plans.selectSourceBatchPlansForUpdate(1L)).thenReturn(List.of(first, second));
    }

    @Test
    void prepareAllowsDifferentSourceSnapshotsAndKeepsBothMembers()
    {
        stubPreparedMembers();

        JSONObject result = service.prepareBatchNotices(1L, "tester", 7L, false);
        SfWitnessNotice batch = (SfWitnessNotice) result.get("notice");

        assertEquals(2, batch.getBatchItems().size());
        assertMemberSource(first, batch.getBatchItems().get(0));
        assertMemberSource(second, batch.getBatchItems().get(1));
        assertEquals(batch.getBatchItems().get(0).getBatchId(), batch.getBatchItems().get(1).getBatchId());
        verify(notices, never()).insertWitnessNotice(any());
        verify(formCode, never()).nextCode(any(), anyString());
    }

    @Test
    void prepareRejectsRequiredDifferenceBeforePreparingAnyMember()
    {
        second.setComponentName("另一部件");
        ServiceException error = assertThrows(ServiceException.class,
                () -> service.prepareBatchNotices(1L, "tester", 7L, false));
        assertTrue(error.getMessage().contains("部件名称"));
        verify(service, never()).prepareFromInternalPlanWorkflowTask(anyLong(), anyString(), anyLong());
    }

    @Test
    void createKeepsIndependentSnapshotsAndSourceAttachments()
    {
        stubPreparedMembers();
        when(formCode.nextCode(any(), anyString())).thenReturn("NOTICE-1", "NOTICE-2");
        when(notices.insertWitnessNotice(any())).thenAnswer(call -> {
            SfWitnessNotice notice = call.getArgument(0);
            notice.setNoticeId(100L + saved.size());
            saved.put(notice.getNoticeId(), notice);
            return 1;
        });
        when(notices.selectWitnessNoticeById(anyLong())).thenAnswer(call -> saved.get(call.getArgument(0)));
        when(notices.assignNoticeBatch(anyLong(), anyString())).thenAnswer(call -> {
            saved.get(call.getArgument(0)).setBatchId(call.getArgument(1));
            return 1;
        });
        when(notices.selectBatchNotices(anyString())).thenAnswer(call -> saved.values().stream()
                .filter(item -> call.getArgument(0).equals(item.getBatchId())).toList());
        for (SfInternalWitnessPlan plan : List.of(first, second))
            when(notices.selectInternalWitnessPlanByIdForUpdate(plan.getPlanId())).thenReturn(plan);
        doReturn(new SfWitnessNotice()).when(service).selectWitnessNoticeById(100L, 7L);
        SfWitnessNotice incoming = (SfWitnessNotice) service.prepareBatchNotices(1L, "tester", 7L, false).get("notice");
        incoming.setAttachmentJson("[{\"fileName\":\"common.pdf\",\"sectionKey\":\"notice_entry\"}]");

        service.createFromInternalPlanWorkflowTask(1L, incoming, "tester", 7L);

        assertEquals(2, saved.size());
        for (SfWitnessNotice notice : saved.values())
        {
            SfInternalWitnessPlan plan = notice.getInternalPlanId() == 1L ? first : second;
            assertEquals(plan.getProjectName(), notice.getProjectName());
            assertEquals(plan.getProductType(), notice.getSourceProductType());
            assertEquals(plan.getPlanBasis(), notice.getPlanBasis());
            // 调度/手工等非核电来源新通知不沿用旧手填序号，原计划快照不回写。
            assertEquals("", notice.getSerialNo());
            assertEquals(plan.getPlanId().toString(), plan.getSerialNo());
            assertEquals(plan.getIsAb(), notice.getIsAb());
            assertEquals(plan.getMatchOffset(), notice.getMatchOffset());
            var files = JSON.parseArray(notice.getAttachmentJson());
            assertEquals(2, files.size());
            assertEquals("source-" + plan.getPlanId() + ".pdf", files.getJSONObject(0).getString("fileName"));
            assertEquals("common.pdf", files.getJSONObject(1).getString("fileName"));
            assertEquals(plan.getLinkedWorkOrderNo(), "WORK-" + plan.getPlanId());
            assertEquals(plan.getRemark(), "备注" + plan.getPlanId());
        }
        assertNotEquals(saved.get(100L).getNoticeNo(), saved.get(101L).getNoticeNo());
        assertEquals(saved.get(100L).getBatchId(), saved.get(101L).getBatchId());
    }

    @Test
    void subsequentCommonSaveKeepsTargetSourceAndMemberPoint()
    {
        SfWitnessNotice anchor = inherit(first);
        anchor.setNoticeId(100L);
        SfWitnessNotice target = inherit(second);
        target.setNoticeId(101L);
        // 存在实例但不加载无关运行配置；本测试聚焦首节点字段合并。
        target.setWorkflowInstanceId(901L);
        SfWitnessNotice common = JSON.parseObject(JSON.toJSONString(anchor), SfWitnessNotice.class);
        common.setAttachmentJson("[{\"fileName\":\"common.pdf\",\"sectionKey\":\"notice_entry\"}]");
        SfWitnessNotice row = JSON.parseObject(JSON.toJSONString(target), SfWitnessNotice.class);
        row.setWitnessPoint("W-EDITED");
        row.setPlanProcess("P-EDITED");

        SfWitnessNotice merged = ReflectionTestUtils.invokeMethod(service, "batchPayload", target, common, row, anchor, 7L);

        assertEquals(second.getPlanId(), merged.getInternalPlanId());
        assertEquals(second.getProjectName(), merged.getProjectName());
        assertEquals(second.getProductType(), merged.getSourceProductType());
        assertEquals(second.getPlanBasis(), merged.getPlanBasis());
        assertEquals(second.getNoticeDays(), merged.getNoticeDays());
        assertEquals("", merged.getSerialNo());
        assertEquals("2", second.getSerialNo());
        assertEquals(second.getIsAb(), merged.getIsAb());
        assertEquals(second.getMatchOffset(), merged.getMatchOffset());
        assertEquals("W-EDITED", merged.getWitnessPoint());
        assertEquals("P-EDITED", merged.getPlanProcess());
        var files = JSON.parseArray(merged.getAttachmentJson());
        assertEquals("source-2.pdf", files.getJSONObject(0).getString("fileName"));
        assertEquals("common.pdf", files.getJSONObject(1).getString("fileName"));
        assertEquals(2, files.size());
        assertEquals(second.getAttachmentJson(), target.getAttachmentJson());
    }

    private void stubPreparedMembers()
    {
        for (SfInternalWitnessPlan plan : List.of(first, second))
        {
            JSONObject prepared = new JSONObject();
            prepared.put("notice", inherit(plan));
            prepared.put("runtimeActions", new JSONObject());
            doReturn(prepared).when(service).prepareFromInternalPlanWorkflowTask(plan.getPlanId(), "tester", 7L);
        }
    }

    private SfWitnessNotice inherit(SfInternalWitnessPlan plan)
    {
        SfWitnessNotice notice = ReflectionTestUtils.invokeMethod(service, "inheritSource", plan);
        notice.setInternalPlanId(plan.getPlanId());
        return notice;
    }

    private static void assertMemberSource(SfInternalWitnessPlan plan, SfWitnessNotice notice)
    {
        assertEquals(plan.getPlanId(), notice.getInternalPlanId());
        assertEquals(plan.getProjectName(), notice.getProjectName());
        assertEquals(plan.getProductType(), notice.getSourceProductType());
        assertEquals(plan.getPlanBasis(), notice.getPlanBasis());
        assertEquals(plan.getAttachmentJson(), notice.getAttachmentJson());
    }

    private static SfInternalWitnessPlan plan(Long id)
    {
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setPlanId(id);
        plan.setBatchId("source-batch");
        plan.setPlanStatus(SfInternalWitnessPlanStatus.NOTICE_READY.getCode());
        plan.setJobNo("J-001");
        plan.setComponentName("部件甲");
        plan.setWorkAreaValue("A");
        plan.setIsNuclear(0);
        plan.setSourceType(id.intValue());
        plan.setProjectName("项目展示名" + id);
        plan.setProductType("产品" + id);
        plan.setPlanBasis(id.intValue());
        plan.setNoticeDays(id.intValue());
        plan.setSerialNo(id.toString());
        plan.setIsAb(id.intValue() - 1);
        plan.setMatchOffset(id.intValue());
        plan.setWitnessPointValue("W" + id);
        plan.setPlanProcessValue("P" + id);
        plan.setLinkedWorkOrderNo("WORK-" + id);
        plan.setRemark("备注" + id);
        plan.setAttachmentJson("[{\"fileName\":\"source-" + id + ".pdf\",\"sectionKey\":\"source\"}]");
        return plan;
    }
}
