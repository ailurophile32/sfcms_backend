package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import org.apache.ibatis.builder.StaticSqlSource;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.ResultMap;
import org.apache.ibatis.mapping.SqlCommandType;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.usermodel.DataValidation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletResponse;
import com.liangyu.common.exception.ServiceException;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInterceptor;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDictType;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.ExportViewSnapshot;
import com.liangyu.system.domain.vo.SfWitnessPointTemplateCurrentViewExportRequest;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;
import com.liangyu.system.mapper.SfDictTypeMapper;
import com.liangyu.system.service.ISfDictDataService;

/**
 * 见证点模板列表分页与当前视图导出 Service 测试。
 *
 * 功能职责：验证筛选、列顺序、页面显示值、所选原子失败和非法列校验。
 * 输入：模板查询结果、业务字典和当前视图请求。
 * 输出：动态 Excel 或明确 ServiceException。
 * 约束：分页使用内存数据库，不连接业务数据库，不改变固定导入模板和导入解析契约。
 */
class SfWitnessPointTemplateCurrentViewExportServiceTest
{
    /** 真实分页拦截器必须作用于模板主查询，字典查询不能提前消耗分页上下文。 */
    @Test
    void listPaginatesTemplatesBeforeLoadingDictionaryLabels() throws Exception
    {
        var dataSource = new UnpooledDataSource("org.h2.Driver", "jdbc:h2:mem:witness_template_paging", "sa", "");
        Configuration config = new Configuration(new Environment("test", new JdbcTransactionFactory(), dataSource));
        config.setMapUnderscoreToCamelCase(true);
        PageInterceptor interceptor = new PageInterceptor();
        Properties properties = new Properties();
        properties.setProperty("helperDialect", "h2");
        interceptor.setProperties(properties);
        config.addInterceptor(interceptor);
        config.addMapper(SfWitnessPointTemplateMapper.class);
        String listId = SfWitnessPointTemplateMapper.class.getName() + ".selectWitnessPointTemplateList";
        config.addMappedStatement(new MappedStatement.Builder(config, listId,
            new StaticSqlSource(config, "select x as template_id, 'area-a' as work_area_value from system_range(1, 34) order by x"),
            SqlCommandType.SELECT).resultMaps(List.of(new ResultMap.Builder(config, "templates",
                SfWitnessPointTemplate.class, List.of()).build())).build());
        config.addMappedStatement(new MappedStatement.Builder(config, "test.dictionaryType",
            new StaticSqlSource(config, "select 1 as dict_id, '0' as status"), SqlCommandType.SELECT)
            .resultMaps(List.of(new ResultMap.Builder(config, "dictionaryType", SfDictType.class, List.of()).build())).build());
        try (var session = new SqlSessionFactoryBuilder().build(config).openSession())
        {
            setField("templateMapper", session.getMapper(SfWitnessPointTemplateMapper.class));
            org.mockito.Mockito.doAnswer(invocation -> session.selectOne("test.dictionaryType"))
                .when(dictTypeMapper).selectDictTypeByType(any());
            try
            {
                PageHelper.startPage(1, 10);
                var first = service.selectWitnessPointTemplateList(new SfWitnessPointTemplate());
                assertEquals(10, first.size(), "每页10条不能返回全部34条模板");
                assertEquals(34, assertInstanceOf(Page.class, first).getTotal());
                assertEquals("电装（试装）", first.getFirst().getWorkAreaName());
                PageHelper.startPage(2, 10);
                var second = service.selectWitnessPointTemplateList(new SfWitnessPointTemplate());
                assertEquals(10, second.size());
                assertEquals(11L, second.getFirst().getTemplateId());
                PageHelper.startPage(4, 10);
                var last = service.selectWitnessPointTemplateList(new SfWitnessPointTemplate());
                assertEquals(4, last.size());
                assertEquals(34, assertInstanceOf(Page.class, last).getTotal());
                assertEquals(34, service.selectWitnessPointTemplateList(new SfWitnessPointTemplate()).size());
            }
            finally
            {
                PageHelper.clearPage();
            }
        }
    }

