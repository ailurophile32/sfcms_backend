package com.liangyu.common.utils.poi;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.poi.hssf.usermodel.HSSFPalette;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.hssf.util.HSSFColor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.exception.UtilException;
import com.liangyu.common.utils.file.FileUtils;

/**
 * Excel 导入错误文件生成工具。
 *
 * 功能职责：基于上传工作簿副本标注错误行和具体单元格、追加错误说明列及最终导入结果说明 Sheet。
 * 输入：原工作簿字节、原文件名、零基错误位置和本次导入统计。
 * 输出：位于现有 download 目录且仅包含安全文件名的错误文件引用。
 * 约束：不修改解析中的工作簿；样式按原样式和标注类型缓存，禁止修改共享原样式。
 */
public final class ExcelImportErrorFileUtils
{
    private static final String RESULT_SHEET_NAME = "导入结果说明";

    private static final String ERROR_MESSAGE_HEADER = "错误说明";

    private static final byte[] ERROR_ROW_RGB = new byte[] {(byte) 0xFF, (byte) 0xFB, (byte) 0xE6};

    private static final byte[] ERROR_CELL_RGB = new byte[] {(byte) 0xFF, (byte) 0x4D, (byte) 0x4F};

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final int EXCEL_CELL_MAX_LENGTH = 32767;

    private static final String TRUNCATED_SUFFIX = "…（已截断）";

    private static final Duration ERROR_FILE_TTL = Duration.ofHours(24);

    private static final Pattern ERROR_FILE_PATTERN = Pattern.compile(
        "^[0-9a-fA-F-]{36}_.+_错误标注\\.(xlsx|xls)$");

    private ExcelImportErrorFileUtils()
    {
    }

