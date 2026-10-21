package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import com.liangyu.common.annotation.Excel;
import com.liangyu.common.utils.poi.ExcelUtil;

/** 验证通用 Excel 导入在业务校验和 setter 前应用统一文本策略。 */
class ExcelUtilBusinessTextNormalizationTest
{
    @Test
    void importNormalizesBusinessFieldsAndPreservesRawFileNames() throws Exception
    {
        byte[] bytes;
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.createSheet("Sheet1");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("产品类型");
            header.createCell(1).setCellValue("备注");
            header.createCell(2).setCellValue("来源文件");
            header.createCell(3).setCellValue("计划依据");
            Row data = sheet.createRow(1);
            data.createCell(0).setCellValue(" 汽 轮机（A） ");
            data.createCell(1).setCellValue(" 说明：“尺寸 不符”。 ");
            data.createCell(2).setCellValue("报告（终版）.xlsx");
            data.createCell(3).setCellValue("项目MPP,由服务事业部负责");
            workbook.write(output);
            bytes = output.toByteArray();
        }

        List<ImportRow> rows = new ExcelUtil<>(ImportRow.class).importExcel(new ByteArrayInputStream(bytes));

        assertEquals(1, rows.size());
        assertEquals("汽轮机(A)", rows.get(0).getProductType());
        assertEquals("说明:\"尺寸 不符\".", rows.get(0).getRemark());
        assertEquals("报告（终版）.xlsx", rows.get(0).getSourceFileName());
        assertEquals("5", rows.get(0).getPlanBasis());
    }

    public static class ImportRow
    {
        @Excel(name = "产品类型")
        private String productType;
        @Excel(name = "备注")
        private String remark;
        @Excel(name = "来源文件")
        private String sourceFileName;
        @Excel(name = "计划依据", readConverterExp = "5=项目MPP，由服务事业部负责")
        private String planBasis;

        public String getProductType() { return productType; }
        public void setProductType(String productType) { this.productType = productType; }
        public String getRemark() { return remark; }
        public void setRemark(String remark) { this.remark = remark; }
        public String getSourceFileName() { return sourceFileName; }
        public void setSourceFileName(String sourceFileName) { this.sourceFileName = sourceFileName; }
        public String getPlanBasis() { return planBasis; }
        public void setPlanBasis(String planBasis) { this.planBasis = planBasis; }
    }
}
