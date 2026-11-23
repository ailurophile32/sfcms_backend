package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.SfSupplierWitnessPlan;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.service.ISysFormCodeService;
import com.liangyu.system.service.ISysWorkflowConfigService;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/** 新通知按原来源版本预填；用户修改、清空、历史空值和批次成员必须保持独立。 */
class SfWitnessNoticeMqcpTest
{
    private final SfWitnessNoticeServiceImpl service = new SfWitnessNoticeServiceImpl();
    private final SfNuclearQualityPlanMapper plans = mock(SfNuclearQualityPlanMapper.class);
    private final SfWitnessNoticeMapper notices = mock(SfWitnessNoticeMapper.class);

    @BeforeEach void setUp()
    {
        ReflectionTestUtils.setField(service, "nuclearQualityPlanMapper", plans);
        ReflectionTestUtils.setField(service, "witnessNoticeMapper", notices);
        ReflectionTestUtils.setField(service, "workflowConfigService", mock(ISysWorkflowConfigService.class));
        when(notices.selectNuclearPlanFormJson(40L)).thenReturn("{\"processRows\":[{\"id\":\"row-1\",\"no\":\"1.2\"}]}");
    }

    @ParameterizedTest @CsvSource({"0,0,Q0.933.0526", "0,1,FYY31891", "1,0,Q0.933.0526", "1,1,FYY31891"})
    void bothScopesUseExactTemplateFieldAndNeverAppendRevision(int scope, int template, String expected)
    {
        sourcePlan(scope, template);
        SfWitnessNotice notice = inherit(scope);
        assertEquals(expected, form(notice).getString("mqcpNo"));
        if (scope == 0) assertEquals("1.2", notice.getSerialNo());
        verify(plans).selectNuclearQualityPlanById(40L);
        verifyNoMoreInteractions(plans);
    }

    @ParameterizedTest @CsvSource({"0,1", "1,0"})
    void rejectsOppositeScopeSourceAndDoesNotUseNumberFromAnotherPlan(int scope, int opposite)
    {
        sourcePlan(opposite, 0);
        assertFalse(form(inherit(scope)).containsKey("mqcpNo"));
    }

    @ParameterizedTest @ValueSource(ints = {0, 1})
    void missingSourceOrEmptyBusinessNumberStaysEmptyWithoutPlanNoFallback(int scope)
    {
        assertFalse(form(inherit(scope)).containsKey("mqcpNo"));
        SfNuclearQualityPlan plan = sourcePlan(scope, 0);
        plan.setFormJson("{\"data\":{\"internalFileNo\":\"  \",\"qualityPlanNo\":\"WRONG\"}}");
        assertFalse(form(inherit(scope)).containsKey("mqcpNo"));
        plan.setTemplateType(99);
        assertFalse(form(inherit(scope)).containsKey("mqcpNo"));
    }

    @Test void regularPlanDoesNotLookupNuclearEvenIfItHasForgedSourceId()
    {
        SfInternalWitnessPlan source = internal(); source.setSourceType(1);
        SfWitnessNotice notice = invoke("inheritSource", source);
        assertFalse(form(notice).containsKey("mqcpNo"));
        verifyNoInteractions(plans);
    }

    @Test void rebindingReplacesCopiedMqcpButPreservesOtherFormFields()
    {
        sourcePlan(0, 1);
        SfWitnessNotice notice = new SfWitnessNotice();
        notice.setFormJson("{\"mqcpNo\":\"COPIED\",\"witnessLocation\":\"现场\"}");
        invoke("applySource", notice, internal());
        assertEquals("FYY31891", form(notice).getString("mqcpNo"));
        assertEquals("现场", form(notice).getString("witnessLocation"));
    }

    @ParameterizedTest @CsvSource({"{},Q0.933.0526", "'{\"mqcpNo\":\"EDIT\"}',EDIT", "'{\"mqcpNo\":\"\"}',''"})
    void workflowTaskCreationKeepsDefaultUnlessClientEditedOrExplicitlyCleared(String json, String expected)
    {
        sourcePlan(0, 0);
        ISysFormCodeService codes = mock(ISysFormCodeService.class);
        ReflectionTestUtils.setField(service, "formCodeService", codes);
        when(codes.nextCode(any(), anyString())).thenReturn("NOTICE-1");
        SfWitnessNotice incoming = new SfWitnessNotice(); incoming.setFormJson(json);
        SfWitnessNotice created = invoke("insertWorkflowTaskEntry", internal(), incoming, "tester");
        assertEquals(expected, form(created).getString("mqcpNo"));
        verify(notices).insertWitnessNotice(created);
    }

