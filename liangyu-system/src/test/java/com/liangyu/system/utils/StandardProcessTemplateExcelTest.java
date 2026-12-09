package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;
import java.io.ByteArrayOutputStream;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import com.liangyu.common.exception.ServiceException;

/** 使用真实 Excel 文件验证固定坐标、空值、合并、精度和安全边界。 */
class StandardProcessTemplateExcelTest
{
    private final int[][] groups = {{1,5,10},{12,16,21},{23,27,32},{34,38,43},{45,49,54}};

    static byte[] bytes(Workbook workbook) throws Exception
    {
        var out = new ByteArrayOutputStream();
        workbook.write(out);
        return out.toByteArray();
    }

    private XSSFWorkbook workbook()
    {
        var workbook = new XSSFWorkbook();
        workbook.createSheet("标准周期").createRow(0).createCell(0).setCellValue("产品类型");
        return workbook;
    }

    private void group(Row row, int g, String process, String area, double days)
    {
        row.createCell(groups[g][0]).setCellValue(process);
        row.createCell(groups[g][1]).setCellValue(area);
        row.createCell(groups[g][2]).setCellValue(days);
    }

    @Test
    void readsAllFiveGroupsAtExactUserCoordinates() throws Exception
    {
        try (var workbook = workbook())
        {
            Row row = workbook.getSheetAt(0).createRow(1);
            row.createCell(0).setCellValue(" 10万空冷 ");
            for (int g=0;g<5;g++) group(row,g,"工序"+g,"文本工区"+g,g==0?0:1.25);
            var parsed = StandardProcessTemplateExcel.parse(bytes(workbook),"测试.xlsx");
            assertEquals(5,parsed.rows().size());
            assertEquals(StandardProcessTemplateExcel.COMPONENTS,parsed.rows().stream().map(r->r.getComponentName()).toList());
            for (int g=0;g<5;g++)
            {
                var actual=parsed.rows().get(g);
                assertEquals("10万空冷",actual.getProductType());
                assertEquals("工序"+g,actual.getProcessName());
                assertEquals("文本工区"+g,actual.getWorkArea());
            }
            assertEquals("0",parsed.rows().get(0).getStandardCycle());
            assertTrue(parsed.errors().isEmpty());
        }
    }

    @Test
    void onlyRealMergedProductCellsInheritAndGroupsRemainIndependent() throws Exception
    {
        try (var workbook = workbook())
        {
            Sheet sheet=workbook.getSheetAt(0);
            Row first=sheet.createRow(1); first.createCell(0).setCellValue("产品甲");
            group(first,0,"无工区","",3); group(first,1,"转子工序","金工工区",2);
            Row second=sheet.createRow(2); group(second,2,"线圈工序","任意文本工区",0.5);
            sheet.addMergedRegion(new CellRangeAddress(1,2,0,0));
            Row blank=sheet.createRow(3); group(blank,4,"空A不得继承","工区",1);
            Row productOnly=sheet.createRow(21); productOnly.createCell(0).setCellValue("仅产品");
            sheet.createRow(26);
            var parsed=StandardProcessTemplateExcel.parse(bytes(workbook),"测试.xlsx");
            assertEquals(2,parsed.rows().size());
            assertEquals("产品甲",parsed.rows().get(1).getProductType());
            assertEquals(0,parsed.invalidGroups());
            assertEquals(2,parsed.incompleteGroups());
            assertEquals(4,parsed.sourceRows());
            assertEquals(2,parsed.skippedRows());
            assertTrue(parsed.errors().isEmpty());
            assertTrue(parsed.warnings().stream().anyMatch(e->e.rowNumber()==2 && e.columnIndex()==6));
            assertTrue(parsed.warnings().stream().anyMatch(e->e.rowNumber()==4 && e.columnIndex()==1));
            assertTrue(parsed.warnings().stream().allMatch(e->e.message().contains("未填写") && !e.message().contains("长度")));
        }
    }

