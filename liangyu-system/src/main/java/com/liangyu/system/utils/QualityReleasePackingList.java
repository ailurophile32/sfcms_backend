package com.liangyu.system.utils;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.file.FileUploadUtils;
import com.liangyu.common.utils.uuid.IdUtils;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.apache.poi.hssf.record.SupBookRecord;
import org.apache.poi.hssf.record.FilePassRecord;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.poifs.filesystem.FileMagic;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.web.multipart.MultipartFile;

/** 装箱单的受限文件存取和逻辑列解析，不依赖 Excel 的固定物理列号。 */
public final class QualityReleasePackingList
{
    public static final List<String> ROW_FIELDS = List.of("sequence", "moduleDrawingNo", "partSequence",
            "partDrawingNo", "description", "unit", "quantity", "remark");
    private static final List<String> HEADERS = List.of("序号", "组件图号", "零件序号", "零件图号",
            "品名&规格", "单位", "数量", "备注");
    private static final String PREFIX = "/profile/upload/quality-release-packing/";
    private static final long MAX_BYTES = 10 * 1024 * 1024;

    private QualityReleasePackingList() { }

    /** 工号只移除开头的 Z-1307 前缀，保留有效工号中的 B 或中间内容。 */
    public static String jobNo(String value)
    {
        String text = value == null ? "" : value.trim();
        return text.startsWith("Z-1307") ? text.substring("Z-1307".length()).trim() : text;
    }

    /** 先验证文件并识别工号、品名和箱号，再保存原件；失败不返回可关联的附件。 */
    public static JSONObject upload(MultipartFile file)
    {
        if (file == null || file.isEmpty()) throw new ServiceException("请选择非空装箱单文件");
        if (file.getSize() > MAX_BYTES) throw new ServiceException("装箱单不能超过10MB");
        String name = file.getOriginalFilename();
        String extension = name == null ? "" : name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        if (!List.of("xls", "xlsx").contains(extension)) throw formatError();
        try
        {
            byte[] bytes = file.getBytes();
            FileMagic magic = FileMagic.valueOf(bytes);
            if (!("xls".equals(extension) && magic == FileMagic.OLE2
                    || "xlsx".equals(extension) && magic == FileMagic.OOXML)) throw formatError();
            JSONObject result;
            try (Workbook workbook = open(bytes)) { result = identifySource(workbook); }
            String uid = IdUtils.fastSimpleUUID();
            String resource;
            try
            {
                resource = FileUploadUtils.uploadOriginalNameOnly(base().resolve(uid).toString(), file,
                        new String[] { "xls", "xlsx" }, false).getFileName().replace('\\', '/');
            }
            catch (Exception exception) { throw new ServiceException("装箱单原件保存失败，请重试或联系管理员"); }
            JSONObject item = new JSONObject();
            item.put("uid", uid);
            item.put("name", name);
            item.put("originalFilename", name);
            item.put("fileName", resource);
            item.put("size", file.getSize());
            item.put("uploadTime", LocalDateTime.now().toString());
            result.put("file", item);
            return result;
        }
        catch (ServiceException exception) { throw exception; }
        catch (Exception exception) { throw new ServiceException("装箱单解析失败，文件损坏、已加密或格式不受支持"); }
    }

    /** 只接受专用目录中的真实原件，不接受客户端提供的绝对路径或外部地址。 */
    public static Path resolve(JSONObject file)
    {
        String resource = file == null ? "" : file.getString("fileName");
        String uid = file == null ? "" : file.getString("uid");
        if (resource == null || !resource.startsWith(PREFIX) || resource.contains("\\")
                || uid == null || !uid.matches("[a-fA-F0-9]{32}"))
            throw new ServiceException("装箱单文件引用不合法");
        try
        {
            Path path = base().resolve(resource.substring(PREFIX.length())).normalize();
            if (!path.startsWith(base()) || !Files.isRegularFile(path)
                    || !path.toRealPath().startsWith(base().toRealPath())
                    || !path.getParent().equals(base().resolve(uid)))
                throw new ServiceException("装箱单文件不存在或无法访问");
            if (Files.size(path) > MAX_BYTES) throw new ServiceException("装箱单不能超过10MB");
            return path;
        }
        catch (java.io.IOException exception) { throw new ServiceException("装箱单文件无法读取"); }
    }

    private static Path base()
    {
        return Path.of(LiangYuConfig.getUploadPath(), "quality-release-packing").toAbsolutePath().normalize();
    }

