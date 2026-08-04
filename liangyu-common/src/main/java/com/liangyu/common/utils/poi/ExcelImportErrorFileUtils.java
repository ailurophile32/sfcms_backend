package com.liangyu.common.utils.poi;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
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
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.SheetVisibility;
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

    private static final String DETAIL_SHEET_NAME = "导入错误标注";

    private static final String LEGACY_DETAIL_SHEET_NAME = "导入错误明细";

    private static final String ERROR_MESSAGE_HEADER = "错误说明";

    private static final String MARK_METADATA_SHEET_NAME = "__sfj_import_marks";

    private static final String MARK_METADATA_MAGIC = "SFJ_IMPORT_MARKS";

    private static final String MARK_METADATA_VERSION = "2";

    private static final String LEGACY_MARK_METADATA_VERSION = "1";

    private static final Pattern SHA256_PATTERN = Pattern.compile("^[0-9a-f]{64}$");

    private static final int MAX_METADATA_RECORDS = 100000;

    private static final int MAX_COLUMN_WIDTH = 255 * 256;

    private static final byte[] ERROR_ROW_RGB = new byte[] {(byte) 0xFF, (byte) 0xFB, (byte) 0xE6};

    private static final byte[] ERROR_CELL_RGB = new byte[] {(byte) 0xFF, (byte) 0xF5, (byte) 0x66};

    private static final byte[] ERROR_FONT_RGB = new byte[] {(byte) 0xFF, (byte) 0x4D, (byte) 0x4F};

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
     * 判断工作表是否由统一错误文件工具维护。
     *
     * @param sheetName 工作表名称
     * @return 元数据页或导入结果页返回 true
     */
    public static boolean isManagedSystemSheetName(String sheetName)
    {
        return MARK_METADATA_SHEET_NAME.equals(sheetName) || RESULT_SHEET_NAME.equals(sheetName)
            || DETAIL_SHEET_NAME.equals(sheetName) || LEGACY_DETAIL_SHEET_NAME.equals(sheetName);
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
        return markAndSave(workbookBytes, originalFilename, errorMarks, summary,
            detailRowsFromMarks(errorMarks, summary));
    }

    /**
     * 从原始工作簿副本生成带错误明细 Sheet 的错误文件。
     *
     * @param workbookBytes 上传文件原始字节
     * @param originalFilename 原始文件名
     * @param errorMarks 具体错误位置；致命模板错误时可为空
     * @param summary 导入统计和重导说明
     * @param errorDetails 写入“导入错误标注”的结构化错误
     * @return 通用下载接口可使用的安全文件名
     */
    public static String markAndSave(byte[] workbookBytes, String originalFilename,
        List<ErrorMark> errorMarks, ImportSummary summary, List<ErrorDetail> errorDetails)
    {
        if (workbookBytes == null || workbookBytes.length == 0 || summary == null)
        {
            throw new UtilException("错误工作簿或导入结果说明不能为空");
        }
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(workbookBytes)))
        {
            Map<String, Integer> reusableErrorColumns = clearPreviousMarks(workbook);
            List<ErrorMark> resolvedMarks = resolveErrorMarks(workbook, errorMarks, errorDetails);
            boolean hasRowMarks = !resolvedMarks.isEmpty();
            ColorIndexes colors = hasRowMarks ? prepareColors(workbook) : null;
            if (hasRowMarks)
            {
                markWorkbook(workbook, resolvedMarks, colors, reusableErrorColumns);
            }
            appendDetailSheet(workbook, errorDetails);
            appendResultSheet(workbook, originalFilename, summary, colors, hasRowMarks);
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
     * 生成只有错误明细 Sheet 和导入结果说明 Sheet 的错误文件。
     *
     * @param workbookBytes 上传文件原始字节
     * @param originalFilename 原始文件名
     * @param summary 导入统计和重导说明
     * @param errorDetails 写入“导入错误标注”的结构化错误
     * @return 通用下载接口可使用的安全文件名
     */
    public static String markAndSaveDetails(byte[] workbookBytes, String originalFilename,
        ImportSummary summary, List<ErrorDetail> errorDetails)
    {
        return markAndSave(workbookBytes, originalFilename, List.of(), summary, errorDetails);
    }

    /**
     * 将旧导入文本、Map 或响应 VO 转成错误标注 Sheet 行。
     */
    public static List<ErrorDetail> errorDetailsFrom(Object errors)
    {
        List<ErrorDetail> details = new ArrayList<>();
        if (errors instanceof Iterable<?> iterable)
        {
            for (Object item : iterable)
            {
                details.addAll(errorDetailsFrom(item));
            }
            return details;
        }
        if (errors instanceof String text)
        {
            return errorDetailsFromMessage(text);
        }
        if (errors == null)
        {
            return details;
        }
        String message = stringProperty(errors, "message");
        if (StringUtils.isBlank(message))
        {
            message = stringProperty(errors, "reason");
        }
        if (StringUtils.isBlank(message))
        {
            message = String.valueOf(errors);
        }
        details.add(new ErrorDetail(
            stringProperty(errors, "sheetName"),
            integerProperty(errors, "rowNumber"),
            StringUtils.defaultIfBlank(stringProperty(errors, "columnName"), stringProperty(errors, "field")),
            integerProperty(errors, "columnIndex"),
            message));
        return details;
    }

    /**
     * 将旧 RuoYi 导入异常里的 br 分隔文本拆成可写入 Excel 的明细。
     */
    public static List<ErrorDetail> errorDetailsFromMessage(String message)
    {
        List<ErrorDetail> details = new ArrayList<>();
        for (String part : StringUtils.defaultString(message).split("(?i)<br\\s*/?>"))
        {
            String text = part.replaceAll("<[^>]+>", "").trim();
            if (StringUtils.isBlank(text) || text.startsWith("很抱歉"))
            {
                continue;
            }
            details.add(new ErrorDetail(null, null, null, text));
        }
        if (details.isEmpty() && StringUtils.isNotBlank(message))
        {
            details.add(new ErrorDetail(null, null, null, message));
        }
        return details;
    }

    private static String stringProperty(Object source, String name)
    {
        Object value = property(source, name);
        return value == null ? "" : String.valueOf(value);
    }

    private static Integer integerProperty(Object source, String name)
    {
        Object value = property(source, name);
        if (value instanceof Number number)
        {
            return number.intValue();
        }
        try
        {
            return StringUtils.isBlank(String.valueOf(value)) ? null : Integer.valueOf(String.valueOf(value));
        }
        catch (NumberFormatException e)
        {
            return null;
        }
    }

    private static Object property(Object source, String name)
    {
        if (source instanceof Map<?, ?> map)
        {
            return map.get(name);
        }
        String getterName = "get" + name.substring(0, 1).toUpperCase() + name.substring(1);
        try
        {
            Method method = source.getClass().getMethod(getterName);
            return method.invoke(source);
        }
        catch (Exception ignored)
        {
            try
            {
                Method method = source.getClass().getMethod(name);
                return method.invoke(source);
            }
            catch (Exception ignoredAgain)
            {
                return null;
            }
        }
    }

    private static List<ErrorDetail> detailRowsFromMarks(List<ErrorMark> errorMarks, ImportSummary summary)
    {
        List<ErrorDetail> details = new ArrayList<>();
        if (errorMarks != null)
        {
            for (ErrorMark mark : errorMarks)
            {
                if (mark == null)
                {
                    continue;
                }
                String columnName = mark.columnIndex() >= 0 ? "第 " + (mark.columnIndex() + 1) + " 列" : "";
                details.add(new ErrorDetail(mark.sheetName(), mark.rowIndex() + 1, columnName,
                    mark.columnIndex() + 1, mark.message()));
            }
        }
        if (details.isEmpty() && StringUtils.isNotBlank(summary.failureReason()))
        {
            details.add(new ErrorDetail(null, null, null, summary.failureReason()));
        }
        return details;
    }

    private static List<ErrorMark> resolveErrorMarks(Workbook workbook, List<ErrorMark> errorMarks,
        List<ErrorDetail> errorDetails)
    {
        if (errorMarks != null && !errorMarks.isEmpty())
        {
            return errorMarks;
        }
        return errorMarksFromDetails(workbook, errorDetails);
    }

    /**
     * 只有后端已给出 Sheet、Excel 行号和 Excel 列号时才标原单元格；文本错误不猜列。
     */
    private static List<ErrorMark> errorMarksFromDetails(Workbook workbook, List<ErrorDetail> errorDetails)
    {
        List<ErrorMark> marks = new ArrayList<>();
        if (errorDetails == null)
        {
            return marks;
        }
        for (ErrorDetail detail : errorDetails)
        {
            if (detail == null || StringUtils.isBlank(detail.sheetName()) || StringUtils.isBlank(detail.message())
                || detail.rowNumber() == null || detail.rowNumber() <= 0
                || detail.columnIndex() == null || detail.columnIndex() <= 0)
            {
                continue;
            }
            Sheet sheet = workbook.getSheet(detail.sheetName());
            int rowIndex = detail.rowNumber() - 1;
            int columnIndex = detail.columnIndex() - 1;
            Row row = sheet == null ? null : sheet.getRow(rowIndex);
            if (row == null)
            {
                continue;
            }
            int originalLastColumnIndex = Math.max(row.getLastCellNum() - 1, columnIndex);
            marks.add(new ErrorMark(detail.sheetName(), rowIndex, columnIndex, 0,
                originalLastColumnIndex, detail.message()));
        }
        return marks;
    }

    /**
     * 按工作表和数据行聚合错误，避免同一行多错误重复创建样式或说明单元格。
     */
    private static void markWorkbook(Workbook workbook, List<ErrorMark> errorMarks, ColorIndexes colors,
        Map<String, Integer> reusableErrorColumns)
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
        List<OriginalSheetState> sheetStates = new ArrayList<>();
        List<OriginalRowState> rowStates = new ArrayList<>();
        for (Map.Entry<String, List<ErrorMark>> sheetEntry : marksBySheet.entrySet())
        {
            Sheet sheet = workbook.getSheet(sheetEntry.getKey());
            if (sheet == null)
            {
                throw new UtilException("错误标注工作表不存在：" + sheetEntry.getKey());
            }
            sheet.setDisplayGridlines(true);
            Map<Integer, List<ErrorMark>> marksByRow = new LinkedHashMap<>();
            for (ErrorMark mark : sheetEntry.getValue())
            {
                marksByRow.computeIfAbsent(mark.rowIndex(), ignored -> new ArrayList<>()).add(mark);
            }
            ErrorMark firstMark = sheetEntry.getValue().get(0);
            int originalLastColumn = Math.max(firstMark.originalLastColumnIndex(), 0);
            int errorColumn = reusableErrorColumns.getOrDefault(sheet.getSheetName(),
                originalLastColumn + 1);
            sheetStates.add(new OriginalSheetState(sheet.getSheetName(), errorColumn,
                sheet.getColumnWidth(errorColumn), firstMark.headerRowIndex(), originalLastColumn));
            rowStates.add(captureRowState(sheet, firstMark.headerRowIndex(), errorColumn, errorColumn));
            writeErrorHeader(workbook, sheet, firstMark.headerRowIndex(), errorColumn, colors, styleCache, fontCache);
            for (Map.Entry<Integer, List<ErrorMark>> rowEntry : marksByRow.entrySet())
            {
                Row row = sheet.getRow(rowEntry.getKey());
                if (row == null)
                {
                    throw new UtilException("错误标注数据行不存在：" + (rowEntry.getKey() + 1));
                }
                rowStates.add(captureRowState(sheet, rowEntry.getKey(), 0, errorColumn));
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
                if (!hasBusinessValue(explanationCell))
                {
                    explanationCell.setCellValue(joinMessages(rowEntry.getValue()));
                }
                explanationCell.setCellStyle(markedStyle(workbook, explanationCell.getCellStyle(),
                    MarkType.EXPLANATION, colors, styleCache, fontCache));
            }
            sheet.setColumnWidth(errorColumn, 60 * 256);
        }
        writeMarkMetadata(workbook, sheetStates, rowStates);
    }

    /**
     * 清除上一轮由本工具写入的标记。
     * 输入：可能由错误文件修正后重新上传的工作簿。
     * 输出：恢复标记前的行、单元格样式及错误说明列宽。
     * 约束：只接受本工具的隐藏元数据作为恢复依据，不按颜色猜测并改写用户原始样式。
     */
    private static Map<String, Integer> clearPreviousMarks(Workbook workbook)
    {
        int metadataIndex = workbook.getSheetIndex(MARK_METADATA_SHEET_NAME);
        if (metadataIndex < 0)
        {
            return Map.of();
        }
        Sheet metadata = workbook.getSheetAt(metadataIndex);
        if (workbook.getSheetVisibility(metadataIndex) != SheetVisibility.VERY_HIDDEN)
        {
            throw metadataError("系统元数据页必须保持深度隐藏");
        }
        Row metadataHeader = metadata.getRow(0);
        MetadataSnapshot snapshot = metadataHeader != null
            && LEGACY_MARK_METADATA_VERSION.equals(metadataString(metadataHeader, 0))
            ? validateLegacyMetadata(workbook, metadata)
            : validateMetadata(workbook, metadata);

        // 全部元数据验证完成后才恢复业务单元格，避免伪造记录造成部分覆盖。
        for (OriginalRowState state : snapshot.rowStates())
        {
            restoreRowState(workbook, state);
        }
        for (OriginalSheetState state : snapshot.sheetStates())
        {
            workbook.getSheet(state.sheetName())
                .setColumnWidth(state.errorColumnIndex(), state.originalColumnWidth());
        }
        workbook.removeSheetAt(metadataIndex);
        Map<String, Integer> reusableErrorColumns = new LinkedHashMap<>();
        for (OriginalSheetState state : snapshot.sheetStates())
        {
            reusableErrorColumns.put(state.sheetName(), state.errorColumnIndex());
        }
        return reusableErrorColumns;
    }

    private static String metadataDigest(Sheet sheet)
    {
        return sheetDigest(sheet, 0, 4);
    }

    /**
     * 为系统页布局和文本生成确定性摘要；摘要单元格本身使用固定占位符参与计算。
     */
    private static String sheetDigest(Sheet sheet, int digestRowIndex, int digestColumnIndex)
    {
        StringBuilder canonical = new StringBuilder();
        appendDigestToken(canonical, String.valueOf(sheet.getLastRowNum()));
        appendDigestToken(canonical, String.valueOf(sheet.getPhysicalNumberOfRows()));
        for (int rowIndex = 0; rowIndex <= sheet.getLastRowNum(); rowIndex++)
        {
            Row row = sheet.getRow(rowIndex);
            appendDigestToken(canonical, String.valueOf(rowIndex));
            if (row == null)
            {
                appendDigestToken(canonical, "NULL_ROW");
                continue;
            }
            appendDigestToken(canonical, String.valueOf(row.getFirstCellNum()));
            appendDigestToken(canonical, String.valueOf(row.getLastCellNum()));
            appendDigestToken(canonical, String.valueOf(row.getPhysicalNumberOfCells()));
            for (int columnIndex = 0; columnIndex < row.getLastCellNum(); columnIndex++)
            {
                appendDigestToken(canonical, String.valueOf(columnIndex));
                if (rowIndex == digestRowIndex && columnIndex == digestColumnIndex)
                {
                    appendDigestToken(canonical, "DIGEST");
                    continue;
                }
                Cell cell = row.getCell(columnIndex);
                if (cell == null)
                {
                    appendDigestToken(canonical, "NULL_CELL");
                    continue;
                }
                appendDigestToken(canonical, cell.getCellType().name());
                appendDigestToken(canonical, cell.toString());
            }
        }
        try
        {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
        }
        catch (NoSuchAlgorithmException e)
        {
            throw new UtilException("当前运行环境不支持 SHA-256", e);
        }
    }

    private static void appendDigestToken(StringBuilder canonical, String value)
    {
        String text = StringUtils.defaultString(value);
        canonical.append(text.length()).append(':').append(text);
    }

    /**
     * 解析并完整校验工具元数据；本方法不得恢复、删除或改写任何工作表。
     */
    private static MetadataSnapshot validateMetadata(Workbook workbook, Sheet metadata)
    {
        Row header = requireMetadataRow(metadata, 0, 5);
        if (!MARK_METADATA_MAGIC.equals(metadataString(header, 0))
            || !MARK_METADATA_VERSION.equals(metadataString(header, 1))
            || !SHA256_PATTERN.matcher(metadataString(header, 4)).matches()
            || !MessageDigest.isEqual(metadataString(header, 4).getBytes(StandardCharsets.US_ASCII),
                metadataDigest(metadata).getBytes(StandardCharsets.US_ASCII)))
        {
            throw metadataError("版本、签名或摘要不受支持");
        }
        int sheetCount = parseMetadataInt(header, 2);
        int rowCount = parseMetadataInt(header, 3);
        if (sheetCount <= 0 || rowCount < sheetCount
            || sheetCount > workbook.getNumberOfSheets() - 2
            || rowCount > MAX_METADATA_RECORDS
            || metadata.getPhysicalNumberOfRows() != sheetCount + rowCount + 1
            || metadata.getLastRowNum() != sheetCount + rowCount)
        {
            throw metadataError("记录数量或结构不合法");
        }

        Map<String, OriginalSheetState> sheetStateByName = new LinkedHashMap<>();
        List<OriginalSheetState> sheetStates = new ArrayList<>();
        for (int recordIndex = 0; recordIndex < sheetCount; recordIndex++)
        {
            Row row = requireMetadataRow(metadata, recordIndex + 1, 6);
            if (!"SHEET".equals(metadataString(row, 0)))
            {
                throw metadataError("工作表记录顺序不合法");
            }
            OriginalSheetState state = parseSheetState(workbook, row);
            if (sheetStateByName.putIfAbsent(state.sheetName(), state) != null)
            {
                throw metadataError("存在重复工作表记录");
            }
            sheetStates.add(state);
        }

        Set<String> rowKeys = new HashSet<>();
        Set<String> headerRowKeys = new HashSet<>();
        List<OriginalRowState> rowStates = new ArrayList<>();
        for (int recordIndex = 0; recordIndex < rowCount; recordIndex++)
        {
            Row row = requireMetadataRow(metadata, sheetCount + recordIndex + 1, 6);
            if (!"ROW".equals(metadataString(row, 0)))
            {
                throw metadataError("行记录顺序不合法");
            }
            OriginalRowState state = parseRowState(workbook, row, sheetStateByName);
            String rowKey = state.sheetName() + '\u0000' + state.rowIndex();
            if (!rowKeys.add(rowKey))
            {
                throw metadataError("存在重复行记录");
            }
            OriginalSheetState sheetState = sheetStateByName.get(state.sheetName());
            if (state.rowIndex() == sheetState.headerRowIndex())
            {
                headerRowKeys.add(rowKey);
            }
            rowStates.add(state);
        }
        for (OriginalSheetState state : sheetStates)
        {
            if (!headerRowKeys.contains(state.sheetName() + '\u0000' + state.headerRowIndex()))
            {
                throw metadataError("工作表缺少表头恢复记录");
            }
        }
        return new MetadataSnapshot(sheetStates, rowStates);
    }

    /**
     * 兼容主线曾生成的 v1 错误文件。
     * 约束：旧格式没有可信摘要，只允许恢复样式和列宽；不得读取其内容快照去改写或删除业务结构。
     */
    private static MetadataSnapshot validateLegacyMetadata(Workbook workbook, Sheet metadata)
    {
        Row header = requireMetadataRow(metadata, 0, 1);
        if (!LEGACY_MARK_METADATA_VERSION.equals(metadataString(header, 0))
            || metadata.getLastRowNum() < 2
            || metadata.getLastRowNum() > MAX_METADATA_RECORDS
            || metadata.getPhysicalNumberOfRows() != metadata.getLastRowNum() + 1)
        {
            throw metadataError("旧版记录数量或结构不合法");
        }

        Map<String, OriginalSheetState> sheetStateByName = new LinkedHashMap<>();
        List<OriginalSheetState> sheetStates = new ArrayList<>();
        List<OriginalRowState> rowStates = new ArrayList<>();
        Set<String> rowKeys = new HashSet<>();
        Set<String> headerRowKeys = new HashSet<>();
        boolean readingRows = false;
        for (int rowIndex = 1; rowIndex <= metadata.getLastRowNum(); rowIndex++)
        {
            Row record = metadata.getRow(rowIndex);
            String recordType = record == null ? "" : metadataString(record, 0);
            if ("SHEET".equals(recordType) && !readingRows)
            {
                requireMetadataRow(metadata, rowIndex, 4);
                OriginalSheetState state = parseLegacySheetState(workbook, record);
                if (sheetStateByName.putIfAbsent(state.sheetName(), state) != null)
                {
                    throw metadataError("旧版元数据存在重复工作表记录");
                }
                sheetStates.add(state);
            }
            else if ("ROW".equals(recordType))
            {
                readingRows = true;
                requireMetadataRow(metadata, rowIndex, 9);
                OriginalRowState state = parseLegacyRowState(workbook, record, sheetStateByName);
                String rowKey = state.sheetName() + '\u0000' + state.rowIndex();
                if (!rowKeys.add(rowKey))
                {
                    throw metadataError("旧版元数据存在重复行记录");
                }
                OriginalSheetState sheetState = sheetStateByName.get(state.sheetName());
                if (state.rowIndex() == sheetState.headerRowIndex())
                {
                    headerRowKeys.add(rowKey);
                }
                rowStates.add(state);
            }
            else
            {
                throw metadataError("旧版记录顺序或类型不合法");
            }
        }
        if (sheetStates.isEmpty() || rowStates.isEmpty())
        {
            throw metadataError("旧版元数据缺少恢复记录");
        }
        for (OriginalSheetState state : sheetStates)
        {
            if (!headerRowKeys.contains(state.sheetName() + '\u0000' + state.headerRowIndex()))
            {
                throw metadataError("旧版工作表缺少表头恢复记录");
            }
        }
        return new MetadataSnapshot(sheetStates, rowStates);
    }

    private static OriginalSheetState parseLegacySheetState(Workbook workbook, Row row)
    {
        String sheetName = metadataString(row, 1);
        Sheet sheet = workbook.getSheet(sheetName);
        if (StringUtils.isBlank(sheetName) || sheet == null || isManagedSystemSheetName(sheetName))
        {
            throw metadataError("旧版目标工作表不存在或名称非法");
        }
        int errorColumn = parseMetadataInt(row, 2);
        int originalWidth = parseMetadataInt(row, 3);
        int maxColumn = workbook instanceof HSSFWorkbook ? 255 : 16383;
        if (errorColumn <= 0 || errorColumn > maxColumn
            || originalWidth < 0 || originalWidth > MAX_COLUMN_WIDTH)
        {
            throw metadataError("旧版工作表坐标或列宽越界");
        }
        int headerRowIndex = -1;
        for (Row candidate : sheet)
        {
            if (ERROR_MESSAGE_HEADER.equals(cellText(candidate, errorColumn)))
            {
                headerRowIndex = candidate.getRowNum();
                break;
            }
        }
        if (headerRowIndex < 0)
        {
            throw metadataError("旧版错误说明列不存在");
        }
        return new OriginalSheetState(sheetName, errorColumn, originalWidth,
            headerRowIndex, errorColumn - 1);
    }

    private static OriginalRowState parseLegacyRowState(Workbook workbook, Row row,
        Map<String, OriginalSheetState> sheetStateByName)
    {
        String sheetName = metadataString(row, 1);
        OriginalSheetState sheetState = sheetStateByName.get(sheetName);
        if (sheetState == null)
        {
            throw metadataError("旧版行记录未关联工作表记录");
        }
        Sheet sheet = workbook.getSheet(sheetName);
        int rowIndex = parseMetadataInt(row, 2);
        if (rowIndex < 0 || rowIndex > sheet.getLastRowNum() || sheet.getRow(rowIndex) == null)
        {
            throw metadataError("旧版目标行坐标越界");
        }
        if (!parseMetadataFlag(row, 3))
        {
            throw metadataError("旧版恢复记录不得删除业务行");
        }
        int rowStyleIndex = parseMetadataInt(row, 4);
        if (rowStyleIndex < -1 || rowStyleIndex >= workbook.getNumCellStyles())
        {
            throw metadataError("旧版行样式索引越界");
        }
        int firstColumn = rowIndex == sheetState.headerRowIndex() ? sheetState.errorColumnIndex() : 0;
        List<OriginalCellState> cellStates = parseCellStates(workbook, metadataString(row, 5),
            firstColumn, sheetState.errorColumnIndex());

        int ignoredContentColumn = parseMetadataInt(row, 6);
        String ignoredContentType = metadataString(row, 7);
        if (ignoredContentColumn < 0 || ignoredContentColumn > sheetState.errorColumnIndex()
            || (!StringUtils.isBlank(ignoredContentType)
                && Stream.of(CellType.values()).noneMatch(type -> type.name().equals(ignoredContentType))))
        {
            throw metadataError("旧版内容快照结构不合法");
        }
        return new OriginalRowState(sheetName, rowIndex, true, rowStyleIndex, cellStates);
    }

    private static OriginalSheetState parseSheetState(Workbook workbook, Row row)
    {
        String sheetName = metadataString(row, 1);
        Sheet sheet = workbook.getSheet(sheetName);
        if (StringUtils.isBlank(sheetName) || sheet == null || isManagedSystemSheetName(sheetName))
        {
            throw metadataError("目标工作表不存在或名称非法");
        }
        int errorColumn = parseMetadataInt(row, 2);
        int originalWidth = parseMetadataInt(row, 3);
        int headerRowIndex = parseMetadataInt(row, 4);
        int originalLastColumn = parseMetadataInt(row, 5);
        int maxColumn = workbook instanceof HSSFWorkbook ? 255 : 16383;
        if (originalLastColumn < 0 || errorColumn != originalLastColumn + 1 || errorColumn > maxColumn
            || originalWidth < 0 || originalWidth > MAX_COLUMN_WIDTH
            || headerRowIndex < 0 || headerRowIndex > sheet.getLastRowNum())
        {
            throw metadataError("工作表坐标或列宽越界");
        }
        Row headerRow = sheet.getRow(headerRowIndex);
        if (headerRow == null || headerRow.getLastCellNum() != errorColumn + 1
            || !ERROR_MESSAGE_HEADER.equals(cellText(headerRow, errorColumn)))
        {
            throw metadataError("错误说明列不是模板末尾追加列");
        }
        return new OriginalSheetState(sheetName, errorColumn, originalWidth,
            headerRowIndex, originalLastColumn);
    }

    private static OriginalRowState parseRowState(Workbook workbook, Row row,
        Map<String, OriginalSheetState> sheetStateByName)
    {
        String sheetName = metadataString(row, 1);
        OriginalSheetState sheetState = sheetStateByName.get(sheetName);
        if (sheetState == null)
        {
            throw metadataError("行记录未关联工作表记录");
        }
        Sheet sheet = workbook.getSheet(sheetName);
        int rowIndex = parseMetadataInt(row, 2);
        if (rowIndex < 0 || rowIndex > sheet.getLastRowNum() || sheet.getRow(rowIndex) == null)
        {
            throw metadataError("目标行坐标越界");
        }
        boolean rowExisted = parseMetadataFlag(row, 3);
        if (!rowExisted)
        {
            throw metadataError("恢复记录不得删除业务行");
        }
        int rowStyleIndex = parseMetadataInt(row, 4);
        if (rowStyleIndex < -1 || rowStyleIndex >= workbook.getNumCellStyles())
        {
            throw metadataError("行样式索引越界");
        }

        int firstColumn = rowIndex == sheetState.headerRowIndex() ? sheetState.errorColumnIndex() : 0;
        List<OriginalCellState> cellStates = parseCellStates(workbook, metadataString(row, 5),
            firstColumn, sheetState.errorColumnIndex());
        return new OriginalRowState(sheetName, rowIndex, rowExisted, rowStyleIndex, cellStates);
    }

    private static List<OriginalCellState> parseCellStates(Workbook workbook, String encoded,
        int firstColumn, int lastColumn)
    {
        String[] entries = StringUtils.defaultString(encoded).split(";", -1);
        int expectedCount = lastColumn - firstColumn + 1;
        if (entries.length != expectedCount)
        {
            throw metadataError("单元格恢复记录数量不合法");
        }
        List<OriginalCellState> states = new ArrayList<>(expectedCount);
        for (int index = 0; index < entries.length; index++)
        {
            String[] parts = entries[index].split(":", -1);
            if (parts.length != 3)
            {
                throw metadataError("单元格恢复记录结构不合法");
            }
            int columnIndex = parseMetadataInt(parts[0]);
            boolean existed = parseMetadataFlag(parts[1]);
            int styleIndex = parseMetadataInt(parts[2]);
            if (columnIndex != firstColumn + index
                || styleIndex < 0 || styleIndex >= workbook.getNumCellStyles()
                || (!existed && styleIndex != 0))
            {
                throw metadataError("单元格坐标、顺序或样式索引不合法");
            }
            states.add(new OriginalCellState(columnIndex, existed, styleIndex));
        }
        return states;
    }

    private static Row requireMetadataRow(Sheet metadata, int rowIndex, int cellCount)
    {
        Row row = metadata.getRow(rowIndex);
        if (row == null || row.getFirstCellNum() != 0 || row.getLastCellNum() != cellCount
            || row.getPhysicalNumberOfCells() != cellCount)
        {
            throw metadataError("记录行结构不合法");
        }
        for (int columnIndex = 0; columnIndex < cellCount; columnIndex++)
        {
            Cell cell = row.getCell(columnIndex);
            if (cell == null || cell.getCellType() != CellType.STRING)
            {
                throw metadataError("记录字段必须为文本且不得缺失");
            }
        }
        return row;
    }

    /**
     * 在写入标记前记录一行原始状态。
     */
    private static OriginalRowState captureRowState(Sheet sheet, int rowIndex, int firstColumn, int lastColumn)
    {
        Row row = sheet.getRow(rowIndex);
        if (row == null)
        {
            throw new UtilException("错误标注目标行不存在：" + (rowIndex + 1));
        }
        Integer rowStyleIndex = row.getRowStyle() == null
            ? null : Short.toUnsignedInt(row.getRowStyle().getIndex());
        List<OriginalCellState> cellStates = new ArrayList<>();
        for (int columnIndex = firstColumn; columnIndex <= lastColumn; columnIndex++)
        {
            Cell cell = row.getCell(columnIndex);
            cellStates.add(new OriginalCellState(columnIndex, cell != null,
                cell == null ? 0 : Short.toUnsignedInt(cell.getCellStyle().getIndex())));
        }
        return new OriginalRowState(sheet.getSheetName(), rowIndex, true, rowStyleIndex, cellStates);
    }

    /**
     * 把原始样式索引写入工具专属隐藏 Sheet，供错误文件重导时精确恢复。
     */
    private static void writeMarkMetadata(Workbook workbook, List<OriginalSheetState> sheetStates,
        List<OriginalRowState> rowStates)
    {
        int existingIndex = workbook.getSheetIndex(MARK_METADATA_SHEET_NAME);
        if (existingIndex >= 0)
        {
            workbook.removeSheetAt(existingIndex);
        }
        Sheet metadata = workbook.createSheet(MARK_METADATA_SHEET_NAME);
        Row header = metadata.createRow(0);
        header.createCell(0).setCellValue(MARK_METADATA_MAGIC);
        header.createCell(1).setCellValue(MARK_METADATA_VERSION);
        header.createCell(2).setCellValue(String.valueOf(sheetStates.size()));
        header.createCell(3).setCellValue(String.valueOf(rowStates.size()));
        header.createCell(4).setCellValue("");
        int metadataRowIndex = 1;
        for (OriginalSheetState state : sheetStates)
        {
            Row row = metadata.createRow(metadataRowIndex++);
            row.createCell(0).setCellValue("SHEET");
            row.createCell(1).setCellValue(state.sheetName());
            row.createCell(2).setCellValue(String.valueOf(state.errorColumnIndex()));
            row.createCell(3).setCellValue(String.valueOf(state.originalColumnWidth()));
            row.createCell(4).setCellValue(String.valueOf(state.headerRowIndex()));
            row.createCell(5).setCellValue(String.valueOf(state.originalLastColumnIndex()));
        }
        for (OriginalRowState state : rowStates)
        {
            Row row = metadata.createRow(metadataRowIndex++);
            row.createCell(0).setCellValue("ROW");
            row.createCell(1).setCellValue(state.sheetName());
            row.createCell(2).setCellValue(String.valueOf(state.rowIndex()));
            row.createCell(3).setCellValue(state.rowExisted() ? "1" : "0");
            row.createCell(4).setCellValue(String.valueOf(state.rowStyleIndex() == null ? -1
                : state.rowStyleIndex()));
            row.createCell(5).setCellValue(encodeCellStates(state.cellStates()));
        }
        header.getCell(4).setCellValue(metadataDigest(metadata));
        workbook.setSheetVisibility(workbook.getSheetIndex(metadata), SheetVisibility.VERY_HIDDEN);
    }

    private static String encodeCellStates(List<OriginalCellState> states)
    {
        StringBuilder encoded = new StringBuilder();
        for (OriginalCellState state : states)
        {
            if (encoded.length() > 0)
            {
                encoded.append(';');
            }
            encoded.append(state.columnIndex()).append(':')
                .append(state.existed() ? 1 : 0).append(':')
                .append(state.styleIndex());
        }
        return encoded.toString();
    }

    private static void restoreRowState(Workbook workbook, OriginalRowState state)
    {
        Sheet sheet = workbook.getSheet(state.sheetName());
        Row row = sheet.getRow(state.rowIndex());
        if (row == null)
        {
            throw metadataError("恢复目标行不存在");
        }
        if (state.rowStyleIndex() == null || state.rowStyleIndex() < 0)
        {
            row.setRowStyle(null);
        }
        else
        {
            row.setRowStyle(requireStyle(workbook, state.rowStyleIndex()));
        }
        for (OriginalCellState cellState : state.cellStates())
        {
            Cell cell = row.getCell(cellState.columnIndex());
            if (cell != null)
            {
                cell.setCellStyle(requireStyle(workbook, cellState.styleIndex()));
            }
        }
    }

    /**
     * 判断原本不存在的业务单元格是否已被用户补录；补录值必须保留，仅清除工具样式。
     */
    private static boolean hasBusinessValue(Cell cell)
    {
        return switch (cell.getCellType())
        {
            case STRING -> StringUtils.isNotBlank(cell.getStringCellValue());
            case BLANK, _NONE -> false;
            case NUMERIC, BOOLEAN, FORMULA, ERROR -> true;
        };
    }

    private static CellStyle requireStyle(Workbook workbook, int styleIndex)
    {
        if (styleIndex < 0 || styleIndex >= workbook.getNumCellStyles())
        {
            throw new UtilException("Excel 错误标记样式索引无效");
        }
        return workbook.getCellStyleAt(styleIndex);
    }

    private static int parseMetadataInt(Row row, int columnIndex)
    {
        return parseMetadataInt(cellText(row, columnIndex));
    }

    private static int parseMetadataInt(String value)
    {
        try
        {
            return Integer.parseInt(value);
        }
        catch (NumberFormatException e)
        {
            throw new UtilException("Excel 错误标记元数据已损坏", e);
        }
    }

    private static boolean parseMetadataFlag(Row row, int columnIndex)
    {
        return parseMetadataFlag(metadataString(row, columnIndex));
    }

    private static boolean parseMetadataFlag(String value)
    {
        if ("1".equals(value))
        {
            return true;
        }
        if ("0".equals(value))
        {
            return false;
        }
        throw metadataError("布尔标记只能为0或1");
    }

    private static UtilException metadataError(String detail)
    {
        return new UtilException("Excel 错误标记元数据无效：" + detail);
    }

    private static UtilException metadataError(String detail, Throwable cause)
    {
        return new UtilException("Excel 错误标记元数据无效：" + detail, cause);
    }

    private static String cellText(Row row, int columnIndex)
    {
        Cell cell = row.getCell(columnIndex);
        return cell == null ? "" : StringUtils.trim(cell.toString());
    }

    private static String metadataString(Row row, int columnIndex)
    {
        Cell cell = row.getCell(columnIndex);
        return cell == null ? "" : cell.getStringCellValue();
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
            style.setBorderLeft(org.apache.poi.ss.usermodel.BorderStyle.THIN);
            style.setBorderRight(org.apache.poi.ss.usermodel.BorderStyle.THIN);
            style.setBorderTop(org.apache.poi.ss.usermodel.BorderStyle.THIN);
            style.setBorderBottom(org.apache.poi.ss.usermodel.BorderStyle.THIN);
            if (type == MarkType.ERROR_CELL)
            {
                setFillColor(style, colors.errorCell(), ERROR_CELL_RGB);
            }
            else
            {
                setFillColor(style, colors.errorRow(), ERROR_ROW_RGB);
            }
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            if (type == MarkType.ERROR_CELL || type == MarkType.ERROR_HEADER)
            {
                int fontIndex = originalStyle.getFontIndexAsInt();
                boolean errorFont = type == MarkType.ERROR_CELL;
                style.setFont(fontCache.computeIfAbsent(new FontKey(fontIndex, true, errorFont),
                    fontKey -> cloneFont(workbook, workbook.getFontAt(fontKey.originalFontIndex()),
                        fontKey.bold(), fontKey.errorFont(), colors.errorFont())));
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
            setFontColor(font, errorFontColor, ERROR_FONT_RGB);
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
            usedIndexes.add(cellIndex);
            short fontIndex = reservePaletteColor(palette, usedIndexes, ERROR_FONT_RGB);
            return new ColorIndexes(rowIndex, cellIndex, fontIndex);
        }
        return new ColorIndexes((short) 0, (short) 0, (short) 0);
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
     * 不存在同名 Sheet 时在末尾创建本次说明；既有同名 Sheet 原样保留，本次结果由调用方 API 明确返回。
     */
    private static void appendResultSheet(Workbook workbook, String originalFilename, ImportSummary summary,
        ColorIndexes colors, boolean hasRowMarks)
    {
        if (workbook.getSheetIndex(RESULT_SHEET_NAME) >= 0)
        {
            return;
        }
        Sheet sheet = workbook.createSheet(RESULT_SHEET_NAME);
        int rowIndex = 0;
        rowIndex = writeSummaryRow(workbook, sheet, rowIndex, "原文件名称", FileUtils.getName(originalFilename));
        rowIndex = writeSummaryRow(workbook, sheet, rowIndex, "导入时间", TIME_FORMATTER.format(summary.importTime()));
        rowIndex = writeSummaryRow(workbook, sheet, rowIndex, "总行数", String.valueOf(summary.total()));
        rowIndex = writeSummaryRow(workbook, sheet, rowIndex, "成功行数", String.valueOf(summary.success()));
        rowIndex = writeSummaryRow(workbook, sheet, rowIndex, "失败行数", String.valueOf(summary.failed()));
        rowIndex = writeSummaryRow(workbook, sheet, rowIndex, "跳过行数", String.valueOf(summary.skipped()));
        rowIndex = writeSummaryRow(workbook, sheet, rowIndex, "导入日志 ID",
            summary.logId() == null ? "" : String.valueOf(summary.logId()));
        if (StringUtils.isNotBlank(summary.failureReason())
            || StringUtils.isNotBlank(summary.expectedTemplate())
            || StringUtils.isNotBlank(summary.correctionSuggestion()))
        {
            rowIndex = writeSummaryRow(workbook, sheet, rowIndex, "失败原因", summary.failureReason());
            rowIndex = writeSummaryRow(workbook, sheet, rowIndex, "期望模板", summary.expectedTemplate());
            rowIndex = writeSummaryRow(workbook, sheet, rowIndex, "修正建议", summary.correctionSuggestion());
        }
        if (!hasRowMarks)
        {
            rowIndex++;
            Row instruction = sheet.createRow(rowIndex);
            Cell instructionCell = instruction.createCell(0);
            instructionCell.setCellValue(safeCellText(
                "文件级说明：当前错误无法可靠定位到业务单元格，请按失败原因、期望模板和修正建议修改后重新上传。"));
            CellStyle instructionStyle = workbook.createCellStyle();
            instructionStyle.setWrapText(true);
            instructionStyle.setVerticalAlignment(VerticalAlignment.TOP);
            instructionCell.setCellStyle(instructionStyle);
            sheet.setColumnWidth(0, 72 * 256);
            sheet.setColumnWidth(1, 28 * 256);
            return;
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
        cellLegendCell.setCellValue("黄色背景：该单元格是具体错误字段");
        applySimpleFill(workbook, cellLegendCell, colors.errorCell(), ERROR_CELL_RGB, true, colors.errorFont());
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
            setFontColor(font, errorFontColor, ERROR_FONT_RGB);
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

    /**
     * 追加本次导入的完整错误文本明细，给无法按单元格标注的旧导入和文件级错误统一下载入口。
     */
    private static void appendDetailSheet(Workbook workbook, List<ErrorDetail> errorDetails)
    {
        if (errorDetails == null || errorDetails.isEmpty())
        {
            return;
        }
        removeSheetIfExists(workbook, LEGACY_DETAIL_SHEET_NAME);
        removeSheetIfExists(workbook, DETAIL_SHEET_NAME);
        Sheet sheet = workbook.createSheet(DETAIL_SHEET_NAME);
        Row header = sheet.createRow(0);
        List<String> headers = List.of("序号", "Sheet", "行号", "列名", "错误信息");
        for (int i = 0; i < headers.size(); i++)
        {
            header.createCell(i).setCellValue(headers.get(i));
            sheet.setColumnWidth(i, i == 4 ? 80 * 256 : 18 * 256);
        }
        int rowIndex = 1;
        for (ErrorDetail detail : errorDetails)
        {
            if (detail == null || StringUtils.isBlank(detail.message()))
            {
                continue;
            }
            Row row = sheet.createRow(rowIndex);
            row.createCell(0).setCellValue(rowIndex);
            row.createCell(1).setCellValue(safeCellText(detail.sheetName()));
            if (detail.rowNumber() != null && detail.rowNumber() > 0)
            {
                row.createCell(2).setCellValue(detail.rowNumber());
            }
            else
            {
                row.createCell(2).setCellValue("");
            }
            String columnName = StringUtils.defaultIfBlank(detail.columnName(),
                detail.columnIndex() == null ? "" : "第 " + detail.columnIndex() + " 列");
            row.createCell(3).setCellValue(safeCellText(columnName));
            row.createCell(4).setCellValue(safeCellText(detail.message()));
            rowIndex++;
        }
    }

    private static void removeSheetIfExists(Workbook workbook, String sheetName)
    {
        int existingIndex = workbook.getSheetIndex(sheetName);
        if (existingIndex >= 0)
        {
            workbook.removeSheetAt(existingIndex);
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
     * 导入错误标注 Sheet 的单行错误。
     *
     * @param sheetName 原工作表名；文件级错误可为空
     * @param rowNumber Excel 一基行号；文件级错误可为空
     * @param columnName 表头名称或列说明；文件级错误可为空
     * @param columnIndex Excel 一基列号；文件级错误可为空
     * @param message 错误信息
     */
    public record ErrorDetail(String sheetName, Integer rowNumber, String columnName, Integer columnIndex,
        String message)
    {
        public ErrorDetail(String sheetName, Integer rowNumber, String columnName, String message)
        {
            this(sheetName, rowNumber, columnName, null, message);
        }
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

    private record ColorIndexes(short errorRow, short errorCell, short errorFont)
    {
    }

    private record OriginalSheetState(String sheetName, int errorColumnIndex, int originalColumnWidth,
        int headerRowIndex, int originalLastColumnIndex)
    {
    }

    private record OriginalRowState(String sheetName, int rowIndex, boolean rowExisted, Integer rowStyleIndex,
        List<OriginalCellState> cellStates)
    {
    }

    private record OriginalCellState(int columnIndex, boolean existed, int styleIndex)
    {
    }

    private record MetadataSnapshot(List<OriginalSheetState> sheetStates, List<OriginalRowState> rowStates)
    {
    }
}
