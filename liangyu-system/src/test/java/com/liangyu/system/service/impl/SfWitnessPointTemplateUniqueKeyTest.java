package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ImportSummary;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDictType;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.mapper.SfDictTypeMapper;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;
import com.liangyu.system.service.ISfDictDataService;

/** 验证见证点模板导入字典边界、整批阻断、见证点确认新增及六字段判重。 */
@org.junit.jupiter.api.extension.ExtendWith(com.liangyu.system.utils.IntegrityTestSupport.class)
class SfWitnessPointTemplateUniqueKeyTest
{
    private SfWitnessPointTemplateServiceImpl service;
    private SfWitnessPointTemplateMapper mapper;
    private ISfDictDataService dataService;
    private PlatformTransactionManager transactions;
    private Map<Long, List<SfDictData>> dictionaries;

    @BeforeEach
    void setUp()
    {
        service = new SfWitnessPointTemplateServiceImpl();
        SfDictTypeMapper typeMapper = mock(SfDictTypeMapper.class);
        dataService = mock(ISfDictDataService.class);
        mapper = mock(SfWitnessPointTemplateMapper.class);
        transactions = mock(PlatformTransactionManager.class);
        ReflectionTestUtils.setField(service, "dictTypeMapper", typeMapper);
        ReflectionTestUtils.setField(service, "dictDataService", dataService);
        ReflectionTestUtils.setField(service, "templateMapper", mapper);
        ReflectionTestUtils.setField(service, "transactionManager", transactions);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(mapper.insertWitnessPointTemplate(any())).thenReturn(1);
        when(typeMapper.selectDictTypeByType(anyString())).thenAnswer(invocation -> {
            SfDictType type = new SfDictType();
            type.setDictId(switch (invocation.getArgument(0, String.class)) {
                case "work_area" -> 1L;
                case "witness_point" -> 2L;
                default -> 3L;
            });
            type.setStatus("0");
            return type;
        });
        dictionaries = new HashMap<>();
        dictionaries.put(1L, new ArrayList<>(List.of(dict(1L, "工区甲", "area-a"))));
        dictionaries.put(2L, new ArrayList<>(List.of(dict(2L, "见证点甲", "point-a"), dict(2L, "见证点乙", "point-b"))));
        dictionaries.put(3L, new ArrayList<>(List.of(dict(3L, "工序甲", "process-a"))));
        when(dataService.selectDictDataList(any())).thenAnswer(invocation ->
            dictionaries.get(invocation.getArgument(0, SfDictData.class).getDictId()));
        when(typeMapper.selectDictTypeByTypeForUpdate("witness_point"))
            .thenAnswer(invocation -> typeMapper.selectDictTypeByType("witness_point"));
        when(dataService.insertDictData(any())).thenAnswer(invocation -> {
            SfDictData created = invocation.getArgument(0);
            dictionaries.get(created.getDictId()).add(created);
            return 1;
        });
        SysUser user = new SysUser();
        user.setUserId(1L);
        user.setUserName("tester");
        LoginUser login = new LoginUser(1L, 1L, user, Set.of());
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(login, null, Set.of()));
    }

    @AfterEach
    void clearUser() { SecurityContextHolder.clearContext(); }

    @Test
    void differentWitnessPointsOrNuclearFlagsAreNotDuplicates() throws Exception
    {
        Object parsed = parse(new String[][] {
            {"产品甲", "否", "工区甲", "部件甲", "见证点甲", "工序甲", "0"},
            {"产品甲", "否", "工区甲", "部件甲", "见证点乙", "工序甲", "0"},
            {"产品甲", "是", "工区甲", "部件甲", "见证点甲", "工序甲", "0"}
        });
        assertEquals(3, field(parsed, "totalRows"));
        assertEquals(3, ((List<?>) field(parsed, "validRows")).size());
        assertTrue(((List<?>) field(parsed, "errors")).isEmpty());
    }

    @Test
    void sameSixFieldsAreRejectedEvenWhenOffsetChanges() throws Exception
    {
        Object parsed = parse(new String[][] {
            {"产品甲", "否", "工区甲", "部件甲", "见证点甲", "工序甲", "0"},
            {"产品甲", "否", "工区甲", "部件甲", "见证点甲", "工序甲", "1"}
        });
        assertEquals(2, field(parsed, "totalRows"));
        assertEquals(1, ((List<?>) field(parsed, "validRows")).size());
        List<?> errors = (List<?>) field(parsed, "errors");
        assertEquals(1, errors.size());
        assertTrue(errors.getFirst().toString().contains("文件内存在重复唯一口径"));
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 5})
    void missingDictionaryNamesRejectRowsWithOriginalCoordinates(int column) throws Exception
    {
        assertDictionaryFailure(column, "不存在的名称", "可填写：");
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 5})
    void disabledDeletedAmbiguousAndStoredValuesAreRejected(int column) throws Exception
    {
        Long dictId = column == 2 ? 1L : 3L;
        SfDictData active = dictionaries.get(dictId).getFirst();
        assertDictionaryFailure(column, active.getDictValue(), "有效显示名称");
        active.setStatus("1");
        assertDictionaryFailure(column, active.getDictLabel(), "已停用");
        active.setStatus("0");
        active.setDelFlag("1");
        assertDictionaryFailure(column, active.getDictLabel(), "有效显示名称");
        active.setDelFlag("0");
        dictionaries.get(dictId).add(dict(dictId, active.getDictLabel(), "another-value"));
        assertDictionaryFailure(column, active.getDictLabel(), "多个启用字典项");
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 5})
    void invalidBatchDoesNotCreateWitnessDictionaryOrInsertAnyTemplates(int column) throws Exception
    {
        String[] invalid = validRow();
        invalid[column] = "不存在的名称";
        String[] pendingWitness = validRow();
        pendingWitness[4] = "新见证点";
        Map<String, Object> result = service.importWitnessPointTemplate(
            file(new String[][] {pendingWitness, invalid}, "template.xlsx", null), "tester");
        assertEquals("failed", result.get("status"));
        assertEquals(2, result.get("total"));
        assertEquals(0, result.get("success"));
        assertEquals(0, result.get("createdDicts"));
        assertEquals(1, result.get("errorRowCount"));
        verify(mapper, never()).insertWitnessPointTemplate(any());
        verify(dataService, never()).insertDictData(any());
        verifyNoInteractions(transactions);
    }

    @Test
    void existingNamesStoreStableValuesAndComponentRemainsFreeText() throws Exception
    {
        String[] row = validRow();
        row[2] = " 工区甲 ";
        row[3] = "无对应字典的自由部件名称";
        row[5] = " 工序甲 ";
        Map<String, Object> result = service.importWitnessPointTemplate(
            file(new String[][] {row}, "template.xlsx", null), "tester");
        assertEquals("success", result.get("status"));
        assertEquals(1, result.get("success"));
        ArgumentCaptor<SfWitnessPointTemplate> saved = ArgumentCaptor.forClass(SfWitnessPointTemplate.class);
        verify(mapper).insertWitnessPointTemplate(saved.capture());
        assertEquals("area-a", saved.getValue().getWorkAreaValue());
        assertEquals("工区甲", saved.getValue().getWorkAreaName());
        assertEquals("process-a", saved.getValue().getPlanProcessValue());
        assertEquals("工序甲", saved.getValue().getPlanProcessName());
        assertEquals(row[3], saved.getValue().getComponentName());
        verify(dataService, never()).insertDictData(any());
        verify(transactions).commit(any());
    }

    @Test
    void newWitnessStillRequiresConfirmationAndCanBeImported() throws Exception
    {
        String[] row = validRow();
        row[4] = "新见证点";
        MockMultipartFile upload = file(new String[][] {row}, "template.xlsx", null);
        Map<String, Object> precheck = service.importWitnessPointTemplate(upload, "tester");
        assertEquals("confirmation_required", precheck.get("status"));
        verify(dataService, never()).insertDictData(any());
        Map<String, Object> result = service.importWitnessPointTemplate(upload, "tester",
            (String) precheck.get("confirmationToken"));
        assertEquals("success", result.get("status"));
        assertEquals(1, result.get("createdDicts"));
        ArgumentCaptor<SfDictData> created = ArgumentCaptor.forClass(SfDictData.class);
        verify(dataService).insertDictData(created.capture());
        assertEquals(2L, created.getValue().getDictId());
        assertEquals("新见证点", created.getValue().getDictLabel());
        verify(mapper).insertWitnessPointTemplate(any());
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 5})
    void confirmationRechecksStrictDictionariesBeforeCreatingWitness(int column) throws Exception
    {
        String[] row = validRow();
        row[4] = "新见证点";
        MockMultipartFile upload = file(new String[][] {row}, "template.xlsx", null);
        Map<String, Object> precheck = service.importWitnessPointTemplate(upload, "tester");
        assertEquals("confirmation_required", precheck.get("status"));
        dictionaries.get(column == 2 ? 1L : 3L).clear();
        Map<String, Object> result = service.importWitnessPointTemplate(upload, "tester",
            (String) precheck.get("confirmationToken"));
        assertEquals("failed", result.get("status"));
        assertEquals(0, result.get("success"));
        assertEquals(0, result.get("createdDicts"));
        verify(dataService, never()).insertDictData(any());
        verify(mapper, never()).insertWitnessPointTemplate(any());
        verifyNoInteractions(transactions);
    }

    private void assertDictionaryFailure(int column, String input, String message) throws Exception
    {
        String[] row = validRow();
        row[column] = input;
        Object parsed = parse(new String[][] {row});
        assertTrue(((List<?>) field(parsed, "validRows")).isEmpty());
        assertTrue(((List<?>) field(parsed, "pendingDictItems")).isEmpty());
        List<?> errors = (List<?>) field(parsed, "errors");
        assertEquals(1, errors.size());
        Map<?, ?> error = (Map<?, ?>) errors.getFirst();
        assertEquals("见证点模板明细", error.get("sheetName"));
        assertEquals(2, error.get("rowNumber"));
        assertEquals(column + 1, error.get("columnIndex"));
        assertEquals(column == 2 ? "工区" : "作业计划工序", error.get("columnName"));
        assertTrue(error.get("reason").toString().contains(message), error.toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"work_area", "plan_process"})
    void confirmationCannotCreateStrictDictionaryTypes(String dictType) throws Exception
    {
        Class<?> type = Class.forName(SfWitnessPointTemplateServiceImpl.class.getName() + "$PendingDictItem");
        var constructor = type.getDeclaredConstructor(String.class, String.class, SfDictData.class);
        constructor.setAccessible(true);
        Object pending = constructor.newInstance(dictType, "旧确认中的新字典项", dict(1L, "新名称", "pending"));
        ServiceException failure = assertThrows(ServiceException.class,
            () -> ReflectionTestUtils.invokeMethod(service, "createConfirmedDictItem", pending, "tester"));
        assertEquals("本次确认不允许新增此字典类型", failure.getMessage());
        verify(dataService, never()).insertDictData(any());
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 5})
    void errorWorkbookMarksOriginalCellAndCanBeReimportedAfterCorrection(int column, @TempDir Path profile)
        throws Exception
    {
        String[] invalid = validRow();
        invalid[column] = "不存在的名称";
        String[] valid = validRow();
        valid[3] = "另一个自由部件名称";
        MockMultipartFile upload = file(new String[][] {invalid, valid}, "现场模板.xlsx", null);
        Map<String, Object> result = service.importWitnessPointTemplate(upload, "tester");
        assertEquals("failed", result.get("status"));
        String oldProfile = LiangYuConfig.getProfile();
        new LiangYuConfig().setProfile(profile.toString());
        try
        {
            String name = ExcelImportErrorFileUtils.markAndSaveDetails(upload.getBytes(), upload.getOriginalFilename(),
                new ImportSummary(2, 0, 2, 0, null, "校验未通过", null, null),
                ExcelImportErrorFileUtils.errorDetailsFrom(result.get("errors")));
            try (var workbook = WorkbookFactory.create(Files.newInputStream(profile.resolve("download").resolve(name)));
                 var corrected = new ByteArrayOutputStream())
            {
                Sheet sheet = workbook.getSheetAt(0);
                assertEquals("见证点模板明细", sheet.getSheetName());
                assertTrue(workbook.getSheet("导入错误标注") != null);
                var cell = sheet.getRow(1).getCell(column);
                assertEquals("不存在的名称", cell.getStringCellValue());
                assertEquals(FillPatternType.SOLID_FOREGROUND, cell.getCellStyle().getFillPattern());
                assertArrayEquals(new byte[] {(byte) 0xFF, 0x4D, 0x4F},
                    ((org.apache.poi.xssf.usermodel.XSSFFont) workbook.getFontAt(cell.getCellStyle().getFontIndex()))
                        .getXSSFColor().getRGB());
                assertEquals(valid[column], sheet.getRow(2).getCell(column).getStringCellValue());
                assertEquals("错误说明", sheet.getRow(0).getCell(7).getStringCellValue());
                cell.setCellValue(validRow()[column]);
                workbook.write(corrected);
                var retry = new MockMultipartFile("file", name, upload.getContentType(), corrected.toByteArray());
                assertEquals("success", service.importWitnessPointTemplate(retry, "tester").get("status"));
            }
        }
        finally
        {
            new LiangYuConfig().setProfile(oldProfile);
        }
    }

    private String[] validRow()
    {
        return new String[] {"产品甲", "否", "工区甲", "部件甲", "见证点甲", "工序甲", "0"};
    }

    @Test
    void historicalAndRenamedFilesUseInternalStructureInsteadOfFileName() throws Exception
    {
        String[][] rows = {
            {"产品甲", "否", "工区甲", "部件甲", "见证点甲", "工序甲", "0"}
        };

        assertEquals(1, field(parse(rows, "见证点模板_导入模板_20261019.xlsx", null), "totalRows"));
        assertEquals(1, field(parse(rows, "现场自行改名.xlsx", "模板版本：V1"), "totalRows"));
    }

    @Test
    void unsupportedInternalVersionIsRejectedRegardlessOfFileName()
    {
        ServiceException error = assertThrows(ServiceException.class, () -> parse(new String[][] {
            {"产品甲", "否", "工区甲", "部件甲", "见证点甲", "工序甲", "0"}
        }, "见证点模板导入模板_v1.xlsx", "模板版本：V3"));

        assertEquals("导入失败：模板版本 V3 当前不可校验，支持版本：V1、V2", error.getMessage());
    }

    private Object parse(String[][] data) throws Exception
    {
        return parse(data, "template.xlsx", null);
    }

    private Object parse(String[][] data, String fileName, String versionText) throws Exception
    {
        return ReflectionTestUtils.invokeMethod(service, "parseImportFile", file(data, fileName, versionText), "tester");
    }

    private MockMultipartFile file(String[][] data, String fileName, String versionText) throws Exception
    {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.createSheet("见证点模板明细");
            writeRow(sheet.createRow(0), new String[] {
                "产品类型", "是否核电", "工区", "部件名称", "见证点", "作业计划工序", "匹配修正"
            });
            for (int i = 0; i < data.length; i++) writeRow(sheet.createRow(i + 1), data[i]);
            if (versionText != null)
            {
                Sheet instructions = workbook.createSheet("填写说明");
                instructions.createRow(0).createCell(0).setCellValue(versionText);
            }
            workbook.write(output);
            return new MockMultipartFile("file", fileName,
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    private void writeRow(Row row, String[] values)
    {
        for (int i = 0; i < values.length; i++) row.createCell(i).setCellValue(values[i]);
    }

    private SfDictData dict(Long dictId, String label, String value)
    {
        SfDictData data = new SfDictData();
        data.setDictId(dictId);
        data.setDictLabel(label);
        data.setDictValue(value);
        data.setStatus("0");
        return data;
    }

    private Object field(Object target, String name) throws Exception
    {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }
}
