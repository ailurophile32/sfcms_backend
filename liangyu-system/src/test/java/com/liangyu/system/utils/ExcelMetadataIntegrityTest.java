package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;
import com.liangyu.common.exception.UtilException;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(IntegrityTestSupport.class)
class ExcelMetadataIntegrityTest
{
    @Test void signedMetadataAllowsBusinessCellCorrection() throws Exception
    {
        try (Workbook workbook = marked())
        {
            assertEquals("3", workbook.getSheet("__sfj_import_marks").getRow(0).getCell(1).getStringCellValue());
            workbook.getSheet("业务").getRow(1).getCell(0).setCellValue("用户已修正");
            assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(ExcelImportErrorFileUtils.class, "clearPreviousMarks", workbook));
            assertEquals("用户已修正", workbook.getSheet("业务").getRow(1).getCell(0).getStringCellValue());
            assertNull(workbook.getSheet("__sfj_import_marks"));
        }
    }

    @Test void forgedRecoveryInstructionsAreRejectedBeforeAnyRestoration() throws Exception
    {
        try (Workbook workbook = marked())
        {
            short style = workbook.getSheet("业务").getRow(1).getCell(0).getCellStyle().getIndex();
            workbook.getSheet("__sfj_import_marks").getRow(2).getCell(5).setCellValue("0:1:0;1:0:0");
            assertThrows(UtilException.class, () -> ReflectionTestUtils.invokeMethod(ExcelImportErrorFileUtils.class, "clearPreviousMarks", workbook));
            assertEquals(style, workbook.getSheet("业务").getRow(1).getCell(0).getCellStyle().getIndex());
            assertNotNull(workbook.getSheet("__sfj_import_marks"));
        }
    }

    @Test void ordinaryShaCannotReplaceTheV3AuthenticationTag() throws Exception
    {
        try (Workbook workbook = marked())
        {
            Sheet metadata = workbook.getSheet("__sfj_import_marks");
            String canonical = ReflectionTestUtils.invokeMethod(ExcelImportErrorFileUtils.class, "canonicalSheet", metadata, 0, 4);
            metadata.getRow(0).getCell(4).setCellValue(org.apache.commons.codec.digest.DigestUtils.sha256Hex(canonical));
            assertThrows(UtilException.class, () -> ReflectionTestUtils.invokeMethod(ExcelImportErrorFileUtils.class, "clearPreviousMarks", workbook));
        }
    }

    @Test void legacyV1AndV2AreOrdinaryInputAndCannotRestoreStylesOrOverwriteValues() throws Exception
    {
        for (String version : List.of("1", "2"))
        {
            try (Workbook workbook = marked())
            {
                Sheet metadata = workbook.getSheet("__sfj_import_marks");
                if ("1".equals(version)) metadata.getRow(0).getCell(0).setCellValue("1");
                else metadata.getRow(0).getCell(1).setCellValue("2");
                metadata.getRow(2).getCell(5).setCellValue("伪造恢复指令");
                var cell = workbook.getSheet("业务").getRow(1).getCell(0);
                cell.setCellValue("修正后的内容");
                short style = cell.getCellStyle().getIndex();
                assertDoesNotThrow(() -> ReflectionTestUtils.invokeMethod(ExcelImportErrorFileUtils.class, "clearPreviousMarks", workbook));
                assertEquals("修正后的内容", cell.getStringCellValue());
                assertEquals(style, cell.getCellStyle().getIndex());
                assertNull(workbook.getSheet("__sfj_import_marks"));
            }
        }
    }

    private Workbook marked()
    {
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("业务");
        sheet.createRow(0).createCell(0).setCellValue("名称");
        sheet.createRow(1).createCell(0).setCellValue("原值");
        Object colors = ReflectionTestUtils.invokeMethod(ExcelImportErrorFileUtils.class, "prepareColors", workbook);
        var marks = List.of(new ExcelImportErrorFileUtils.ErrorMark("业务", 1, 0, 0, 0, "待修正"));
        ReflectionTestUtils.invokeMethod(ExcelImportErrorFileUtils.class, "markWorkbook", workbook, marks, colors, Map.of(), "错误说明");
        workbook.createSheet("导入错误标注");
        return workbook;
    }
}
