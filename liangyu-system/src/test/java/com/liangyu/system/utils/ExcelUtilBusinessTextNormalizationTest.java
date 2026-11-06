package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

/** 验证通用 Excel 文本策略、字段名称兼容及关联导出标签。 */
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

    /** 新旧用户模板读取同一账号、姓名、联系号码和激活编码，保留前导零与座机。 */
    @Test
    void userHeaderAliasesPreserveValuesAndRejectDuplicateBusinessColumns() throws Exception
    {
        for (String[] headers : List.of(
            new String[] { "登录账号", "用户姓名", "联系电话", "激活状态" },
            new String[] { "工号", "员工名", "手机号", "激活" },
            new String[] { "用户账号", "用户昵称", "手机号码", "启用状态" }))
        {
            byte[] bytes = workbookBytes(headers, new String[] { "00123", "张三", "010-001", "是" });
            var util = new ExcelUtil<>(com.liangyu.common.core.domain.entity.SysUser.class);
            util.validateImportHeaders(new ByteArrayInputStream(bytes), "登录账号", "用户姓名");
            var user = util.importExcel(new ByteArrayInputStream(bytes)).get(0);
            assertEquals("00123", user.getUserName());
            assertEquals("张三", user.getNickName());
            assertEquals("010-001", user.getPhonenumber());
            assertEquals("Y", user.getActiveFlag());
        }
        byte[] duplicate = workbookBytes(new String[] { "登录账号", "工号" }, new String[] { "00123", "00999" });
        assertThrows(Exception.class, () -> new ExcelUtil<>(com.liangyu.common.core.domain.entity.SysUser.class)
            .importExcel(new ByteArrayInputStream(duplicate)));
    }

    /** 新名称和历史两种表头均导入同一字段，旧单号和原文件表头保持不变。 */
    @Test
    void rcaLegacyHeadersKeepProjectAndPartSnapshots() throws Exception
    {
        for (String header : List.of("意见整改单编号", "RCA编号", "报告编号"))
        {
            byte[] bytes = workbookBytes(new String[] { header, "制造工号", "部组件名称", "产品类型" },
                new String[] { "RCA-001", "000123", "转子", "汽轮机" });
            var row = new ExcelUtil<>(com.liangyu.system.domain.vo.SfRcaReportExportVo.class)
                .importExcel(new ByteArrayInputStream(bytes)).get(0);
            assertEquals("RCA-001", row.getReportNo());
            assertEquals("000123", row.getJobNo());
            assertEquals("转子", row.getComponentName());
            assertEquals("汽轮机", row.getProductType());
            try (Workbook workbook = org.apache.poi.ss.usermodel.WorkbookFactory.create(new ByteArrayInputStream(bytes)))
            {
                assertEquals(header, workbook.getSheetAt(0).getRow(0).getCell(0).getStringCellValue());
            }
        }
        assertEquals("意见整改单编号", com.liangyu.system.domain.vo.SfRcaReportExportVo.class
            .getDeclaredField("reportNo").getAnnotation(Excel.class).name());
    }

    /** Word仍使用原模板和部件快照，只统一可见字段标签。 */
    @Test
    void noticeWordUsesTheSameComponentAndNoticeDateLabels() throws Exception
    {
        var notice = new com.liangyu.system.domain.SfWitnessNotice();
        notice.setComponentName("转子部件");
        notice.setCustomerAttendJson("{}");
        notice.setInternalAttendJson("{}");
        byte[] bytes = new com.liangyu.system.service.SfWitnessNoticeDocumentService().generateDocument(notice);
        try (var document = new org.apache.poi.xwpf.usermodel.XWPFDocument(new ByteArrayInputStream(bytes)))
        {
            var table = document.getTables().get(0);
            assertEquals("部件名称", table.getRow(1).getCell(0).getText());
            assertEquals("转子部件", table.getRow(1).getCell(1).getText());
            assertTrue(table.getRow(5).getCell(0).getText().contains("提前通知日期："));
        }
    }

    /** 手工解析菜单也必须识别 v1/v2 表头，且不能静默选择同一字段的两个别名之一。 */
    @Test
    void manualImportHeadersRemainCompatibleAndRejectDuplicateAliases() throws Exception
    {
        Object[][] cases = {
            { new com.liangyu.system.service.impl.SfDispatchPlanServiceImpl(),
                new String[] { "项目工号", "产品类型", "部件名称", "工序名称", "计划开始日期", "计划完工日期", "工区" },
                new String[] { "工号", "产品类型", "部件", "工序", "计划开始", "完工日期", "执行工区" } },
            { new com.liangyu.system.service.impl.SfComponentPlanServiceImpl(),
                new String[] { "项目工号", "产品类型", "参考图号", "部件名称", "工序名称", "开工日期", "完工日期", "工区" },
                new String[] { "工号", "产品类型", "图号", "名称", "工序简述", "开工日期", "完工日期", "工区" } },
            { new com.liangyu.system.service.impl.SfWitnessPointTemplateServiceImpl(),
                new String[] { "产品类型", "是否核电", "工区", "部件名称", "见证点", "工序名称", "匹配修正天数" },
                new String[] { "产品类型", "是否核电", "工区", "部件名称", "见证点", "作业计划工序", "匹配修正" } },
            { new com.liangyu.system.service.impl.SfSupplierWitnessPlanServiceImpl(),
                new String[] { "项目工号", "部件名称", "见证点", "工序名称", "监理单位", "产品入库日期" },
                new String[] { "工号", "部件", "见证点", "工序", "监造单位", "产品入库期" } }
        };
        for (Object[] item : cases)
        {
            try (Workbook workbook = new XSSFWorkbook())
            {
                Sheet sheet = workbook.createSheet("业务数据");
                String[] current = (String[]) item[1];
                String[] legacy = (String[]) item[2];
                Row header = sheet.createRow(0);
                for (int i = 0; i < current.length; i++) header.createCell(i).setCellValue(current[i]);
                Object parsed = org.springframework.test.util.ReflectionTestUtils.invokeMethod(item[0], "findHeader", sheet);
                assertNotNull(parsed);
                java.util.Map<?, ?> columns = parsed instanceof java.util.Map<?, ?> map ? map
                    : (java.util.Map<?, ?>) org.springframework.test.util.ReflectionTestUtils.getField(parsed, "columns");
                assertTrue(columns.size() >= current.length);
                for (int i = 0; i < legacy.length; i++) header.getCell(i).setCellValue(legacy[i]);
                Object oldParsed = org.springframework.test.util.ReflectionTestUtils.invokeMethod(item[0], "findHeader", sheet);
                assertNotNull(oldParsed);
                java.util.Map<?, ?> oldColumns = oldParsed instanceof java.util.Map<?, ?> map ? map
                    : (java.util.Map<?, ?>) org.springframework.test.util.ReflectionTestUtils.getField(oldParsed, "columns");
                assertEquals(columns, oldColumns);
                // 工区在新旧模板中相同；追加它的重复列也应失败。
                header.createCell(legacy.length).setCellValue(current[current.length - 1]);
                assertThrows(com.liangyu.common.exception.ServiceException.class,
                    () -> org.springframework.test.util.ReflectionTestUtils.invokeMethod(item[0], "findHeader", sheet));
            }
        }
    }

    /** 构造真实工作簿，验证的是解析结果而非别名配置本身。 */
    private byte[] workbookBytes(String[] headers, String[] values) throws Exception
    {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.createSheet("业务数据");
            Row header = sheet.createRow(0);
            Row row = sheet.createRow(1);
            for (int i = 0; i < headers.length; i++)
            {
                header.createCell(i).setCellValue(headers[i]);
                row.createCell(i).setCellValue(values[i]);
            }
            workbook.write(output);
            return output.toByteArray();
        }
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
