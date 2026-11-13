package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfRcaReport;
import com.liangyu.system.enums.SfRcaStage;
import com.liangyu.system.enums.SfRcaStatus;
import com.liangyu.system.mapper.SfRcaReportMapper;
import com.liangyu.system.service.ISysFormCodeService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.utils.WorkflowFormDiff;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** NC 编号的草稿持久化、简化提交约束及后续节点字段保护回归。 */
@org.junit.jupiter.api.extension.ExtendWith(com.liangyu.system.utils.IntegrityTestSupport.class)
class SfRcaNcNumberTest
{
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "  NC-001  "})
    void insertSimplifiedDraftKeepsOptionalNcNumberAndDropsFutureSections(String ncNo)
    {
        Fixture fixture = new Fixture();
        SfRcaReport incoming = fixture.incoming(new JSONObject().fluentPut("simplified", 1).fluentPut("ncNo", ncNo)
                .fluentPut("analysis", new JSONObject().fluentPut("rootCause", "提前写入")));
        fixture.service.insertRcaReport(incoming, "tester", "测试人", 1L, true);
        JSONObject stored = JSON.parseObject(incoming.getFormJson());
        assertEquals(ncNo == null || ncNo.isBlank() ? null : ncNo.trim(), stored.getString("ncNo"));
        assertEquals(1, stored.getIntValue("simplified"));
        assertNull(stored.getJSONObject("analysis").getString("rootCause"));
        verify(fixture.mapper).insertRcaReport(incoming);
    }

    @Test
    void updateNcNumberIndependentlyPreservesOtherFormDataAndSupportsClearAndOmission()
    {
        Fixture fixture = new Fixture();
        fixture.report.setFormJson("{\"simplified\":1,\"ncNo\":\"NC-OLD\",\"businessEvents\":[{\"code\":\"existing\"}]}");
        fixture.service.updateRcaReport(fixture.incoming(new JSONObject().fluentPut("ncNo", "  NC-002  ")), "tester", 1L);
        JSONObject stored = JSON.parseObject(fixture.report.getFormJson());
        assertEquals("NC-002", stored.getString("ncNo"));
        assertEquals(1, stored.getIntValue("simplified"));
        assertEquals("existing", stored.getJSONArray("businessEvents").getJSONObject(0).getString("code"));

        fixture.service.updateRcaReport(fixture.incoming(new JSONObject().fluentPut("simplified", 0)), "tester", 1L);
        assertEquals("NC-002", JSON.parseObject(fixture.report.getFormJson()).getString("ncNo"));
        fixture.service.updateRcaReport(fixture.incoming(new JSONObject().fluentPut("ncNo", " ")), "tester", 1L);
        assertNull(JSON.parseObject(fixture.report.getFormJson()).getString("ncNo"));
        verify(fixture.mapper, times(3)).updateRcaReport(fixture.report);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void directSimplifiedSubmitRejectsBlankBeforeAnyWriteOrWorkflowAction(String ncNo)
    {
        Fixture fixture = new Fixture();
        SfRcaReport incoming = fixture.incoming(new JSONObject().fluentPut("simplified", 1).fluentPut("ncNo", ncNo));
        ServiceException error = assertThrows(ServiceException.class,
                () -> fixture.service.submitRcaReport(11L, incoming, "tester", "测试人", 1L, true));
        assertEquals("简化处理时，NC编号不能为空", error.getMessage());
        verify(fixture.mapper, never()).updateRcaReport(any());
        verifyNoInteractions(fixture.workflow);
        assertEquals(SfRcaStatus.DRAFT.getCode(), fixture.report.getStatus());
        assertNull(JSON.parseObject(fixture.report.getFormJson()).get("businessEvents"));
    }

    @Test
    void simplifiedSubmitWithNcNumberCompletesWithoutStartingWorkflow()
    {
        Fixture fixture = new Fixture();
        SfRcaReport incoming = fixture.incoming(new JSONObject().fluentPut("simplified", 1).fluentPut("ncNo", "  NC-003  "));
        SfRcaReport saved = fixture.service.submitRcaReport(11L, incoming, "tester", "测试人", 1L, true);
        assertEquals(SfRcaStatus.CLOSED.getCode(), saved.getStatus());
        assertEquals(SfRcaStage.COMPLETED.getCode(), saved.getStage());
        assertEquals("NC-003", JSON.parseObject(saved.getFormJson()).getString("ncNo"));
        assertNull(saved.getWorkflowInstanceId());
        verify(fixture.workflow, never()).startWorkflowInstance(anyInt(), anyLong(), any(), any());
    }

    @Test
    void legacyFullWorkflowDoesNotRequireNcNumber()
    {
        Fixture fixture = new Fixture();
        fixture.report.setFormJson("{}");
        assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(fixture.service, "validateMainFields", fixture.report));
    }

    @Test
    void laterAnalysisSaveCannotOverwriteNcNumber()
    {
        Fixture fixture = new Fixture();
        fixture.report.setFormJson("{\"ncNo\":\"NC-LOCKED\",\"analysis\":{\"participants\":[]}}");
        SfRcaReport incoming = fixture.incoming(new JSONObject().fluentPut("ncNo", "越权覆盖")
                .fluentPut("analysis", new JSONObject().fluentPut("rootCause", "原因")));
        ReflectionTestUtils.invokeMethod(fixture.service, "saveAnalysisForCoordinatorDraft", fixture.report, incoming);
        JSONObject stored = JSON.parseObject(fixture.report.getFormJson());
        assertEquals("NC-LOCKED", stored.getString("ncNo"));
        assertEquals("原因", stored.getJSONObject("analysis").getString("rootCause"));
    }

    @Test
    void copyStartsWithBlankNcNumberAndChangesUseChineseLabel()
    {
        Fixture fixture = new Fixture();
        fixture.report.setFormJson("{\"ncNo\":\"NC-SOURCE\"}");
        SfRcaReport copy = fixture.service.copyRcaReport(11L, "tester", "测试人", 1L);
        assertNull(JSON.parseObject(copy.getFormJson()).getString("ncNo"));
        WorkflowFormDiff.Rules rules = (WorkflowFormDiff.Rules) ReflectionTestUtils.getField(SfRcaReportServiceImpl.class, "FORM_CHANGE_RULES");
        var changes = WorkflowFormDiff.diff(new JSONObject(), new JSONObject().fluentPut("ncNo", "NC-NEW"), rules);
        assertTrue(JSON.toJSONString(changes).contains("NC编号"));
    }

    @Test
    void nonStringNcNumberIsRejectedBeforeDraftWrite()
    {
        Fixture fixture = new Fixture();
        SfRcaReport incoming = fixture.incoming(new JSONObject().fluentPut("ncNo", 123));
        ServiceException error = assertThrows(ServiceException.class,
                () -> fixture.service.updateRcaReport(incoming, "tester", 1L));
        assertEquals("NC编号必须为字符串", error.getMessage());
        verify(fixture.mapper, never()).updateRcaReport(any());
    }

    /** 真实服务合并与校验，Mapper 和工作流使用内存替身，不连接业务数据库。 */
    private static class Fixture
    {
        final SfRcaReportServiceImpl service = spy(new SfRcaReportServiceImpl());
        final SfRcaReportMapper mapper = mock(SfRcaReportMapper.class);
        final ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
        final SfRcaReport report = incoming(new JSONObject());

        Fixture()
        {
            report.setStatus(SfRcaStatus.DRAFT.getCode());
            ReflectionTestUtils.setField(service, "reportMapper", mapper);
            ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
            ReflectionTestUtils.setField(service, "formCodeService", mock(ISysFormCodeService.class));
            when(mapper.selectRcaReportByIdForUpdate(11L)).thenReturn(report);
            when(mapper.selectRcaReportById(11L)).thenReturn(report);
            when(mapper.countProjectName("项目A")).thenReturn(1);
            doReturn(report).when(service).selectRcaReportById(anyLong(), anyLong());
            doReturn(report).when(service).selectRcaReportById(anyLong(), anyLong(), anyBoolean());
        }

        SfRcaReport incoming(JSONObject form)
        {
            SfRcaReport value = new SfRcaReport();
            value.setReportId(11L);
            value.setReportNo("RCA-NC-TEST");
            value.setStage(SfRcaStage.PROBLEM.getCode());
            value.setProjectName("项目A");
            value.setIssueCategory(0);
            value.setIssueLevel(0);
            value.setProblemDescription("问题说明");
            value.setFormJson(form.toJSONString());
            return value;
        }
    }
}