    private SfWitnessPointTemplateServiceImpl service;

    private SfWitnessPointTemplateMapper mapper;

    private ISfDictDataService dictDataService;

    private SfDictTypeMapper dictTypeMapper;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfWitnessPointTemplateServiceImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(service,
            "currentViewExportColumnTitleResolver",
            new CurrentViewExportColumnTitleResolver(mock(
                com.liangyu.system.service.ISysTableColumnPreferenceService.class)));
        mapper = mock(SfWitnessPointTemplateMapper.class);
        dictTypeMapper = mock(SfDictTypeMapper.class);
        dictDataService = mock(ISfDictDataService.class);
        setField("templateMapper", mapper);
        setField("dictTypeMapper", dictTypeMapper);
        setField("dictDataService", dictDataService);
        when(dictTypeMapper.selectDictTypeByType(any())).thenAnswer(invocation -> {
            String dictType = invocation.getArgument(0);
            SfDictType type = new SfDictType();
            type.setDictType(dictType);
            type.setStatus("0");
            type.setDictId(switch (dictType)
            {
                case "work_area" -> 1L;
                case "witness_point" -> 2L;
                case "plan_process" -> 3L;
                default -> 99L;
            });
            return type;
        });
        when(dictDataService.selectDictDataList(argThat(query -> query != null && Long.valueOf(1L).equals(query.getDictId()))))
            .thenReturn(List.of(dict("电装（试装）", "area-a")));
        when(dictDataService.selectDictDataList(argThat(query -> query != null && Long.valueOf(2L).equals(query.getDictId()))))
            .thenReturn(List.of(dict("交流阻抗的测定", "1")));
        when(dictDataService.selectDictDataList(argThat(query -> query != null && Long.valueOf(3L).equals(query.getDictId()))))
            .thenReturn(List.of(dict("已有工序", "3")));
        SfImportTemplateService templates = new SfImportTemplateService();
        org.springframework.test.util.ReflectionTestUtils.setField(templates, "dictDataService", dictDataService);
        setField("importTemplateService", templates);
        when(dictDataService.selectDictDataByType(144L, "work_area"))
            .thenReturn(List.of(dict("电装（试装）", "area-a")));
        when(dictDataService.selectDictDataByType(144L, "witness_point"))
            .thenReturn(List.of(dict("交流阻抗的测定", "1")));
        when(dictDataService.selectDictDataByType(144L, "plan_process"))
            .thenReturn(List.of(dict("已有工序", "3")));
    }

    @Test
    void allExportUsesFiltersAndPageDisplayValues() throws Exception
    {
        SfWitnessPointTemplateCurrentViewExportRequest request = request(CurrentViewExportScope.ALL, List.of(
            column("productType", 130), column("isNuclear", 100), column("workAreaValue", 120),
            column("componentName", 150), column("witnessPointValue", 190), column("planProcessValue", 220),
            column("matchOffset", 100), column("updateTime", 160)));
        request.setProductType("1000MW");
        request.setWorkAreaValue("area-a");
        request.setComponentName("转子");
        request.setWitnessPointValue("1");
        request.setIsNuclear(1);
        request.setFilter("工序");

        SfWitnessPointTemplate row = template(7L, "1000MW水氢冷", "转子装配");
        row.setIsNuclear(1);
        row.setWorkAreaValue("area-a");
        row.setWitnessPointValue("1");
        row.setPlanProcessValue("3");
        row.setMatchOffset(3);
        row.setUpdateTime(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse("2026-08-21 09:30:00"));
        when(mapper.selectWitnessPointTemplateList(any(SfWitnessPointTemplate.class))).thenReturn(List.of(row));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(new SfWitnessPointTemplate(), response, request);

        ArgumentCaptor<SfWitnessPointTemplate> captor = ArgumentCaptor.forClass(SfWitnessPointTemplate.class);
        org.mockito.Mockito.verify(mapper).selectWitnessPointTemplateList(captor.capture());
        SfWitnessPointTemplate query = captor.getValue();
        assertEquals("1000MW", query.getProductType());
        assertEquals("area-a", query.getWorkAreaValue());
        assertEquals("转子", query.getComponentName());
        assertEquals("1", query.getWitnessPointValue());
        assertEquals(1, query.getIsNuclear());
        assertEquals("工序", query.getFilter());

        try (Workbook workbook = WorkbookFactory.create(
                new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            var sheet = workbook.getSheetAt(0);
            assertEquals("产品类型", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("是否核电", sheet.getRow(0).getCell(1).getStringCellValue());
            assertEquals("工区", sheet.getRow(0).getCell(2).getStringCellValue());
            assertEquals("1000MW水氢冷", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("是", sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals("电装（试装）", sheet.getRow(1).getCell(2).getStringCellValue());
            assertEquals("转子装配", sheet.getRow(1).getCell(3).getStringCellValue());
            assertEquals("交流阻抗的测定", sheet.getRow(1).getCell(4).getStringCellValue());
            assertEquals("已有工序", sheet.getRow(1).getCell(5).getStringCellValue());
            assertEquals("3 天", sheet.getRow(1).getCell(6).getStringCellValue());
            assertEquals("2026-08-21 09:30:00", sheet.getRow(1).getCell(7).getStringCellValue());
        }
    }

    @Test
    void selectedExportUsesOneBatchQueryAndMissingIdFailsWholeExport() throws Exception
    {
        SfWitnessPointTemplateCurrentViewExportRequest request = request(CurrentViewExportScope.SELECTED,
            List.of(column("productType", 130)));
        request.setTemplateIds(List.of(9L, 7L));
        SfWitnessPointTemplate first = template(7L, "第一类", "部件A");
        SfWitnessPointTemplate second = template(9L, "第二类", "部件B");
        when(mapper.selectWitnessPointTemplateList(any(SfWitnessPointTemplate.class)))
            .thenReturn(List.of(first, second));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(new SfWitnessPointTemplate(), response, request);

        ArgumentCaptor<SfWitnessPointTemplate> captor = ArgumentCaptor.forClass(SfWitnessPointTemplate.class);
        org.mockito.Mockito.verify(mapper).selectWitnessPointTemplateList(captor.capture());
        assertEquals(List.of(9L, 7L), captor.getValue().getParams().get("exportTemplateIds"));
        try (Workbook workbook = WorkbookFactory.create(
                new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            var sheet = workbook.getSheetAt(0);
            assertEquals("第二类", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("第一类", sheet.getRow(2).getCell(0).getStringCellValue());
        }

        when(mapper.selectWitnessPointTemplateList(any(SfWitnessPointTemplate.class))).thenReturn(List.of(first));
        ServiceException missing = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SfWitnessPointTemplate(), new MockHttpServletResponse(), request));
        assertEquals("见证点模板ID 9 不存在或不可导出", missing.getMessage());
    }

    @Test
    void matchOffsetDescendingUsesPageTextAndRejectsInvalidOrdering() throws Exception
    {
        SfWitnessPointTemplateCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            List.of(column("matchOffset", 100)));
        request.setOrderByColumn("matchOffset");
        request.setIsAsc("descending");
        SfWitnessPointTemplate positive = template(7L, "正偏移", "部件A");
        positive.setMatchOffset(3);
        SfWitnessPointTemplate empty = template(8L, "空偏移", "部件B");
        SfWitnessPointTemplate negative = template(9L, "负偏移", "部件C");
        negative.setMatchOffset(-3);
        when(mapper.selectWitnessPointTemplateList(any(SfWitnessPointTemplate.class)))
            .thenReturn(List.of(negative, empty, positive));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(new SfWitnessPointTemplate(), response, request);

        try (Workbook workbook = WorkbookFactory.create(
                new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            var sheet = workbook.getSheetAt(0);
            assertEquals("3 天", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("0 天", sheet.getRow(2).getCell(0).getStringCellValue());
            assertEquals("-3 天", sheet.getRow(3).getCell(0).getStringCellValue());
        }

        request.setOrderByColumn("templateId");
        ServiceException invalidColumn = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SfWitnessPointTemplate(), new MockHttpServletResponse(), request));
        assertEquals("当前列表不支持排序字段：templateId", invalidColumn.getMessage());

        request.setOrderByColumn("matchOffset");
        request.setIsAsc("sideways");
        ServiceException invalidDirection = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SfWitnessPointTemplate(), new MockHttpServletResponse(), request));
        assertEquals("当前列表不支持排序方向：sideways", invalidDirection.getMessage());
    }

    @Test
    void invalidSelectedIdsFailWholeExport()
    {
        SfWitnessPointTemplateCurrentViewExportRequest request = request(CurrentViewExportScope.SELECTED,
            List.of(column("productType", 130)));
        request.setTemplateIds(List.of(7L, 7L));

        ServiceException duplicate = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SfWitnessPointTemplate(), new MockHttpServletResponse(), request));
        assertEquals("见证点模板ID存在重复值：7", duplicate.getMessage());

        request.setTemplateIds(List.of(0L));
        ServiceException invalid = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SfWitnessPointTemplate(), new MockHttpServletResponse(), request));
        assertEquals("见证点模板ID必须为正整数", invalid.getMessage());
    }

    @Test
    void invalidColumnsAndWidthsAreRejected()
    {
        for (String key : List.of("templateId", "action", "unknown"))
        {
            SfWitnessPointTemplateCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
                List.of(column(key, 120)));
            ServiceException error = assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new SfWitnessPointTemplate(), new MockHttpServletResponse(), request));
            assertEquals("当前视图包含未注册或不可导出的列：" + key, error.getMessage());
        }

        SfWitnessPointTemplateCurrentViewExportRequest duplicate = request(CurrentViewExportScope.ALL,
            List.of(column("productType", 130), column("productType", 140)));
        assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SfWitnessPointTemplate(), new MockHttpServletResponse(), duplicate));

        SfWitnessPointTemplateCurrentViewExportRequest width = request(CurrentViewExportScope.ALL,
            List.of(column("productType", 79)));
        assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SfWitnessPointTemplate(), new MockHttpServletResponse(), width));
    }

    @Test
    void fixedImportTemplateKeepsSevenOriginalColumns() throws Exception
    {
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.writeImportTemplate(response);

        assertTrue(response.getHeader("Content-Disposition")
            .contains("%E8%A7%81%E8%AF%81%E7%82%B9%E6%A8%A1%E6%9D%BF%E5%AF%BC%E5%85%A5%E6%A8%A1%E6%9D%BF_v2.xlsx"));

        try (Workbook workbook = WorkbookFactory.create(
                new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            var header = workbook.getSheetAt(0).getRow(0);
            assertEquals(7, header.getLastCellNum());
            assertEquals("产品类型", header.getCell(0).getStringCellValue());
            assertEquals("是否核电", header.getCell(1).getStringCellValue());
            assertEquals("工区", header.getCell(2).getStringCellValue());
            assertEquals("部件名称", header.getCell(3).getStringCellValue());
            assertEquals("见证点", header.getCell(4).getStringCellValue());
            assertEquals("工序名称", header.getCell(5).getStringCellValue());
            assertEquals("匹配修正天数", header.getCell(6).getStringCellValue());
            for (int column : List.of(2, 5))
            {
                DataValidation validation = workbook.getSheetAt(0).getDataValidations().stream()
                    .filter(item -> item.getRegions().getCellRangeAddresses()[0].getFirstColumn() == column)
                    .findFirst().orElseThrow();
                assertTrue(validation.getShowErrorBox(), "工区和工序名称必须阻止非字典名称");
                assertEquals(DataValidation.ErrorStyle.STOP, validation.getErrorStyle());
                assertTrue(workbook.getName(validation.getValidationConstraint().getFormula1())
                    .getRefersToFormula().contains("字典参考"));
                assertTrue(header.getCell(column).getCellComment().getString().getString()
                    .contains("缺失或停用时先维护基础数据"));
            }
            DataValidation witnessValidation = workbook.getSheetAt(0).getDataValidations().stream()
                .filter(item -> item.getRegions().getCellRangeAddresses()[0].getFirstColumn() == 4)
                .findFirst().orElseThrow();
            assertEquals(false, witnessValidation.getShowErrorBox(), "见证点继续允许确认新增");
            assertTrue(workbook.getSheetAt(0).getDataValidations().stream()
                .noneMatch(item -> item.getRegions().getCellRangeAddresses()[0].getFirstColumn() == 3),
                "部件名称不增加字典限制");
            assertEquals("模板版本：V2；更新日期：2026-12-03；模板结构：固定业务字段",
                workbook.getSheet("填写说明").getRow(0).getCell(1).getStringCellValue());
        }
    }

    @Test
    void largeExportLoadsEachDictionaryOnceAndStreamsRows() throws Exception
    {
        List<SfWitnessPointTemplate> rows = new ArrayList<>();
        for (long index = 1; index <= 600; index++)
        {
            rows.add(template(index, "产品" + index, "部件" + index));
        }
        when(mapper.selectWitnessPointTemplateList(any(SfWitnessPointTemplate.class))).thenReturn(rows);
        SfWitnessPointTemplateCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            List.of(column("productType", 130)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(new SfWitnessPointTemplate(), response, request);

        org.mockito.Mockito.verify(dictTypeMapper).selectDictTypeByType("work_area");
        org.mockito.Mockito.verify(dictTypeMapper).selectDictTypeByType("witness_point");
        org.mockito.Mockito.verify(dictTypeMapper).selectDictTypeByType("plan_process");
        org.mockito.Mockito.verify(dictDataService, org.mockito.Mockito.times(3))
            .selectDictDataList(any(SfDictData.class));
        try (Workbook workbook = WorkbookFactory.create(
                new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            assertEquals(600, workbook.getSheetAt(0).getLastRowNum());
            assertEquals("产品600", workbook.getSheetAt(0).getRow(600).getCell(0).getStringCellValue());
        }
    }

    @Test
    void emptyResultDoesNotGenerateWorkbook()
    {
        SfWitnessPointTemplateCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            List.of(column("productType", 130)));
        when(mapper.selectWitnessPointTemplateList(any(SfWitnessPointTemplate.class))).thenReturn(List.of());

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SfWitnessPointTemplate(), new MockHttpServletResponse(), request));

        assertEquals("当前筛选条件下没有可导出的见证点模板", error.getMessage());
    }

    private SfWitnessPointTemplateCurrentViewExportRequest request(CurrentViewExportScope scope,
            List<ExportViewColumn> columns)
    {
        SfWitnessPointTemplateCurrentViewExportRequest request = new SfWitnessPointTemplateCurrentViewExportRequest();
        request.setScope(scope);
        ExportViewSnapshot view = new ExportViewSnapshot();
        view.setTableName("basic-witness-template");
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

    private SfWitnessPointTemplate template(Long id, String productType, String componentName)
    {
        SfWitnessPointTemplate template = new SfWitnessPointTemplate();
        template.setTemplateId(id);
        template.setProductType(productType);
        template.setComponentName(componentName);
        return template;
    }

    private SfDictData dict(String label, String value)
    {
        SfDictData data = new SfDictData();
        data.setDictLabel(label);
        data.setDictValue(value);
        data.setStatus("0");
        return data;
    }

    private void setField(String name, Object value) throws Exception
    {
        Field field = SfWitnessPointTemplateServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }
}
