package com.liangyu.system.service.impl;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorDetail;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ImportSummary;
import com.liangyu.system.domain.SfStandardProcessTemplate;
import com.liangyu.system.mapper.SfStandardProcessTemplateMapper;
import com.liangyu.system.utils.StandardProcessTemplateExcel;

/** 标准工序模板 CRUD 与增量导入；所有写入复用文本/周期校验，不读字典。 */
@Service
public class SfStandardProcessTemplateService
{
    private final SfStandardProcessTemplateMapper mapper;

    public SfStandardProcessTemplateService(SfStandardProcessTemplateMapper mapper) { this.mapper = mapper; }

    public List<SfStandardProcessTemplate> list(SfStandardProcessTemplate query, String orderBy, String direction)
    {
        query.getParams().put("pageOrderBy", resolveOrderBy(orderBy, direction));
        return mapper.selectList(query);
    }

    public static String resolveOrderBy(String field, String direction)
    {
        String column = field == null ? null : Map.of("templateId", "template_id", "productType", "product_type",
            "componentName", "component_name", "processName", "process_name", "workArea", "work_area",
            "standardCycle", "standard_cycle").get(field);
        if (column == null) return "template_id asc";
        return column + ("desc".equalsIgnoreCase(direction) || "descend".equalsIgnoreCase(direction)
            || "descending".equalsIgnoreCase(direction) ? " desc" : " asc")
            + ("template_id".equals(column) ? "" : ", template_id asc");
    }

    public SfStandardProcessTemplate detail(Long id)
    {
        SfStandardProcessTemplate record = mapper.selectById(id);
        if (record == null) throw new ServiceException("标准工序模板不存在或已删除");
        return record;
    }

    @Transactional(rollbackFor = Exception.class)
    public int save(SfStandardProcessTemplate record, boolean edit, Long userId, String username)
    {
        if (edit) detail(record.getTemplateId());
        else record.setTemplateId(null);
        normalizeAndValidate(record);
        if (mapper.selectDuplicateId(record) != null) throw new ServiceException("相同产品类型、部件、工序、工区的模板已存在");
        try
        {
            if (edit)
            {
                record.setUpdateUserId(userId);
                record.setUpdateBy(username);
                int count = mapper.update(record);
                if (count == 0) throw new ServiceException("模板已被删除，请刷新列表");
                return count;
            }
            record.setCreateUserId(userId);
            record.setCreateBy(username);
            return mapper.insert(record);
        }
        catch (DuplicateKeyException e) { throw new ServiceException("相同产品类型、部件、工序、工区的模板已存在"); }
    }

    public int delete(Long[] ids, Long userId, String username)
    {
        if (ids == null || ids.length == 0) throw new ServiceException("请选择要删除的标准工序模板");
        return mapper.deleteByIds(ids, userId, username);
    }

    public Map<String, Object> meta()
    {
        return Map.of("components", StandardProcessTemplateExcel.COMPONENTS.stream()
            .map(name -> Map.of("label", name, "value", name)).toList(),
            "maxFileSize", StandardProcessTemplateExcel.MAX_BYTES, "maxRows", StandardProcessTemplateExcel.MAX_ROWS,
            "sheetName", StandardProcessTemplateExcel.SHEET_NAME, "cycleUnit", "天", "cycleType", "string");
    }

    public static void normalizeAndValidate(SfStandardProcessTemplate record)
    {
        record.setProductType(requiredText(record.getProductType(), "产品类型", 100));
        record.setComponentName(requiredText(record.getComponentName(), "部件", 100));
        record.setProcessName(requiredText(record.getProcessName(), "工序", 255));
        record.setWorkArea(requiredText(record.getWorkArea(), "工区", 100));
        if (!StandardProcessTemplateExcel.COMPONENTS.contains(record.getComponentName()))
            throw new ServiceException("部件须为：" + String.join("、", StandardProcessTemplateExcel.COMPONENTS));
        record.setStandardCycle(StandardProcessTemplateExcel.normalizeCycle(record.getStandardCycle()));
    }

    private static String requiredText(String input, String name, int max)
    {
        String text = input == null ? "" : input.strip();
        if (text.isBlank() || text.codePointCount(0, text.length()) > max)
            throw new ServiceException(name + "必填且长度不能超过" + max + "个字符");
        return text;
    }

