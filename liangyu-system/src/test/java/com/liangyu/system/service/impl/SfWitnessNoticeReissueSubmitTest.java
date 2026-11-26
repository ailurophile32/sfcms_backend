package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.domain.SfSupplierWitnessPlan;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.SfWitnessNoticeStatus;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.service.ISfSupplierWitnessPlanService;
import com.liangyu.system.service.ISysFormCodeService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

/** 重发直接提交：权限不足零写入，成功时建单与首次提交在同一调用内按序完成。 */
class SfWitnessNoticeReissueSubmitTest
{
    private static final Long OLD_ID = 15L;
    private static final Long NEW_ID = 16L;
    private static final Long USER_ID = 1L;
    private static final Integer FORM_KEY = BusinessFormKey.WITNESS_NOTICE.code();

    private SfWitnessNoticeServiceImpl service;
    private SfWitnessNoticeMapper mapper;
    private ISysWorkflowInstanceService workflow;
    private ISysFormCodeService formCode;
    private ISfSupplierWitnessPlanService supplierPlans;

    @BeforeEach
    void setUp()
    {
        service = spy(new SfWitnessNoticeServiceImpl());
        mapper = mock(SfWitnessNoticeMapper.class);
        workflow = mock(ISysWorkflowInstanceService.class);
        formCode = mock(ISysFormCodeService.class);
        supplierPlans = mock(ISfSupplierWitnessPlanService.class);
        ReflectionTestUtils.setField(service, "witnessNoticeMapper", mapper);
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
        ReflectionTestUtils.setField(service, "formCodeService", formCode);
        ReflectionTestUtils.setField(service, "supplierWitnessPlanService", supplierPlans);
    }

    @Test
    void supplierOnlyUserWithoutFirstNodeQualificationCannotSubmitAndWritesNothing()
    {
        when(workflow.prepareUnstartedWorkflow(FORM_KEY, USER_ID, false)).thenReturn(context(false, "当前用户不是首节点办理人"));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.reissueAndSubmit(OLD_ID, new SfWitnessNotice(), "tester", USER_ID, false));

