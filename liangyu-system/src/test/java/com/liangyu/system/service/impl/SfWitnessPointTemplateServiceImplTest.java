package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockMultipartFile;
import com.liangyu.common.core.domain.entity.SysDictData;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDictType;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.mapper.SfDictTypeMapper;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISysDictTypeService;

/**
 * 见证点模板导入服务测试。
 *
 * 功能职责：验证 Excel 导入的逐行校验、错误整批拒绝、错误明细和校验成功后的缺失字典自动补充。
 * 输入：内存构造的见证点模板 Excel 与模拟的业务字典、模板 Mapper。
 * 输出：导入统计、行级错误、模板插入约束和新增字典调用。
 * 约束：不连接数据库，不依赖真实文件系统。
 */
class SfWitnessPointTemplateServiceImplTest
{
    private SfWitnessPointTemplateServiceImpl service;

    private SfWitnessPointTemplateMapper templateMapper;

    private SfDictTypeMapper dictTypeMapper;

    private ISfDictDataService dictDataService;

    private MockedStatic<SecurityUtils> securityUtils;
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfWitnessPointTemplateServiceImpl();
        templateMapper = mock(SfWitnessPointTemplateMapper.class);
        dictTypeMapper = mock(SfDictTypeMapper.class);
        dictDataService = mock(ISfDictDataService.class);
        securityUtils = mockStatic(SecurityUtils.class);
        securityUtils.when(SecurityUtils::getUserId).thenReturn(101L);
        ISysDictTypeService sysDictTypeService = mock(ISysDictTypeService.class);
        setField("templateMapper", templateMapper);
        setField("dictTypeMapper", dictTypeMapper);
        setField("dictDataService", dictDataService);
        setField("sysDictTypeService", sysDictTypeService);
        transactionManager = mock(org.springframework.transaction.PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenAnswer(invocation -> new org.springframework.transaction.support.SimpleTransactionStatus());
        setField("transactionManager", transactionManager);
        SfImportTemplateService templates = new SfImportTemplateService();
        org.springframework.test.util.ReflectionTestUtils.setField(templates, "dictDataService", dictDataService);
        setField("importTemplateService", templates);
        when(dictTypeMapper.selectDictTypeByTypeForUpdate(any())).thenAnswer(invocation -> dictTypeMapper.selectDictTypeByType(invocation.getArgument(0)));

        when(sysDictTypeService.selectDictDataByType("sys_yes_no"))
            .thenReturn(List.of(systemDict("是", "Y", "Y"), systemDict("否", "N", "N")));
        when(dictTypeMapper.selectDictTypeByType(any())).thenAnswer(invocation -> {
            String dictType = invocation.getArgument(0);
            SfDictType type = new SfDictType();
            type.setDictType(dictType);
            type.setStatus("0");
            if ("work_area".equals(dictType))
            {
                type.setDictId(1L);
            }
            else if ("witness_point".equals(dictType))
            {
                type.setDictId(2L);
            }
            else if ("plan_process".equals(dictType))
            {
                type.setDictId(3L);
            }
            return type;
        });
        when(dictDataService.selectDictDataList(argThat(query -> query != null && Long.valueOf(1L).equals(query.getDictId()))))
            .thenReturn(new java.util.ArrayList<>(List.of(dict(1L, "电装（试装）", "area-a", "0", 1L))));
        when(dictDataService.selectDictDataList(argThat(query -> query != null && Long.valueOf(2L).equals(query.getDictId()))))
            .thenReturn(new java.util.ArrayList<>(List.of(dict(2L, "交流阻抗的测定", "1", "0", 1L), dict(2L, "停用见证点", "9", "1", 9L))));
        when(dictDataService.selectDictDataList(argThat(query -> query != null && Long.valueOf(3L).equals(query.getDictId()))))
            .thenReturn(new java.util.ArrayList<>(List.of(dict(3L, "已有工序", "3", "0", 3L))));
        when(templateMapper.selectWitnessPointTemplateByMatchKey(any(SfWitnessPointTemplate.class))).thenReturn(null);
        when(templateMapper.insertWitnessPointTemplate(any(SfWitnessPointTemplate.class))).thenReturn(1);
        when(dictDataService.insertDictData(any(SfDictData.class))).thenAnswer(invocation -> {
            SfDictData item = invocation.getArgument(0);
            SfDictData query = new SfDictData();
            query.setDictId(item.getDictId());
            dictDataService.selectDictDataList(query).add(item);
            return 1;
        });
    }