    @Test
    void cycleStringsHaveNoNumericPrecisionOrRangeLimitAndAreNotRounded() throws Exception
    {
        try (var workbook=workbook())
        {
            Row row=workbook.getSheetAt(0).createRow(1); row.createCell(0).setCellValue("产品");
            group(row,0,"缺周期","区",1); row.removeCell(row.getCell(10));
            group(row,1,"负数","区",-1);
            group(row,2,"超精度","区",1.001);
            CellStyle style=workbook.createCellStyle(); style.setDataFormat(workbook.createDataFormat().getFormat("0.00"));
            row.getCell(32).setCellStyle(style);
            group(row,3,"单位文字","区",1); row.getCell(43).setCellValue("2天");
            group(row,4,"有效","区",2.25);
            var parsed=StandardProcessTemplateExcel.parse(bytes(workbook),"测试.xlsx");
            assertEquals(5,parsed.rows().size());
            assertEquals("缺周期",parsed.rows().get(0).getProcessName());
            assertNull(parsed.rows().get(0).getStandardCycle());
            assertEquals("1.001",parsed.rows().get(2).getStandardCycle());
            assertEquals("2天",parsed.rows().get(3).getStandardCycle());
            assertTrue(parsed.errors().isEmpty());
            assertEquals(0,parsed.invalidGroups());
        }
    }

    @Test
    void optionalCycleAcceptsMissingBlankWhitespaceAndSavedEmptyFormulaWithoutDefaultingToZero() throws Exception
    {
        try(var workbook=workbook())
        {
            var sheet=workbook.getSheet("标准周期");
            Row row=sheet.createRow(1); row.createCell(0).setCellValue("产品");
            for(int g=0;g<5;g++) group(row,g,"工序"+g,"工区",1);
            row.removeCell(row.getCell(10));
            row.getCell(21).setBlank();
            row.getCell(32).setCellValue("   ");
            row.getCell(43).setCellFormula("\"\""); row.getCell(43).setCellValue("");
            row.getCell(54).setCellValue(0);
            var emptyFormula=sheet.createRow(2).createCell(10);
            emptyFormula.setCellFormula("\"\""); emptyFormula.setCellValue("");
            var parsed=StandardProcessTemplateExcel.parse(bytes(workbook),"选填周期.xlsx");
            assertTrue(parsed.errors().isEmpty()); assertTrue(parsed.warnings().isEmpty());
            assertEquals(5,parsed.rows().size()); assertEquals(1,parsed.sourceRows());
            for(int g=0;g<4;g++) assertNull(parsed.rows().get(g).getStandardCycle());
            assertEquals("0",parsed.rows().get(4).getStandardCycle());
        }
    }

    @Test
    void missingFieldsAreWarningsButFilledOverlongTextStillFails() throws Exception
    {
        try(var workbook=workbook())
        {
            Row row=workbook.getSheetAt(0).createRow(1); row.createCell(0).setCellValue("产品");
            group(row,0,"缺工区","",1);
            group(row,1,"", "有工区",1);
            group(row,2,"完整且无天数","区",1); row.removeCell(row.getCell(32));
            group(row,3,"工序","长".repeat(101),1);
            var parsed=StandardProcessTemplateExcel.parse(bytes(workbook),"提示.xlsx");
            assertEquals(2,parsed.incompleteGroups()); assertEquals(1,parsed.invalidGroups());
            assertEquals(2,parsed.warnings().size()); assertEquals(1,parsed.errors().size());
            assertEquals("工区未填写，该组已跳过",parsed.warnings().get(0).message());
            assertEquals("工序未填写，该组已跳过",parsed.warnings().get(1).message());
            assertEquals("工区长度不能超过100个字符",parsed.errors().get(0).message());
            assertEquals(1,parsed.rows().size()); assertNull(parsed.rows().get(0).getStandardCycle());
        }
    }

