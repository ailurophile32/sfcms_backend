package com.liangyu.web.controller.system;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
