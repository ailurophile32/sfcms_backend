package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 装箱单工号规范化及 XLS/XLSX 制造令号识别回归，不连接数据库或保存上传文件。 */
class QualityReleasePackingListTest
{
    @ParameterizedTest(name = "保留装箱明细原序号，XLSX={0}")
    @ValueSource(booleans = { false, true })
    void preservesOriginalRowSequencesAcrossWorkbookRoundTrip(boolean xlsx) throws Exception
    {
        try (Workbook source = xlsx ? new XSSFWorkbook() : new HSSFWorkbook();
             ByteArrayOutputStream bytes = new ByteArrayOutputStream())
        {
            var sheet = source.createSheet("装箱单");
            Row header = sheet.createRow(0);
            List<String> headers = List.of("序号", "组件图号", "零件序号", "零件图号", "品名&规格", "单位", "数量", "备注");
            for (int column = 0; column < headers.size(); column++) header.createCell(column).setCellValue(headers.get(column));
            List<String> expected = List.of("001", "8", "10", "10", "", "002");
            for (int index = 0; index < expected.size(); index++)
            {
                Row row = sheet.createRow(index + 1);
                if (index == 0 || index == 2 || index == 3) row.createCell(0).setCellValue(expected.get(index));
                if (index == 1) row.createCell(0).setCellValue(8);
                if (index == 5)
                {
                    row.createCell(0).setCellValue(2);
                    CellStyle style = source.createCellStyle();
                    style.setDataFormat(source.createDataFormat().getFormat("000"));
                    row.getCell(0).setCellStyle(style);
                }
                row.createCell(3).setCellValue("14004872");
                row.createCell(4).setCellValue("钢六角螺栓");
            }
            source.write(bytes);
            try (Workbook parsed = WorkbookFactory.create(new ByteArrayInputStream(bytes.toByteArray())))
            {
                var rows = QualityReleasePackingList.readRows(parsed);
                assertEquals(expected, rows.toJavaList(com.alibaba.fastjson2.JSONObject.class).stream()
                        .map(row -> row.getString("sequence")).toList());
            }
        }
    }

    @Test
    void removesOnlyLeadingSapPrefixAndPreservesJobLetters()
    {
        assertEquals("B1300W15E004", QualityReleasePackingList.jobNo("Z-1307B1300W15E004"));
        assertEquals("C0300A26P001", QualityReleasePackingList.jobNo("Z-1307C0300A26P001"));
        assertEquals("B1300W15E004", QualityReleasePackingList.jobNo("B1300W15E004"));
        assertEquals("1300W15E004", QualityReleasePackingList.jobNo("1300W15E004"));
        assertEquals("B1300Z-1307W15E004", QualityReleasePackingList.jobNo("B1300Z-1307W15E004"));
        assertEquals("B1300Z-1307W15E004", QualityReleasePackingList.jobNo("Z-1307B1300Z-1307W15E004"));
    }

    @Test
    void keepsExistingEmptyAndWhitespaceHandling()
    {
        assertEquals("", QualityReleasePackingList.jobNo(null));
        assertEquals("", QualityReleasePackingList.jobNo(""));
        assertEquals("", QualityReleasePackingList.jobNo("   "));
        assertEquals("", QualityReleasePackingList.jobNo(" Z-1307 "));
        assertEquals("B1300W15E004", QualityReleasePackingList.jobNo("  Z-1307 B1300W15E004  "));
        assertEquals("B1300W15E004", QualityReleasePackingList.jobNo("  B1300W15E004  "));
    }

    @ParameterizedTest(name = "识别制造令号，XLSX={0}")
    @ValueSource(booleans = { false, true })
    void identifiesManufacturingJobFromExcelWithoutRemovingB(boolean xlsx) throws Exception
    {
        try (Workbook source = xlsx ? new XSSFWorkbook() : new HSSFWorkbook();
             ByteArrayOutputStream bytes = new ByteArrayOutputStream())
        {
            Row row = source.createSheet("装箱单").createRow(0);
            row.createCell(0).setCellValue("制造令号（工号）");
            row.createCell(1).setCellValue("Z-1307B1300W15E004");
            source.write(bytes);
            try (Workbook parsed = WorkbookFactory.create(new ByteArrayInputStream(bytes.toByteArray())))
            {
                assertEquals("B1300W15E004", QualityReleasePackingList.identifyJobNo(parsed));
                assertEquals("B1300W15E004", QualityReleasePackingList.identifySource(parsed).getString("jobNo"));
            }
        }
    }
}
