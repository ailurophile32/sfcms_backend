package com.liangyu.web.controller.system;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorDetail;
import com.liangyu.system.domain.SfDictData;

/** 当前业务字典项 Excel 模板和解析；文件中的字典归属始终由请求参数决定。 */
final class SfDictDataImportSupport
{
    static final int MAX_ROWS = 500;
    static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final String[] HEADERS = { "显示名称", "存储值", "排序", "状态", "是否默认", "备注" };

    private SfDictDataImportSupport()
    {
    }

    record ParseResult(String sheetName, int valueColumn, List<SfDictData> items,
        List<Integer> rowNumbers, List<ErrorDetail> errors)
    {
    }

    /** 拒绝宏、外部链接和嵌入对象，避免把不安全文件回传为错误工作簿。 */
    static boolean hasUnsafeParts(byte[] bytes) throws IOException
    {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes)))
        {
            ZipEntry entry;
            int count = 0;
            long expandedBytes = 0;
            byte[] buffer = new byte[8192];
            while ((entry = zip.getNextEntry()) != null)
            {
                if (++count > 1000) return true;
                String name = entry.getName().toLowerCase(Locale.ROOT);
                if (name.contains("vbaproject") || name.contains("externallinks/")
                        || name.contains("embeddings/") || name.endsWith("connections.xml"))
                    return true;
                int read;
                while ((read = zip.read(buffer)) != -1)
                {
                    expandedBytes += read;
                    if (expandedBytes > 20L * 1024 * 1024) return true;
                }
            }
        }
        return false;
    }

    /** 解析单 Sheet 模板，保留真实行列坐标以生成可修正的错误工作簿。 */
    static ParseResult parse(byte[] bytes) throws IOException
    {
        List<SfDictData> items = new ArrayList<>();
        List<Integer> rowNumbers = new ArrayList<>();
        List<ErrorDetail> errors = new ArrayList<>();
        String sheetName = null;
        int valueColumn = -1;
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes)))
        {
            if (workbook.getNumberOfSheets() < 1 || workbook.getNumberOfSheets() > 3)
            {
                errors.add(new ErrorDetail(null, null, null, "只能上传一个数据 Sheet、填写说明和导入错误标注 Sheet"));
                return new ParseResult(null, -1, items, rowNumbers, errors);
            }
            for (int index = 1; index < workbook.getNumberOfSheets(); index++)
            {
                String name = workbook.getSheetName(index);
                if (!"填写说明".equals(name) && !"导入错误标注".equals(name))
                    errors.add(new ErrorDetail(name, null, null, "存在未知工作表"));
            }
            if (!errors.isEmpty()) return new ParseResult(null, -1, items, rowNumbers, errors);
            Sheet sheet = workbook.getSheetAt(0);
            sheetName = sheet.getSheetName();
            Row header = sheet.getRow(0);
            if (header == null)
            {
                errors.add(new ErrorDetail(sheet.getSheetName(), 1, null, "缺少表头"));
                return new ParseResult(sheet.getSheetName(), -1, items, rowNumbers, errors);
            }
            DataFormatter formatter = new DataFormatter();
            Map<String, Integer> columns = new HashMap<>();
            for (int column = 0; column < header.getLastCellNum(); column++)
            {
                String name = value(header.getCell(column), formatter).trim();
                if (name.isEmpty()) continue;
                if (!List.of(HEADERS).contains(name) && !"错误说明".equals(name))
                    errors.add(new ErrorDetail(sheetName, 1, name, column, "存在未知业务列"));
                else if (columns.putIfAbsent(name, column) != null)
                    errors.add(new ErrorDetail(sheetName, 1, name, column, "表头重复"));
            }
            int[] positions = new int[HEADERS.length];
            for (int field = 0; field < HEADERS.length; field++)
            {
                Integer position = columns.get(HEADERS[field]);
                if (position == null)
                {
                    errors.add(new ErrorDetail(sheetName, 1, HEADERS[field], "缺少必需表头"));
                }
                else positions[field] = position;
            }
            if (!errors.isEmpty()) return new ParseResult(sheet.getSheetName(), -1, items, rowNumbers, errors);
            valueColumn = positions[1];
            Set<String> values = new HashSet<>();
            for (int rowIndex = 1; rowIndex <= sheet.getLastRowNum(); rowIndex++)
            {
                Row row = sheet.getRow(rowIndex);
                if (row == null) continue;
                String[] cells = new String[HEADERS.length];
                boolean empty = true;
                for (int column = 0; column < HEADERS.length; column++)
                {
                    int actualColumn = positions[column];
                    Cell cell = row.getCell(actualColumn);
                    if (cell != null && cell.getCellType() == CellType.FORMULA)
                    {
                        errors.add(new ErrorDetail(sheet.getSheetName(), rowIndex + 1, HEADERS[column], actualColumn,
                            "不允许使用公式"));
                    }
                    cells[column] = value(cell, formatter).trim();
                    empty &= cells[column].isEmpty();
                }
                if (empty) continue;
                if (items.size() >= MAX_ROWS)
                {
                    errors.add(new ErrorDetail(sheet.getSheetName(), rowIndex + 1, null, "每次最多导入500行"));
                    break;
                }
                if (cells[0].isEmpty() || cells[0].length() > 100)
                    errors.add(new ErrorDetail(sheet.getSheetName(), rowIndex + 1, HEADERS[0], positions[0],
                        "显示名称必填且不能超过100个字符"));
                if (cells[1].isEmpty() || cells[1].length() > 100)
                    errors.add(new ErrorDetail(sheet.getSheetName(), rowIndex + 1, HEADERS[1], positions[1],
                        "存储值必填且不能超过100个字符"));
                else if (!values.add(cells[1]))
                    errors.add(new ErrorDetail(sheet.getSheetName(), rowIndex + 1, HEADERS[1], positions[1],
                        "文件内存储值重复"));
                Long sort = null;
                try
                {
                    if (!cells[2].isEmpty()) sort = Long.parseLong(cells[2]);
                    if (sort != null && sort < 0) throw new NumberFormatException();
                }
                catch (NumberFormatException e)
                {
                    errors.add(new ErrorDetail(sheet.getSheetName(), rowIndex + 1, HEADERS[2], positions[2],
                        "排序须为非负整数"));
                }
                String status = cells[3].isEmpty() || "启用".equals(cells[3]) ? "0"
                    : "停用".equals(cells[3]) ? "1" : null;
                if (status == null)
                    errors.add(new ErrorDetail(sheet.getSheetName(), rowIndex + 1, HEADERS[3], positions[3],
                        "状态只能填写启用或停用"));
                Integer isDefault = cells[4].isEmpty() || "否".equals(cells[4]) ? 0
                    : "是".equals(cells[4]) ? 1 : null;
                if (isDefault == null)
                    errors.add(new ErrorDetail(sheet.getSheetName(), rowIndex + 1, HEADERS[4], positions[4],
                        "是否默认只能填写是或否"));
                if (cells[5].length() > 500)
                    errors.add(new ErrorDetail(sheet.getSheetName(), rowIndex + 1, HEADERS[5], positions[5],
                        "备注不能超过500个字符"));
                SfDictData item = new SfDictData();
                item.setDictLabel(cells[0]);
                item.setDictValue(cells[1]);
                item.setDictSort(sort);
                item.setStatus(status);
                item.setIsDefault(isDefault);
                item.setRemark(cells[5]);
                items.add(item);
                rowNumbers.add(rowIndex + 1);
            }
        }
        if (items.isEmpty() && errors.isEmpty())
            errors.add(new ErrorDetail(null, null, null, "文件中没有可导入的字典项"));
        return new ParseResult(sheetName, valueColumn, items, rowNumbers, errors);
    }

    /** 下载空模板；数据 Sheet 不放示例行，避免示例被当成真实字典项。 */
    static void writeTemplate(HttpServletResponse response) throws IOException
    {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''%E4%B8%9A%E5%8A%A1%E5%AD%97%E5%85%B8%E9%A1%B9%E5%AF%BC%E5%85%A5%E6%A8%A1%E6%9D%BF.xlsx");
        try (Workbook workbook = new XSSFWorkbook())
        {
            Sheet data = workbook.createSheet("字典项");
            Row header = data.createRow(0);
            for (int column = 0; column < HEADERS.length; column++)
            {
                header.createCell(column).setCellValue(HEADERS[column]);
                data.setColumnWidth(column, column < 2 ? 24 * 256 : 18 * 256);
            }
            CellStyle textStyle = workbook.createCellStyle();
            textStyle.setDataFormat(workbook.createDataFormat().getFormat("@"));
            data.setDefaultColumnStyle(1, textStyle);
            Sheet notes = workbook.createSheet("填写说明");
            String[] lines = { "仅导入当前打开的字典；只新增，不覆盖或删除已有项。", "显示名称、存储值必填，最多100字符。", "排序可留空，须为非负整数。", "状态填启用或停用，留空默认为启用。", "是否默认填是或否，留空默认为否。", "备注可留空，最多500字符。", "仅支持 .xlsx，文件不超过5MB、数据不超过500行。", "同一文件或当前字典中存储值重复时，整批不导入。" };
            for (int index = 0; index < lines.length; index++) notes.createRow(index).createCell(0).setCellValue(lines[index]);
            notes.setColumnWidth(0, 82 * 256);
            workbook.write(response.getOutputStream());
        }
    }

    private static String value(Cell cell, DataFormatter formatter)
    {
        return cell == null ? "" : formatter.formatCellValue(cell);
    }
}