    /** 保存源文件时重新识别，解析事实由服务端生成，客户端不能伪造成功标记。 */
    public static void applySource(JSONObject persisted, JSONObject requested)
    {
        if (requested.containsKey("productName"))
        {
            String value = requested.getString("productName");
            value = value == null ? "" : value.trim();
            if (value.length() > 500) throw new ServiceException("品名长度不能超过500个字符");
            persisted.put("productName", value);
        }
        if (requested.containsKey("jobNo"))
        {
            String value = jobNo(requested.getString("jobNo"));
            if (value.length() > 500) throw new ServiceException("工号长度不能超过500个字符");
            persisted.put("jobNo", value);
        }
        if (!requested.containsKey("packingListFile")) return;
        JSONObject file = requested.getJSONObject("packingListFile");
        JSONObject previous = persisted.getJSONObject("packingListFile");
        if (file == null && previous == null) return;
        if (file != null && previous != null && java.util.Objects.equals(file.getString("fileName"), previous.getString("fileName"))) return;
        if (file != null)
        {
            Path path = resolve(file);
            try (Workbook workbook = open(Files.readAllBytes(path)))
            {
                persisted.put("packingListParsedJobNo", identifyJobNo(workbook));
            }
            catch (ServiceException exception) { throw exception; }
            catch (Exception exception) { throw new ServiceException("装箱单文件无法解析"); }
            JSONObject canonical = new JSONObject();
            canonical.put("uid", path.getParent().getFileName().toString());
            canonical.put("name", path.getFileName().toString());
            canonical.put("originalFilename", path.getFileName().toString());
            canonical.put("fileName", file.getString("fileName"));
            persisted.put("packingListFile", canonical);
        }
        else
        {
            persisted.remove("packingListFile");
            persisted.remove("packingListParsedJobNo");
        }
        resetRows(persisted);
    }

    /** 源文件变化或复制新单时清除下游办理内容，保留首节点工号和原件。 */
    public static void resetRows(JSONObject data)
    {
        data.put("packingListRows", new JSONArray());
        data.put("packingListParseStatus", 0);
        data.remove("packingListParseMessage");
        data.remove("packingListInitializedFileUid");
    }

    /** 第三节点初始化一次，即使用户之后删除全部行，也不会重新导入。 */
    public static boolean initialize(JSONObject data)
    {
        JSONObject file = data.getJSONObject("packingListFile");
        if (file == null || jobNo(data.getString("packingListParsedJobNo")).isEmpty()
                || java.util.Objects.equals(file.getString("uid"), data.getString("packingListInitializedFileUid"))) return false;
        try (Workbook workbook = open(Files.readAllBytes(resolve(file))))
        {
            String parsed = identifyJobNo(workbook);
            if (!parsed.equals(jobNo(data.getString("packingListParsedJobNo"))))
                throw new ServiceException("装箱单工号已变化，请重新上传文件");
            data.put("packingListRows", readRows(workbook));
            data.put("packingListParseStatus", 1);
            data.remove("packingListParseMessage");
        }
        catch (Exception exception)
        {
            data.put("packingListParseStatus", 2);
            data.put("packingListParseMessage", exception instanceof ServiceException
                    ? exception.getMessage() : "装箱单明细无法读取，请手工录入");
        }
        data.put("packingListInitializedFileUid", file.getString("uid"));
        return true;
    }

