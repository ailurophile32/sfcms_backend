package com.liangyu.system.utils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipInputStream;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.ss.util.NumberToTextConverter;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFCell;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorDetail;
import com.liangyu.system.domain.SfStandardProcessTemplate;

/** 固定列五分组解析器：不执行公式，不读取字典，不把普通空 A 格向下填充。 */
public final class StandardProcessTemplateExcel
{
    public static final int MAX_ROWS = 5000;
    public static final int MAX_BYTES = 10 * 1024 * 1024;
    public static final String SHEET_NAME = "标准周期";
    public static final List<String> COMPONENTS = List.of("定子", "转子", "定子线圈", "转子线圈", "集电环/励磁机");
    // POI 零基列号，与用户约定的 B/F/K、M/Q/V、X/AB/AG、AI/AM/AR、AT/AX/BC 一一对应。
    private static final int[][] GROUPS = {{1, 5, 10}, {12, 16, 21}, {23, 27, 32}, {34, 38, 43}, {45, 49, 54}};

    private StandardProcessTemplateExcel() { }

    public record Parsed(List<SfStandardProcessTemplate> rows, List<ErrorDetail> errors, List<ErrorDetail> warnings,
        int sourceRows, int skippedRows, int invalidGroups, int incompleteGroups, int duplicateGroups) { }

    /** 格式可安全解析但模板不符时，允许生成仅附说明页的原文件副本。 */
    public static class TemplateException extends RuntimeException
    {
        public TemplateException(String message) { super(message); }
    }