    @ParameterizedTest @ValueSource(strings = {"{}", "{\"mqcpNo\":\"EDIT\"}", "{\"mqcpNo\":\"\"}"})
    void ordinarySavePreservesOmittedNumberAndExplicitChangesWithoutLookingUpSource(String patch)
    {
        SfWitnessNotice old = new SfWitnessNotice(); old.setFormJson("{\"mqcpNo\":\"SAVED\"}");
        SfWitnessNotice incoming = new SfWitnessNotice(); incoming.setFormJson(patch);
        invoke("mergeStableFields", incoming, old);
        JSONObject expected = JSON.parseObject(patch);
        assertEquals(expected.containsKey("mqcpNo") ? expected.getString("mqcpNo") : "SAVED", form(incoming).getString("mqcpNo"));
        verifyNoInteractions(plans);
    }

    @Test void historicalEmptyNoticeIsNeverFilledByReadLabelsOrOrdinarySave()
    {
        SfWitnessNotice old = new SfWitnessNotice(); old.setInternalPlanId(1L); old.setFormJson("{}");
        SfWitnessNotice incoming = new SfWitnessNotice(); incoming.setFormJson("{}");
        invoke("mergeStableFields", incoming, old);
        invoke("fillLabels", old, java.util.Map.of());
        assertFalse(form(old).containsKey("mqcpNo"));
        assertFalse(form(incoming).containsKey("mqcpNo"));
        verifyNoInteractions(plans);
    }

    @ParameterizedTest @ValueSource(strings = {"{}", "{\"mqcpNo\":\"MEMBER\"}", "{\"mqcpNo\":\"\"}"})
    void batchSaveUsesEachMemberRatherThanCommonMqcp(String patch)
    {
        SfWitnessNotice stored = new SfWitnessNotice(); stored.setFormJson("{\"mqcpNo\":\"STORED\"}");
        SfWitnessNotice common = new SfWitnessNotice(); common.setFormJson("{\"mqcpNo\":\"WRONG\",\"witnessLocation\":\"共同地点\"}");
        SfWitnessNotice row = new SfWitnessNotice(); row.setFormJson(patch);
        SfWitnessNotice saved = invoke("batchPayload", stored, common, row, stored, 1L);
        JSONObject expected = JSON.parseObject(patch);
        assertEquals(expected.containsKey("mqcpNo") ? expected.getString("mqcpNo") : "STORED", form(saved).getString("mqcpNo"));
        assertEquals("共同地点", form(saved).getString("witnessLocation"));
        verifyNoInteractions(plans);
    }

    @Test void batchScopeReusesSourceOnceAndReleasesItAfterFailure()
    {
        SfNuclearQualityPlan source = sourcePlan(0, 0);
        assertThrows(IllegalStateException.class, () -> invoke("withMqcpSources", (Supplier<Void>) () -> {
            assertEquals("Q0.933.0526", form(inherit(0)).getString("mqcpNo"));
            assertEquals("Q0.933.0526", form(inherit(0)).getString("mqcpNo"));
            verify(plans, times(1)).selectNuclearQualityPlanById(40L);
            throw new IllegalStateException("rollback");
        }));
        source.setFormJson("{\"data\":{\"internalFileNo\":\"CHANGED\"}}");
        assertEquals("CHANGED", form(inherit(0)).getString("mqcpNo"));
        verify(plans, times(2)).selectNuclearQualityPlanById(40L);
    }

    private SfNuclearQualityPlan sourcePlan(int scope, int template)
    {
        SfNuclearQualityPlan plan = new SfNuclearQualityPlan();
        plan.setPlanId(40L); plan.setPlanScope(scope); plan.setTemplateType(template);
        plan.setRevision("B"); plan.setPlanNo("WRONG-PLAN-NO");
        plan.setFormJson("{\"data\":{\"qualityPlanNo\":\"FYY31891\",\"internalFileNo\":\"Q0.933.0526\",\"coverRev\":\"A\"}}");
        when(plans.selectNuclearQualityPlanById(40L)).thenReturn(plan);
        return plan;
    }

    private SfInternalWitnessPlan internal()
    {
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setPlanId(1L); plan.setSourceType(0); plan.setSourcePlanId(40L);
        plan.setSourceRowKey("40:processRows:row-1:point:unmatched:W");
        return plan;
    }

    private SfWitnessNotice inherit(int scope)
    {
        if (scope == 0) return invoke("inheritSource", internal());
        SfSupplierWitnessPlan source = new SfSupplierWitnessPlan(); source.setSourcePlanId(40L);
        return invoke("inheritSupplierSource", source);
    }

    private JSONObject form(SfWitnessNotice notice) { return JSON.parseObject(notice.getFormJson()); }
    private <T> T invoke(String name, Object... arguments) { return ReflectionTestUtils.invokeMethod(service, name, arguments); }
}