    /**
     * 从原始工作簿副本生成错误文件。
     *
     * 为什么接收原始字节：解析工作簿可能已读取或修改状态，重新打开副本才能可靠保留公式、原值和既有样式。
     *
     * @param workbookBytes 上传文件原始字节
     * @param originalFilename 原始文件名
     * @param errorMarks 具体错误位置；致命模板错误时可为空
     * @param summary 导入统计和重导说明
     * @return 通用下载接口可使用的安全文件名
     */
    public static String markAndSave(byte[] workbookBytes, String originalFilename,
        List<ErrorMark> errorMarks, ImportSummary summary)
    {
        if (workbookBytes == null || workbookBytes.length == 0 || summary == null)
        {
            throw new UtilException("错误工作簿或导入结果说明不能为空");
        }
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(workbookBytes)))
        {
            ColorIndexes colors = prepareColors(workbook);
            if (errorMarks != null && !errorMarks.isEmpty())
            {
                markWorkbook(workbook, errorMarks, colors);
            }
            appendResultSheet(workbook, originalFilename, summary, colors);
            return saveWorkbook(workbook, originalFilename);
        }
        catch (UtilException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            throw new UtilException("生成 Excel 错误标注文件失败", e);
        }
    }

    /**
     * 按工作表和数据行聚合错误，避免同一行多错误重复创建样式或说明单元格。
     */
    private static void markWorkbook(Workbook workbook, List<ErrorMark> errorMarks, ColorIndexes colors)
    {
        Map<String, List<ErrorMark>> marksBySheet = new LinkedHashMap<>();
        for (ErrorMark mark : errorMarks)
        {
            if (mark != null && StringUtils.isNotBlank(mark.sheetName()) && mark.rowIndex() >= 0)
            {
                marksBySheet.computeIfAbsent(mark.sheetName(), ignored -> new ArrayList<>()).add(mark);
            }
        }
        Map<StyleKey, CellStyle> styleCache = new HashMap<>();
        Map<FontKey, Font> fontCache = new HashMap<>();
        for (Map.Entry<String, List<ErrorMark>> sheetEntry : marksBySheet.entrySet())
        {
            Sheet sheet = workbook.getSheet(sheetEntry.getKey());
            if (sheet == null)
            {
                throw new UtilException("错误标注工作表不存在：" + sheetEntry.getKey());
            }
            Map<Integer, List<ErrorMark>> marksByRow = new LinkedHashMap<>();
            for (ErrorMark mark : sheetEntry.getValue())
            {
                marksByRow.computeIfAbsent(mark.rowIndex(), ignored -> new ArrayList<>()).add(mark);
            }
            ErrorMark firstMark = sheetEntry.getValue().get(0);
            int originalLastColumn = Math.max(firstMark.originalLastColumnIndex(), 0);
            int errorColumn = resolveErrorColumn(sheet, firstMark.headerRowIndex(), originalLastColumn);
            writeErrorHeader(workbook, sheet, firstMark.headerRowIndex(), errorColumn, colors, styleCache, fontCache);
            for (Map.Entry<Integer, List<ErrorMark>> rowEntry : marksByRow.entrySet())
            {
                Row row = sheet.getRow(rowEntry.getKey());
                if (row == null)
                {
                    throw new UtilException("错误标注数据行不存在：" + (rowEntry.getKey() + 1));
                }
                CellStyle baseRowStyle = row.getRowStyle() == null ? workbook.getCellStyleAt(0) : row.getRowStyle();
                row.setRowStyle(markedStyle(workbook, baseRowStyle, MarkType.ERROR_ROW, colors, styleCache, fontCache));
                for (int columnIndex = 0; columnIndex <= errorColumn; columnIndex++)
                {
                    Cell cell = row.getCell(columnIndex, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
                    MarkType type = hasErrorAt(rowEntry.getValue(), columnIndex)
                        ? MarkType.ERROR_CELL : MarkType.ERROR_ROW;
                    cell.setCellStyle(markedStyle(workbook, cell.getCellStyle(), type, colors, styleCache, fontCache));
                }
                Cell explanationCell = row.getCell(errorColumn, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
                explanationCell.setCellValue(joinMessages(rowEntry.getValue()));
                explanationCell.setCellStyle(markedStyle(workbook, explanationCell.getCellStyle(),
                    MarkType.EXPLANATION, colors, styleCache, fontCache));
            }
            sheet.setColumnWidth(errorColumn, 60 * 256);
        }
    }

    private static boolean hasErrorAt(List<ErrorMark> marks, int columnIndex)
    {
        return marks.stream().anyMatch(mark -> mark.columnIndex() == columnIndex);
    }

    private static String joinMessages(List<ErrorMark> marks)
    {
        List<String> messages = new ArrayList<>();
        for (ErrorMark mark : marks)
        {
            String message = StringUtils.trimToEmpty(mark.message());
            if (StringUtils.isNotBlank(message) && !messages.contains(message))
            {
                messages.add(message);
            }
        }
        return safeCellText(String.join("\n", messages));
    }

    /**
     * 重导错误文件时复用已有“错误说明”列，避免每次失败都继续追加重复列。
     */
    private static int resolveErrorColumn(Sheet sheet, int headerRowIndex, int originalLastColumn)
    {
        Row headerRow = sheet.getRow(headerRowIndex);
        if (headerRow != null)
        {
            for (int i = 0; i < headerRow.getLastCellNum(); i++)
            {
                Cell cell = headerRow.getCell(i);
                if (cell != null && ERROR_MESSAGE_HEADER.equals(StringUtils.trim(cell.toString())))
                {
                    return i;
                }
            }
        }
        return originalLastColumn + 1;
    }

    private static void writeErrorHeader(Workbook workbook, Sheet sheet, int headerRowIndex, int errorColumn,
        ColorIndexes colors, Map<StyleKey, CellStyle> styleCache, Map<FontKey, Font> fontCache)
    {
        Row headerRow = sheet.getRow(headerRowIndex);
        if (headerRow == null)
        {
            headerRow = sheet.createRow(headerRowIndex);
        }
        Cell headerCell = headerRow.getCell(errorColumn, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
        headerCell.setCellValue(ERROR_MESSAGE_HEADER);
        headerCell.setCellStyle(markedStyle(workbook, headerCell.getCellStyle(),
            MarkType.ERROR_HEADER, colors, styleCache, fontCache));
    }

    /**
     * 按原样式索引和标注类型复用克隆样式，防止大工作簿产生无界样式数量。
     */
    private static CellStyle markedStyle(Workbook workbook, CellStyle originalStyle, MarkType type,
        ColorIndexes colors, Map<StyleKey, CellStyle> styleCache, Map<FontKey, Font> fontCache)
    {
        StyleKey key = new StyleKey(originalStyle.getIndex(), type);
        return styleCache.computeIfAbsent(key, ignored -> {
            CellStyle style = workbook.createCellStyle();
            style.cloneStyleFrom(originalStyle);
            setFillColor(style, colors.errorRow(), ERROR_ROW_RGB);
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            if (type == MarkType.ERROR_CELL || type == MarkType.ERROR_HEADER)
            {
                int fontIndex = originalStyle.getFontIndexAsInt();
                boolean errorFont = type == MarkType.ERROR_CELL;
                style.setFont(fontCache.computeIfAbsent(new FontKey(fontIndex, true, errorFont),
                    fontKey -> cloneFont(workbook, workbook.getFontAt(fontKey.originalFontIndex()),
                        fontKey.bold(), fontKey.errorFont(), colors.errorCell())));
            }
            if (type == MarkType.EXPLANATION)
            {
                style.setWrapText(true);
                style.setVerticalAlignment(VerticalAlignment.TOP);
            }
            return style;
        });
    }

    private static void setFillColor(CellStyle style, short indexedColor, byte[] rgb)
    {
        if (style instanceof XSSFCellStyle xssfStyle)
        {
            xssfStyle.setFillForegroundColor(new XSSFColor(rgb, new DefaultIndexedColorMap()));
        }
        else
        {
            style.setFillForegroundColor(indexedColor);
        }
    }

    private static Font cloneFont(Workbook workbook, Font originalFont, boolean bold,
        boolean errorFont, short errorFontColor)
    {
        Font font = workbook.createFont();
        font.setFontName(originalFont.getFontName());
        font.setFontHeight(originalFont.getFontHeight());
        font.setBold(bold || originalFont.getBold());
        font.setItalic(originalFont.getItalic());
        font.setStrikeout(originalFont.getStrikeout());
        font.setTypeOffset(originalFont.getTypeOffset());
        font.setUnderline(originalFont.getUnderline());
        font.setCharSet(originalFont.getCharSet());
        font.setColor(originalFont.getColor());
        if (originalFont instanceof XSSFFont originalXssfFont && font instanceof XSSFFont xssfFont)
        {
            xssfFont.setFamily(originalXssfFont.getFamily());
            xssfFont.setScheme(originalXssfFont.getScheme());
            if (originalXssfFont.getXSSFColor() != null)
            {
                xssfFont.setColor(originalXssfFont.getXSSFColor());
            }
        }
        if (errorFont)
        {
            setFontColor(font, errorFontColor, ERROR_CELL_RGB);
        }
        return font;
    }

    private static void setFontColor(Font font, short indexedColor, byte[] rgb)
    {
        if (font instanceof XSSFFont xssfFont)
        {
            xssfFont.setColor(new XSSFColor(rgb, new DefaultIndexedColorMap()));
        }
        else
        {
            font.setColor(indexedColor);
        }
    }

    /**
     * xls 没有 ARGB 样式，预先在 HSSF 自定义调色板写入目标 RGB；槽位冲突时由 POI 返回最近颜色。
     */
    private static ColorIndexes prepareColors(Workbook workbook)
    {
        if (workbook instanceof HSSFWorkbook hssfWorkbook)
        {
            HSSFPalette palette = hssfWorkbook.getCustomPalette();
            Set<Short> usedIndexes = new HashSet<>();
            for (int i = 0; i < workbook.getNumCellStyles(); i++)
            {
                CellStyle style = workbook.getCellStyleAt(i);
                usedIndexes.add(style.getFillForegroundColor());
                usedIndexes.add(style.getFillBackgroundColor());
            }
            for (int i = 0; i < workbook.getNumberOfFonts(); i++)
            {
                usedIndexes.add(workbook.getFontAt(i).getColor());
            }
            short rowIndex = reservePaletteColor(palette, usedIndexes, ERROR_ROW_RGB);
            usedIndexes.add(rowIndex);
            short cellIndex = reservePaletteColor(palette, usedIndexes, ERROR_CELL_RGB);
            return new ColorIndexes(rowIndex, cellIndex);
        }
        return new ColorIndexes((short) 0, (short) 0);
    }

    /**
     * 优先占用未被原样式引用的 HSSF 调色板槽位；槽位耗尽时才退化为最近 RGB，避免改变原单元格颜色。
     */
    private static short reservePaletteColor(HSSFPalette palette, Set<Short> usedIndexes, byte[] rgb)
    {
        for (short index = 63; index >= 8; index--)
        {
            if (!usedIndexes.contains(index))
            {
                palette.setColorAtIndex(index, rgb[0], rgb[1], rgb[2]);
                return index;
            }
        }
        HSSFColor nearest = palette.findSimilarColor(
            Byte.toUnsignedInt(rgb[0]), Byte.toUnsignedInt(rgb[1]), Byte.toUnsignedInt(rgb[2]));
        return nearest.getIndex();
    }

    /**
     * 说明 Sheet 始终放在最后；重导旧错误文件时先移除旧说明，确保只有一份本次结果。
     */
    private static void appendResultSheet(Workbook workbook, String originalFilename, ImportSummary summary,
        ColorIndexes colors)
    {
        int existingIndex = workbook.getSheetIndex(RESULT_SHEET_NAME);
        if (existingIndex >= 0)
        {
            workbook.removeSheetAt(existingIndex);
        }
        Sheet sheet = workbook.createSheet(RESULT_SHEET_NAME);
        int rowIndex = 0;
        rowIndex = writeSummaryRow(workbook, sheet, rowIndex, "原文件名称", FileUtils.getName(originalFilename));
        rowIndex = writeSummaryRow(workbook, sheet, rowIndex, "导入时间", TIME_FORMATTER.format(summary.importTime()));
        rowIndex = writeSummaryRow(workbook, sheet, rowIndex, "总行数", String.valueOf(summary.total()));
        rowIndex = writeSummaryRow(workbook, sheet, rowIndex, "成功行数", String.valueOf(summary.success()));
        rowIndex = writeSummaryRow(workbook, sheet, rowIndex, "失败行数", String.valueOf(summary.failed()));
        rowIndex = writeSummaryRow(workbook, sheet, rowIndex, "跳过行数", String.valueOf(summary.skipped()));
        rowIndex = writeSummaryRow(workbook, sheet, rowIndex, "导入日志 ID", String.valueOf(summary.logId()));
        if (StringUtils.isNotBlank(summary.failureReason())
            || StringUtils.isNotBlank(summary.expectedTemplate())
            || StringUtils.isNotBlank(summary.correctionSuggestion()))
        {
            rowIndex = writeSummaryRow(workbook, sheet, rowIndex, "失败原因", summary.failureReason());
            rowIndex = writeSummaryRow(workbook, sheet, rowIndex, "期望模板", summary.expectedTemplate());
            rowIndex = writeSummaryRow(workbook, sheet, rowIndex, "修正建议", summary.correctionSuggestion());
        }
        rowIndex++;
        Row legendTitle = sheet.createRow(rowIndex++);
        legendTitle.createCell(0).setCellValue("颜色图例");
        Row rowLegend = sheet.createRow(rowIndex++);
        Cell rowLegendCell = rowLegend.createCell(0);
        rowLegendCell.setCellValue("浅黄色背景：该行存在一个或多个导入错误");
        applySimpleFill(workbook, rowLegendCell, colors.errorRow(), ERROR_ROW_RGB, false, colors.errorCell());
        Row cellLegend = sheet.createRow(rowIndex++);
        Cell cellLegendCell = cellLegend.createCell(0);
        cellLegendCell.setCellValue("红色加粗文字：该单元格是具体错误字段");
        applySimpleFill(workbook, cellLegendCell, colors.errorRow(), ERROR_ROW_RGB, true, colors.errorCell());
        Row explanationLegend = sheet.createRow(rowIndex++);
        explanationLegend.createCell(0).setCellValue("错误说明列：记录字段、原始值、错误原因和修正建议");
        rowIndex++;
        Row instruction = sheet.createRow(rowIndex);
        Cell instructionCell = instruction.createCell(0);
        instructionCell.setCellValue(safeCellText(
            "重导说明：请按“错误说明”修正原单元格后直接上传本文件；系统会忽略“错误说明”列和本说明 Sheet。"));
        CellStyle instructionStyle = workbook.createCellStyle();
        instructionStyle.setWrapText(true);
        instructionStyle.setVerticalAlignment(VerticalAlignment.TOP);
        instructionCell.setCellStyle(instructionStyle);
        sheet.setColumnWidth(0, 72 * 256);
        sheet.setColumnWidth(1, 28 * 256);
    }

    private static int writeSummaryRow(Workbook workbook, Sheet sheet, int rowIndex, String name, String value)
    {
        Row row = sheet.createRow(rowIndex);
        Cell nameCell = row.createCell(0);
        nameCell.setCellValue(name);
        CellStyle nameStyle = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setBold(true);
        nameStyle.setFont(font);
        nameStyle.setVerticalAlignment(VerticalAlignment.TOP);
        nameCell.setCellStyle(nameStyle);
        Cell valueCell = row.createCell(1);
        valueCell.setCellValue(safeCellText(value));
        return rowIndex + 1;
    }

    private static void applySimpleFill(Workbook workbook, Cell cell, short indexedColor, byte[] rgb,
        boolean errorFont, short errorFontColor)
    {
        CellStyle style = workbook.createCellStyle();
        setFillColor(style, indexedColor, rgb);
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setWrapText(true);
        style.setVerticalAlignment(VerticalAlignment.TOP);
        style.setAlignment(HorizontalAlignment.LEFT);
        if (errorFont)
        {
            Font font = workbook.createFont();
            font.setBold(true);
            setFontColor(font, errorFontColor, ERROR_CELL_RGB);
            style.setFont(font);
        }
        cell.setCellStyle(style);
    }

    private static String saveWorkbook(Workbook workbook, String originalFilename)
    {
        String fileName = buildStoredFileName(workbook, originalFilename);
        Path downloadDirectory = Path.of(LiangYuConfig.getDownloadPath()).toAbsolutePath().normalize();
        Path outputFile = downloadDirectory.resolve(fileName).normalize();
        if (!outputFile.startsWith(downloadDirectory))
        {
            throw new UtilException("错误文件路径不合法");
        }
        try
        {
            Files.createDirectories(downloadDirectory);
            cleanupExpiredErrorFiles(downloadDirectory);
            try (OutputStream outputStream = Files.newOutputStream(outputFile))
            {
                workbook.write(outputStream);
            }
            return outputFile.getFileName().toString();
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

    private static String buildStoredFileName(Workbook workbook, String originalFilename)
    {
        String safeName = FileUtils.getName(StringUtils.defaultIfBlank(originalFilename, "import.xlsx"));
        String baseName = StringUtils.defaultIfBlank(FilenameUtils.getBaseName(safeName), "import")
            .replaceAll("[\\\\/:*?\"<>|#&%=+;]", "_")
            .replaceAll("\\.{2,}", "_");
        String extension = workbook instanceof HSSFWorkbook ? ".xls" : ".xlsx";
        return UUID.randomUUID() + "_" + StringUtils.left(baseName, 100) + "_错误标注" + extension;
    }

    /**
     * 惰性清理超过 24 小时的统一导入错误文件。
     * 输入：统一下载目录。
     * 输出：无。
     * 约束：仅匹配本工具生成的 UUID 文件名；单文件清理失败不影响当前错误文件生成。
     */
    private static void cleanupExpiredErrorFiles(Path downloadDirectory)
    {
        Instant expiredBefore = Instant.now().minus(ERROR_FILE_TTL);
        try (Stream<Path> files = Files.list(downloadDirectory))
        {
            files.filter(Files::isRegularFile)
                .filter(path -> ERROR_FILE_PATTERN.matcher(path.getFileName().toString()).matches())
                .forEach(path -> deleteIfExpired(path, expiredBefore));
        }
        catch (IOException ignored)
        {
            // 下载成功仍会通过既有 common/download?delete=true 删除；清理失败不阻断本次导入反馈。
        }
    }

    /**
     * 删除单个到期错误文件。
     * 输入：候选路径和到期分界时间。
     * 输出：无。
     */
    private static void deleteIfExpired(Path path, Instant expiredBefore)
    {
        try
        {
            if (Files.getLastModifiedTime(path).toInstant().isBefore(expiredBefore))
            {
                Files.deleteIfExists(path);
            }
        }
        catch (IOException ignored)
        {
            // 其他请求可能正在下载该文件，保留到下一次惰性清理。
        }
    }

    /**
     * 将写入 POI 的文本限制在 Excel 单元格上限内。
     * 输入：待写文本。
     * 输出：原文本或带截断标识的安全文本。
     */
    private static String safeCellText(String value)
    {
        String text = StringUtils.defaultString(value);
        if (text.length() <= EXCEL_CELL_MAX_LENGTH)
        {
            return text;
        }
        return text.substring(0, EXCEL_CELL_MAX_LENGTH - TRUNCATED_SUFFIX.length()) + TRUNCATED_SUFFIX;
    }

    /**
     * 错误单元格内存坐标。
     *
     * @param sheetName 原工作表名
     * @param rowIndex POI 零基数据行号
     * @param columnIndex POI 零基错误列号
     * @param headerRowIndex POI 零基表头行号
     * @param originalLastColumnIndex 调用方允许标注的原模板最右列号
     * @param message 错误说明
     */
    public record ErrorMark(String sheetName, int rowIndex, int columnIndex, int headerRowIndex,
        int originalLastColumnIndex, String message)
    {
    }

    /**
     * 错误文件最终说明统计。
     *
     * @param total 总数据行数
     * @param success 成功行数
     * @param failed 失败行数
     * @param skipped 跳过行数
     * @param logId 导入日志ID
     * @param importTime 生成时间
     * @param failureReason 文件级失败原因
     * @param expectedTemplate 期望工作表和表头
     * @param correctionSuggestion 可执行修正建议
     */
    public record ImportSummary(int total, int success, int failed, int skipped, Long logId,
        LocalDateTime importTime, String failureReason, String expectedTemplate, String correctionSuggestion)
    {
        public ImportSummary(int total, int success, int failed, int skipped, Long logId)
        {
            this(total, success, failed, skipped, logId, LocalDateTime.now(), null, null, null);
        }

        public ImportSummary(int total, int success, int failed, int skipped, Long logId,
            LocalDateTime importTime)
        {
            this(total, success, failed, skipped, logId, importTime, null, null, null);
        }

        public ImportSummary(int total, int success, int failed, int skipped, Long logId,
            String failureReason, String expectedTemplate, String correctionSuggestion)
        {
            this(total, success, failed, skipped, logId, LocalDateTime.now(),
                failureReason, expectedTemplate, correctionSuggestion);
        }
    }

    private enum MarkType
    {
        ERROR_ROW,
        ERROR_CELL,
        EXPLANATION,
        ERROR_HEADER
    }

    private record StyleKey(short originalStyleIndex, MarkType type)
    {
    }

    private record FontKey(int originalFontIndex, boolean bold, boolean errorFont)
    {
    }

    private record ColorIndexes(short errorRow, short errorCell)
    {
    }
}