        assertEquals("当前用户不是首节点办理人", error.getMessage());
        verify(mapper, never()).insertWitnessNotice(any());
        verify(formCode, never()).nextCode(any(), anyString());
        verify(service, never()).submitWitnessNotice(anyLong(), any(), anyString(), anyLong(), anyBoolean());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"{}", "{\"mqcpNo\":\"EDIT\"}", "{\"mqcpNo\":\"\"}"})
    void qualifiedUserCreatesSupplierReissueThenSubmitsWithPreviewSelections(String formJson)
    {
        when(workflow.prepareUnstartedWorkflow(FORM_KEY, USER_ID, true)).thenReturn(context(true, ""));
        SfWitnessNotice old = unqualifiedSupplierNotice();
        when(mapper.selectWitnessNoticeById(OLD_ID)).thenReturn(old);
        when(mapper.selectWitnessNoticeByIdForUpdate(OLD_ID)).thenReturn(old);
        when(mapper.selectNoticeVersions(OLD_ID)).thenReturn(List.of(old));
        SfSupplierWitnessPlan plan = new SfSupplierWitnessPlan();
        plan.setPlanId(8L);
        plan.setVersion(3);
        when(supplierPlans.requireReissueReady(8L)).thenReturn(plan);
        SfWitnessNotice draft = new SfWitnessNotice();
        draft.setSupplierPlanId(8L);
        draft.setPreviousNoticeId(OLD_ID);
        draft.setFormJson("{\"mqcpNo\":\"Q0.933.0526\"}");
        doReturn(draft).when(service).prepareReissue(OLD_ID, USER_ID);
        when(formCode.nextCode(any(), eq("tester"))).thenReturn("JZTZ-V2");
        when(mapper.insertWitnessNotice(any())).thenAnswer(call -> {
            ((SfWitnessNotice) call.getArgument(0)).setNoticeId(NEW_ID);
            return 1;
        });
        SfWitnessNotice submitted = new SfWitnessNotice();
        doReturn(submitted).when(service).submitWitnessNotice(eq(NEW_ID), any(), eq("tester"), eq(USER_ID), eq(true));
        SfWitnessNotice incoming = new SfWitnessNotice();
        incoming.setCategoryType(0);
        incoming.setProductType(0);
        incoming.setSupplierWitness(1);
        incoming.setIsNuclear(0);
        incoming.setWitnessPoint("水压试验");
        incoming.setPlanProcess("旧客户端工序");
        incoming.setWorkflowOpinion("重发");
        incoming.setAdditionalTargetAssigneeIds(List.of(9L));
        incoming.setFormJson(formJson);

        SfWitnessNotice result;
        try (MockedStatic<SecurityUtils> security = org.mockito.Mockito.mockStatic(SecurityUtils.class))
        {
            security.when(() -> SecurityUtils.hasPermi("planManagement:witnessNotice:add")).thenReturn(true);
            result = service.reissueAndSubmit(OLD_ID, incoming, "tester", USER_ID, true);
        }

        assertSame(submitted, result);
        assertEquals("JZTZ-V2", draft.getNoticeNo());
        assertEquals("水压试验", draft.getWitnessPoint());
        assertEquals("", draft.getPlanProcess());
        var patch = com.alibaba.fastjson2.JSON.parseObject(formJson);
        assertEquals(patch.containsKey("mqcpNo") ? patch.getString("mqcpNo") : "Q0.933.0526",
                com.alibaba.fastjson2.JSON.parseObject(draft.getFormJson()).getString("mqcpNo"));
        assertEquals(0, draft.getSupplierWitness());
        assertEquals(1, draft.getIsNuclear());
        assertEquals(8L, draft.getSupplierPlanId());
        assertEquals("重发", draft.getWorkflowOpinion());
        assertEquals(List.of(9L), draft.getAdditionalTargetAssigneeIds());
        InOrder order = inOrder(mapper, supplierPlans, service);
        order.verify(mapper).insertWitnessNotice(draft);
        order.verify(supplierPlans).bindReissuedNotice(old, draft, "tester", USER_ID);
        order.verify(service).submitWitnessNotice(NEW_ID, draft, "tester", USER_ID, true);
    }

    @Test
    void previewRejectsUnqualifiedUserBeforeResolvingAssignees()
    {
        doReturn(new SfWitnessNotice()).when(service).prepareReissue(OLD_ID, USER_ID);
        when(workflow.prepareUnstartedWorkflow(FORM_KEY, USER_ID, false)).thenReturn(context(false, ""));

        assertThrows(ServiceException.class, () -> service.previewReissueSubmit(OLD_ID, USER_ID, false));
        verify(workflow, never()).previewWitnessNoticeStartSubmit(any(), any());
    }

    @Test
    void preparedDraftCarriesDisabledSubmitWhenWorkflowUnavailable()
    {
        doReturn(new SfWitnessNotice()).when(service).prepareReissue(OLD_ID, USER_ID);
        when(workflow.prepareUnstartedWorkflow(FORM_KEY, USER_ID, true)).thenThrow(new ServiceException("请先配置并启用对应业务流程"));

        SfWitnessNotice draft = service.prepareReissue(OLD_ID, USER_ID, true);

        JSONObject action = draft.getReissueRuntimeActions().getJSONArray("actions").getJSONObject(0);
        assertEquals("submit", action.getString("code"));
        assertFalse(action.getBooleanValue("enabled"));
        assertEquals("请先配置并启用对应业务流程", action.getString("disabledReason"));
    }

    private static JSONObject context(boolean canSubmit, String reason)
    {
        JSONObject action = new JSONObject();
        action.put("code", "submit");
        action.put("enabled", canSubmit);
        action.put("disabledReason", reason);
        JSONArray actions = new JSONArray();
        actions.add(action);
        JSONObject runtime = new JSONObject();
        runtime.put("actions", actions);
        JSONObject context = new JSONObject();
        context.put("canSubmit", canSubmit);
        context.put("runtimeActions", runtime);
        return context;
    }

    private static SfWitnessNotice unqualifiedSupplierNotice()
    {
        SfWitnessNotice notice = new SfWitnessNotice();
        notice.setNoticeId(OLD_ID);
        notice.setRevisionRootId(OLD_ID);
        notice.setSupplierPlanId(8L);
        notice.setStatus(SfWitnessNoticeStatus.UNQUALIFIED.getCode());
        return notice;
    }
}