    @AfterEach
    void tearDown()
    {
        securityUtils.close();
    }

    @Test
    void selectWitnessPointTemplateMetaReturnsPageDictionaryOptions()
    {
        when(templateMapper.selectWitnessPointTemplateMetaOptions(any(), anyList()))
            .thenReturn(List.of(metaOption("work_area", "电装（试装）", "area-a"),
                metaOption("witness_point", "交流阻抗的测定", "1"),
                metaOption("plan_process", "已有工序", "3")));

        Map<String, Object> meta = service.selectWitnessPointTemplateMeta();

        @SuppressWarnings("unchecked")
        Map<String, List<Map<String, Object>>> options = (Map<String, List<Map<String, Object>>>) meta.get("options");
        assertEquals("area-a", options.get("workArea").get(0).get("dictValue"));
        assertEquals("1", options.get("witnessPoint").get(0).get("dictValue"));
        assertEquals("3", options.get("planProcess").get(0).get("dictValue"));
    }

    @Test
    void insertWitnessPointTemplateStoresDictValues()
    {
        SfWitnessPointTemplate template = template("area-a", "1", "3");

        service.insertWitnessPointTemplate(template);

        assertEquals("area-a", template.getWorkAreaValue());
        assertEquals("电装（试装）", template.getWorkAreaName());
        assertEquals("1", template.getWitnessPointValue());
        assertEquals("交流阻抗的测定", template.getWitnessPointName());
        assertEquals("3", template.getPlanProcessValue());
        assertEquals("已有工序", template.getPlanProcessName());
        assertEquals(101L, template.getCreateUserId());
        verify(templateMapper).insertWitnessPointTemplate(template);
    }

    @Test
    void insertWitnessPointTemplateNormalizesDictLabels()
    {
        SfWitnessPointTemplate template = template("电装（试装）", "交流阻抗的测定", "已有工序");

        service.insertWitnessPointTemplate(template);

        assertEquals("area-a", template.getWorkAreaValue());
        assertEquals("1", template.getWitnessPointValue());
        assertEquals("3", template.getPlanProcessValue());
        verify(templateMapper).insertWitnessPointTemplate(template);
    }

    @Test
    void matchOffsetAcceptsConfiguredBoundaryValues()
    {
        for (int value : List.of(-30, 0, 30))
        {
            SfWitnessPointTemplate template = template("area-a", "1", "3");
            template.setComponentName("边界部件" + value);
            template.setMatchOffset(value);

            service.insertWitnessPointTemplate(template);
        }

        verify(templateMapper, times(3)).insertWitnessPointTemplate(any(SfWitnessPointTemplate.class));
    }

    @Test
    void matchOffsetRejectsValuesOutsideConfiguredRange()
    {
        for (int value : List.of(-31, 31))
        {
            SfWitnessPointTemplate template = template("area-a", "1", "3");
            template.setMatchOffset(value);

            assertThrows(ServiceException.class, () -> service.insertWitnessPointTemplate(template));
        }

        verify(templateMapper, never()).insertWitnessPointTemplate(any(SfWitnessPointTemplate.class));
    }