    @Test
    void punctuationVariantsStayDistinctAndOnlyExactTrimmedKeysAreDuplicates() throws Exception
    {
        try (var workbook = workbook())
        {
            for (int i = 1; i <= 3; i++)
            {
                Row row = workbook.getSheetAt(0).createRow(i);
                row.createCell(0).setCellValue(" 产 品（Ａ） ");
                group(row, 4, i == 2 ? " 励磁机去毛、清理 " : " 励磁机去毛，清理 ",
                    " 金 工（甲） ", i == 2 ? 0.5 : i == 1 ? 1 : 99);
            }
            var parsed = StandardProcessTemplateExcel.parse(bytes(workbook), "符号回归.xlsx");
            assertEquals(2, parsed.rows().size());
            assertEquals(1, parsed.duplicateGroups());
            assertTrue(parsed.errors().isEmpty());
            assertEquals("产 品（Ａ）", parsed.rows().get(0).getProductType());
            assertEquals("金 工（甲）", parsed.rows().get(0).getWorkArea());
            assertEquals(java.util.List.of("励磁机去毛，清理", "励磁机去毛、清理"),
                parsed.rows().stream().map(r -> r.getProcessName()).toList());
            assertEquals(java.util.List.of("1", "0.5"),
                parsed.rows().stream().map(r -> r.getStandardCycle()).toList());
            assertEquals(4, parsed.warnings().get(0).rowNumber());
        }
    }

    @Test
    void fileDuplicatesKeepFirstValidCycle() throws Exception
    {
        try (var workbook=workbook())
        {
            for(int i=1;i<=2;i++)
            {
                Row row=workbook.getSheetAt(0).createRow(i); row.createCell(0).setCellValue("产品");
                group(row,0,"同工序","同工区",i);
            }
            var parsed=StandardProcessTemplateExcel.parse(bytes(workbook),"测试.xlsx");
            assertEquals(1,parsed.rows().size());
            assertEquals(1,parsed.duplicateGroups());
            assertEquals("1",parsed.rows().get(0).getStandardCycle());
            assertTrue(parsed.errors().isEmpty()); assertEquals(0,parsed.incompleteGroups());
            assertEquals(1,parsed.warnings().size());
            assertEquals(3,parsed.warnings().get(0).rowNumber());
            assertEquals(2,parsed.warnings().get(0).columnIndex());
            assertTrue(parsed.warnings().get(0).message().contains("文件内重复"));
            assertTrue(parsed.warnings().get(0).message().contains("第 2 行"));
            assertTrue(parsed.warnings().get(0).message().contains("第 3 行（B3，定子）与第 2 行（B2，定子）重复"));
        }
    }

    @Test
    void everyDuplicatePointsToItsOwnFirstRowAndComponentCell() throws Exception
    {
        try(var workbook=workbook())
        {
            var sheet=workbook.getSheetAt(0);
            for(int r=1;r<=5;r++)
            {
                Row row=sheet.createRow(r); row.createCell(0).setCellValue("产品");
                group(row,0,r%2==1?"工序甲":"工序乙","工区",r);
                if(r==2 || r==5) group(row,1,"工序甲","工区",r);
            }
            var parsed=StandardProcessTemplateExcel.parse(bytes(workbook),"分别对应.xlsx");
            assertEquals(3,parsed.rows().size()); assertEquals(4,parsed.duplicateGroups());
            assertTrue(parsed.errors().isEmpty()); assertEquals(0,parsed.incompleteGroups());
            var messages=parsed.warnings().stream().map(w->w.message()).toList();
            assertTrue(messages.get(0).contains("第 4 行（B4，定子）与第 2 行（B2，定子）重复"));
            assertTrue(messages.get(1).contains("第 5 行（B5，定子）与第 3 行（B3，定子）重复"));
            assertTrue(messages.get(2).contains("第 6 行（B6，定子）与第 2 行（B2，定子）重复"));
            assertTrue(messages.get(3).contains("第 6 行（M6，转子）与第 3 行（M3，转子）重复"));
        }
    }

    @Test
    void formulasOutsideImportedCoordinatesDoNotBlockValidGroups() throws Exception
    {
        try (var workbook=workbook())
        {
            var sheet=workbook.getSheetAt(0);
            sheet.getRow(0).createCell(2).setCellFormula("1+1");
            Row row=sheet.createRow(1); row.createCell(0).setCellValue("产品");
            group(row,0,"工序","工区文本",2);
            row.createCell(2).setCellFormula("1+1");
            workbook.createSheet("填写说明").createRow(0).createCell(0).setCellFormula("1+1");
            var parsed=StandardProcessTemplateExcel.parse(bytes(workbook),"原始文件.xlsx");
            assertEquals(1,parsed.rows().size());
            assertTrue(parsed.errors().isEmpty());
        }
    }

