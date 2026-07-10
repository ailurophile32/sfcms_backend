package com.liangyu.system.service.impl;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDictType;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.mapper.SfDictTypeMapper;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfWitnessPointTemplateService;

/**
 * 见证点模板明细 Service 实现。
 *
 * 功能职责：实现见证点模板明细查询、保存、删除和导入校验。
 * 输入：Controller 传入的页面表单、筛选条件、Excel 明细和当前操作人。
 * 输出：模板明细数据、数据库影响行数或导入结果提示。
 * 约束：产品类型、工区、部件名称和作业计划工序必须保持唯一；导入仅自动新增缺失的见证点和作业计划工序字典项。
 *
 * @author codex
 */
@Service
public class SfWitnessPointTemplateServiceImpl implements ISfWitnessPointTemplateService
{
    private static final String SHEET_NAME = "见证点模板明细";

    private static final String WORK_AREA_DICT = "work_area";

    private static final String WITNESS_POINT_DICT = "witness_point";

    private static final String PLAN_PROCESS_DICT = "plan_process";

    private static final int MIN_MATCH_OFFSET = -30;

    private static final int MAX_MATCH_OFFSET = 30;

    @Autowired
    private SfWitnessPointTemplateMapper templateMapper;

    @Autowired
    private SfDictTypeMapper dictTypeMapper;

    @Autowired
    private ISfDictDataService dictDataService;

    /**
     * 查询见证点模板明细列表。
     *
     * @param template 查询条件
     * @return 见证点模板明细列表
     */
    @Override
    public List<SfWitnessPointTemplate> selectWitnessPointTemplateList(SfWitnessPointTemplate template)
    {
        return templateMapper.selectWitnessPointTemplateList(template);
    }

    /**
     * 根据ID查询见证点模板明细。
     *
     * @param templateId 模板明细ID
     * @return 见证点模板明细
     */
    @Override
    public SfWitnessPointTemplate selectWitnessPointTemplateById(Long templateId)
    {
        return templateMapper.selectWitnessPointTemplateById(templateId);
    }

    /**
     * 新增见证点模板明细。
     *
     * @param template 见证点模板明细
     * @return 数据库影响行数
     */
    @Override
    public int insertWitnessPointTemplate(SfWitnessPointTemplate template)
    {
        normalize(template);
        validateTemplate(template);
        if (!checkMatchKeyUnique(template))
        {
            throw new ServiceException("新增失败：产品类型、工区、部件名称和作业计划工序已存在");
        }
        template.setCreateTime(DateUtils.getNowDate());
        return templateMapper.insertWitnessPointTemplate(template);
    }

    /**
     * 修改见证点模板明细。
     *
     * @param template 见证点模板明细
     * @return 数据库影响行数
     */
    @Override
    public int updateWitnessPointTemplate(SfWitnessPointTemplate template)
    {
        normalize(template);
        validateTemplate(template);
        if (template.getTemplateId() != null)
        {
            assertTemplateNotReferenced(template.getTemplateId());
        }
        if (!checkMatchKeyUnique(template))
        {
            throw new ServiceException("修改失败：产品类型、工区、部件名称和作业计划工序已存在");
        }
        template.setUpdateTime(DateUtils.getNowDate());
        return templateMapper.updateWitnessPointTemplate(template);
    }

    /**
     * 批量删除见证点模板明细。
     *
     * @param templateIds 模板明细ID数组
     * @return 数据库影响行数
     */
    @Override
    public int deleteWitnessPointTemplateByIds(Long[] templateIds)
    {
        return templateMapper.deleteWitnessPointTemplateByIds(templateIds);
    }

    /**
     * 导入见证点模板明细。
     *
     * @param file Excel 文件
     * @param operName 操作人
     * @return 导入结果统计和错误明细
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importWitnessPointTemplate(MultipartFile file, String operName)
    {
        ImportParseResult parseResult = parseImportFile(file, operName);
        Map<String, Object> result = new HashMap<>();
        result.put("total", parseResult.totalRows);
        result.put("skipped", parseResult.skippedRows);
        result.put("createdDicts", parseResult.createdDicts);
        result.put("errors", parseResult.errors);
        if (parseResult.validRows.isEmpty())
        {
            result.put("success", 0);
            return result;
        }
        int successRows = 0;
        for (SfWitnessPointTemplate template : parseResult.validRows)
        {
            template.setCreateBy(operName);
            template.setCreateTime(DateUtils.getNowDate());
            templateMapper.insertWitnessPointTemplate(template);
            successRows++;
        }
        result.put("success", successRows);
        return result;
    }

    /**
     * 检查唯一口径是否未被占用。
     *
     * @param template 待检查模板明细
     * @return true 表示唯一，false 表示重复
     */
    @Override
    public boolean checkMatchKeyUnique(SfWitnessPointTemplate template)
    {
        SfWitnessPointTemplate existed = templateMapper.selectWitnessPointTemplateByMatchKey(template);
        if (existed == null)
        {
            return true;
        }
        return template.getTemplateId() != null && template.getTemplateId().equals(existed.getTemplateId());
    }

