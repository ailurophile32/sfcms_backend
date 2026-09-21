package com.liangyu.common.utils.poi;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddressList;

/**
 * 增强已有导入模板：保持业务 Sheet/表头不变，追加逐字段说明和下载时参考值。
 * 选项由业务服务实时查询传入；说明采用纵向字段表，不能被识别成示例业务行。
 */
public final class ExcelImportTemplateSupport
{
    private ExcelImportTemplateSupport() { }

    public static void decorate(Workbook workbook, String note, Map<String, String> rules,
        Map<String, List<String>> options, Set<String> allowNew)
    {
        int businessSheets = workbook.getNumberOfSheets();
        Sheet instructions = workbook.createSheet("填写说明");
        write(instructions, 0, "导入说明", "模板结构：固定业务字段；格式版本：1");
        write(instructions, 1, "生成时间", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        write(instructions, 2, "使用方法", "填写业务 Sheet；不要修改表头和工作表名称。说明和字典参考不参与导入。结构有效的旧模板可以继续使用。");
        write(instructions, 3, "提交规则", "整批校验，任一行错误均不导入业务数据；下载含错误标注的文件，修正后重新导入完整文件。");
        write(instructions, 4, "本菜单规则", note);
        write(instructions, 5, "参考值", "选项为下载时有效值，文件不会自动更新。导入时按最新状态复核；不自动恢复停用项。");
        write(instructions, 7, "工作表", "字段", "填写要求与示例");
        int instructionRow = 8;
        Map<String, List<String>> activeOptions = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, List<String>> option : options.entrySet())
        {
            List<String> values = option.getValue().stream()
                .filter(value -> value != null && !value.isBlank()).distinct().toList();
            if (!values.isEmpty()) activeOptions.put(option.getKey(), values);
        }
        Sheet reference = activeOptions.isEmpty() ? null : workbook.createSheet("字典参考");
        if (reference != null) write(reference, 0, "字段", "当前有效名称");
        int referenceRow = 1;
        Map<String, String> ranges = new java.util.HashMap<>();
        for (Map.Entry<String, List<String>> option : activeOptions.entrySet())
        {
            List<String> values = option.getValue();
            int first = referenceRow + 1;
            for (String value : values) write(reference, referenceRow++, option.getKey(), value);
            String name = "sf_import_option_" + ranges.size();
            Name range = workbook.createName();
            range.setNameName(name);
            range.setRefersToFormula("'字典参考'!$B$" + first + ":$B$" + referenceRow);
            ranges.put(option.getKey(), name);
        }
        for (int s = 0; s < businessSheets; s++)
        {
            Sheet sheet = workbook.getSheetAt(s);
            if (workbook.isSheetHidden(s) || workbook.isSheetVeryHidden(s)) continue;
            Row header = sheet.getRow(0);
            if (header == null) continue;
            org.apache.poi.xssf.usermodel.XSSFSheet xmlSheet = sheet instanceof org.apache.poi.xssf.usermodel.XSSFSheet xssf
                ? xssf : workbook instanceof org.apache.poi.xssf.streaming.SXSSFWorkbook streaming
                    ? streaming.getXSSFWorkbook().getSheet(sheet.getSheetName()) : null;
            if (xmlSheet != null && xmlSheet.getCTWorksheet().isSetDataValidations())
                xmlSheet.getCTWorksheet().unsetDataValidations();
            sheet.createFreezePane(0, 1);
            for (Cell cell : header)
            {
                String field = cell.getStringCellValue();
                String businessField = field.replace("*", "").replace("＊", "");
                String existing = cell.getCellComment() == null ? "" : cell.getCellComment().getString().getString();
                String rule = rules.getOrDefault(businessField,
                    existing.isBlank() ? "按字段含义填写；文本请保留原值。" : existing);
                if (activeOptions.containsKey(businessField)) rule += allowNew.contains(businessField)
                    ? " 可选现有名称，也可手填新名称；新名称须确认后新增。"
                    : " 请填写当前有效参考名称；缺失或停用时先维护基础数据。";
                if (cell.getCellComment() != null)
                    cell.getCellComment().setString(workbook.getCreationHelper().createRichTextString(rule));
                else ExcelUtil.addCellComment(cell, rule);
                write(instructions, instructionRow++, sheet.getSheetName(), field, rule);
                if (ranges.containsKey(businessField))
                {
                    DataValidationHelper helper = sheet.getDataValidationHelper();
                    DataValidation validation = helper.createValidation(
                        helper.createFormulaListConstraint(ranges.get(businessField)),
                        new CellRangeAddressList(1, 5000, cell.getColumnIndex(), cell.getColumnIndex()));
                    validation.setEmptyCellAllowed(true);
                    validation.setShowErrorBox(!allowNew.contains(businessField));
                    validation.setErrorStyle(DataValidation.ErrorStyle.STOP);
                    validation.createErrorBox("请检查填写值", "请从当前有效参考值中选择，或重新下载模板。");
                    validation.setShowPromptBox(true);
                    validation.createPromptBox("填写提示", allowNew.contains(businessField)
                        ? "新名称可手填，导入时需确认新增。" : "参考值以导入时系统状态为准。");
                    sheet.addValidationData(validation);
                }
                if ("匹配修正".equals(field))
                {
                    DataValidationHelper helper = sheet.getDataValidationHelper();
                    DataValidation validation = helper.createValidation(helper.createIntegerConstraint(
                        DataValidationConstraint.OperatorType.BETWEEN, "-30", "30"),
                        new CellRangeAddressList(1, 5000, cell.getColumnIndex(), cell.getColumnIndex()));
                    validation.setShowErrorBox(true);
                    validation.createErrorBox("匹配修正", "请填写 -30 至 30 的整数，未修正填 0。");
                    sheet.addValidationData(validation);
                }
            }
        }
        formatGuide(workbook, instructions, 3);
        if (reference != null) formatGuide(workbook, reference, 2);
    }

    private static void write(Sheet sheet, int index, String... values)
    {
        Row row = sheet.createRow(index);
        for (int column = 0; column < values.length; column++) row.createCell(column).setCellValue(values[column]);
    }

    private static void formatGuide(Workbook workbook, Sheet sheet, int columns)
    {
        CellStyle style = workbook.createCellStyle();
        style.setWrapText(true);
        style.setVerticalAlignment(VerticalAlignment.TOP);
        for (Row row : sheet)
        {
            row.setHeightInPoints(42);
            for (Cell cell : row) cell.setCellStyle(style);
        }
        sheet.setColumnWidth(0, 28 * 256);
        sheet.setColumnWidth(1, 65 * 256);
        if (columns > 2) sheet.setColumnWidth(2, 90 * 256);
        sheet.createFreezePane(0, 1);
    }
}
