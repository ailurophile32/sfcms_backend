package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.service.ISfDictDataService;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/** 供方通知首节点处室/工区选填，厂内通知及其它首节点必填项保持校验。 */
class SupplierWitnessNoticeWorkAreaTest
{
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" \t\n "})
    void supplierEntryAllowsMissingWorkArea(String workArea)
    {
        var service = new SfWitnessNoticeServiceImpl();
        var dictionaries = mock(ISfDictDataService.class);
        var point = new SfDictData(); point.setDictValue("W"); point.setDictLabel("见证点");
        var process = new SfDictData(); process.setDictValue("PROCESS"); process.setDictLabel("工序");
        when(dictionaries.selectDictDataByDictType("witness_point")).thenReturn(List.of(point));
        when(dictionaries.selectDictDataByDictType("plan_process")).thenReturn(List.of(process));
        ReflectionTestUtils.setField(service, "dictDataService", dictionaries);
        for (Long planId : new Long[] {null, 20L})
        {
            var notice = entry(workArea);
            notice.setCategoryType(1);
            notice.setSupplierPlanId(planId);
            assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(service, "validateCurrentStage", notice));
            notice.setComponentName(null);
            var error = assertThrows(ServiceException.class,
                    () -> ReflectionTestUtils.invokeMethod(service, "validateCurrentStage", notice));
            assertTrue(error.getMessage().contains("部件名称"));
        }
        var sourceNotice = entry(workArea);
        sourceNotice.setSupplierPlanId(20L);
        assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(service, "validateCurrentStage", sourceNotice));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" \t\n "})
    void internalEntryStillRequiresWorkArea(String workArea)
    {
        var service = new SfWitnessNoticeServiceImpl();
        var notice = entry(workArea);
        notice.setInternalPlanId(10L);
        var error = assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(service, "validateCurrentStage", notice));
        assertTrue(error.getMessage().contains("发起通知的处室 / 工区"));
        notice.setWorkArea("AREA");
        assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(service, "validateCurrentStage", notice));
    }

    private SfWitnessNotice entry(String workArea)
    {
        var notice = new SfWitnessNotice();
        notice.setStage(0);
        notice.setProductType(1);
        notice.setComponentName("部件");
        notice.setJobNo("JOB");
        notice.setWitnessPoint("W");
        notice.setPlanProcess("PROCESS");
        notice.setWitnessDate(new Date());
        notice.setNoticeDate(new Date());
        notice.setWorkArea(workArea);
        notice.setFormJson("{\"witnessLocation\":\"现场\",\"witnessEndDate\":\"2026-11-26\"}");
        return notice;
    }
}