    /**
     * 规范化输入字段，避免空值、首尾空格和默认值造成重复口径漏判。
     *
     * @param template 待规范化模板明细
     */
    private void normalize(SfWitnessPointTemplate template)
    {
        template.setProductType(StringUtils.trimToEmpty(template.getProductType()));
        template.setIsNuclear(StringUtils.defaultIfBlank(template.getIsNuclear(), "N"));
        template.setWorkArea(StringUtils.trimToEmpty(template.getWorkArea()));
        template.setComponentName(StringUtils.trimToEmpty(template.getComponentName()));
        template.setWitnessPoint(StringUtils.trimToEmpty(template.getWitnessPoint()));
        template.setPlanProcess(StringUtils.trimToEmpty(template.getPlanProcess()));
        if (template.getMatchOffset() == null)
        {
            template.setMatchOffset(0);
        }
        template.setStatus(StringUtils.defaultIfBlank(template.getStatus(), "0"));
    }

    /**
     * 校验模板明细必填项和匹配修正范围。
     *
     * @param template 待校验模板明细
     */
    private void validateTemplate(SfWitnessPointTemplate template)
    {
        if (StringUtils.isBlank(template.getProductType()))
        {
            throw new ServiceException("产品类型不能为空");
        }
        if (StringUtils.isBlank(template.getWorkArea()))
        {
            throw new ServiceException("工区不能为空");
        }
        template.setWorkArea(matchRequiredDictValue(template.getWorkArea(), loadDictContext(WORK_AREA_DICT, "工区"), "工区"));
        if (StringUtils.isBlank(template.getComponentName()))
        {
            throw new ServiceException("部件名称不能为空");
        }
        if (StringUtils.isBlank(template.getWitnessPoint()))
        {
            throw new ServiceException("见证点不能为空");
        }
        if (StringUtils.isBlank(template.getPlanProcess()))
        {
            throw new ServiceException("作业计划工序不能为空");
        }
        if (!"Y".equals(template.getIsNuclear()) && !"N".equals(template.getIsNuclear()))
        {
            throw new ServiceException("是否核电只能为 Y 或 N");
        }
        if (!"0".equals(template.getStatus()) && !"1".equals(template.getStatus()))
        {
            throw new ServiceException("状态只能为0或1");
        }
        if (template.getMatchOffset() == null)
        {
            throw new ServiceException("匹配修正天数不能为空");
        }
        int offset = template.getMatchOffset();
        if (offset < MIN_MATCH_OFFSET || offset > MAX_MATCH_OFFSET)
        {
            throw new ServiceException("匹配修正天数应在" + MIN_MATCH_OFFSET + "至" + MAX_MATCH_OFFSET + "之间");
        }
        template.setWitnessPoint(
            matchRequiredDictValue(template.getWitnessPoint(), loadDictContext(WITNESS_POINT_DICT, "见证点"), "见证点"));
        template.setPlanProcess(matchRequiredDictValue(template.getPlanProcess(),
            loadDictContext(PLAN_PROCESS_DICT, "作业计划工序"), "作业计划工序"));
    }