    @Test
    void formulaWithoutSavedResultSkipsOnlyItsGroup() throws Exception
    {
        try (var workbook=workbook())
        {
            Row row=workbook.getSheetAt(0).createRow(1); row.createCell(0).setCellValue("产品");
            group(row,0,"工序","区",1); row.getCell(10).setCellFormula("1+1");
            ((org.apache.poi.xssf.usermodel.XSSFCell)row.getCell(10)).getCTCell().unsetV();
            group(row,1,"有效转子工序","区",3);
            var parsed=StandardProcessTemplateExcel.parse(bytes(workbook),"测试.xlsx");
            assertEquals(1,parsed.rows().size());
            assertEquals("有效转子工序",parsed.rows().get(0).getProcessName());
            assertEquals(1,parsed.invalidGroups());
            assertTrue(parsed.errors().stream().anyMatch(e->e.columnIndex()==11 && e.message().contains("已保存")));
            row.getCell(10).setCellValue(1); row.getCell(10).removeFormula();
            workbook.createSheet("其他业务");
            assertEquals(2,StandardProcessTemplateExcel.parse(bytes(workbook),"测试.xlsx").rows().size());
        }
        try (var workbook=new org.apache.poi.hssf.usermodel.HSSFWorkbook())
        {
            workbook.createSheet("伪装文件");
            assertThrows(ServiceException.class,()->StandardProcessTemplateExcel.parse(bytes(workbook),"伪装.xlsx"));
        }
    }

    @Test
    void readsSavedFormulaTextAndNumericResultsWithoutRecalculating() throws Exception
    {
        try(var workbook=workbook())
        {
            var sheet=workbook.getSheetAt(0); Row row=sheet.createRow(1);
            var product=row.createCell(0); product.setCellFormula("\"原公式文字\""); product.setCellValue("已保存产品类型");
            group(row,0,"工序","区",1);
            var process=row.getCell(1); process.setCellFormula("\"不应计算的工序\""); process.setCellValue("已保存工序");
            var area=row.getCell(5); area.setCellFormula("\"不应计算的工区\""); area.setCellValue("已保存工区");
            var cycle=row.getCell(10); cycle.setCellFormula("1+1"); cycle.setCellValue(7.25);
            var parsed=StandardProcessTemplateExcel.parse(bytes(workbook),"测试.xlsx");
            var actual=parsed.rows().get(0);
            assertEquals("已保存产品类型",actual.getProductType());
            assertEquals("已保存工序",actual.getProcessName());
            assertEquals("已保存工区",actual.getWorkArea());
            assertEquals("7.25",actual.getStandardCycle());
            assertTrue(parsed.errors().isEmpty());
        }
    }

    @Test
    void cachedZeroAndLongDecimalsAreValidButFormulaErrorsAreNot() throws Exception
    {
        try(var workbook=workbook())
        {
            Row row=workbook.getSheetAt(0).createRow(1); row.createCell(0).setCellValue("产品");
            for(int g=0;g<4;g++) group(row,g,"工序"+g,"区",1);
            row.getCell(10).setCellFormula("99"); row.getCell(10).setCellValue(0);
            row.getCell(21).setCellFormula("1/0"); row.getCell(21).setCellErrorValue(FormulaError.DIV0.getCode());
            row.getCell(32).setCellFormula("1"); row.getCell(32).setCellValue(1.001);
            CellStyle style=workbook.createCellStyle(); style.setDataFormat(workbook.createDataFormat().getFormat("0.00"));
            row.getCell(32).setCellStyle(style);
            row.getCell(43).setCellFormula("1"); ((org.apache.poi.xssf.usermodel.XSSFCell)row.getCell(43)).getCTCell().unsetV();
            var parsed=StandardProcessTemplateExcel.parse(bytes(workbook),"测试.xlsx");
            assertEquals(2,parsed.rows().size()); assertEquals(2,parsed.invalidGroups());
            assertEquals("0",parsed.rows().get(0).getStandardCycle());
            assertEquals("1.001",parsed.rows().get(1).getStandardCycle());
        }
    }

