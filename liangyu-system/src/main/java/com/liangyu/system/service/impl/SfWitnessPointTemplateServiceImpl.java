package com.liangyu.system.service.impl;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.ibatis.exceptions.TooManyResultsException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.core.domain.entity.SysDictData;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.file.FileUtils;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDictType;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.enums.BusinessYesNo;
import com.liangyu.system.mapper.SfDictTypeMapper;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfWitnessPointTemplateService;
import com.liangyu.system.service.ISysDictTypeService;

/**
 * 见证点模板明细 Service 实现。
 *
 * 功能职责：实现见证点模板明细查询、保存、删除和导入校验。
 * 输入：Controller 传入的页面表单、筛选条件、Excel 明细和当前操作人。
 * 输出：模板明细数据、数据库影响行数或导入结果提示。
 * 约束：产品类型、工区、部件名称和作业计划工序必须保持唯一；是否核电和状态来自系统字典；
 * 导入仅自动新增缺失的见证点和作业计划工序字典项。
 *
 * @author codex
 */
@Service
public class SfWitnessPointTemplateServiceImpl implements ISfWitnessPointTemplateService
{
    private static final Logger logger = LoggerFactory.getLogger(SfWitnessPointTemplateServiceImpl.class);

    private static final String SHEET_NAME = "见证点模板明细";

    private static final String WORK_AREA_DICT = "work_area";

    private static final String WITNESS_POINT_DICT = "witness_point";

    private static final String PLAN_PROCESS_DICT = "plan_process";

    private static final String NORMAL_DISABLE_DICT = "sys_normal_disable";

    private static final long WITNESS_TEMPLATE_MENU_ID = 144L;

    private static final Integer DICT_NOT_DEFAULT = BusinessYesNo.NO.getCode();

    private static final int MIN_MATCH_OFFSET = -30;

    private static final int MAX_MATCH_OFFSET = 30;

    private static final int DEFAULT_MATCH_OFFSET = 0;

    private static final Map<String, List<String>> IMPORT_HEADERS = createImportHeaders();

    private static final List<String> UNIQUE_FIELDS =
        List.of("productType", "workArea", "componentName", "planProcess");

    @Autowired
    private SfWitnessPointTemplateMapper templateMapper;

    @Autowired
    private SfDictTypeMapper dictTypeMapper;

    @Autowired
    private ISfDictDataService dictDataService;

    @Autowired
    private ISysDictTypeService sysDictTypeService;

    /**
     * 查询见证点模板模块元数据。
     *
     * @return Excel、唯一口径、字典类型、字典选项和数值范围元数据
     */
    @Override
    public Map<String, Object> selectWitnessPointTemplateMeta()
    {
        Map<String, Object> matchOffset = new LinkedHashMap<>();
        matchOffset.put("defaultValue", DEFAULT_MATCH_OFFSET);
        matchOffset.put("min", MIN_MATCH_OFFSET);
        matchOffset.put("max", MAX_MATCH_OFFSET);

        Map<String, Object> dictTypes = new LinkedHashMap<>();
        dictTypes.put("workArea", WORK_AREA_DICT);
        dictTypes.put("witnessPoint", WITNESS_POINT_DICT);
        dictTypes.put("planProcess", PLAN_PROCESS_DICT);

        Map<String, Object> excel = new LinkedHashMap<>();
        excel.put("sheetName", SHEET_NAME);
        excel.put("headers", buildHeaderMeta());

        Map<String, List<Map<String, Object>>> options = new LinkedHashMap<>();
        options.put("workArea", new ArrayList<>());
        options.put("witnessPoint", new ArrayList<>());
        options.put("planProcess", new ArrayList<>());
        List<Map<String, Object>> businessOptions = templateMapper.selectWitnessPointTemplateMetaOptions(
            WITNESS_TEMPLATE_MENU_ID, List.of(WORK_AREA_DICT, WITNESS_POINT_DICT, PLAN_PROCESS_DICT));
        for (Map<String, Object> option : businessOptions)
        {
            Object dictType = option.get("dictType");
            if (WORK_AREA_DICT.equals(dictType))
            {
                options.get("workArea").add(option);
            }
            else if (WITNESS_POINT_DICT.equals(dictType))
            {
                options.get("witnessPoint").add(option);
            }
            else if (PLAN_PROCESS_DICT.equals(dictType))
            {
                options.get("planProcess").add(option);
            }
        }
        if (options.get("workArea").isEmpty() || options.get("witnessPoint").isEmpty()
            || options.get("planProcess").isEmpty())
        {
            throw new ServiceException("见证点模板缺少启用的工区、见证点或作业计划工序字典配置");
        }

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("menuId", WITNESS_TEMPLATE_MENU_ID);
        meta.put("excel", excel);
        meta.put("uniqueFields", UNIQUE_FIELDS);
        meta.put("matchOffset", matchOffset);
        meta.put("dictTypes", dictTypes);
        meta.put("options", options);
        return meta;
    }

