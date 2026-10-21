package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfComponentPlan;
import com.liangyu.system.domain.SfComponentPlanDetail;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.ExportViewSnapshot;
import com.liangyu.system.domain.vo.SfComponentPlanCurrentViewExportRequest;
import com.liangyu.system.mapper.SfComponentPlanMapper;
import com.liangyu.system.service.ISfDictDataService;

/**
 * 部套件计划当前视图导出和导入表头契约测试。
 *
 * 功能职责：验证主列表动态列、当前明细范围、导入表头兼容及所选 ID 原子失败。
 * 输入：强类型当前视图请求、模拟的月计划/工序明细或导入工作簿。
 * 输出：Excel 表头和数据，或明确的导出参数/导入表头异常。
 * 约束：不连接数据库，不改变原业务完整导出测试。
 */
class SfComponentPlanCurrentViewExportServiceTest
{
    private SfComponentPlanServiceImpl service;

    private SfComponentPlanMapper mapper;

    private com.liangyu.system.service.ISysTableColumnPreferenceService preferenceService;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfComponentPlanServiceImpl();
        preferenceService = mock(com.liangyu.system.service.ISysTableColumnPreferenceService.class);
        org.springframework.test.util.ReflectionTestUtils.setField(service,
            "currentViewExportColumnTitleResolver",
            new CurrentViewExportColumnTitleResolver(preferenceService));
        mapper = mock(SfComponentPlanMapper.class);
        ISfDictDataService dictService = mock(ISfDictDataService.class);
        setField("componentPlanMapper", mapper);
        setField("dictDataService", dictService);
        SfDictData workArea = new SfDictData();
        workArea.setDictValue("assembly");
        workArea.setDictLabel("装配工区");
        workArea.setStatus("0");
        when(dictService.selectDictDataByDictType("work_area")).thenReturn(List.of(workArea));
    }

    @Test
    @SuppressWarnings("unchecked")
    void importMetaRequiresProductTypeAndKeepsLegacyComponentNameHeader()
    {
        Map<String, Object> meta = service.selectComponentPlanMeta();
        Map<String, Object> excel = (Map<String, Object>) meta.get("excel");
        List<Map<String, Object>> headers = (List<Map<String, Object>>) excel.get("headers");
        Map<String, Object> productType = headers.stream()
            .filter(item -> "productType".equals(item.get("field"))).findFirst().orElseThrow();
        Map<String, Object> component = headers.stream()
            .filter(item -> "componentName".equals(item.get("field"))).findFirst().orElseThrow();

        assertEquals("产品类型", productType.get("label"));
        assertEquals(true, productType.get("required"));
        assertEquals("部件", component.get("label"));
        assertEquals(List.of("部件", "名称"), component.get("aliases"));
    }

    @Test
    void missingProductTypeHeaderReturnsExplicitImportError() throws Exception
    {
        byte[] workbookBytes;
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            var header = workbook.createSheet("部套件计划").createRow(0);
            List<String> labels = List.of("工号", "参考图号", "部件", "工序简述", "开工日期", "完工日期", "工区");
            for (int i = 0; i < labels.size(); i++)
            {
                header.createCell(i).setCellValue(labels.get(i));
            }
            workbook.write(output);
            workbookBytes = output.toByteArray();
        }

        ServiceException error = assertThrows(ServiceException.class,
            () -> org.springframework.test.util.ReflectionTestUtils.invokeMethod(service,
                "parseImportFile", workbookBytes, List.of(), List.of()));

        assertEquals("导入失败：缺少必填表头：产品类型", error.getMessage());
    }

    @Test
    void mainListExportsRequestedColumnsInOrder() throws Exception
    {
        SfComponentPlan plan = plan(7L, "2026-08");
        plan.setSourceFileName("component.xlsx");
        plan.setDetailCount(9);
        plan.setJobNoCount(3);
        plan.setRemark("月计划");
        plan.setUpdateTime(new Date(1_700_000_000_000L));
        when(mapper.selectComponentPlanList(any(SfComponentPlan.class))).thenReturn(List.of(plan));
        when(preferenceService.selectDefaultOverrides("plan-component-plan"))
            .thenReturn(List.of(defaultColumn("sourceFileName", "原始文件")));
        SfComponentPlanCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            "plan-component-plan", List.of(column("sourceFileName", 260), column("planMonth", 150)));
        request.setPlanMonth("2026-08");
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request);

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("部套件计划当前列表");
            assertEquals("原始文件", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("计划年月", sheet.getRow(0).getCell(1).getStringCellValue());
            assertEquals("component.xlsx", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("2026年08月", sheet.getRow(1).getCell(1).getStringCellValue());
            assertTrue(sheet.getColumnWidth(0) > sheet.getColumnWidth(1));
        }
        org.mockito.Mockito.verify(preferenceService).selectDefaultOverrides("plan-component-plan");
    }

    @Test
    void detailSelectedExportsCurrentPlanRowsUsingCurrentSort() throws Exception
    {
        when(mapper.selectComponentPlanById(7L)).thenReturn(plan(7L, "2026-08"));
        when(mapper.selectComponentPlanDetailList(any(SfComponentPlanDetail.class)))
            .thenReturn(List.of(detail(71L, 7L, "B-002"), detail(72L, 7L, "A-001")));
        when(preferenceService.selectDefaultOverrides("plan-component-plan-detail"))
            .thenReturn(List.of(defaultColumn("jobNo", "生产工号")));
        SfComponentPlanCurrentViewExportRequest request = request(CurrentViewExportScope.SELECTED,
            "plan-component-plan-detail", List.of(column("jobNo", 160), column("productType", 160),
                column("refDrawingNo", 180), column("componentName", 180), column("workArea", 140)));
        request.setPlanId(7L);
        request.setDetailIds(List.of(71L, 72L));
        request.setOrderByColumn("jobNo");
        request.setIsAsc("ascending");
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request);

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("部套件计划当前明细");
            assertEquals("生产工号", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("产品类型", sheet.getRow(0).getCell(1).getStringCellValue());
            assertEquals("部件", sheet.getRow(0).getCell(3).getStringCellValue());
            assertEquals("A-001", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("1000MW水氢冷", sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals("REF-A-001", sheet.getRow(1).getCell(2).getStringCellValue());
            assertEquals("部套A", sheet.getRow(1).getCell(3).getStringCellValue());
            assertEquals("装配工区", sheet.getRow(1).getCell(4).getStringCellValue());
            assertEquals("B-002", sheet.getRow(2).getCell(0).getStringCellValue());
        }
        org.mockito.Mockito.verify(preferenceService)
            .selectDefaultOverrides("plan-component-plan-detail");
    }

    @Test
    void detailSelectedFailsAtomicallyWhenAnyIdBelongsToAnotherPlan()
    {
        when(mapper.selectComponentPlanById(7L)).thenReturn(plan(7L, "2026-08"));
        when(mapper.selectComponentPlanDetailList(any(SfComponentPlanDetail.class)))
            .thenReturn(List.of(detail(71L, 7L, "A-001"), detail(81L, 8L, "B-002")));
        SfComponentPlanCurrentViewExportRequest request = request(CurrentViewExportScope.SELECTED,
            "plan-component-plan-detail", List.of(column("jobNo", 160)));
        request.setPlanId(7L);
        request.setDetailIds(List.of(71L, 81L));
        MockHttpServletResponse response = new MockHttpServletResponse();

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(response, request));

        assertEquals(400, error.getCode());
        assertTrue(error.getMessage().contains("不属于当前部套件计划"));
        assertEquals(0, response.getContentAsByteArray().length);
    }

    @Test
    void rejectsUnknownOrDuplicateColumnsBeforeWritingExcel()
    {
        SfComponentPlanCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            "plan-component-plan", List.of(column("planMonth", 150), column("planMonth", 180)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(response, request));

        assertEquals(400, error.getCode());
        assertTrue(error.getMessage().contains("重复"));
        assertEquals(0, response.getContentAsByteArray().length);
    }

    @Test
    void rejectsUnknownJsonFieldBeforeWritingExcel()
    {
        SfComponentPlanCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            "plan-component-plan", List.of(column("planMonth", 150)));
        request.captureUnknownField("unexpectedField", "x");
        MockHttpServletResponse response = new MockHttpServletResponse();

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(response, request));

        assertEquals(400, error.getCode());
        assertTrue(error.getMessage().contains("unexpectedField"));
        assertEquals(0, response.getContentAsByteArray().length);
    }

    private SfComponentPlanCurrentViewExportRequest request(CurrentViewExportScope scope, String tableName,
        List<ExportViewColumn> columns)
    {
        SfComponentPlanCurrentViewExportRequest request = new SfComponentPlanCurrentViewExportRequest();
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

    private com.liangyu.system.domain.vo.SysTableColumnDefaultVo defaultColumn(String key, String displayName)
    {
        com.liangyu.system.domain.vo.SysTableColumnDefaultVo column =
            new com.liangyu.system.domain.vo.SysTableColumnDefaultVo();
        column.setColumnKey(key);
        column.setDisplayName(displayName);
        return column;
    }

    private SfComponentPlan plan(Long planId, String planMonth)
    {
        SfComponentPlan plan = new SfComponentPlan();
        plan.setPlanId(planId);
        plan.setPlanMonth(planMonth);
        return plan;
    }

    private SfComponentPlanDetail detail(Long detailId, Long planId, String jobNo)
    {
        SfComponentPlanDetail detail = new SfComponentPlanDetail();
        detail.setDetailId(detailId);
        detail.setPlanId(planId);
        detail.setJobNo(jobNo);
        detail.setProductType("1000MW水氢冷");
        detail.setRefDrawingNo("REF-" + jobNo);
        detail.setComponentName("部套A");
        detail.setProcessName("装配");
        detail.setStartDate(new Date(1_700_000_000_000L));
        detail.setFinishDate(new Date(1_700_086_400_000L));
        detail.setWorkArea("assembly");
        return detail;
    }

    private void setField(String name, Object value) throws Exception
    {
        Field field = SfComponentPlanServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }
}