    /**
     * 解析导入文件，聚合行级错误并保留可导入行。
     *
     * @param file Excel 文件
     * @param operName 操作人
     * @return 导入解析结果
     */
    private ImportParseResult parseImportFile(MultipartFile file, String operName)
    {
        validateImportFile(file);
        ImportParseResult result = new ImportParseResult();
        DictContext workAreas = loadDictContext(WORK_AREA_DICT, "工区");
        DictContext witnessPoints = loadDictContext(WITNESS_POINT_DICT, "见证点");
        DictContext planProcesses = loadDictContext(PLAN_PROCESS_DICT, "作业计划工序");
        Set<String> importMatchKeys = new HashSet<>();
        try (InputStream inputStream = file.getInputStream(); Workbook workbook = WorkbookFactory.create(inputStream))
        {
            Sheet sheet = workbook.getSheet(SHEET_NAME);
            if (sheet == null)
            {
                throw new ServiceException("导入失败：缺少“见证点模板明细”工作表，请更换正确模板文件");
            }
            Map<String, Integer> header = findHeader(sheet);
            if (header.isEmpty())
            {
                throw new ServiceException("导入失败：表头需包含产品类型、是否核电、工区、部件名称、见证点、作业计划工序、匹配修正");
            }
            int startRow = header.get("_row") + 1;
            for (int i = startRow; i <= sheet.getLastRowNum(); i++)
            {
                Row row = sheet.getRow(i);
                if (row == null || isBusinessRowBlank(row, header))
                {
                    continue;
                }
                result.totalRows++;
                try
                {
                    SfWitnessPointTemplate template =
                        readImportTemplate(row, header, workAreas, witnessPoints, planProcesses, result, operName);
                    String witnessInput = template.getWitnessPoint();
                    String matchKey = buildMatchKey(template);
                    if (!importMatchKeys.add(matchKey))
                    {
                        throw new ImportRowException("唯一口径", "文件内存在重复唯一口径");
                    }
                    if (!checkMatchKeyUnique(template))
                    {
                        throw new ImportRowException("唯一口径", "产品类型、工区、部件名称和作业计划工序已存在");
                    }
                    template.setWitnessPoint(resolveImportDictValue(witnessInput, witnessPoints, "见证点", operName, result));
                    result.validRows.add(template);
                }
                catch (ImportRowException e)
                {
                    result.skippedRows++;
                    addError(result.errors, i + 1, e.field, e.getMessage());
                }
            }
        }
        catch (ServiceException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            throw new ServiceException("导入失败：文件格式不支持或内容无法解析，请更换正确模板文件");
        }
        return result;
    }

    /**
     * 校验导入文件本身是否可解析。
     *
     * @param file Excel 文件
     */
    private void validateImportFile(MultipartFile file)
    {
        if (file == null || file.isEmpty())
        {
            throw new ServiceException("导入失败：请选择见证点模板 Excel 文件");
        }
        String fileName = StringUtils.defaultString(file.getOriginalFilename()).toLowerCase();
        if (!fileName.endsWith(".xlsx") && !fileName.endsWith(".xls"))
        {
            throw new ServiceException("导入失败：仅支持 .xlsx 或 .xls 文件");
        }
    }

    private Map<String, Integer> findHeader(Sheet sheet)
    {
        DataFormatter formatter = new DataFormatter();
        for (int i = 0; i <= Math.min(sheet.getLastRowNum(), 9); i++)
        {
            Row row = sheet.getRow(i);
            if (row == null)
            {
                continue;
            }
            Map<String, Integer> header = new HashMap<>();
            for (int j = 0; j < row.getLastCellNum(); j++)
            {
                putHeader(header, normalizeHeader(formatter.formatCellValue(row.getCell(j))), j);
            }
            if (header.keySet().containsAll(List.of("productType", "isNuclear", "workArea", "componentName",
                "witnessPoint", "planProcess", "matchOffset")))
            {
                header.put("_row", i);
                return header;
            }
        }
        return new HashMap<>();
    }

    private void putHeader(Map<String, Integer> header, String text, int columnIndex)
    {
        if ("产品类型".equals(text))
        {
            header.put("productType", columnIndex);
        }
        else if ("是否核电".equals(text))
        {
            header.put("isNuclear", columnIndex);
        }
        else if ("工区".equals(text))
        {
            header.put("workArea", columnIndex);
        }
        else if ("部件名称".equals(text))
        {
            header.put("componentName", columnIndex);
        }
        else if ("见证点".equals(text))
        {
            header.put("witnessPoint", columnIndex);
        }
        else if ("作业计划工序".equals(text))
        {
            header.put("planProcess", columnIndex);
        }
        else if ("匹配修正".equals(text) || "匹配修正天数".equals(text))
        {
            header.put("matchOffset", columnIndex);
        }
    }

    private String normalizeHeader(String text)
    {
        return StringUtils.deleteWhitespace(StringUtils.trimToEmpty(text));
    }

    private SfWitnessPointTemplate readImportTemplate(Row row, Map<String, Integer> header, DictContext workAreas,
        DictContext witnessPoints, DictContext planProcesses, ImportParseResult result, String operName)
    {
        SfWitnessPointTemplate template = new SfWitnessPointTemplate();
        template.setProductType(readRequiredText(row, header.get("productType"), "产品类型"));
        template.setIsNuclear(normalizeYesNo(readRequiredText(row, header.get("isNuclear"), "是否核电")));
        template.setWorkArea(
            matchImportRequiredDictValue(readRequiredText(row, header.get("workArea"), "工区"), workAreas, "工区"));
        template.setComponentName(readRequiredText(row, header.get("componentName"), "部件名称"));
        String witnessPoint = readRequiredText(row, header.get("witnessPoint"), "见证点");
        String planProcess = readRequiredText(row, header.get("planProcess"), "作业计划工序");
        template.setMatchOffset(readRequiredInteger(row, header.get("matchOffset"), "匹配修正"));
        assertImportDictNotDisabled(witnessPoint, witnessPoints, "见证点");
        template.setWitnessPoint(witnessPoint);
        validateImportTemplate(template);
        template.setPlanProcess(resolveImportDictValue(planProcess, planProcesses, "作业计划工序", operName, result));
        template.setStatus("0");
        normalize(template);
        return template;
    }