    /**
     * 下载与导入解析共用 schema 的 Excel 模板。
     *
     * @param response HTTP 响应
     * @throws IOException 文件写出异常
     */
    @Override
    public void writeImportTemplate(HttpServletResponse response) throws IOException
    {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        FileUtils.setAttachmentResponseHeader(response, "witness_template_import_template.xlsx");
        try (Workbook workbook = new XSSFWorkbook())
        {
            Sheet sheet = workbook.createSheet(SHEET_NAME);
            Row header = sheet.createRow(0);
            int columnIndex = 0;
            for (List<String> aliases : IMPORT_HEADERS.values())
            {
                header.createCell(columnIndex++).setCellValue(aliases.get(0));
            }
            workbook.write(response.getOutputStream());
        }
    }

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
        template.setCreateUserId(SecurityUtils.getUserId());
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

        // 生成错误文件
        if (!parseResult.errors.isEmpty())
        {
            String errorFileName = generateErrorWorkbook(file, parseResult.errors, parseResult.headerMap);
            if (errorFileName != null)
            {
                result.put("errorFileName", errorFileName);
                result.put("errorWorkbookMode", true);
            }
        }

        // 全有或全无：如果有任何错误，拒绝整个导入
        if (!parseResult.errors.isEmpty())
        {
            result.put("success", 0);
            result.put("failed", parseResult.totalRows);
            return result;
        }