    @Test
    void importWitnessPointTemplateRejectsAllRowsWithoutCreatingMissingDicts() throws Exception
    {
        MockMultipartFile file = excelFile("见证点模板明细", List.of(headerRow(),
            List.of("1000MW水氢冷", "是", "电装（试装）", "转子装配", "交流阻抗的测定", "已有工序", 2),
            List.of("1000MW水氢冷", "否", "电装（试装）", "定子装配", "新增见证点", "新增工序", 0),
            List.of("1000MW水氢冷", "是", "电装（试装）", "护环装配", "停用见证点", "已有工序", 1),
            List.of("1000MW水氢冷", "是", "不存在工区", "转子装配", "交流阻抗的测定", "已有工序", 2),
            List.of("1000MW水氢冷", "是", "电装（试装）", "转子装配", "交流阻抗的测定", "已有工序", 2),
            List.of("1000MW水氢冷", "是", "电装（试装）", "无效部件", "交流阻抗的测定", "无效新工序", 99)));

        Map<String, Object> result = service.importWitnessPointTemplate(file, "tester");

        assertEquals(6, result.get("total"));
        assertEquals(0, result.get("success"));
        assertEquals(6, result.get("failed"));
        assertEquals(4, result.get("errorRowCount"));
        assertEquals(0, result.get("createdDicts"));
        assertEquals(List.of(), result.get("createdDictItems"));
        assertErrorsContain(result, "见证点", "工区", "唯一口径", "匹配修正");

        verify(templateMapper, never()).insertWitnessPointTemplate(any(SfWitnessPointTemplate.class));
        verify(dictDataService, never()).insertDictData(any(SfDictData.class));
    }

