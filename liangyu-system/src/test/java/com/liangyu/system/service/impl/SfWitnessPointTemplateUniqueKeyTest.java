package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.util.List;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDictType;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.mapper.SfDictTypeMapper;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;
import com.liangyu.system.service.ISfDictDataService;

/** 验证见证点模板导入按六个业务字段判重。 */
class SfWitnessPointTemplateUniqueKeyTest
{
    private SfWitnessPointTemplateServiceImpl service;

    @BeforeEach
    void setUp()
    {
        service = new SfWitnessPointTemplateServiceImpl();
        SfDictTypeMapper typeMapper = mock(SfDictTypeMapper.class);
        ISfDictDataService dataService = mock(ISfDictDataService.class);
        ReflectionTestUtils.setField(service, "dictTypeMapper", typeMapper);
        ReflectionTestUtils.setField(service, "dictDataService", dataService);
        ReflectionTestUtils.setField(service, "templateMapper", mock(SfWitnessPointTemplateMapper.class));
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
        when(dataService.selectDictDataList(any())).thenAnswer(invocation -> {
            SfDictData query = invocation.getArgument(0);
            return switch (query.getDictId().intValue()) {
                case 1 -> List.of(dict(1L, "工区甲", "area-a"));
                case 2 -> List.of(dict(2L, "见证点甲", "point-a"), dict(2L, "见证点乙", "point-b"));
                default -> List.of(dict(3L, "工序甲", "process-a"));
            };
        });
    }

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

    @Test
    void missingWorkAreaIsListedForConfirmationInsteadOfRejectingTheRow() throws Exception
    {
        Object parsed = parse(new String[][] {
            {"产品甲", "否", "新工区", "部件甲", "见证点甲", "工序甲", "0"}
        });
        assertEquals(1, ((List<?>) field(parsed, "validRows")).size());
        assertTrue(((List<?>) field(parsed, "errors")).isEmpty());
        List<?> pending = (List<?>) field(parsed, "pendingDictItems");
        assertEquals(1, pending.size());
        assertEquals("work_area", field(pending.getFirst(), "dictType"));
        assertEquals(List.of(2), field(pending.getFirst(), "rowNumbers"));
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
            MockMultipartFile file = new MockMultipartFile("file", fileName,
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
            return ReflectionTestUtils.invokeMethod(service, "parseImportFile", file, "tester");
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