        // 全部校验通过，批量导入
        int successRows = 0;
        for (SfWitnessPointTemplate template : parseResult.validRows)
        {
            template.setCreateBy(operName);
            template.setCreateTime(DateUtils.getNowDate());
            template.setCreateUserId(SecurityUtils.getUserId());
            templateMapper.insertWitnessPointTemplate(template);
            successRows++;
        }
        result.put("success", successRows);
        result.put("failed", 0);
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
        template.setIsNuclear(normalizeBusinessYesNo(template.getIsNuclear(), "是否核电"));
        template.setWorkArea(StringUtils.trimToEmpty(template.getWorkArea()));
        template.setComponentName(StringUtils.trimToEmpty(template.getComponentName()));
        template.setWitnessPoint(StringUtils.trimToEmpty(template.getWitnessPoint()));
        template.setPlanProcess(StringUtils.trimToEmpty(template.getPlanProcess()));
        if (template.getMatchOffset() == null)
        {
            template.setMatchOffset(DEFAULT_MATCH_OFFSET);
        }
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
        template.setIsNuclear(normalizeBusinessYesNo(template.getIsNuclear(), "是否核电"));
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
            Sheet sheet = findSheet(workbook);
            Map<String, Integer> header = findHeader(sheet);
            if (header.isEmpty())
            {
                throw new ServiceException("导入失败: 工作表[" + sheet.getSheetName() + "]的表头格式不正确, 请确保包含: "
                    + String.join(", ", standardHeaderLabels()));
            }
            result.headerMap = header;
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
                        readImportTemplate(row, header, workAreas, witnessPoints, planProcesses,
                            result, operName);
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
            if (header.keySet().containsAll(IMPORT_HEADERS.keySet()))
            {
                header.put("_row", i);
                return header;
            }
        }
        return new HashMap<>();
    }

    private void putHeader(Map<String, Integer> header, String text, int columnIndex)
    {
        for (Map.Entry<String, List<String>> entry : IMPORT_HEADERS.entrySet())
        {
            if (entry.getValue().contains(text))
            {
                header.putIfAbsent(entry.getKey(), columnIndex);
                return;
            }
        }
    }

    /**
     * 构造有序 Excel 表头及兼容别名。
     *
     * @return 字段名到标准表头和兼容别名的映射
     */
    private static Map<String, List<String>> createImportHeaders()
    {
        Map<String, List<String>> headers = new LinkedHashMap<>();
        headers.put("productType", List.of("产品类型"));
        headers.put("isNuclear", List.of("是否核电"));
        headers.put("workArea", List.of("工区"));
        headers.put("componentName", List.of("部件名称"));
        headers.put("witnessPoint", List.of("见证点"));
        headers.put("planProcess", List.of("作业计划工序"));
        headers.put("matchOffset", List.of("匹配修正", "匹配修正天数"));
        return headers;
    }

    /**
     * 构造前端可消费的表头元数据。
     *
     * @return 有序表头元数据
     */
    private List<Map<String, Object>> buildHeaderMeta()
    {
        List<Map<String, Object>> headers = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : IMPORT_HEADERS.entrySet())
        {
            Map<String, Object> header = new LinkedHashMap<>();
            header.put("field", entry.getKey());
            header.put("label", entry.getValue().get(0));
            header.put("aliases", entry.getValue());
            header.put("required", true);
            headers.add(header);
        }
        return headers;
    }

    /**
     * 提取模板下载及文件校验使用的标准表头名称。
     *
     * @return 标准表头名称列表
     */
    private List<String> standardHeaderLabels()
    {
        return IMPORT_HEADERS.values().stream().map(aliases -> aliases.get(0)).collect(java.util.stream.Collectors.toList());
    }

    private String normalizeHeader(String text)
    {
        return StringUtils.deleteWhitespace(StringUtils.trimToEmpty(text));
    }

    private SfWitnessPointTemplate readImportTemplate(Row row, Map<String, Integer> header, DictContext workAreas,
        DictContext witnessPoints, DictContext planProcesses,
        ImportParseResult result, String operName)
    {
        SfWitnessPointTemplate template = new SfWitnessPointTemplate();
        template.setProductType(readRequiredText(row, header.get("productType"), "产品类型"));
        template.setIsNuclear(normalizeBusinessYesNo(readRequiredText(row, header.get("isNuclear"), "是否核电"), "是否核电"));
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
        normalize(template);
        return template;
    }

    /**
     * 校验导入行中由技术契约限定的匹配修正天数范围。
     *
     * @param template 待校验的导入模板行
     */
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
        String rawValue = new DataFormatter().formatCellValue(cell);
        return normalizeText(rawValue);
    }

    /**
     * 规范化文本：去除首尾和连续空格，统一括号为全角。
     *
     * @param input 原始输入
     * @return 规范化后的文本
     */
    private String normalizeText(String input)
    {
        if (StringUtils.isBlank(input))
        {
            return "";
        }
        String normalized = input.trim();
        normalized = normalized.replaceAll("\\s+", " ");
        normalized = normalized.replace("(", "（").replace(")", "）");
        return normalized;
    }

    /**
     * 智能查找工作表：优先使用标准名称，降级使用第一个工作表。
     *
     * @param workbook Excel 工作簿
     * @return 工作表
     */
    private Sheet findSheet(Workbook workbook)
    {
        Sheet sheet = workbook.getSheet(SHEET_NAME);
        if (sheet == null && workbook.getNumberOfSheets() > 0)
        {
            sheet = workbook.getSheetAt(0);
            logger.info("未找到工作表[{}]，已使用第一个工作表[{}]", SHEET_NAME, sheet.getSheetName());
        }
        if (sheet == null)
        {
            throw new ServiceException("导入失败：Excel 文件中没有可用的工作表");
        }
        return sheet;
    }

    /**
     * 按系统字典匹配页面或导入值。
     *
     * @param input 输入的字典标签或存储值
     * @param items 启用系统字典项
     * @param fieldName 字段名称
     * @param useDefaultWhenBlank 空值时是否读取字典默认项
     * @return 字典存储值
     */
    private String matchSystemDictValue(String input, List<SysDictData> items, String fieldName,
        boolean useDefaultWhenBlank)
    {
        String value = StringUtils.trimToEmpty(input);
        if (StringUtils.isBlank(value) && useDefaultWhenBlank)
        {
            return items.stream()
                .filter(item -> UserConstants.YES.equals(item.getIsDefault()))
                .map(SysDictData::getDictValue)
                .filter(StringUtils::isNotBlank)
                .findFirst()
                .orElseThrow(() -> new ServiceException(fieldName + "字典未配置默认项"));
        }
        for (SysDictData item : items)
        {
            if (value.equalsIgnoreCase(StringUtils.defaultString(item.getDictValue()))
                || value.equals(StringUtils.defaultString(item.getDictLabel())))
            {
                return item.getDictValue();
            }
        }
        throw new ServiceException(fieldName + "[" + value + "]在系统字典中不存在或已停用");
    }

    private Integer normalizeBusinessYesNo(Object input, String fieldName)
    {
        Integer code = BusinessYesNo.parseCode(input);
        if (code != null)
        {
            return code;
        }
        if (input == null || StringUtils.isBlank(String.valueOf(input)))
        {
            return BusinessYesNo.NO.getCode();
        }
        throw new ServiceException(fieldName + "[" + input + "]只能为0、1、是、否、Y或N");
    }

    private String matchImportSystemDictValue(String input, List<SysDictData> items, String fieldName,
        boolean useDefaultWhenBlank)
    {
        try
        {
            return matchSystemDictValue(input, items, fieldName, useDefaultWhenBlank);
        }
        catch (ServiceException e)
        {
            throw new ImportRowException(fieldName, e.getMessage());
        }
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
        if (matched != null && !UserConstants.DICT_NORMAL.equals(matched.getStatus()))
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
        if (!UserConstants.DICT_NORMAL.equals(matched.getStatus()))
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
            if (!UserConstants.DICT_NORMAL.equals(matched.getStatus()))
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
        created.setStatus(UserConstants.DICT_NORMAL);
        created.setIsDefault(DICT_NOT_DEFAULT);
        created.setCreateBy(operName);
        dictDataService.insertDictData(created);
        context.items.add(created);
        result.createdDicts++;
        return created.getDictValue();
    }

    private SfDictData findDict(String input, List<SfDictData> items)
    {
        String normalizedInput = normalizeText(input);
        for (SfDictData dict : items)
        {
            String normalizedValue = normalizeText(StringUtils.defaultString(dict.getDictValue()));
            String normalizedLabel = normalizeText(StringUtils.defaultString(dict.getDictLabel()));
            if (normalizedInput.equalsIgnoreCase(normalizedValue)
                || normalizedInput.equals(normalizedLabel))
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
        SfDictType type = requireBusinessDictType(dictType, fieldName);
        SfDictData queryData = new SfDictData();
        queryData.setDictId(type.getDictId());
        List<SfDictData> items = dictDataService.selectDictDataList(queryData);
        return new DictContext(type.getDictId(), items == null ? new ArrayList<>() : new ArrayList<>(items));
    }

    /**
     * 校验稳定字典类型编码只对应一个启用字典类型。
     *
     * @param dictType 字典类型编码
     * @param fieldName 业务字段名称
     * @return 唯一且启用的字典类型
     */
    private SfDictType requireBusinessDictType(String dictType, String fieldName)
    {
        SfDictType type;
        try
        {
            type = dictTypeMapper.selectDictTypeByType(dictType);
        }
        catch (TooManyResultsException e)
        {
            throw new ServiceException(fieldName + "字典类型编码重复，请合并为一个字典类型后重试");
        }
        if (type == null || !UserConstants.DICT_NORMAL.equals(type.getStatus()))
        {
            throw new ServiceException(fieldName + "字典类型不存在或已停用，请去数据字典进行维护");
        }
        return type;
    }

    /**
     * 加载启用的系统字典项。
     *
     * @param dictType 系统字典类型
     * @param fieldName 字段名称
     * @return 启用字典项
     */
    private List<SysDictData> loadSystemDicts(String dictType, String fieldName)
    {
        List<SysDictData> items = sysDictTypeService.selectDictDataByType(dictType);
        if (items == null || items.isEmpty())
        {
            throw new ServiceException(fieldName + "字典未配置或无启用项");
        }
        return items;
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

    /**
     * 生成错误标记文件。
     *
     * @param file 原始上传文件
     * @param errors 错误列表
     * @param headerMap 列名到列索引的映射
     * @return 错误文件名（仅文件名，不含路径），生成失败返回 null
     */
    private String generateErrorWorkbook(MultipartFile file, List<Map<String, Object>> errors,
        Map<String, Integer> headerMap)
    {
        if (errors == null || errors.isEmpty() || headerMap == null)
        {
            return null;
        }
        try (InputStream inputStream = file.getInputStream(); Workbook workbook = WorkbookFactory.create(inputStream))
        {
            Sheet sheet = findSheet(workbook);
            CellStyle errorRowStyle = createErrorRowStyle(workbook);
            CellStyle errorCellStyle = createErrorCellStyle(workbook);
            Row headerRow = sheet.getRow(headerMap.get("_row"));
            int errorColIndex = headerRow.getLastCellNum();
            Cell errorHeaderCell = headerRow.createCell(errorColIndex);
            errorHeaderCell.setCellValue("错误说明");
            Map<Integer, List<Map<String, Object>>> errorsByRow = new HashMap<>();
            for (Map<String, Object> error : errors)
            {
                int rowNumber = (int) error.get("rowNumber");
                errorsByRow.computeIfAbsent(rowNumber, k -> new ArrayList<>()).add(error);
            }
            for (Map.Entry<Integer, List<Map<String, Object>>> entry : errorsByRow.entrySet())
            {
                int rowNumber = entry.getKey();
                List<Map<String, Object>> rowErrors = entry.getValue();
                Row row = sheet.getRow(rowNumber + headerMap.get("_row"));
                if (row == null)
                {
                    continue;
                }
                for (int j = 0; j < row.getLastCellNum(); j++)
                {
                    Cell cell = row.getCell(j);
                    if (cell != null)
                    {
                        CellStyle combinedStyle = workbook.createCellStyle();
                        combinedStyle.cloneStyleFrom(cell.getCellStyle());
                        combinedStyle.setFillForegroundColor(IndexedColors.LIGHT_YELLOW.getIndex());
                        combinedStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
                        cell.setCellStyle(combinedStyle);
                    }
                }
                StringBuilder errorMessages = new StringBuilder();
                for (Map<String, Object> error : rowErrors)
                {
                    String field = (String) error.get("field");
                    String reason = (String) error.get("reason");
                    if (errorMessages.length() > 0)
                    {
                        errorMessages.append("；");
                    }
                    errorMessages.append(reason);
                    Integer fieldColIndex = headerMap.get(field);
                    if (fieldColIndex != null)
                    {
                        Cell errorCell = row.getCell(fieldColIndex);
                        if (errorCell != null)
                        {
                            errorCell.setCellStyle(errorCellStyle);
                        }
                    }
                }
                Cell errorDescCell = row.createCell(errorColIndex);
                errorDescCell.setCellValue(errorMessages.toString());
                errorDescCell.setCellStyle(errorRowStyle);
            }
            sheet.autoSizeColumn(errorColIndex);
            String fileName = generateErrorFileName();
            String filePath = generateErrorFilePath(fileName);
            try (FileOutputStream fos = new FileOutputStream(filePath))
            {
                workbook.write(fos);
            }
            return fileName;
        }
        catch (Exception e)
        {
            logger.error("生成错误标记文件失败", e);
            return null;
        }
    }

    private CellStyle createErrorRowStyle(Workbook workbook)
    {
        CellStyle style = workbook.createCellStyle();
        style.setFillForegroundColor(IndexedColors.LIGHT_YELLOW.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        return style;
    }

    private CellStyle createErrorCellStyle(Workbook workbook)
    {
        CellStyle style = workbook.createCellStyle();
        style.setFillForegroundColor(IndexedColors.LIGHT_YELLOW.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        Font redFont = workbook.createFont();
        redFont.setColor(IndexedColors.RED.getIndex());
        style.setFont(redFont);
        return style;
    }

    private String generateErrorFileName()
    {
        return "import_error_" + UUID.randomUUID().toString().replace("-", "") + "_"
            + System.currentTimeMillis() + ".xlsx";
    }

    private String getErrorFileDir()
    {
        String uploadPath = LiangYuConfig.getProfile();
        String errorDir = uploadPath + "/download";
        File dir = new File(errorDir);
        if (!dir.exists())
        {
            dir.mkdirs();
        }
        return errorDir;
    }

    private String generateErrorFilePath(String fileName)
    {
        return getErrorFileDir() + File.separator + fileName;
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

        private Map<String, Integer> headerMap;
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