    @Test
    void importWitnessPointTemplateCreatesMissingDictsAfterValidationSucceeds() throws Exception
    {
        MockMultipartFile file = excelFile("见证点模板明细", List.of(headerRow(),
            List.of("1000MW水氢冷", "是", "电装（试装）", "定子装配", "新增见证点", "新增工序", 0)));

        Map<String, Object> preview = service.importWitnessPointTemplate(file, "tester");
        assertEquals("confirmation_required", preview.get("status"));
        verify(dictDataService, never()).insertDictData(any());
        verify(templateMapper, never()).insertWitnessPointTemplate(any());
        Map<String, Object> result = service.importWitnessPointTemplate(file, "tester", (String) preview.get("confirmationToken"));
        assertEquals(result, service.importWitnessPointTemplate(file, "tester", (String) preview.get("confirmationToken")));

        assertEquals(1, result.get("total"));
        assertEquals(1, result.get("success"));
        assertEquals(0, result.get("failed"));
        assertEquals(2, result.get("createdDicts"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> createdDictItems = (List<Map<String, Object>>) result.get("createdDictItems");
        assertEquals(2, createdDictItems.size());
        assertTrue(createdDictItems.stream().anyMatch(item ->
            "witness_point".equals(item.get("dictType")) && "新增见证点".equals(item.get("dictLabel"))
                && "10".equals(item.get("dictValue"))));
        assertTrue(createdDictItems.stream().anyMatch(item ->
            "plan_process".equals(item.get("dictType")) && "新增工序".equals(item.get("dictLabel"))
                && "4".equals(item.get("dictValue"))));

        ArgumentCaptor<SfDictData> dictCaptor = ArgumentCaptor.forClass(SfDictData.class);
        verify(dictDataService, times(2)).insertDictData(dictCaptor.capture());
        List<SfDictData> createdDicts = dictCaptor.getAllValues();
        assertTrue(createdDicts.stream().anyMatch(item -> "新增见证点".equals(item.getDictLabel()) && "10".equals(item.getDictValue())));
        assertTrue(createdDicts.stream().anyMatch(item -> "新增工序".equals(item.getDictLabel()) && "4".equals(item.getDictValue())));
        createdDicts.forEach(item -> {
            assertNotNull(item.getCreateTime());
            assertNotNull(item.getUpdateTime());
            assertEquals(item.getCreateTime(), item.getUpdateTime());
        });
        verify(templateMapper).insertWitnessPointTemplate(argThat(template ->
            "10".equals(template.getWitnessPointValue()) && "4".equals(template.getPlanProcessValue())));
    }

    @Test
    void importWitnessPointTemplateThrowsWhenTemplateInsertReturnsZero() throws Exception
    {
        MockMultipartFile file = excelFile("见证点模板明细", List.of(headerRow(),
            List.of("1000MW水氢冷", "是", "电装（试装）", "定子装配", "新增见证点", "新增工序", 0)));
        when(templateMapper.insertWitnessPointTemplate(any(SfWitnessPointTemplate.class))).thenReturn(0);

        Map<String, Object> preview = service.importWitnessPointTemplate(file, "tester");
        Map<String, Object> result = service.importWitnessPointTemplate(file, "tester", (String) preview.get("confirmationToken"));
        assertEquals("failed", result.get("status"));
        assertEquals(0, result.get("success"));
        assertEquals(2, result.get("createdDicts"));
        verify(transactionManager, times(2)).commit(any());
        verify(transactionManager).rollback(any());
        verify(dictDataService, times(2)).insertDictData(any(SfDictData.class));
    }

    @Test
    void importWitnessPointTemplateAcceptsFirstSheetWhenStandardNameMissing() throws Exception
    {
        MockMultipartFile file = excelFile("错误工作表", List.of(headerRow()));

        Map<String, Object> result = service.importWitnessPointTemplate(file, "tester");

        assertEquals(0, result.get("total"));
        assertEquals(0, result.get("success"));
        assertEquals(0, result.get("failed"));
        verify(templateMapper, never()).insertWitnessPointTemplate(any(SfWitnessPointTemplate.class));
    }

    @Test
    void importTemplateWritesHeaderComments() throws Exception
    {
        org.springframework.mock.web.MockHttpServletResponse response =
            new org.springframework.mock.web.MockHttpServletResponse();

        service.writeImportTemplate(response);

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Row header = workbook.getSheet("见证点模板明细").getRow(0);
            assertCommentContains(header, 0, "必填");
            assertCommentContains(header, 1, "是、否");
            assertCommentContains(header, 2, "系统维护");
            assertCommentContains(header, 4, "确认后新增");
            assertCommentContains(header, 6, "-30 至 30");
            assertEquals("见证点模板明细", workbook.getSheetName(0));
            assertNotNull(workbook.getSheet("填写说明"));
            assertNotNull(workbook.getSheet("字典参考"));
        }
    }

    @Test
    void confirmationIsBoundToUserAndFileAndCountsReferences() throws Exception
    {
        MockMultipartFile file = excelFile("见证点模板明细", List.of(headerRow(),
            List.of("产品", "是", "电装（试装）", "部件甲", "新见证", "新工序", 0),
            List.of("产品", "是", "电装（试装）", "部件乙", "新见证", "新工序", 0)));
        Map<String, Object> preview = service.importWitnessPointTemplate(file, "tester");
        String token = (String) preview.get("confirmationToken");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) preview.get("pendingDictItems");
        assertEquals(2, items.size());
        assertEquals(List.of(2, 3), items.get(0).get("rowNumbers"));
        assertEquals(2, items.get(0).get("occurrenceCount"));
        securityUtils.when(SecurityUtils::getUserId).thenReturn(102L);
        assertThrows(ServiceException.class, () -> service.importWitnessPointTemplate(file, "tester", token));
        securityUtils.when(SecurityUtils::getUserId).thenReturn(101L);
        MockMultipartFile changed = excelFile("见证点模板明细", List.of(headerRow()));
        assertThrows(ServiceException.class, () -> service.importWitnessPointTemplate(changed, "tester", token));
        verify(dictDataService, never()).insertDictData(any());
        verify(templateMapper, never()).insertWitnessPointTemplate(any());
    }

    @Test
    void dictionaryFailureEndsRunAndFullReimportConfirmsOnlyRemainingItems() throws Exception
    {
        MockMultipartFile file = excelFile("见证点模板明细", List.of(headerRow(),
            List.of("产品", "是", "电装（试装）", "部件甲", "新见证", "新工序", 0)));
        when(dictDataService.insertDictData(argThat(item -> item != null && "新见证".equals(item.getDictLabel())))).thenReturn(0);
        Map<String, Object> preview = service.importWitnessPointTemplate(file, "tester");
        Map<String, Object> failed = service.importWitnessPointTemplate(file, "tester", (String) preview.get("confirmationToken"));
        assertEquals("failed", failed.get("status"));
        assertEquals(1, failed.get("createdDicts"));
        verify(templateMapper, never()).insertWitnessPointTemplate(any());
        verify(transactionManager).commit(any());
        verify(transactionManager).rollback(any());
        Map<String, Object> next = service.importWitnessPointTemplate(file, "tester");
        assertEquals("confirmation_required", next.get("status"));
        assertEquals(1, ((List<?>) next.get("pendingDictItems")).size());
    }

