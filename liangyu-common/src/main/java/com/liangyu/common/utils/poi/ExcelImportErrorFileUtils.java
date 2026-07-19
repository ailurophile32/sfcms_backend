package com.liangyu.common.utils.poi;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFFont;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.exception.UtilException;
import com.liangyu.common.utils.file.FileUtils;

/**
 * Excel 导入错误文件标注工具。
 *
 * 功能职责：按工作表、行、列坐标标注数据错误，并将原工作簿保存到通用下载临时目录。
 * 输入：待标注工作簿、原始文件名以及零基行列错误坐标。
 * 输出：可供通用下载接口使用的临时文件名。
 * 约束：仅修改错误行背景和错误单元格字体颜色，不负责业务校验或文件下载生命周期。
 */
public final class ExcelImportErrorFileUtils
{
    private static final short ERROR_ROW_COLOR = IndexedColors.LIGHT_YELLOW.getIndex();

    private static final short ERROR_FONT_COLOR = IndexedColors.RED.getIndex();

    private ExcelImportErrorFileUtils()
    {
    }

    /**
     * 标注并保存 Excel 导入错误文件。
     *
     * @param workbook 原始工作簿
     * @param originalFilename 原始上传文件名
     * @param errorCells 工作表名到行号、错误列号集合的映射，行列均为零基坐标
     * @return 通用下载临时文件名
     */
    public static String markAndSave(Workbook workbook, String originalFilename,
        Map<String, Map<Integer, Set<Integer>>> errorCells)
    {
        if (workbook == null || errorCells == null || errorCells.isEmpty())
        {
            throw new UtilException("错误工作簿或错误坐标不能为空");
        }
        markWorkbook(workbook, errorCells);

        String fileName = buildStoredFileName(workbook, originalFilename);
        Path downloadDirectory = Path.of(LiangYuConfig.getDownloadPath());
        Path outputFile = downloadDirectory.resolve(fileName);
        try
        {
            Files.createDirectories(downloadDirectory);
            try (OutputStream outputStream = Files.newOutputStream(outputFile))
            {
                workbook.write(outputStream);
            }
            return fileName;
        }
        catch (IOException e)
        {
            try
            {
                Files.deleteIfExists(outputFile);
            }
            catch (IOException cleanupException)
            {
                e.addSuppressed(cleanupException);
            }
            throw new UtilException("生成 Excel 错误标注文件失败", e);
        }
    }

