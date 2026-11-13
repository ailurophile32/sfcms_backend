package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfRcaReport;
import com.liangyu.system.domain.SysWorkflowConfigSnapshot;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.enums.SfRcaCloseResult;
import com.liangyu.system.enums.SfRcaStage;
import com.liangyu.system.enums.SfRcaStatus;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.mapper.SfRcaReportMapper;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 关闭结果元数据、历史回显兼容及绕过前端的暂存/关闭校验回归。 */
@org.junit.jupiter.api.extension.ExtendWith(com.liangyu.system.utils.IntegrityTestSupport.class)
class SfRcaCloseResultTest
{
    @Test
    void optionsExposeOnlyTwoCurrentChoicesAndSeparateDisabledLegacyValue()
    {
        Fixture fixture = new Fixture();
        JSONObject options = fixture.service.selectRcaOptions(1L, "tester", "测试人");
        JSONArray current = options.getJSONArray("closeResultOptions");
        assertEquals(2, current.size());
        for (int index = 0; index < current.size(); index++)
        {
            JSONObject option = current.getJSONObject(index);
            assertEquals(index, option.getIntValue("value"));
            assertEquals(index, option.getIntValue("order"));
            assertEquals(index == 0 ? "通过" : "不通过", option.getString("label"));
            assertEquals(index == 0, option.getBooleanValue("default"));
            assertFalse(option.getBooleanValue("disabled"));
            assertEquals(index != 0, option.getJSONObject("meta").getBooleanValue("blocksClose"));
        }
        JSONArray legacy = options.getJSONArray("closeResultLegacyOptions");
        assertEquals(1, legacy.size());
        assertEquals(2, legacy.getJSONObject(0).getIntValue("value"));
        assertEquals("不适用", legacy.getJSONObject(0).getString("label"));
        assertTrue(legacy.getJSONObject(0).getBooleanValue("disabled"));
        assertEquals("不适用", SfRcaCloseResult.fromCode(2).getLabel());
    }

    @ParameterizedTest
    @CsvSource({"1,不通过", "2,重新选择", "99,未知", "-1,未知"})
    void directSubmitRejectsUnacceptableResultsWithoutAdvancingOrWritingWorkflowLog(int result, String message)
    {
        Fixture fixture = new Fixture();
        ServiceException error = assertThrows(ServiceException.class,
                () -> fixture.service.submitRcaReport(11L, fixture.incoming(result), "tester", "测试人", 1L, false));
        assertTrue(error.getMessage().contains(message));
        assertEquals(SfRcaStage.CLOSE_VERIFY.getCode(), fixture.report.getStage());
        assertEquals(SfRcaStatus.PROCESSING.getCode(), fixture.report.getStatus());
        verify(fixture.workflow, never()).advanceWorkflowInstance(anyLong(), anyInt(), anyString(), anyLong(),
                anyString(), any(), anyString(), any());
        verify(fixture.workflow, never()).recordFormSave(anyLong(), anyLong(), anyString(), anyString(), any());
    }

    @Test
    void passingResultCanCompleteWorkflow()
    {
        Fixture fixture = new Fixture();
        SysWorkflowInstance completed = new SysWorkflowInstance();
        completed.setInstanceId(9L);
        completed.setInstanceStatus(WorkflowInstanceStatus.COMPLETED.getCode());
        completed.setConfigSnapshot(fixture.instance.getConfigSnapshot());
        when(fixture.workflow.advanceWorkflowInstance(anyLong(), anyInt(), anyString(), anyLong(),
                anyString(), any(), anyString(), any())).thenReturn(completed);

        fixture.service.submitRcaReport(11L, fixture.incoming(0), "tester", "测试人", 1L, false);

        assertEquals(SfRcaStatus.CLOSED.getCode(), fixture.report.getStatus());
        assertEquals(SfRcaStage.COMPLETED.getCode(), fixture.report.getStage());
        verify(fixture.workflow).advanceWorkflowInstance(eq(9L), eq(0), eq("submit"), eq(1L),
                eq("tester"), any(), eq("tester"), any());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void draftPreservesResultWithoutClosingOrInventingSignature(int result)
    {
        Fixture fixture = new Fixture();
        fixture.service.saveRcaDraft(11L, fixture.incoming(result), "tester", 1L, false);
        JSONObject close = JSON.parseObject(fixture.report.getFormJson()).getJSONObject("closeVerify");
        assertEquals(result, close.getJSONArray("items").getJSONObject(0).getIntValue("result"));
        assertNull(close.get("closerUserId"));
        assertNull(close.get("closeDate"));
        assertEquals(SfRcaStatus.PROCESSING.getCode(), fixture.report.getStatus());
        verify(fixture.mapper).updateRcaReport(fixture.report);
        verify(fixture.workflow, never()).advanceWorkflowInstance(anyLong(), anyInt(), anyString(), anyLong(),
                anyString(), any(), anyString(), any());
    }

    private static class Fixture
    {
        final SfRcaReportServiceImpl service = spy(new SfRcaReportServiceImpl());
        final SfRcaReportMapper mapper = mock(SfRcaReportMapper.class);
        final ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
        final SfRcaReport report = incoming(2);
        final SysWorkflowInstance instance = new SysWorkflowInstance();

        Fixture()
        {
            report.setStatus(SfRcaStatus.PROCESSING.getCode());
            report.setWorkflowInstanceId(9L);
            instance.setInstanceId(9L);
            instance.setInstanceStatus(WorkflowInstanceStatus.RUNNING.getCode());
            instance.setCurrentNodeIndex(0);
            instance.setCurrentNodeRound(1);
            instance.setConfigSnapshot("{\"nodes\":[{\"nodeCode\":\"CLOSE_VERIFY\",\"name\":\"关闭验证\",\"type\":1,\"sectionKeys\":[\"close_verify\"]}]}");
            SysWorkflowConfigSnapshot snapshot = new SysWorkflowConfigSnapshot();
            snapshot.setConfigSnapshot(instance.getConfigSnapshot());
            ReflectionTestUtils.setField(service, "reportMapper", mapper);
            ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
            when(mapper.selectRcaReportByIdForUpdate(11L)).thenReturn(report);
            when(workflow.selectWorkflowInstanceById(9L)).thenReturn(instance);
            when(workflow.isCurrentAssignee(any(), eq(9L), eq(1L))).thenReturn(true);
            when(workflow.ensureEnabledWorkflowSnapshot(any(), any())).thenReturn(snapshot);
            doReturn(report).when(service).selectRcaReportById(anyLong(), anyLong());
        }

        SfRcaReport incoming(int result)
        {
            SfRcaReport value = new SfRcaReport();
            value.setReportId(11L);
            value.setStage(SfRcaStage.CLOSE_VERIFY.getCode());
            value.setFormJson("{\"closeVerify\":{\"items\":[{\"rowId\":\"close-1\",\"item\":\"记录齐全\",\"result\":"
                    + result + "}],\"opinion\":\"确认意见\"}}");
            return value;
        }
    }
}