    private void assertErrorsContain(Map<String, Object> result, String... fields)
    {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> errors = (List<Map<String, Object>>) result.get("errors");
        assertEquals(fields.length, errors.size());
        for (String field : fields)
        {
            assertTrue(errors.stream().anyMatch(error -> field.equals(error.get("field"))));
        }
    }

    @Test
    void numericNewLabelCannotBeMistakenForAnotherPendingItemsCode() throws Exception
    {
        MockMultipartFile file = excelFile("见证点模板明细", List.of(headerRow(),
            List.of("1000MW水氢冷", "是", "电装（试装）", "部件一", "新名称", "已有工序", 0),
            List.of("1000MW水氢冷", "是", "电装（试装）", "部件二", "10", "已有工序", 0)));
        Map<String, Object> preview = service.importWitnessPointTemplate(file, "tester");
        assertEquals(2, ((List<?>) preview.get("pendingDictItems")).size());
        Map<String, Object> result = service.importWitnessPointTemplate(file, "tester", (String) preview.get("confirmationToken"));
        assertEquals(2, result.get("createdDicts"));
        assertEquals(2, result.get("success"));
        verify(templateMapper).insertWitnessPointTemplate(argThat(row -> "部件二".equals(row.getComponentName()) && "11".equals(row.getWitnessPointValue())));
    }

    private MockMultipartFile excelFile(String sheetName, List<List<Object>> rows) throws Exception
    {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        try (Workbook workbook = new XSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet(sheetName);
            for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++)
            {
                Row row = sheet.createRow(rowIndex);
                List<Object> values = rows.get(rowIndex);
                for (int columnIndex = 0; columnIndex < values.size(); columnIndex++)
                {
                    Cell cell = row.createCell(columnIndex);
                    Object value = values.get(columnIndex);
                    if (value instanceof Number)
                    {
                        cell.setCellValue(((Number) value).doubleValue());
                    }
                    else
                    {
                        cell.setCellValue(String.valueOf(value));
                    }
                }
            }
            workbook.write(outputStream);
        }
        return new MockMultipartFile("file", "template.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", outputStream.toByteArray());
    }

    private List<Object> headerRow()
    {
        return List.of("产品类型", "是否核电", "工区", "部件名称", "见证点", "作业计划工序", "匹配修正");
    }

    private SfWitnessPointTemplate template(String workArea, String witnessPoint, String planProcess)
    {
        SfWitnessPointTemplate template = new SfWitnessPointTemplate();
        template.setProductType("1000MW水氢冷");
        template.setIsNuclear("N");
        template.setWorkAreaValue(workArea);
        template.setComponentName("转子装配");
        template.setWitnessPointValue(witnessPoint);
        template.setPlanProcessValue(planProcess);
        template.setMatchOffset(0);
        return template;
    }

    private SfDictData dict(Long dictId, String label, String value, String status, Long sort)
    {
        SfDictData dict = new SfDictData();
        dict.setDictId(dictId);
        dict.setDictLabel(label);
        dict.setDictValue(value);
        dict.setStatus(status);
        dict.setDictSort(sort);
        return dict;
    }

    private Map<String, Object> metaOption(String dictType, String label, String value)
    {
        Map<String, Object> option = new LinkedHashMap<>();
        option.put("dictType", dictType);
        option.put("dictLabel", label);
        option.put("dictValue", value);
        return option;
    }

    private SysDictData systemDict(String label, String value, String isDefault)
    {
        SysDictData dict = new SysDictData();
        dict.setDictLabel(label);
        dict.setDictValue(value);
        dict.setIsDefault(isDefault);
        dict.setStatus("0");
        return dict;
    }

    private void setField(String fieldName, Object value) throws Exception
    {
        Field field = SfWitnessPointTemplateServiceImpl.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(service, value);
    }

    private void assertCommentContains(Row header, int columnIndex, String expected)
    {
        assertTrue(header.getCell(columnIndex).getCellComment().getString().getString().contains(expected));
    }
}
