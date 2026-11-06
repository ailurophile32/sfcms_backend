package com.liangyu.common.utils.poi;

import java.io.IOException;
import java.util.List;
import java.util.function.Function;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.file.FileUtils;

/**
 * 当前视图 Excel 导出器。
 *
 * 功能职责：按后端已校验的有序列定义生成单 Sheet XLSX，并近似映射页面像素列宽。
 * 输入：业务行、列标题、列宽和值提取函数。
 * 输出：浏览器可下载的 XLSX 响应。
 * 约束：列定义必须来自后端白名单；本类不解析前端字段、不查询数据库和不处理权限。
 */
public final class CurrentViewExcelExporter
{
    private static final int MIN_WIDTH_PIXELS = 80;

    private static final int MAX_WIDTH_PIXELS = 2000;

    private static final int MAX_EXCEL_WIDTH = 255 * 256;

    private static final int ROW_ACCESS_WINDOW_SIZE = 500;

    private CurrentViewExcelExporter()
    {
    }

    /** 后端已注册并绑定值提取函数的导出列。 */
    public record Column<T>(String key, String title, int width, Function<T, Object> valueExtractor)
    {
    }

    /**
     * 将当前视图数据写入 HTTP 响应。
     *
     * @param response HTTP 响应
     * @param rows 业务数据行
     * @param columns 按最终显示顺序排列的后端列定义
     * @param sheetName Sheet 名称
     * @param fileName 下载文件名
     * @param <T> 业务行类型
     */
    public static <T> void export(HttpServletResponse response, List<T> rows, List<Column<T>> columns,
        String sheetName, String fileName)
    {
        // 小型明细在内存直接写出，避免 SXSSF 为几十行也创建、压缩和清理磁盘临时文件。
        // 大列表继续使用原有固定窗口流式写出，不扩大批量导出的内存占用。
        Workbook workbook = rows.size() <= ROW_ACCESS_WINDOW_SIZE
            ? new XSSFWorkbook() : new SXSSFWorkbook(ROW_ACCESS_WINDOW_SIZE);
        if (workbook instanceof SXSSFWorkbook streaming) streaming.setCompressTempFiles(true);
        try (workbook)
        {
            Sheet sheet = workbook.createSheet(sheetName);
            CellStyle headerStyle = createHeaderStyle(workbook);
            Row header = sheet.createRow(0);
            for (int columnIndex = 0; columnIndex < columns.size(); columnIndex++)
            {
                Column<T> column = columns.get(columnIndex);
                Cell cell = header.createCell(columnIndex);
                cell.setCellValue(column.title());
                cell.setCellStyle(headerStyle);
                sheet.setColumnWidth(columnIndex, toExcelWidth(column.width()));
            }

            for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++)
            {
                T source = rows.get(rowIndex);
                Row row = sheet.createRow(rowIndex + 1);
                for (int columnIndex = 0; columnIndex < columns.size(); columnIndex++)
                {
                    writeCell(row.createCell(columnIndex), columns.get(columnIndex).valueExtractor().apply(source));
                }
            }

            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setCharacterEncoding("utf-8");
            FileUtils.setAttachmentResponseHeader(response, fileName);
            ServletOutputStream output = response.getOutputStream();
            workbook.write(output);
            output.flush();
        }
        catch (IOException exception)
        {
            throw new ServiceException("当前视图导出文件生成失败").setDetailMessage(exception.getMessage());
        }
        finally
        {
            // SXSSF 使用磁盘临时文件承载已刷出的行，任何出口都必须主动清理。
            if (workbook instanceof SXSSFWorkbook streaming) streaming.dispose();
        }
    }

    private static CellStyle createHeaderStyle(Workbook workbook)
    {
        CellStyle style = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setBold(true);
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        return style;
    }

    private static int toExcelWidth(int widthPixels)
    {
        int safeWidth = Math.max(MIN_WIDTH_PIXELS, Math.min(MAX_WIDTH_PIXELS, widthPixels));
        // Excel 列宽以字符的 1/256 为单位，按常用字体约 7 像素折算并受格式上限约束。
        return Math.min(MAX_EXCEL_WIDTH, (int) Math.round(safeWidth / 7.0D * 256));
    }

    private static void writeCell(Cell cell, Object value)
    {
        if (value == null)
        {
            cell.setCellValue("");
        }
        else if (value instanceof Number number)
        {
            cell.setCellValue(number.doubleValue());
        }
        else if (value instanceof Boolean bool)
        {
            cell.setCellValue(bool ? "是" : "否");
        }
        else
        {
            cell.setCellValue(String.valueOf(value));
        }
    }
}
