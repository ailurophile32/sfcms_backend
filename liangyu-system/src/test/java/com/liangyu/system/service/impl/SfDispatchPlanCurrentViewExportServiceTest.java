package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDispatchPlan;
import com.liangyu.system.domain.SfDispatchPlanDetail;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.ExportViewSnapshot;
import com.liangyu.system.domain.vo.SfDispatchPlanCurrentViewExportRequest;
import com.liangyu.system.mapper.SfDispatchImportLogMapper;
import com.liangyu.system.mapper.SfDispatchPlanMapper;
import com.liangyu.system.service.ISfDictDataService;

/**
 * 生产调度当前视图导出公开行为测试。
 *
 * 功能职责：验证主列表动态列顺序、明细范围和所选 ID 原子失败。
 * 输入：强类型当前视图请求、模拟计划及制造作业计划明细。
 * 输出：Excel 表头和数据，或明确的参数异常。
 * 约束：不连接数据库，不测试私有辅助方法。
 */
class SfDispatchPlanCurrentViewExportServiceTest
{
    private SfDispatchPlanServiceImpl service;

    private SfDispatchPlanMapper mapper;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfDispatchPlanServiceImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(service,
            "currentViewExportColumnTitleResolver",
            new CurrentViewExportColumnTitleResolver(mock(
                com.liangyu.system.service.ISysTableColumnPreferenceService.class)));
        mapper = mock(SfDispatchPlanMapper.class);
        ISfDictDataService dictService = mock(ISfDictDataService.class);
        setField("dispatchPlanMapper", mapper);
        setField("importLogMapper", mock(SfDispatchImportLogMapper.class));
        setField("dictDataService", dictService);
        SfDictData workArea = new SfDictData();
        workArea.setDictValue("1");
        workArea.setDictLabel("试装");
        workArea.setStatus("0");
        when(dictService.selectDictDataByDictType("work_area")).thenReturn(List.of(workArea));
    }

    @Test
    @SuppressWarnings("unchecked")
    void importMetaUsesComponentHeaderAndKeepsLegacyProductionLineAlias()
    {
        Map<String, Object> meta = service.selectDispatchPlanMeta();
        Map<String, Object> excel = (Map<String, Object>) meta.get("excel");
        List<Map<String, Object>> sheets = (List<Map<String, Object>>) excel.get("sheets");
        List<Map<String, Object>> headers = (List<Map<String, Object>>) sheets.get(0).get("headers");
        Map<String, Object> component = headers.stream()
            .filter(item -> "productionLine".equals(item.get("field"))).findFirst().orElseThrow();

        assertEquals("部件名称", component.get("label"));
        assertEquals(List.of("部件名称", "部件", "条线"), component.get("aliases"));
    }

    @Test
    void mainListExportsRequestedColumnsInOrder() throws Exception
    {
        SfDispatchPlan plan = new SfDispatchPlan();
        plan.setPlanId(7L);
        plan.setPlanCycle("2026-08");
        plan.setMeetingTitle("八月调度会");
        plan.setSourceFileName("dispatch.xlsx");
        plan.setManufacturingPlanCount(3);
        plan.setCreateTime(new Date(1_700_000_000_000L));
        when(mapper.selectDispatchPlanList(any(SfDispatchPlan.class))).thenReturn(List.of(plan));
        SfDispatchPlanCurrentViewExportRequest request = request(
            CurrentViewExportScope.ALL,
            "plan-production-schedule",
            List.of(column("meetingTitle", 300), column("planCycle", 140)));
        request.setPlanCycle("2026-08");
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request);

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("生产调度计划当前列表");
            assertEquals("纪要标题", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("调度日期", sheet.getRow(0).getCell(1).getStringCellValue());
            assertEquals("八月调度会", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("2026-08", sheet.getRow(1).getCell(1).getStringCellValue());
            assertTrue(sheet.getColumnWidth(0) > sheet.getColumnWidth(1));
        }
    }

    @Test
    void mainSelectedExportsRowsUsingCurrentSort() throws Exception
    {
        SfDispatchPlan first = plan(1L);
        first.setMeetingTitle("B计划");
        SfDispatchPlan second = plan(2L);
        second.setMeetingTitle("A计划");
        when(mapper.selectDispatchPlanList(any(SfDispatchPlan.class))).thenReturn(List.of(first, second));
        SfDispatchPlanCurrentViewExportRequest request = request(
            CurrentViewExportScope.SELECTED,
            "plan-production-schedule",
            List.of(column("meetingTitle", 300)));
        request.setPlanIds(List.of(1L, 2L));
        request.setOrderByColumn("meetingTitle");
        request.setIsAsc("ascending");
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request);

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("生产调度计划当前列表");
            assertEquals("A计划", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("B计划", sheet.getRow(2).getCell(0).getStringCellValue());
        }
    }

    @Test
    void descendingSortKeepsNullValuesLastForMainAndDetail() throws Exception
    {
        SfDispatchPlan nullTitle = plan(1L);
        SfDispatchPlan titleB = plan(2L);
        titleB.setMeetingTitle("B计划");
        SfDispatchPlan titleA = plan(3L);
        titleA.setMeetingTitle("A计划");
        when(mapper.selectDispatchPlanList(any(SfDispatchPlan.class)))
            .thenReturn(List.of(nullTitle, titleB, titleA));
        SfDispatchPlanCurrentViewExportRequest mainRequest = request(
            CurrentViewExportScope.SELECTED,
            "plan-production-schedule",
            List.of(column("meetingTitle", 300)));
        mainRequest.setPlanIds(List.of(1L, 2L, 3L));
        mainRequest.setOrderByColumn("meetingTitle");
        mainRequest.setIsAsc("descending");
        MockHttpServletResponse mainResponse = new MockHttpServletResponse();

        service.exportCurrentView(mainResponse, mainRequest);

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(mainResponse.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("生产调度计划当前列表");
            assertEquals("B计划", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("A计划", sheet.getRow(2).getCell(0).getStringCellValue());
            assertEquals("", sheet.getRow(3).getCell(0).getStringCellValue());
        }

        when(mapper.selectDispatchPlanById(7L)).thenReturn(plan(7L));
        when(mapper.selectDispatchPlanDetailList(any(SfDispatchPlanDetail.class)))
            .thenReturn(List.of(detail(72L, 7L, "B-002"), detail(73L, 7L, "A-001"),
                detail(71L, 7L, null)));
        SfDispatchPlanCurrentViewExportRequest detailRequest = request(
            CurrentViewExportScope.SELECTED,
            "plan-production-schedule-detail",
            List.of(column("jobNo", 150)));
        detailRequest.setPlanId(7L);
        detailRequest.setDetailIds(List.of(71L, 72L, 73L));
        detailRequest.setOrderByColumn("jobNo");
        detailRequest.setIsAsc("descending");
        MockHttpServletResponse detailResponse = new MockHttpServletResponse();

        service.exportCurrentView(detailResponse, detailRequest);

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(detailResponse.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("制造作业计划当前明细");
            assertEquals("B-002", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("A-001", sheet.getRow(2).getCell(0).getStringCellValue());
            assertEquals("", sheet.getRow(3).getCell(0).getStringCellValue());
        }
    }

    @Test
    void rejectsInvalidSortDirectionBeforeWritingExcel()
    {
        when(mapper.selectDispatchPlanList(any(SfDispatchPlan.class))).thenReturn(List.of(plan(7L)));
        SfDispatchPlanCurrentViewExportRequest request = request(
            CurrentViewExportScope.ALL,
            "plan-production-schedule",
            List.of(column("meetingTitle", 300)));
        request.setOrderByColumn("meetingTitle");
        request.setIsAsc("sideways");
        MockHttpServletResponse response = new MockHttpServletResponse();

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(response, request));

        assertEquals(400, error.getCode());
        assertTrue(error.getMessage().contains("不支持排序方向"));
        assertEquals(0, response.getContentAsByteArray().length);
    }

    @Test
    void detailAllExportsCurrentFiltersAndLabels() throws Exception
    {
        SfDispatchPlanDetail detail = detail(71L, 7L, "PS-001");
        when(mapper.selectDispatchPlanById(7L)).thenReturn(plan(7L));
        when(mapper.selectDispatchPlanDetailList(any(SfDispatchPlanDetail.class))).thenReturn(List.of(detail));
        SfDispatchPlanCurrentViewExportRequest request = request(
            CurrentViewExportScope.ALL,
            "plan-production-schedule-detail",
            List.of(column("jobNo", 150), column("witnessPlanStatus", 120), column("workArea", 140)));
        request.setPlanId(7L);
        request.setJobNo("PS-001");
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request);

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("制造作业计划当前明细");
            assertEquals("项目工号", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("见证状态", sheet.getRow(0).getCell(1).getStringCellValue());
            assertEquals("工区", sheet.getRow(0).getCell(2).getStringCellValue());
            assertEquals("PS-001", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("-", sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals("试装", sheet.getRow(1).getCell(2).getStringCellValue());
        }
    }

    @Test
    void detailSelectedExportsRowsUsingCurrentSort() throws Exception
    {
        when(mapper.selectDispatchPlanById(7L)).thenReturn(plan(7L));
        when(mapper.selectDispatchPlanDetailList(any(SfDispatchPlanDetail.class)))
            .thenReturn(List.of(detail(72L, 7L, "A-001"), detail(71L, 7L, "B-002")));
        SfDispatchPlanCurrentViewExportRequest request = request(
            CurrentViewExportScope.SELECTED,
            "plan-production-schedule-detail",
            List.of(column("jobNo", 150)));
        request.setPlanId(7L);
        request.setDetailIds(List.of(71L, 72L));
        request.setOrderByColumn("jobNo");
        request.setIsAsc("ascending");
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request);

        org.mockito.Mockito.verify(mapper).selectDispatchPlanDetailList(
            org.mockito.ArgumentMatchers.argThat(query ->
                "jobNo".equals(query.getParams().get("detailOrderColumn"))
                    && Boolean.FALSE.equals(query.getParams().get("detailOrderDescending"))));

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("制造作业计划当前明细");
            assertEquals("A-001", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("B-002", sheet.getRow(2).getCell(0).getStringCellValue());
        }
    }

    /** 没有显式排序时沿用 Mapper 默认顺序，反向勾选不得改变输出顺序。 */
    @Test
    void detailSelectedKeepsDatabaseDefaultOrder() throws Exception
    {
        when(mapper.selectDispatchPlanById(7L)).thenReturn(plan(7L));
        when(mapper.selectDispatchPlanDetailList(any(SfDispatchPlanDetail.class)))
            .thenReturn(List.of(detail(71L, 7L, "A-001"), detail(72L, 7L, "B-002")));
        SfDispatchPlanCurrentViewExportRequest request = request(CurrentViewExportScope.SELECTED,
            "plan-production-schedule-detail", List.of(column("jobNo", 150)));
        request.setPlanId(7L);
        request.setDetailIds(List.of(72L, 71L));
        MockHttpServletResponse response = new MockHttpServletResponse();
        service.exportCurrentView(response, request);
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            assertEquals("A-001", workbook.getSheet("制造作业计划当前明细").getRow(1).getCell(0).getStringCellValue());
        }
    }

    @Test
    void detailSelectedFailsAtomicallyWhenAnyIdBelongsToAnotherPlan()
    {
        when(mapper.selectDispatchPlanById(7L)).thenReturn(plan(7L));
        when(mapper.selectDispatchPlanDetailList(any(SfDispatchPlanDetail.class)))
            .thenReturn(List.of(detail(71L, 7L, "PS-001"), detail(81L, 8L, "PS-002")));
        SfDispatchPlanCurrentViewExportRequest request = request(
            CurrentViewExportScope.SELECTED,
            "plan-production-schedule-detail",
            List.of(column("jobNo", 150)));
        request.setPlanId(7L);
        request.setDetailIds(List.of(71L, 81L));
        MockHttpServletResponse response = new MockHttpServletResponse();

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(response, request));

        assertEquals(400, error.getCode());
        assertTrue(error.getMessage().contains("不属于当前生产调度计划"));
        assertEquals(0, response.getContentAsByteArray().length);
    }

    @Test
    void rejectsUnknownOrDuplicateColumnsBeforeWritingExcel()
    {
        SfDispatchPlanCurrentViewExportRequest request = request(
            CurrentViewExportScope.ALL,
            "plan-production-schedule",
            List.of(column("planCycle", 140), column("planCycle", 160)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(response, request));

        assertEquals(400, error.getCode());
        assertTrue(error.getMessage().contains("重复"));
        assertEquals(0, response.getContentAsByteArray().length);
    }

    @Test
    void rejectsRemovedSummaryCountColumnsBeforeWritingExcel()
    {
        SfDispatchPlanCurrentViewExportRequest request = request(
            CurrentViewExportScope.ALL,
            "plan-production-schedule",
            List.of(column("actionItemCount", 120)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(response, request));

        assertEquals(400, error.getCode());
        assertTrue(error.getMessage().contains("未注册或不可导出"));
        assertEquals(0, response.getContentAsByteArray().length);
    }

    @Test
    void rejectsUnknownSortFieldBeforeWritingExcel()
    {
        when(mapper.selectDispatchPlanList(any(SfDispatchPlan.class))).thenReturn(List.of(plan(7L)));
        SfDispatchPlanCurrentViewExportRequest request = request(
            CurrentViewExportScope.ALL,
            "plan-production-schedule",
            List.of(column("planCycle", 140)));
        request.setOrderByColumn("unexpectedSort");
        MockHttpServletResponse response = new MockHttpServletResponse();

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(response, request));

        assertEquals(400, error.getCode());
        assertTrue(error.getMessage().contains("不支持排序字段"));
        assertEquals(0, response.getContentAsByteArray().length);
    }

    private SfDispatchPlanCurrentViewExportRequest request(CurrentViewExportScope scope, String tableName,
        List<ExportViewColumn> columns)
    {
        SfDispatchPlanCurrentViewExportRequest request = new SfDispatchPlanCurrentViewExportRequest();
        request.setScope(scope);
        ExportViewSnapshot view = new ExportViewSnapshot();
        view.setTableName(tableName);
        view.setColumns(columns);
        request.setView(view);
        return request;
    }

    private ExportViewColumn column(String key, Integer width)
    {
        ExportViewColumn column = new ExportViewColumn();
        column.setColumnKey(key);
        column.setWidth(width);
        return column;
    }

    private SfDispatchPlan plan(Long planId)
    {
        SfDispatchPlan plan = new SfDispatchPlan();
        plan.setPlanId(planId);
        return plan;
    }

    private SfDispatchPlanDetail detail(Long detailId, Long planId, String jobNo)
    {
        SfDispatchPlanDetail detail = new SfDispatchPlanDetail();
        detail.setDetailId(detailId);
        detail.setPlanId(planId);
        detail.setJobNo(jobNo);
        detail.setProcessName("装配");
        detail.setPlanStartDate(new Date(1_700_000_000_000L));
        detail.setPlanFinishDate(new Date(1_700_086_400_000L));
        detail.setWitnessPlanStatus(0);
        detail.setWorkArea("1");
        return detail;
    }

    private void setField(String name, Object value) throws Exception
    {
        Field field = SfDispatchPlanServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }
}