    /**
     * 将业务错误坐标转换为工作簿样式。
     *
     * @param workbook 待标注工作簿
     * @param errorCells 工作表名到行号、错误列号集合的映射
     */
    private static void markWorkbook(Workbook workbook, Map<String, Map<Integer, Set<Integer>>> errorCells)
    {
        Map<Integer, CellStyle> rowStyles = new HashMap<>();
        Map<Integer, CellStyle> errorStyles = new HashMap<>();
        Map<Integer, Font> errorFonts = new HashMap<>();
        for (Map.Entry<String, Map<Integer, Set<Integer>>> sheetEntry : errorCells.entrySet())
        {
            Sheet sheet = workbook.getSheet(sheetEntry.getKey());
            if (sheet == null)
            {
                throw new UtilException("错误标注工作表不存在：" + sheetEntry.getKey());
            }
            int sheetLastColumn = findLastUsedColumn(sheet);
            for (Map.Entry<Integer, Set<Integer>> rowEntry : sheetEntry.getValue().entrySet())
            {
                Row row = sheet.getRow(rowEntry.getKey());
                if (row == null)
                {
                    throw new UtilException("错误标注数据行不存在：" + (rowEntry.getKey() + 1));
                }
                CellStyle originalRowStyle = row.getRowStyle() == null
                    ? workbook.getCellStyleAt(0) : row.getRowStyle();
                row.setRowStyle(markedStyle(workbook, originalRowStyle, false,
                    rowStyles, errorStyles, errorFonts));
                int lastColumn = Math.max(sheetLastColumn,
                    rowEntry.getValue().stream().filter(column -> column != null && column >= 0)
                        .mapToInt(Integer::intValue).max().orElse(-1));
                for (int columnIndex = 0; columnIndex <= lastColumn; columnIndex++)
                {
                    Cell cell = row.getCell(columnIndex, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
                    boolean errorCell = rowEntry.getValue().contains(columnIndex);
                    cell.setCellStyle(markedStyle(workbook, cell.getCellStyle(), errorCell,
                        rowStyles, errorStyles, errorFonts));
                }
            }
        }
    }

    /**
     * 返回保留原样式且带有错误标识的复用样式。
     *
     * @param workbook 当前工作簿
     * @param originalStyle 单元格原样式
     * @param errorCell 是否为具体错误单元格
     * @param rowStyles 普通错误行样式缓存
     * @param errorStyles 错误单元格样式缓存
     * @param errorFonts 红色字体缓存
     * @return 标注后的单元格样式
     */
    private static CellStyle markedStyle(Workbook workbook, CellStyle originalStyle, boolean errorCell,
        Map<Integer, CellStyle> rowStyles, Map<Integer, CellStyle> errorStyles, Map<Integer, Font> errorFonts)
    {
        int styleIndex = originalStyle.getIndex();
        Map<Integer, CellStyle> styleCache = errorCell ? errorStyles : rowStyles;
        return styleCache.computeIfAbsent(styleIndex, ignored -> {
            CellStyle markedStyle = workbook.createCellStyle();
            markedStyle.cloneStyleFrom(originalStyle);
            markedStyle.setFillForegroundColor(ERROR_ROW_COLOR);
            markedStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            if (errorCell)
            {
                int fontIndex = originalStyle.getFontIndexAsInt();
                markedStyle.setFont(errorFonts.computeIfAbsent(fontIndex,
                    key -> createErrorFont(workbook, workbook.getFontAt(key))));
            }
            return markedStyle;
        });
    }

    /**
     * 克隆原字体属性并仅将颜色改为红色。
     *
     * @param workbook 当前工作簿
     * @param originalFont 原字体
     * @return 红色错误字体
     */
    private static Font createErrorFont(Workbook workbook, Font originalFont)
    {
        Font errorFont = workbook.createFont();
        errorFont.setFontName(originalFont.getFontName());
        errorFont.setFontHeight(originalFont.getFontHeight());
        errorFont.setBold(originalFont.getBold());
        errorFont.setItalic(originalFont.getItalic());
        errorFont.setStrikeout(originalFont.getStrikeout());
        errorFont.setTypeOffset(originalFont.getTypeOffset());
        errorFont.setUnderline(originalFont.getUnderline());
        errorFont.setCharSet(originalFont.getCharSet());
        if (originalFont instanceof XSSFFont originalXssfFont && errorFont instanceof XSSFFont errorXssfFont)
        {
            errorXssfFont.setFamily(originalXssfFont.getFamily());
            errorXssfFont.setScheme(originalXssfFont.getScheme());
        }
        errorFont.setColor(ERROR_FONT_COLOR);
        return errorFont;
    }

    /**
     * 查找工作表实际使用的最右侧列。
     *
     * @param sheet 工作表
     * @return 零基最右列号，无单元格时返回 -1
     */
    private static int findLastUsedColumn(Sheet sheet)
    {
        int lastColumn = -1;
        for (Row row : sheet)
        {
            lastColumn = Math.max(lastColumn, row.getLastCellNum() - 1);
        }
        return lastColumn;
    }

    /**
     * 构造兼容通用下载接口的安全文件名。
     *
     * @param workbook 当前工作簿
     * @param originalFilename 原始文件名
     * @return UUID 前缀的临时文件名
     */
    private static String buildStoredFileName(Workbook workbook, String originalFilename)
    {
        String safeName = FileUtils.getName(StringUtils.defaultIfBlank(originalFilename, "import.xlsx"));
        String baseName = StringUtils.defaultIfBlank(FilenameUtils.getBaseName(safeName), "import")
            .replaceAll("[\\\\/:*?\"<>|#&%=+;]", "_")
            .replaceAll("\\.{2,}", "_");
        String extension = workbook instanceof HSSFWorkbook ? ".xls" : ".xlsx";
        return UUID.randomUUID() + "_" + StringUtils.left(baseName, 100) + "_错误标注" + extension;
    }
}
