package com.liangyu.web.controller.system;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

class SfDictDataImportSupportTest
{
    /** 空行、列序和公共隐藏标记页不能破坏重复定位；错误原件修正后可直接重导。 */
    @Test
    @SuppressWarnings("unchecked")
    void duplicatesKeepPhysicalCoordinatesAndMarkedWorkbookCanBeReimported(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception
    {
        byte[] bytes;
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream())
        {
            var sheet = workbook.createSheet("字典项");
            sheet.createRow(0).createCell(0).setCellValue("状态");
            sheet.getRow(0).createCell(1).setCellValue("显示名称");
            sheet.createRow(1).createCell(1).setCellValue("重复名称");
            sheet.createRow(3).createCell(1).setCellValue("重复名称");
            workbook.createSheet("填写说明");
            workbook.write(output);
            bytes = output.toByteArray();
        }
        var parsed = SfDictDataImportSupport.parse(bytes);
        assertEquals(java.util.List.of(2, 4), parsed.rowNumbers());
        assertEquals(2, parsed.labelColumn());
        parsed.items().get(0).setDictValue("1");
        parsed.items().get(1).setDictValue("2");
        var dict = new com.liangyu.system.domain.SfDictType();
        dict.setDictName("验收字典"); dict.setDictType("test");
        var failure = assertThrows(com.liangyu.common.exception.ServiceException.class,
            () -> com.liangyu.system.utils.DictionaryItems.validateBusiness(dict, parsed.items()));
        var method = SfDictDataController.class.getDeclaredMethod("duplicateErrors",
            SfDictDataImportSupport.ParseResult.class,
            com.liangyu.system.utils.DictionaryItems.DuplicateException.class);
        method.setAccessible(true);
        var errors = (java.util.List<com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorDetail>)
            method.invoke(new SfDictDataController(), parsed, failure.getCause());
        assertEquals(java.util.List.of(2, 4), errors.stream().map(error -> error.rowNumber()).toList());
        assertTrue(errors.stream().allMatch(error -> error.columnIndex() == 2));
        String oldProfile = com.liangyu.common.config.LiangYuConfig.getProfile();
        var config = new com.liangyu.common.config.LiangYuConfig();
        config.setProfile(directory.toString());
        try
        {
            String file = com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.markAndSaveDetails(bytes,
                "验收字典.xlsx", new com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ImportSummary(2, 0, 2, 0, null), errors);
            byte[] corrected;
            try (var workbook = new XSSFWorkbook(java.nio.file.Files.newInputStream(
                    java.nio.file.Path.of(com.liangyu.common.config.LiangYuConfig.getDownloadPath()).resolve(file)));
                 var output = new ByteArrayOutputStream())
            {
                assertTrue(workbook.getNumberOfSheets() > 3);
                var cell = workbook.getSheet("字典项").getRow(3).getCell(1);
                var font = workbook.getFontAt(cell.getCellStyle().getFontIndexAsInt());
                assertEquals("FFFF4D4F", font.getXSSFColor().getARGBHex());
                assertEquals("重复名称", workbook.getSheet("字典项").getRow(1).getCell(1).getStringCellValue());
                cell.setCellValue("修正后的名称");
                workbook.write(output);
                corrected = output.toByteArray();
            }
            var reparsed = SfDictDataImportSupport.parse(corrected);
            assertTrue(reparsed.errors().isEmpty());
            assertEquals(2, reparsed.items().size());
            assertEquals("修正后的名称", reparsed.items().get(1).getDictLabel());
        }
        finally { config.setProfile(oldProfile); }
    }

    @Test
    void templateUsesCurrentDictionaryNameAndTwoInputColumns() throws Exception
    {
        MockHttpServletResponse response = new MockHttpServletResponse();
        SfDictDataImportSupport.writeTemplate(response, "知识文档类型");

        String disposition = response.getHeader("Content-Disposition");
        assertTrue(URLDecoder.decode(disposition, StandardCharsets.UTF_8).contains("知识文档类型导入模板_v1.xlsx"));
        try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            var header = workbook.getSheetAt(0).getRow(0);
            assertEquals("显示名称", header.getCell(0).getStringCellValue());
            assertEquals("状态", header.getCell(1).getStringCellValue());
            assertEquals(2, header.getLastCellNum());
        }
    }

    @Test
    void parseOnlyReadsNameAndStatus() throws Exception
    {
        byte[] bytes;
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream())
        {
            var sheet = workbook.createSheet("字典项");
            sheet.createRow(0).createCell(0).setCellValue("显示名称");
            sheet.getRow(0).createCell(1).setCellValue("状态");
            sheet.createRow(1).createCell(0).setCellValue("技术文件");
            sheet.getRow(1).createCell(1).setCellValue("停用");
            workbook.write(output);
            bytes = output.toByteArray();
        }

        var result = SfDictDataImportSupport.parse(bytes);
        assertTrue(result.errors().isEmpty());
        assertEquals(1, result.items().size());
        assertEquals("技术文件", result.items().get(0).getDictLabel());
        assertEquals("1", result.items().get(0).getStatus());
        assertNull(result.items().get(0).getDictValue());
        assertNull(result.items().get(0).getIsDefault());
    }
}
