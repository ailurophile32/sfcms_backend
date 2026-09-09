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
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.ExportViewSnapshot;
import com.liangyu.system.domain.vo.SfInternalWitnessPlanCurrentViewExportRequest;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.service.ISfDictDataService;

/**
 * 厂内见证计划当前视图导出公开行为测试。
 *
 * 功能职责：验证当前显示列、显示值转换和页面列宽生成的 Excel 行为。
 * 输入：强类型当前视图请求和模拟的厂内见证计划快照。
 * 输出：按屏幕顺序生成的 Excel 表头、展示值和近似列宽。
 * 约束：不连接数据库，不改变原25列业务完整导出契约。
 */
class SfInternalWitnessPlanCurrentViewExportServiceTest
{
    private SfInternalWitnessPlanServiceImpl service;

    private SfInternalWitnessPlanMapper mapper;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfInternalWitnessPlanServiceImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(service,
            "currentViewExportColumnTitleResolver",
            new CurrentViewExportColumnTitleResolver(mock(
                com.liangyu.system.service.ISysTableColumnPreferenceService.class)));
        mapper = mock(SfInternalWitnessPlanMapper.class);
        ISfDictDataService dictService = mock(ISfDictDataService.class);
        setField("internalWitnessPlanMapper", mapper);
        setField("dictDataService", dictService);
        when(dictService.selectDictDataByDictType("agreement_status"))
            .thenReturn(List.of(dict("0", "监造协议已签订")));
        when(dictService.selectDictDataByDictType("plan_process"))
            .thenReturn(List.of(dict("assembly", "装配")));
        when(dictService.selectDictDataByDictType("witness_point"))
            .thenReturn(List.of(dict("W", "见证点W")));
    }

    @Test
    void exportsRequestedColumnsInScreenOrderWithDisplayLabels() throws Exception
    {
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setPlanId(7L);
        plan.setJobNo("GJ-001");
        plan.setPlanBasis(0);
        plan.setPlanProcessValue("assembly");
        plan.setWitnessPointValue("W");
        plan.setPlannedWitnessDate(new Date(1_700_000_000_000L));
        plan.setSourceType(1);
        plan.setPlanStatus(2);
        when(mapper.selectInternalWitnessPlanList(any(SfInternalWitnessPlan.class))).thenReturn(List.of(plan));

        SfInternalWitnessPlanCurrentViewExportRequest request = new SfInternalWitnessPlanCurrentViewExportRequest();
        request.setScope(CurrentViewExportScope.ALL);
        ExportViewSnapshot view = new ExportViewSnapshot();
        view.setTableName("plan-internal-witness-plan");
        view.setColumns(List.of(
            column("sourceType", 240),
            column("planBasis", 180),
            column("planProcessValue", 160),
            column("witnessPointValue", 140),
            column("plannedWitnessDate", 130),
            column("planStatus", 120)));
        request.setView(view);
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request);

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("厂内见证计划当前列表");
            assertEquals("来源类型", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("计划依据类型", sheet.getRow(0).getCell(1).getStringCellValue());
            assertEquals("调度计划", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("监造协议已签订", sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals("装配", sheet.getRow(1).getCell(2).getStringCellValue());
            assertEquals("见证点W", sheet.getRow(1).getCell(3).getStringCellValue());
            assertEquals("2023-11-15", sheet.getRow(1).getCell(4).getStringCellValue());
            assertEquals("待发通知单", sheet.getRow(1).getCell(5).getStringCellValue());
            assertTrue(sheet.getColumnWidth(0) > sheet.getColumnWidth(5));
        }
    }

    @Test
    void selectedIdsAreSortedAndMissingIdFailsTheWholeExport() throws Exception
    {
        SfInternalWitnessPlan second = new SfInternalWitnessPlan();
        second.setPlanId(7L);
        second.setJobNo("B-002");
        second.setPlanStatus(0);
        SfInternalWitnessPlan first = new SfInternalWitnessPlan();
        first.setPlanId(8L);
        first.setJobNo("A-001");
        first.setPlanStatus(0);
        when(mapper.selectInternalWitnessPlanList(any(SfInternalWitnessPlan.class)))
            .thenReturn(List.of(second, first));

        SfInternalWitnessPlanCurrentViewExportRequest request = request(CurrentViewExportScope.SELECTED,
            List.of(column("jobNo", 150)));
        request.setPlanIds(List.of(7L, 8L));
        request.setOrderByColumn("jobNo");
        request.setIsAsc("ascending");
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request);

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("厂内见证计划当前列表");
            assertEquals("A-001", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("B-002", sheet.getRow(2).getCell(0).getStringCellValue());
        }

        request.setPlanIds(List.of(7L, 99L));
        when(mapper.selectInternalWitnessPlanList(any(SfInternalWitnessPlan.class)))
            .thenReturn(List.of(second));
        ServiceException exception = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new MockHttpServletResponse(), request));
        assertEquals("厂内见证计划ID 99 不存在或已失效", exception.getMessage());
    }

    @Test
    void rejectsUnregisteredColumnInvalidWidthAndUnsupportedSort()
    {
        SfInternalWitnessPlanCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            List.of(column("action", 150)));
        assertEquals("当前视图包含未注册或不可导出的列：action",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), request)).getMessage());

        request.getView().setColumns(List.of(column("jobNo", 79)));
        assertEquals("列宽必须在80到2000像素之间：jobNo",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), request)).getMessage());

        request.getView().setColumns(List.of(column("jobNo", 150)));
        request.setIsAsc("descending");
        assertEquals("排序方向必须与排序字段同时提交",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), request)).getMessage());

        request.setOrderByColumn("action");
        request.setIsAsc(null);
        when(mapper.selectInternalWitnessPlanList(any(SfInternalWitnessPlan.class)))
            .thenReturn(List.of(new SfInternalWitnessPlan()));
        assertEquals("当前列表不支持排序字段：action",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), request)).getMessage());
    }

    private SfInternalWitnessPlanCurrentViewExportRequest request(CurrentViewExportScope scope,
            List<ExportViewColumn> columns)
    {
        SfInternalWitnessPlanCurrentViewExportRequest request = new SfInternalWitnessPlanCurrentViewExportRequest();
        request.setScope(scope);
        ExportViewSnapshot view = new ExportViewSnapshot();
        view.setTableName("plan-internal-witness-plan");
        view.setColumns(columns);
        request.setView(view);
        return request;
    }

    private ExportViewColumn column(String key, int width)
    {
        ExportViewColumn column = new ExportViewColumn();
        column.setColumnKey(key);
        column.setWidth(width);
        return column;
    }

    private SfDictData dict(String value, String label)
    {
        SfDictData data = new SfDictData();
        data.setDictValue(value);
        data.setDictLabel(label);
        data.setStatus("0");
        return data;
    }

    private void setField(String name, Object value) throws Exception
    {
        Field field = SfInternalWitnessPlanServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }
}
