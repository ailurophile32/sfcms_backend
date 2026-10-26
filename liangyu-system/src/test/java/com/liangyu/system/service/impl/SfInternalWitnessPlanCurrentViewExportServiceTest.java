package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.util.List;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.ExportViewSnapshot;
import com.liangyu.system.domain.vo.SfInternalWitnessPlanCurrentViewExportRequest;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISysTableColumnPreferenceService;

/**
 * 厂内见证计划容量当前视图导出测试。
 *
 * 功能职责：验证容量派生结果使用列表同一规则进入动态 Excel。
 * 输入：标准工号、无法识别工号和只包含容量列的当前视图请求。
 * 输出：格式化 MW 文本或“未分类”。
 * 约束：不改变固定完整导出的既有列契约。
 */
class SfInternalWitnessPlanCurrentViewExportServiceTest
{
    private SfInternalWitnessPlanServiceImpl service;

    private SfInternalWitnessPlanMapper mapper;

    @BeforeEach
    void setUp()
    {
        service = new SfInternalWitnessPlanServiceImpl();
        mapper = mock(SfInternalWitnessPlanMapper.class);
        ISfDictDataService dictDataService = mock(ISfDictDataService.class);
        SfWitnessNoticeMapper witnessNoticeMapper = mock(SfWitnessNoticeMapper.class);
        when(dictDataService.selectDictDataByDictType(anyString())).thenReturn(List.of());
        when(witnessNoticeMapper.selectInternalPlanNoticeSummaries(any())).thenReturn(List.of());
        ReflectionTestUtils.setField(service, "internalWitnessPlanMapper", mapper);
        ReflectionTestUtils.setField(service, "dictDataService", dictDataService);
        ReflectionTestUtils.setField(service, "witnessNoticeMapper", witnessNoticeMapper);
        ReflectionTestUtils.setField(service, "sysUserMapper", mock(SysUserMapper.class));
        ReflectionTestUtils.setField(service, "currentViewExportColumnTitleResolver",
            new CurrentViewExportColumnTitleResolver(mock(ISysTableColumnPreferenceService.class)));
    }

    @Test
    void exportsDerivedCapacityAndUnclassifiedValue() throws Exception
    {
        SfInternalWitnessPlan standard = plan(1L, "B1000W30C164");
        SfInternalWitnessPlan custom = plan(2L, "SPECIAL-2026-001");
        when(mapper.selectInternalWitnessPlanList(any(SfInternalWitnessPlan.class)))
            .thenReturn(List.of(standard, custom));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request());

        assertEquals(1000, standard.getCapacityMw());
        assertNull(custom.getCapacityMw());
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            var sheet = workbook.getSheetAt(0);
            assertEquals("容量值", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("1000MW", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("未分类", sheet.getRow(2).getCell(0).getStringCellValue());
        }
    }

    private SfInternalWitnessPlanCurrentViewExportRequest request()
    {
        ExportViewColumn capacity = new ExportViewColumn();
        capacity.setColumnKey("capacityMw");
        capacity.setWidth(110);
        ExportViewSnapshot view = new ExportViewSnapshot();
        view.setTableName("plan-internal-witness-plan");
        view.setColumns(List.of(capacity));
        SfInternalWitnessPlanCurrentViewExportRequest request = new SfInternalWitnessPlanCurrentViewExportRequest();
        request.setScope(CurrentViewExportScope.ALL);
        request.setView(view);
        return request;
    }

    private SfInternalWitnessPlan plan(Long id, String jobNo)
    {
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setPlanId(id);
        plan.setJobNo(jobNo);
        return plan;
    }
}
