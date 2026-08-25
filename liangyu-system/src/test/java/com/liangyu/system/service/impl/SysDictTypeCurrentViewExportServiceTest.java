package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.text.SimpleDateFormat;
import java.util.List;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletResponse;
import com.liangyu.common.core.domain.entity.SysDictType;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.ExportViewSnapshot;
import com.liangyu.system.domain.vo.SysDictTypeCurrentViewExportRequest;
import com.liangyu.system.mapper.SysDictTypeMapper;

/**
 * 数据字典类型主列表当前视图导出公开行为测试。
 *
 * 功能职责：验证当前列顺序、页面显示值、筛选日期、选择原子性和列宽。
 * 输入：强类型当前视图请求和模拟字典类型列表。
 * 输出：按屏幕顺序生成的 Excel 或明确失败信息。
 * 约束：不连接数据库，不导出或修改字典项明细。
 */
class SysDictTypeCurrentViewExportServiceTest
{
    private SysDictTypeServiceImpl service;

    private SysDictTypeMapper mapper;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SysDictTypeServiceImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(service,
            "currentViewExportColumnTitleResolver",
            new CurrentViewExportColumnTitleResolver(mock(
                com.liangyu.system.service.ISysTableColumnPreferenceService.class)));
        mapper = mock(SysDictTypeMapper.class);
        setField("dictTypeMapper", mapper);
    }

    @Test
    void exportsRequestedColumnsWithPageDisplayValuesAndFilters() throws Exception
    {
        SysDictType dict = dict(7L, "业务状态", "business_status");
        dict.setStatus("0");
        dict.setRemark("业务状态字典");
        dict.setCreateTime(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse("2026-08-20 10:20:30"));
        when(mapper.selectDictTypeList(any(SysDictType.class))).thenReturn(List.of(dict));

        SysDictTypeCurrentViewExportRequest request = request(CurrentViewExportScope.ALL, List.of(
            column("dictName", 240), column("status", 90), column("remark", 200),
            column("createTime", 180), column("dictId", 110)));
        request.setDictName("状态");
        request.setDictType("business_");
        request.setStatus("0");
        request.setFilter("业务");
        request.setBeginTime("2026-08-01");
        request.setEndTime("2026-08-21");
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(new SysDictType(), response, request);

        ArgumentCaptor<SysDictType> queryCaptor = ArgumentCaptor.forClass(SysDictType.class);
        verify(mapper).selectDictTypeList(queryCaptor.capture());
        SysDictType query = queryCaptor.getValue();
        assertEquals("状态", query.getDictName());
        assertEquals("business_", query.getDictType());
        assertEquals("0", query.getStatus());
        assertEquals("业务", query.getFilter());
        assertEquals("2026-08-01", query.getParams().get("beginTime"));
        assertEquals("2026-08-21", query.getParams().get("endTime"));
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("数据字典类型当前列表");
            assertEquals("字典名称", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("业务状态", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("启用", sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals("业务状态字典", sheet.getRow(1).getCell(2).getStringCellValue());
            assertEquals("2026-08-20 10:20:30", sheet.getRow(1).getCell(3).getStringCellValue());
            assertEquals(CellType.NUMERIC, sheet.getRow(1).getCell(4).getCellType());
            assertEquals(7D, sheet.getRow(1).getCell(4).getNumericCellValue());
            assertTrue(sheet.getColumnWidth(0) > sheet.getColumnWidth(1));
        }
    }

    @Test
    void selectedExportKeepsRequestedOrderAndRejectsMissingOrRemovedType() throws Exception
    {
        SysDictType first = dict(9L, "质量状态", "quality_status");
        SysDictType second = dict(7L, "计划状态", "plan_status");
        when(mapper.selectDictTypeList(any(SysDictType.class))).thenReturn(List.of(second, first));
        SysDictTypeCurrentViewExportRequest request = request(CurrentViewExportScope.SELECTED,
            List.of(column("dictName", 180)));
        request.setDictIds(List.of(9L, 7L));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(new SysDictType(), response, request);
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("数据字典类型当前列表");
            assertEquals("质量状态", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("计划状态", sheet.getRow(2).getCell(0).getStringCellValue());
        }

        when(mapper.selectDictTypeList(any(SysDictType.class))).thenReturn(List.of(first));
        ServiceException missing = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SysDictType(), new MockHttpServletResponse(), request));
        assertEquals("字典类型ID 7 不存在或不可导出", missing.getMessage());

        SysDictType removed = dict(7L, "系统任务状态", "sys_job_status");
        when(mapper.selectDictTypeList(any(SysDictType.class))).thenReturn(List.of(first, removed));
        ServiceException filtered = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SysDictType(), new MockHttpServletResponse(), request));
        assertEquals("字典类型ID 7 不存在或不可导出", filtered.getMessage());
    }

    @Test
    void duplicateSelectedDictIdFailsWholeExport()
    {
        SysDictTypeCurrentViewExportRequest request = request(CurrentViewExportScope.SELECTED,
            List.of(column("dictName", 180)));
        request.setDictIds(List.of(7L, 7L));

        ServiceException exception = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SysDictType(), new MockHttpServletResponse(), request));

        assertEquals("字典类型ID存在重复值：7", exception.getMessage());
    }

    @Test
    void rejectsDictItemColumnInvalidWidthAndInvalidSortDirection()
    {
        SysDictTypeCurrentViewExportRequest dictItemColumn = request(CurrentViewExportScope.ALL,
            List.of(column("dictLabel", 120)));
        ServiceException columnException = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SysDictType(), new MockHttpServletResponse(), dictItemColumn));
        assertEquals("当前视图包含未注册或不可导出的列：dictLabel", columnException.getMessage());

        SysDictTypeCurrentViewExportRequest invalidWidth = request(CurrentViewExportScope.ALL,
            List.of(column("dictName", 40)));
        ServiceException widthException = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SysDictType(), new MockHttpServletResponse(), invalidWidth));
        assertEquals("列宽必须在80到2000像素之间：dictName", widthException.getMessage());

        SysDictTypeCurrentViewExportRequest invalidSort = request(CurrentViewExportScope.ALL,
            List.of(column("dictName", 180)));
        invalidSort.setOrderByColumn("dictName");
        invalidSort.setIsAsc("sideways");
        when(mapper.selectDictTypeList(any(SysDictType.class)))
            .thenReturn(List.of(dict(7L, "计划状态", "plan_status")));
        ServiceException sortException = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SysDictType(), new MockHttpServletResponse(), invalidSort));
        assertEquals("当前列表不支持排序方向：sideways", sortException.getMessage());
    }

    @Test
    void emptyAllResultFailsWithoutCreatingWorkbook()
    {
        when(mapper.selectDictTypeList(any(SysDictType.class))).thenReturn(List.of());
        SysDictTypeCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            List.of(column("dictName", 180)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        ServiceException exception = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SysDictType(), response, request));

        assertEquals("当前筛选条件下没有可导出的字典类型", exception.getMessage());
        assertEquals(0, response.getContentAsByteArray().length);
    }

    private SysDictTypeCurrentViewExportRequest request(CurrentViewExportScope scope,
            List<ExportViewColumn> columns)
    {
        SysDictTypeCurrentViewExportRequest request = new SysDictTypeCurrentViewExportRequest();
        request.setScope(scope);
        ExportViewSnapshot view = new ExportViewSnapshot();
        view.setTableName("system-dict");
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

    private SysDictType dict(Long id, String name, String type)
    {
        SysDictType dict = new SysDictType();
        dict.setDictId(id);
        dict.setDictName(name);
        dict.setDictType(type);
        return dict;
    }

    private void setField(String name, Object value) throws Exception
    {
        Field field = SysDictTypeServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }
}
