package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfQualityMonitorRelease;
import com.liangyu.system.mapper.SfQualityMonitorReleaseMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/** 草稿可缺少必填字段，但传入非空数据库列的值不能是 null。 */
class SfQualityMonitorReleaseDraftTest
{
    private SfQualityMonitorReleaseMapper mapper;
    private SfQualityMonitorReleaseServiceImpl service;

    @BeforeEach void setup()
    {
        mapper = mock(SfQualityMonitorReleaseMapper.class);
        service = spy(new SfQualityMonitorReleaseServiceImpl());
        ReflectionTestUtils.setField(service, "releaseMapper", mapper);
        doAnswer(call -> mapper.selectQualityMonitorReleaseById(call.getArgument(0)))
                .when(service).selectQualityMonitorReleaseById(anyLong(), anyLong());
        when(mapper.insertQualityMonitorRelease(any())).thenAnswer(call -> {
            SfQualityMonitorRelease saved = call.getArgument(0);
            assertNonNullColumns(saved);
            saved.setReleaseId(10L);
            when(mapper.selectQualityMonitorReleaseById(10L)).thenReturn(saved);
            return 1;
        });
        when(mapper.updateQualityMonitorRelease(any())).thenAnswer(call -> {
            assertNonNullColumns(call.getArgument(0));
            return 1;
        });
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = { "   " })
    void createsIncompleteDraft(String blank)
    {
        SfQualityMonitorRelease draft = draft(blank);
        draft.setProjectName("  测试项目  ");
        SfQualityMonitorRelease saved = service.insertQualityMonitorRelease(draft, "th86", "测试用户", 86L);
        assertEquals("测试项目", saved.getProjectName());
        assertEquals("", saved.getContractNo());
        assertEquals("", saved.getPurchasePackageNo());
        assertEquals("", saved.getBoxNo());
        assertEquals(0, saved.getStatus());
        assertNull(saved.getWorkflowInstanceId());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = { "   " })
    void savesIncompleteDraftAgain(String blank)
    {
        SfQualityMonitorRelease saved = draft("原值");
        saved.setReleaseId(10L);
        saved.setStatus(0);
        saved.setStage(1);
        when(mapper.selectQualityMonitorReleaseByIdForUpdate(10L)).thenReturn(saved);
        SfQualityMonitorRelease incoming = draft(blank);
        incoming.setReleaseId(10L);
        assertEquals(1, service.updateQualityMonitorRelease(incoming, "th86", 86L, true));
        assertEquals("", saved.getProjectName());
        assertEquals("", saved.getContractNo());
        assertEquals("", saved.getPurchasePackageNo());
        assertEquals("", saved.getBoxNo());
        assertEquals("测试用户", saved.getInitiator());
    }

    @Test void stillRequiresBusinessFieldsBeforeSubmit()
    {
        SfQualityMonitorRelease saved = service.insertQualityMonitorRelease(draft(null), "th86", "测试用户", 86L);
        ServiceException error = assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(service, "validateLogisticsStart", saved));
        assertEquals("项目名称不能为空", error.getMessage());
    }

    private static SfQualityMonitorRelease draft(String value)
    {
        SfQualityMonitorRelease draft = new SfQualityMonitorRelease();
        draft.setReleaseNo("QMJZ-TEST");
        draft.setProjectName(value);
        draft.setContractNo(value);
        draft.setPurchasePackageNo(value);
        draft.setBoxNo(value);
        draft.setInitiator("测试用户");
        draft.setFormJson("{\"data\":{}}");
        draft.setAttachmentJson("[]");
        return draft;
    }

    private static void assertNonNullColumns(SfQualityMonitorRelease saved)
    {
        assertNotNull(saved.getProjectName(), "project_name 非空约束");
        assertNotNull(saved.getContractNo(), "contract_no 非空约束");
        assertNotNull(saved.getPurchasePackageNo(), "purchase_package_no 非空约束");
        assertNotNull(saved.getBoxNo(), "box_no 非空约束");
        assertNotNull(saved.getSupplier(), "supplier 非空约束");
        assertNotNull(saved.getManufacturer(), "manufacturer 非空约束");
    }
}