    /** 限制实际工作簿，禁止宏、加密、外部引用和公式参与识别。 */
    private static Workbook open(byte[] bytes) throws Exception
    {
        if (FileMagic.valueOf(bytes) == FileMagic.OLE2)
        {
            try (POIFSFileSystem filesystem = new POIFSFileSystem(new ByteArrayInputStream(bytes)))
            {
                if (filesystem.getRoot().hasEntry("EncryptedPackage")) throw new ServiceException("装箱单不能加密");
            }
        }
        Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes));
        try
        {
            if (workbook.getNumberOfSheets() > 20) throw new ServiceException("装箱单不能超过20个Sheet");
            if (workbook instanceof XSSFWorkbook xlsx && (!xlsx.getExternalLinksTable().isEmpty()
                    || xlsx.getWorkbookType() != org.apache.poi.xssf.usermodel.XSSFWorkbookType.XLSX
                    || xlsx.getPackage().getParts().stream().anyMatch(p -> p.getPartName().getName().toLowerCase(Locale.ROOT).contains("vbaproject"))))
                throw new ServiceException("装箱单不能包含宏或外部链接");
            if (workbook instanceof HSSFWorkbook xls && (xls.getDirectory() != null && xls.getDirectory().hasEntry("_VBA_PROJECT_CUR")
                    || xls.getInternalWorkbook().getRecords().stream().anyMatch(r -> r instanceof FilePassRecord)
                    || xls.getInternalWorkbook().getRecords().stream().anyMatch(r -> r instanceof SupBookRecord book && book.isExternalReferences())))
                throw new ServiceException("装箱单不能包含宏或外部链接");
            int cells = 0;
            for (Sheet sheet : workbook) for (Row row : sheet) for (Cell cell : row)
            {
                if (++cells > 1_000_000) throw new ServiceException("装箱单内容过多，无法解析");
                if (cell.getCellType() == CellType.FORMULA) throw new ServiceException("装箱单不能包含公式，请转换为文本或数值后上传");
            }
            return workbook;
        }
        catch (Exception exception) { workbook.close(); throw exception; }
    }

    /** 定位制造令号标签右侧的首个有效值，跳过单独的英文说明。 */
    public static String identifyJobNo(Workbook workbook)
    {
        Set<String> jobs = new HashSet<>();
        DataFormatter formatter = new DataFormatter(Locale.ROOT);
        for (Sheet sheet : workbook) for (Row row : sheet) for (Cell cell : row)
        {
            String text = formatter.formatCellValue(cell).trim();
            if (!text.contains("制造令号")) continue;
            String inline = text.replaceFirst(".*制造令号", "").replaceFirst("^\\s*[(（][^）)]*[）)]", "")
                    .replaceFirst("^[\\s:：]+", "").trim();
            String candidate = inline;
            for (int c = cell.getColumnIndex() + 1; candidate.isEmpty() && c < row.getLastCellNum(); c++)
            {
                String next = formatter.formatCellValue(row.getCell(c)).trim();
                if (!next.isEmpty() && !next.toLowerCase(Locale.ROOT).contains("manufacture")) candidate = next;
            }
            candidate = jobNo(candidate);
            if (!candidate.isEmpty()) jobs.add(candidate);
        }
        if (jobs.isEmpty()) throw new ServiceException("未识别到制造令号（工号），请检查装箱单内容");
        if (jobs.size() != 1) throw new ServiceException("文件内存在多个工号，请上传同一工号的装箱单");
        return jobs.iterator().next();
    }

    /** 页头品名与明细的“品名&规格”分开识别；旧文件缺少新字段时返回空值供手工补录。 */
    public static JSONObject identifySource(Workbook workbook)
    {
        JSONObject result = new JSONObject();
        result.put("jobNo", identifyJobNo(workbook));
        result.put("productName", identifyHeaderField(workbook, "品\\s*名", "品名", "description", 500));
        result.put("boxNo", identifyHeaderField(workbook, "箱\\s*号", "箱号", "packageno.", 120));
        return result;
    }

    /** 按标签取同单元格或右侧首个值，兼容中英文说明与合并单元格；不同值不擅自取第一个。 */
    private static String identifyHeaderField(Workbook workbook, String label, String title, String english, int maxLength)
    {
        Set<String> values = new HashSet<>();
        DataFormatter formatter = new DataFormatter(Locale.ROOT);
        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile("^\\s*" + label + "(?!\\s*[&＆及])(?=[\\s:：(（]|$)");
        for (Sheet sheet : workbook) for (Row row : sheet) for (Cell cell : row)
        {
            String text = formatter.formatCellValue(cell).trim();
            java.util.regex.Matcher matcher = pattern.matcher(text);
            if (!matcher.find()) continue;
            String candidate = text.substring(matcher.end()).replaceFirst("^[\\s:：]+", "")
                    .replaceFirst("^[(（][^）)]*[）)]", "").replaceFirst("^[\\s:：]+", "").trim();
            for (int column = cell.getColumnIndex() + 1; candidate.isEmpty() && column < row.getLastCellNum(); column++)
            {
                String next = formatter.formatCellValue(row.getCell(column)).trim();
                // 空字段旁边若已开始另一个页头字段，不能把它当成识别结果。
                if (next.matches("^(制造令号|品\\s*名|箱\\s*号|合同号)([\\s:：(（].*)?$")) break;
                String normalized = next.toLowerCase(Locale.ROOT).replaceAll("[\\s:：()（）]", "");
                if (!next.isEmpty() && !normalized.equals(english)) candidate = next;
            }
            if (candidate.length() > maxLength) throw new ServiceException(title + "长度不能超过" + maxLength + "个字符");
            if (!candidate.isEmpty()) values.add(candidate);
        }
        if (values.size() > 1) throw new ServiceException("文件内存在多个" + title + "，请上传同一" + title + "的装箱单");
        return values.isEmpty() ? "" : values.iterator().next();
    }

    /** 每行只读取逻辑列范围内的真实单元格，不把跨界合并的品名填入单位。 */
    public static JSONArray readRows(Workbook workbook)
    {
        JSONArray result = new JSONArray();
        DataFormatter formatter = new DataFormatter(Locale.ROOT);
        for (Sheet sheet : workbook)
        {
            int[] columns = null;
            boolean inTable = false;
            boolean packingSheet = false;
            boolean recognizedHeader = false;
            for (Row row : sheet)
            {
                boolean pageStart = false;
                for (Cell cell : row)
                {
                    String text = formatter.formatCellValue(cell).trim();
                    if (text.contains("制造令号")) { packingSheet = true; pageStart = true; }
                    if ("装箱单".equals(text)) pageStart = true;
                }
                if (pageStart) inTable = false;
                int[] header = headerColumns(row, formatter);
                if (header != null) { columns = header; inTable = true; recognizedHeader = true; continue; }
                if (!inTable || columns == null) continue;
                String first = formatter.formatCellValue(row.getCell(columns[0])).trim();
                if (first.toLowerCase(Locale.ROOT).startsWith("list")) continue;
                if (first.contains("包装方式") || first.contains("编制") || first.startsWith("Packing Style"))
                { inTable = false; continue; }
                JSONObject item = new JSONObject();
                boolean nonempty = false;
                for (int i = 0; i < ROW_FIELDS.size(); i++)
                {
                    StringBuilder value = new StringBuilder();
                    int end = i + 1 < columns.length ? columns[i + 1] : row.getLastCellNum();
                    for (Cell cell : row)
                    {
                        if (cell.getColumnIndex() < columns[i] || cell.getColumnIndex() >= end) continue;
                        String text = formatter.formatCellValue(cell).trim();
                        if (!text.isEmpty()) { if (!value.isEmpty()) value.append('\n'); value.append(text); }
                    }
                    if (value.length() > 500) throw new ServiceException("装箱单第" + (row.getRowNum() + 1) + "行「" + HEADERS.get(i) + "」超过500个字符");
                    item.put(ROW_FIELDS.get(i), value.toString());
                    nonempty |= !value.isEmpty();
                }
                if (!nonempty) continue;
                item.put("rowId", IdUtils.fastSimpleUUID());
                item.put("photos", new JSONArray());
                result.add(item);
                if (result.size() > 5000) throw new ServiceException("装箱单明细不能超过5000行");
            }
            if (packingSheet && !recognizedHeader) throw new ServiceException("工作表「" + sheet.getSheetName() + "」缺少必需的8列表头");
        }
        if (result.isEmpty()) throw new ServiceException("未识别到8列表头或有效装箱明细，请手工录入");
        return result;
    }

    private static int[] headerColumns(Row row, DataFormatter formatter)
    {
        int[] columns = new int[8];
        java.util.Arrays.fill(columns, -1);
        for (Cell cell : row)
        {
            String text = formatter.formatCellValue(cell).replaceAll("\\s", "").replace('＆', '&');
            for (int i = 0; i < HEADERS.size(); i++)
                if (text.startsWith(HEADERS.get(i)))
                {
                    if (columns[i] >= 0) throw new ServiceException("装箱单第" + (row.getRowNum() + 1) + "行表头重复：" + HEADERS.get(i));
                    columns[i] = cell.getColumnIndex();
                }
        }
        long count = java.util.Arrays.stream(columns).filter(c -> c >= 0).count();
        if (columns[0] >= 0 && count >= 4 && count < 8)
            throw new ServiceException("装箱单第" + (row.getRowNum() + 1) + "行缺少必需的8列表头");
        for (int i = 0; i < columns.length; i++)
            if (columns[i] < 0 || i > 0 && columns[i] <= columns[i - 1]) return null;
        return columns;
    }

    private static ServiceException formatError()
    {
        return new ServiceException("文件格式错误，仅支持 XLS、XLSX");
    }
}
