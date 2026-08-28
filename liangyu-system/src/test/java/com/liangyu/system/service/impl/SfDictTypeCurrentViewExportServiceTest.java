package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.text.SimpleDateFormat;
import java.util.List;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletResponse;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDictRef;
import com.liangyu.system.domain.SfDictType;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.ExportViewSnapshot;
import com.liangyu.system.domain.vo.SfDictTypeCurrentViewExportRequest;
import com.liangyu.system.mapper.SfDictDataMapper;
import com.liangyu.system.mapper.SfDictTypeMapper;

/**
 * 业务数据字典类型主列表当前视图导出 Service 测试。
 *
 * 功能职责：验证筛选、列顺序、页面显示值、所选原子失败和非法列校验。
 * 输入：业务字典类型查询结果、引用页面和当前视图请求。
 * 输出：动态 Excel 或明确 ServiceException。
 * 约束：不连接数据库，不导出或修改 SfDictData 字典项明细。
 */
class SfDictTypeCurrentViewExportServiceTest
{
    private SfDictTypeServiceImpl service;

    private SfDictTypeMapper mapper;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfDictTypeServiceImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(service,
            "currentViewExportColumnTitleResolver",
            new CurrentViewExportColumnTitleResolver(mock(
                com.liangyu.system.service.ISysTableColumnPreferenceService.class)));
        mapper = mock(SfDictTypeMapper.class);
        setField("dictTypeMapper", mapper);
        setField("dictDataMapper", mock(SfDictDataMapper.class));
        when(mapper.selectRefsByDictIds(any())).thenReturn(List.of());
    }

    @Test
    void allExportUsesFiltersAndPageDisplayValues() throws Exception
    {
        SfDictTypeCurrentViewExportRequest request = request(CurrentViewExportScope.ALL, List.of(
            column("dictName", 180), column("dataCountText", 100), column("refPages", 220),
            column("status", 110), column("updateTime", 180)));
        request.setMenuId(18L);
        request.setDictName("见证");
        request.setDictType("witness");
        request.setStatus("0");
        request.setFilter("页面");
        request.setBeginTime("2026-08-01");
        request.setEndTime("2026-08-21");

        SfDictType row = dict(7L, "旧见证点名称", "witness_point");
        row.setDataCount(5);
        row.setEnabledDataCount(3);
        row.setStatus(null);
        row.setUpdateTime(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse("2026-08-21 09:30:00"));
        when(mapper.selectDictTypeList(any(SfDictType.class))).thenReturn(List.of(row));
        when(mapper.selectRefsByDictIds(any())).thenReturn(List.of(
            ref(7L, "生产调度计划"), ref(7L, "生产调度计划"), ref(7L, "核电质量计划")));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(new SfDictType(), response, request);

        ArgumentCaptor<SfDictType> captor = ArgumentCaptor.forClass(SfDictType.class);
        org.mockito.Mockito.verify(mapper).selectDictTypeList(captor.capture());
        SfDictType query = captor.getValue();
        assertEquals(18L, query.getMenuId());
        assertEquals("见证", query.getDictName());
        assertEquals("witness", query.getDictType());
        assertEquals("0", query.getStatus());
        assertEquals("页面", query.getFilter());
        assertEquals("2026-08-01", query.getParams().get("beginTime"));
        assertEquals("2026-08-21", query.getParams().get("endTime"));

        try (Workbook workbook = WorkbookFactory.create(
                new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            var sheet = workbook.getSheetAt(0);
            assertEquals("字典名称", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("字典项数", sheet.getRow(0).getCell(1).getStringCellValue());
            assertEquals("引用页面", sheet.getRow(0).getCell(2).getStringCellValue());
            assertEquals("见证点", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("3 / 5", sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals("生产调度计划、核电质量计划", sheet.getRow(1).getCell(2).getStringCellValue());
            assertEquals("启用", sheet.getRow(1).getCell(3).getStringCellValue());
            assertEquals("2026-08-21 09:30:00", sheet.getRow(1).getCell(4).getStringCellValue());
        }
    }

    @Test
    void emptyStatusExportsAsEnabled() throws Exception
    {
        SfDictTypeCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            List.of(column("status", 110)));
        SfDictType row = dict(7L, "空状态字典", "empty_status");
        row.setStatus("");
        when(mapper.selectDictTypeList(any(SfDictType.class))).thenReturn(List.of(row));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(new SfDictType(), response, request);

        try (Workbook workbook = WorkbookFactory.create(
                new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            assertEquals("启用", workbook.getSheetAt(0).getRow(1).getCell(0).getStringCellValue());
        }
    }

    @Test
    void selectedExportKeepsRequestedIdsAndMissingIdFailsWholeExport() throws Exception
    {
        SfDictTypeCurrentViewExportRequest request = request(CurrentViewExportScope.SELECTED,
            List.of(column("dictName", 180)));
        request.setDictIds(List.of(9L, 7L));
        SfDictType first = dict(7L, "计划工序", "plan_process");
        SfDictType second = dict(9L, "质量状态", "quality_status");
        when(mapper.selectDictTypeList(any(SfDictType.class))).thenReturn(List.of(first, second));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(new SfDictType(), response, request);

        ArgumentCaptor<SfDictType> captor = ArgumentCaptor.forClass(SfDictType.class);
        org.mockito.Mockito.verify(mapper).selectDictTypeList(captor.capture());
        assertEquals(List.of(9L, 7L), captor.getValue().getParams().get("exportDictIds"));
        try (Workbook workbook = WorkbookFactory.create(
                new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            var sheet = workbook.getSheetAt(0);
            assertEquals("质量状态", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("作业计划工序", sheet.getRow(2).getCell(0).getStringCellValue());
        }

        when(mapper.selectDictTypeList(any(SfDictType.class))).thenReturn(List.of(first));
        ServiceException missing = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SfDictType(), new MockHttpServletResponse(), request));
        assertEquals("业务数据字典ID 9 不存在或不可导出", missing.getMessage());
    }

    @Test
    void duplicateSelectedDictIdFailsWholeExport()
    {
        SfDictTypeCurrentViewExportRequest request = request(CurrentViewExportScope.SELECTED,
            List.of(column("dictName", 180)));
        request.setDictIds(List.of(7L, 7L));

        ServiceException exception = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SfDictType(), new MockHttpServletResponse(), request));

        assertEquals("业务数据字典ID存在重复值：7", exception.getMessage());
    }

    @Test
    void rejectsTechnicalOrItemColumnInvalidWidthAndInvalidSortDirection()
    {
        SfDictTypeCurrentViewExportRequest technicalColumn = request(CurrentViewExportScope.ALL,
            List.of(column("dictId", 120)));
        ServiceException columnException = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SfDictType(), new MockHttpServletResponse(), technicalColumn));
        assertEquals("当前视图包含未注册或不可导出的列：dictId", columnException.getMessage());

        SfDictTypeCurrentViewExportRequest itemColumn = request(CurrentViewExportScope.ALL,
            List.of(column("dictLabel", 120)));
        ServiceException itemColumnException = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SfDictType(), new MockHttpServletResponse(), itemColumn));
        assertEquals("当前视图包含未注册或不可导出的列：dictLabel", itemColumnException.getMessage());

        SfDictTypeCurrentViewExportRequest invalidWidth = request(CurrentViewExportScope.ALL,
            List.of(column("dictName", 40)));
        ServiceException widthException = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SfDictType(), new MockHttpServletResponse(), invalidWidth));
        assertEquals("列宽必须在80到2000像素之间：dictName", widthException.getMessage());

        SfDictTypeCurrentViewExportRequest invalidSort = request(CurrentViewExportScope.ALL,
            List.of(column("dictName", 180)));
        invalidSort.setOrderByColumn("dictName");
        invalidSort.setIsAsc("sideways");
        when(mapper.selectDictTypeList(any(SfDictType.class)))
            .thenReturn(List.of(dict(7L, "见证点", "witness_point")));
        ServiceException sortException = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SfDictType(), new MockHttpServletResponse(), invalidSort));
        assertEquals("当前列表不支持排序方向：sideways", sortException.getMessage());
    }

    @Test
    void emptyAllResultFailsWithoutCreatingWorkbook()
    {
        when(mapper.selectDictTypeList(any(SfDictType.class))).thenReturn(List.of());
        SfDictTypeCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            List.of(column("dictName", 180)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        ServiceException exception = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SfDictType(), response, request));

        assertEquals("当前筛选条件下没有可导出的业务数据字典", exception.getMessage());
        assertEquals(0, response.getContentAsByteArray().length);
    }

    private SfDictTypeCurrentViewExportRequest request(CurrentViewExportScope scope,
            List<ExportViewColumn> columns)
    {
        SfDictTypeCurrentViewExportRequest request = new SfDictTypeCurrentViewExportRequest();
        request.setScope(scope);
        ExportViewSnapshot view = new ExportViewSnapshot();
        view.setTableName("system-business-dict");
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

    private SfDictType dict(Long id, String name, String type)
    {
        SfDictType dict = new SfDictType();
        dict.setDictId(id);
        dict.setDictName(name);
        dict.setDictType(type);
        return dict;
    }

    private SfDictRef ref(Long dictId, String menuName)
    {
        SfDictRef ref = new SfDictRef();
        ref.setDictId(dictId);
        ref.setMenuName(menuName);
        return ref;
    }

    private void setField(String name, Object value) throws Exception
    {
        Field field = SfDictTypeServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }
}