    @Test
    void textDecimalsPreserveAllDigitsAndTrailingZeros() throws Exception
    {
        try(var workbook=workbook())
        {
            Row row=workbook.getSheetAt(0).createRow(1); row.createCell(0).setCellValue("产品");
            group(row,0,"长小数","区",1);
            row.getCell(10).setCellValue(" 0001.1234567890123456789000 ");
            group(row,1,"数值小数","区",0.123456789);
            var parsed=StandardProcessTemplateExcel.parse(bytes(workbook),"字符串.xlsx");
            assertTrue(parsed.errors().isEmpty());
            assertEquals("0001.1234567890123456789000",parsed.rows().get(0).getStandardCycle());
            assertEquals("0.123456789",parsed.rows().get(1).getStandardCycle());
        }
    }

    @Test
    void generatedTemplateHasNoExampleBusinessRowsAndCanBeReimported() throws Exception
    {
        var output=new ByteArrayOutputStream(); StandardProcessTemplateExcel.writeTemplate(output);
        try(var workbook=WorkbookFactory.create(new java.io.ByteArrayInputStream(output.toByteArray())))
        {
            assertEquals(1,workbook.getNumberOfSheets());
            assertEquals("标准周期",workbook.getSheetName(0));
        }
        var parsed=StandardProcessTemplateExcel.parse(output.toByteArray(),"标准工序模板库导入模板_v2.xlsx");
        assertTrue(parsed.rows().isEmpty()); assertEquals(0,parsed.sourceRows());
    }

    @Test
    void selectsStandardCycleByNameAndIgnoresAllOtherSheetsRegardlessOfOrderOrCount() throws Exception
    {
        try(var workbook=workbook())
        {
            Row row=workbook.getSheet("标准周期").createRow(1); row.createCell(0).setCellValue("产品");
            group(row,0,"应导入的工序","文本工区",1);
            for(int i=0;i<6;i++)
            {
                var other=workbook.createSheet("其他业务"+i);
                other.createRow(0).createCell(0).setCellValue("其他格式标题");
                var ignored=other.createRow(1); ignored.createCell(0).setCellValue("不应导入的产品");
                group(ignored,0,"不应导入的工序","其他工区",2);
            }
            workbook.setSheetOrder("其他业务0",0);
            for(int i=2;i<=5001;i++) workbook.getSheet("其他业务0").createRow(i).createCell(0).setCellValue("忽略的其他数据");
            var parsed=StandardProcessTemplateExcel.parse(bytes(workbook),"多Sheet原表.xlsx");
            assertEquals(1,parsed.sourceRows()); assertEquals(1,parsed.rows().size());
            assertEquals("应导入的工序",parsed.rows().get(0).getProcessName()); assertTrue(parsed.errors().isEmpty());
        }
    }

    @Test
    void missingStandardCycleSheetIsReportedWithoutFallingBackToAnotherSheet() throws Exception
    {
        try(var workbook=workbook())
        {
            workbook.setSheetName(0,"其他业务");
            var failure=assertThrows(StandardProcessTemplateExcel.TemplateException.class,
                ()->StandardProcessTemplateExcel.parse(bytes(workbook),"测试.xlsx"));
            assertEquals("缺少“标准周期”Sheet",failure.getMessage());
        }
    }

    @Test
    void overLimitRowsRejectWholeFile() throws Exception
    {
        try(var workbook=workbook())
        {
            for(int i=1;i<=5001;i++) workbook.getSheetAt(0).createRow(i).createCell(0).setCellValue("产品");
            assertThrows(StandardProcessTemplateExcel.TemplateException.class,()->StandardProcessTemplateExcel.parse(bytes(workbook),"测试.xlsx"));
        }
    }
}