    /** 缺失字段提示并跳过对应组；其他校验错误零写入，数据库冲突仅跳过已有记录。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importData(MultipartFile file, Long userId, String username) throws IOException
    {
        if (file == null || file.isEmpty() || file.getSize() > StandardProcessTemplateExcel.MAX_BYTES)
            throw new ServiceException("请选择不超过10MB的 .xlsx 文件");
        byte[] bytes = file.getBytes();
        StandardProcessTemplateExcel.Parsed parsed;
        try { parsed = StandardProcessTemplateExcel.parse(bytes, file.getOriginalFilename()); }
        catch (StandardProcessTemplateExcel.TemplateException e)
        {
            Map<String, Object> failed = result("failed", 0, 0, 0, 0, 0, 0, e.getMessage());
            attachReport(failed, bytes, file.getOriginalFilename(), List.of(new ErrorDetail(null, null, null, e.getMessage())), List.of());
            return failed;
        }
        if (!parsed.errors().isEmpty())
        {
            long errorRows = parsed.errors().stream().map(ErrorDetail::rowNumber).distinct().count();
            String message = "校验未通过：" + errorRows + " 行存在错误，本批 " + parsed.sourceRows()
                + " 行均未导入。请修正后重新导入，已有记录保持不变。";
            Map<String, Object> failed = result("failed", parsed.sourceRows(), 0, 0, 0, 0,
                parsed.invalidGroups(), message);
            failed.put("incompleteGroupCount", parsed.incompleteGroups());
            attachReport(failed, bytes, file.getOriginalFilename(), parsed.errors(), parsed.warnings());
            return failed;
        }
        for (SfStandardProcessTemplate row : parsed.rows())
        {
            row.setCreateUserId(userId);
            row.setCreateBy(username);
        }
        int created = 0;
        for (int start = 0; start < parsed.rows().size(); start += 500)
            created += mapper.insertIncremental(parsed.rows().subList(start, Math.min(start + 500, parsed.rows().size())));
        int databaseExisting = parsed.rows().size() - created;
        int existing = parsed.duplicateGroups() + databaseExisting;
        String status = !parsed.warnings().isEmpty() ? "partial" : parsed.rows().isEmpty() ? "failed" : "success";
        String message = "新增 " + created + " 条，文件内重复跳过 " + parsed.duplicateGroups()
            + " 条，库内已有跳过 " + databaseExisting + " 条。已有记录保持不变。";
        if (parsed.incompleteGroups() > 0) message += " 不完整数据已跳过 " + parsed.incompleteGroups() + " 组，请查看提示。";
        if (parsed.rows().isEmpty()) message = "未找到完整工序，未写入数据。" + message;
        Map<String, Object> result = result(status, parsed.sourceRows(), parsed.sourceRows() - parsed.skippedRows(),
            parsed.skippedRows(), created, existing, parsed.invalidGroups(), message);
        result.put("incompleteGroupCount", parsed.incompleteGroups());
        result.put("fileDuplicateCount", parsed.duplicateGroups());
        result.put("databaseExistingCount", databaseExisting);
        attachReport(result, bytes, file.getOriginalFilename(), parsed.errors(), parsed.warnings());
        return result;
    }

    private Map<String, Object> result(String status, int total, int success, int skipped,
        int created, int existing, int invalid, String message)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", status);
        result.put("failed", "failed".equals(status));
        // total/success/skipped 均以原表物理业务行为单位，分组记录使用独立计数。
        result.put("total", total);
        result.put("success", success);
        result.put("skipped", skipped);
        result.put("failedCount", "failed".equals(status) ? total : 0);
        result.put("created", created);
        result.put("existingCount", existing);
        result.put("fileDuplicateCount", 0);
        result.put("databaseExistingCount", 0);
        result.put("invalidGroupCount", invalid);
        result.put("message", message);
        return result;
    }

    private void attachReport(Map<String, Object> result, byte[] bytes, String filename,
        List<ErrorDetail> errors, List<ErrorDetail> warnings)
    {
        result.put("errorCount", errors.size());
        result.put("errorRowCount", errors.stream().filter(e -> e.rowNumber() != null).map(ErrorDetail::rowNumber).distinct().count());
        result.put("errors", errors.stream().limit(100).toList());
        result.put("warningCount", warnings.size());
        result.put("warningRowCount", warnings.stream().map(ErrorDetail::rowNumber).distinct().count());
        result.put("warnings", warnings.stream().limit(100).toList());
        List<ErrorDetail> details = new ArrayList<>(errors);
        details.addAll(warnings);
        if (details.isEmpty()) return;
        try
        {
            result.put(errors.isEmpty() ? "warningFileName" : "errorFileName", ExcelImportErrorFileUtils.markAndSaveHints(bytes, filename,
                new ImportSummary((int) result.get("total"), (int) result.get("success"), (int) result.get("failedCount"),
                    (int) result.get("skipped"), null, String.valueOf(result.get("message")),
                    "标准周期Sheet：第1行标题，第2行开始，A列产品类型，固定五分组", "补全提示的分组后可重新导入，已有记录自动跳过"), details));
            result.put("errorWorkbookMode", details.stream().anyMatch(e -> e.columnIndex() != null) ? "row_marked" : "file_summary");
        }
        catch (Exception e)
        {
            result.put("message", result.get("message") + " 标注文件生成失败，请按明细修正原文件。");
        }
    }
}