    private void validateImportTemplate(SfWitnessPointTemplate template)
    {
        if (template.getMatchOffset() < MIN_MATCH_OFFSET || template.getMatchOffset() > MAX_MATCH_OFFSET)
        {
            throw new ImportRowException("匹配修正",
                "匹配修正天数应在" + MIN_MATCH_OFFSET + "至" + MAX_MATCH_OFFSET + "之间");
        }
    }

    private boolean isBusinessRowBlank(Row row, Map<String, Integer> header)
    {
        return StringUtils.isAllBlank(readText(row, header.get("productType")), readText(row, header.get("isNuclear")),
            readText(row, header.get("workArea")), readText(row, header.get("componentName")),
            readText(row, header.get("witnessPoint")), readText(row, header.get("planProcess")),
            readText(row, header.get("matchOffset")));
    }

    private String readRequiredText(Row row, Integer columnIndex, String fieldName)
    {
        String value = readText(row, columnIndex);
        if (StringUtils.isBlank(value))
        {
            throw new ImportRowException(fieldName, fieldName + "不能为空");
        }
        return value;
    }

    private Integer readRequiredInteger(Row row, Integer columnIndex, String fieldName)
    {
        String value = readRequiredText(row, columnIndex, fieldName);
        if (!value.matches("-?\\d+"))
        {
            throw new ImportRowException(fieldName, fieldName + "必须是整数");
        }
        try
        {
            return Integer.valueOf(value);
        }
        catch (NumberFormatException e)
        {
            throw new ImportRowException(fieldName, fieldName + "超出整数范围");
        }
    }

    private String readText(Row row, Integer columnIndex)
    {
        if (columnIndex == null)
        {
            return "";
        }
        Cell cell = row.getCell(columnIndex);
        if (cell == null)
        {
            return "";
        }
        return StringUtils.trimToEmpty(new DataFormatter().formatCellValue(cell));
    }

    private String normalizeYesNo(String value)
    {
        String text = StringUtils.trimToEmpty(value);
        if ("Y".equalsIgnoreCase(text) || "YES".equalsIgnoreCase(text) || "1".equals(text) || "是".equals(text))
        {
            return "Y";
        }
        if ("N".equalsIgnoreCase(text) || "NO".equalsIgnoreCase(text) || "0".equals(text) || "否".equals(text))
        {
            return "N";
        }
        throw new ImportRowException("是否核电", "是否核电只能填写是/否或Y/N");
    }

    private String matchImportRequiredDictValue(String input, DictContext context, String fieldName)
    {
        try
        {
            SfDictData matched = findDict(StringUtils.trimToEmpty(input), context.items);
            return matchRequiredDictValue(matched == null ? input : matched.getDictValue(), context, fieldName);
        }
        catch (ServiceException e)
        {
            throw new ImportRowException(fieldName, e.getMessage());
        }
    }

    private void assertImportDictNotDisabled(String input, DictContext context, String fieldName)
    {
        SfDictData matched = findDict(StringUtils.trimToEmpty(input), context.items);
        if (matched != null && "1".equals(matched.getStatus()))
        {
            throw new ImportRowException(fieldName, fieldName + "[" + input + "]在数据字典中已被停用，请去数据字典进行维护");
        }
    }

    private String matchRequiredDictValue(String input, DictContext context, String fieldName)
    {
        String value = StringUtils.trimToEmpty(input);
        SfDictData matched = findDictByValue(value, context.items);
        if (matched == null)
        {
            throw new ServiceException(fieldName + "[" + value + "]在数据字典中不存在，请去数据字典进行维护");
        }
        if ("1".equals(matched.getStatus()))
        {
            throw new ServiceException(fieldName + "[" + value + "]在数据字典中已被停用，请去数据字典进行维护");
        }
        return matched.getDictValue();
    }