    public static Parsed parse(byte[] bytes, String filename)
    {
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_BYTES)
            throw new ServiceException("请选择不超过10MB的 .xlsx 文件");
        if (filename == null || !filename.toLowerCase(Locale.ROOT).endsWith(".xlsx"))
            throw new ServiceException("仅支持 .xlsx 文件");
        checkExpandedSize(bytes);
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes)))
        {
            if (!(workbook instanceof XSSFWorkbook xlsx) || xlsx.isMacroEnabled()
                || !xlsx.getExternalLinksTable().isEmpty()
                || xlsx.getPackage().getParts().stream().anyMatch(p -> p.getPartName().getName().toLowerCase(Locale.ROOT).contains("vbaproject")))
                throw new ServiceException("文件实际类型不符，或包含宏、外部链接，不允许导入");
            // 同时排除关系文件中的外部目标；不执行上传文件中任何外部引用。
            for (var relation : xlsx.getPackage().getRelationships())
                if (relation.getTargetMode() == org.apache.poi.openxml4j.opc.TargetMode.EXTERNAL)
                    throw new ServiceException("文件包含外部链接，不允许导入");
            for (var part : xlsx.getPackage().getParts())
                if (!part.isRelationshipPart())
                    for (var relation : part.getRelationships())
                        if (relation.getTargetMode() == org.apache.poi.openxml4j.opc.TargetMode.EXTERNAL)
                            throw new ServiceException("文件包含外部链接，不允许导入");
            Sheet business = workbook.getSheet(SHEET_NAME);
            if (business == null) throw new TemplateException("缺少“标准周期”Sheet");
            if (business.getRow(0) == null) throw new TemplateException("“标准周期”Sheet缺少第1行标题");
            int cellCount = 0;
            for (Row row : business)
                for (Cell cell : row)
                {
                    if (++cellCount > 1_000_000) throw new ServiceException("“标准周期”Sheet单元格过多");
                }
            return read(business);
        }
        catch (TemplateException e) { throw e; }
        catch (ServiceException e) { throw e; }
        catch (Exception e) { throw new ServiceException("无法安全读取文件，请使用未加密、未损坏的 .xlsx 文件"); }
    }

    private static void checkExpandedSize(byte[] bytes)
    {
        try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes)))
        {
            long expanded = 0;
            int entries = 0;
            byte[] buffer = new byte[8192];
            while (zip.getNextEntry() != null)
            {
                if (++entries > 10000) throw new ServiceException("文件内部条目过多，无法安全导入");
                int count;
                while ((count = zip.read(buffer)) != -1)
                    if ((expanded += count) > 64L * 1024 * 1024)
                        throw new ServiceException("文件解压内容超过64MB，请仅保留模板相关内容");
            }
            if (entries == 0) throw new ServiceException("文件实际类型不是.xlsx");
        }
        catch (IOException e) { throw new ServiceException("文件损坏，无法安全读取.xlsx内容"); }
    }

    private static Parsed read(Sheet sheet)
    {
        DataFormatter formatter = new DataFormatter(Locale.ROOT);
        // 仅读取 Excel 已保存的结果；不得创建 FormulaEvaluator 或在服务端重算。
        formatter.setUseCachedValuesForFormulaCells(true);
        List<SfStandardProcessTemplate> rows = new ArrayList<>();
        List<ErrorDetail> errors = new ArrayList<>();
        List<ErrorDetail> warnings = new ArrayList<>();
        Map<List<String>, Integer> firstRows = new HashMap<>();
        // 仅对真正覆盖 A 列数据区的合并区域预计算产品类型，普通空单元格不补值。
        String[] mergedProduct = new String[sheet.getLastRowNum() + 1];
        for (CellRangeAddress region : sheet.getMergedRegions())
            if (region.getFirstColumn() == 0 && region.getLastColumn() == 0 && region.getFirstRow() > 0)
            {
                String value = text(sheet.getRow(region.getFirstRow()), 0, formatter);
                for (int r = region.getFirstRow(); r <= Math.min(region.getLastRow(), sheet.getLastRowNum()); r++)
                    mergedProduct[r] = value;
            }
        int sourceRows = 0, skippedRows = 0, invalidGroups = 0, incompleteGroups = 0, duplicates = 0;
        for (Row row : sheet)
        {
            if (row.getRowNum() == 0) continue;
            String product = mergedProduct[row.getRowNum()] != null ? mergedProduct[row.getRowNum()] : text(row, 0, formatter);
            boolean hasGroup = false;
            for (int[] group : GROUPS)
                for (int col : group) hasGroup |= hasInput(row, col, formatter);
            if (!hasGroup && product.isBlank()) continue;
            if (++sourceRows > MAX_ROWS) throw new TemplateException("非空数据行不能超过5000行");
            boolean validRow = false;
            for (int group = 0; group < GROUPS.length; group++)
            {
                int[] columns = GROUPS[group];
                String process = text(row, columns[0], formatter), area = text(row, columns[1], formatter);
                String cycle = text(row, columns[2], formatter);
                if (!hasInput(row, columns[0], formatter) && !hasInput(row, columns[1], formatter)
                    && !hasInput(row, columns[2], formatter)) continue;
                int before = errors.size();
                int warningsBefore = warnings.size();
                String component = COMPONENTS.get(group);
                validateText(sheet, row, 0, "产品类型", product, 100, component, errors, warnings);
                validateText(sheet, row, columns[0], "工序", process, 255, component, errors, warnings);
                validateText(sheet, row, columns[1], "工区", area, 100, component, errors, warnings);
                String days = null;
                try
                {
                    Cell cell = row.getCell(columns[2]);
                    String formulaError = formulaError(cell);
                    if (formulaError != null) throw new ServiceException(formulaError);
                    if (cell != null && resultType(cell) == CellType.ERROR)
                        throw new ServiceException("标准周期单元格包含Excel错误，请修正后重新导入");
                    boolean numeric = cell != null && resultType(cell) == CellType.NUMERIC;
                    if (numeric && DateUtil.isCellDateFormatted(cell))
                        throw new ServiceException("标准周期应为天数，不能填写日期");
                    // 数字读取Excel实际值的文本，避免显示格式舍入；文本保留原小数位。
                    days = numeric
                        ? NumberToTextConverter.toText(cell.getNumericCellValue()) : normalizeCycle(cycle);
                }
                catch (Exception e)
                {
                    addError(sheet, row, columns[2], component + "·标准周期",
                        e instanceof ServiceException ? e.getMessage() : "标准周期无法读取，请检查单元格内容", errors);
                }
                if (errors.size() > before) { invalidGroups++; continue; }
                if (warnings.size() > warningsBefore) { incompleteGroups++; continue; }
                validRow = true;
                Integer firstRow = firstRows.putIfAbsent(List.of(product, component, process, area), row.getRowNum() + 1);
                if (firstRow != null)
                {
                    duplicates++;
                    int duplicateRow = row.getRowNum() + 1;
                    String column = CellReference.convertNumToColString(columns[0]);
                    addError(sheet, row, columns[0], component + "·工序",
                        "文件内重复：第 " + duplicateRow + " 行（" + column + duplicateRow + "，" + component
                            + "）与第 " + firstRow + " 行（" + column + firstRow + "，" + component
                            + "）重复，产品类型、部件、工序、工区相同；保留第 " + firstRow + " 行，本组已跳过", warnings);
                    continue;
                }
                SfStandardProcessTemplate record = new SfStandardProcessTemplate();
                record.setProductType(product);
                record.setComponentName(component);
                record.setProcessName(process);
                record.setWorkArea(area);
                record.setStandardCycle(days);
                rows.add(record);
            }
            if (!validRow) skippedRows++;
        }
        return new Parsed(rows, errors, warnings, sourceRows, skippedRows, invalidGroups, incompleteGroups, duplicates);
    }

    public static String normalizeCycle(String days)
    {
        return days == null || days.isBlank() ? null : days.strip();
    }

    private static void validateText(Sheet sheet, Row row, int col, String name, String value,
        int max, String component, List<ErrorDetail> errors, List<ErrorDetail> warnings)
    {
        String formulaError = formulaError(row.getCell(col));
        if (formulaError != null)
            addError(sheet, row, col, component + "·" + name, formulaError, errors);
        else if (value.isBlank())
            addError(sheet, row, col, component + "·" + name, name + "未填写，该组已跳过", warnings);
        else if (value.codePointCount(0, value.length()) > max)
            addError(sheet, row, col, component + "·" + name, name + "长度不能超过" + max + "个字符", errors);
    }

    private static void addError(Sheet sheet, Row row, int col, String name, String reason, List<ErrorDetail> errors)
    {
        errors.add(new ErrorDetail(sheet.getSheetName(), row.getRowNum() + 1,
            name + "（" + CellReference.convertNumToColString(col) + "列）", col + 1, reason));
    }

    private static String text(Row row, int col, DataFormatter formatter)
    {
        Cell cell = row == null ? null : row.getCell(col);
        return cell == null || formulaError(cell) != null ? "" : formatter.formatCellValue(cell).strip();
    }

    private static boolean hasInput(Row row, int col, DataFormatter formatter)
    {
        Cell cell = row.getCell(col);
        return cell != null && (formulaError(cell) != null || !text(row, col, formatter).isBlank());
    }

    private static CellType resultType(Cell cell)
    {
        return cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
    }

    private static String formulaError(Cell cell)
    {
        if (cell == null || cell.getCellType() != CellType.FORMULA) return null;
        // POI 会把缺少 <v> 的公式缓存当成数字0；必须区分“无缓存”和真实的0。
        if (!(cell instanceof XSSFCell xssf) || !xssf.getCTCell().isSetV()
            || xssf.getCTCell().getV() == null
            || (xssf.getCTCell().getV().isBlank() && resultType(cell) != CellType.STRING))
            return "公式没有已保存的有效结果，请在Excel中重新计算并保存，或粘贴为值后重导";
        if (resultType(cell) != CellType.NUMERIC && resultType(cell) != CellType.STRING)
            return "公式结果须为文本或数字，请在Excel中修正并保存后重导";
        return null;
    }

    /** 固定模板只包含“标准周期”Sheet，保留五分组坐标，不追加说明页。 */
    public static void writeTemplate(OutputStream output) throws IOException
    {
        try (Workbook workbook = new XSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet(SHEET_NAME);
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("产品类型");
            sheet.setColumnWidth(0, 24 * 256);
            CellStyle titleStyle = workbook.createCellStyle();
            titleStyle.setFillForegroundColor(IndexedColors.LIGHT_CORNFLOWER_BLUE.getIndex());
            titleStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            for (int g = 0; g < GROUPS.length; g++)
            {
                String[] labels = {"工序", "工区", "标准周期（天）"};
                for (int c = 0; c < 3; c++)
                {
                    int col = GROUPS[g][c];
                    Cell cell = header.createCell(col);
                    cell.setCellValue(COMPONENTS.get(g) + "·" + labels[c]);
                    cell.setCellStyle(titleStyle);
                    sheet.setColumnWidth(col, (c == 0 ? 30 : 24) * 256);
                }
            }
            sheet.createFreezePane(1, 1);
            workbook.write(output);
        }
    }
}