    private String resolveImportDictValue(String input, DictContext context, String fieldName, String operName,
        ImportParseResult result)
    {
        String value = StringUtils.trimToEmpty(input);
        SfDictData matched = findDict(value, context.items);
        if (matched != null)
        {
            if ("1".equals(matched.getStatus()))
            {
                throw new ImportRowException(fieldName, fieldName + "[" + value + "]在数据字典中已被停用，请去数据字典进行维护");
            }
            return matched.getDictValue();
        }
        SfDictData created = new SfDictData();
        created.setDictId(context.dictId);
        created.setDictLabel(value);
        created.setDictValue(nextDictValue(context.items));
        created.setDictSort(nextDictSort(context.items));
        created.setStatus("0");
        created.setIsDefault("N");
        created.setCreateBy(operName);
        dictDataService.insertDictData(created);
        context.items.add(created);
        result.createdDicts++;
        return created.getDictValue();
    }

    private SfDictData findDict(String input, List<SfDictData> items)
    {
        for (SfDictData dict : items)
        {
            if (input.equalsIgnoreCase(StringUtils.defaultString(dict.getDictValue()))
                || input.equals(StringUtils.defaultString(dict.getDictLabel())))
            {
                return dict;
            }
        }
        return null;
    }

    /**
     * 仅按字典实际存储值查找字典项。
     *
     * @param input 字典实际存储值
     * @param items 候选字典项
     * @return 匹配的字典项；未匹配时返回 null
     */
    private SfDictData findDictByValue(String input, List<SfDictData> items)
    {
        for (SfDictData dict : items)
        {
            if (input.equalsIgnoreCase(StringUtils.defaultString(dict.getDictValue())))
            {
                return dict;
            }
        }
        return null;
    }

    private DictContext loadDictContext(String dictType, String fieldName)
    {
        SfDictType type = dictTypeMapper.selectDictTypeByType(dictType);
        if (type == null || "1".equals(type.getStatus()))
        {
            throw new ServiceException(fieldName + "字典类型不存在或已停用，请去数据字典进行维护");
        }
        SfDictData queryData = new SfDictData();
        queryData.setDictId(type.getDictId());
        List<SfDictData> items = dictDataService.selectDictDataList(queryData);
        return new DictContext(type.getDictId(), items == null ? new ArrayList<>() : new ArrayList<>(items));
    }

    private String nextDictValue(List<SfDictData> items)
    {
        Set<String> values = new HashSet<>();
        long max = 0;
        for (SfDictData item : items)
        {
            String value = StringUtils.defaultString(item.getDictValue());
            values.add(value);
            if (value.matches("\\d+"))
            {
                try
                {
                    max = Math.max(max, Long.parseLong(value));
                }
                catch (NumberFormatException ignored)
                {
                    continue;
                }
            }
        }
        long next = max + 1;
        while (values.contains(String.valueOf(next)))
        {
            next++;
        }
        return String.valueOf(next);
    }

    private Long nextDictSort(List<SfDictData> items)
    {
        long max = 0;
        for (SfDictData item : items)
        {
            if (item.getDictSort() != null)
            {
                max = Math.max(max, item.getDictSort());
            }
        }
        return max + 1;
    }

    private void addError(List<Map<String, Object>> errors, int rowNumber, String field, String reason)
    {
        Map<String, Object> error = new HashMap<>();
        error.put("rowNumber", rowNumber);
        error.put("field", field);
        error.put("reason", reason);
        errors.add(error);
    }

    /**
     * 生成唯一口径字符串，用于导入文件内重复判断。
     *
     * @param template 模板明细
     * @return 唯一口径字符串
     */
    private String buildMatchKey(SfWitnessPointTemplate template)
    {
        return template.getProductType() + "|" + template.getWorkArea() + "|" + template.getComponentName() + "|"
            + template.getPlanProcess();
    }

    /**
     * 断言模板明细未被厂内见证计划引用。
     *
     * 输入：模板明细ID。
     * 输出：无返回；被引用时抛出业务异常。
     * 约束：ponytail: 当前厂内见证计划引用表尚未落地，后续接入时在此补充真实查询。
     */
    private void assertTemplateNotReferenced(Long templateId)
    {
    }

    private static class DictContext
    {
        private final Long dictId;

        private final List<SfDictData> items;

        private DictContext(Long dictId, List<SfDictData> items)
        {
            this.dictId = dictId;
            this.items = items;
        }
    }

    private static class ImportParseResult
    {
        private int totalRows;

        private int skippedRows;

        private int createdDicts;

        private final List<SfWitnessPointTemplate> validRows = new ArrayList<>();

        private final List<Map<String, Object>> errors = new ArrayList<>();
    }

    private static class ImportRowException extends RuntimeException
    {
        private final String field;

        private ImportRowException(String field, String reason)
        {
            super(reason);
            this.field = field;
        }
    }
}
