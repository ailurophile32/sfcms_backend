package com.liangyu.system.service.impl;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDictRef;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.domain.SfDictType;
import com.liangyu.system.domain.dto.SfBusinessDictSaveRequest;
import com.liangyu.system.domain.dto.SfBusinessDictDataBatchRequest;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.SfDictTypeCurrentViewExportRequest;
import com.liangyu.system.mapper.SfDictDataMapper;
import com.liangyu.system.mapper.SfDictTypeMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfDictTypeService;
import com.liangyu.system.utils.DictionaryItems;
import org.springframework.dao.DuplicateKeyException;

/**
 * 业务字典类型 Service 实现。
 */
@Service
public class SfDictTypeServiceImpl implements ISfDictTypeService
{
    /** 页面为既有内置业务字典类型提供的固定显示名称。 */
    private static final Map<String, String> PAGE_DICT_NAMES = Map.of(
        "work_area", "工区",
        "witness_point", "见证点",
        "plan_process", "作业计划工序",
        "customer_witness_point", "供方见证点",
        "customer_witness_process", "供方见证工序",
        "external_company", "外部公司",
        "external_dept", "外部部门");
    @Autowired
    private CurrentViewExportColumnTitleResolver currentViewExportColumnTitleResolver;

    @Autowired
    private SfDictTypeMapper dictTypeMapper;

    @Autowired
    private SfDictDataMapper dictDataMapper;

    @Autowired
    private ISfDictDataService dictDataService;

    @Override
    public List<SfDictType> selectDictTypeList(SfDictType dictType)
    {
        List<SfDictType> list = dictTypeMapper.selectDictTypeList(dictType);
        fillRefs(list);
        return list;
    }

    /**
     * 按业务数据字典类型主列表当前可见列导出全部匹配或所选记录。
     *
     * @param query 数据库筛选载体
     * @param response HTTP响应
     * @param request 当前视图、范围、筛选和排序参数
     */
    @Override
    public void exportCurrentView(SfDictType query, HttpServletResponse response,
            SfDictTypeCurrentViewExportRequest request)
    {
        validateCurrentViewRequest(request);
        List<CurrentViewExcelExporter.Column<SfDictType>> columns = resolveCurrentViewColumns(
            request.getView().getColumns(), currentViewRegistry());
        columns = currentViewExportColumnTitleResolver.resolve(
            request.getView().getTableName(), columns);
        List<SfDictType> rows = resolveCurrentViewDictTypes(query, request);
        if (rows.isEmpty())
        {
            throw badRequest(CurrentViewExportScope.ALL.equals(request.getScope())
                ? "当前筛选条件下没有可导出的业务数据字典" : "请选择要导出的业务数据字典");
        }
        CurrentViewExcelExporter.export(response, rows, columns, "业务数据字典当前列表",
            "业务数据字典当前列表.xlsx");
    }

    /** 校验业务数据字典类型主列表当前视图的结构、表格标识和排序参数。 */
    private void validateCurrentViewRequest(SfDictTypeCurrentViewExportRequest request)
    {
        if (request == null)
        {
            throw badRequest("导出参数不能为空");
        }
        request.assertNoUnknownFields();
        if (request.getScope() == null)
        {
            throw badRequest("导出范围必须为 ALL 或 SELECTED");
        }
        if (request.getView() == null || StringUtils.isEmpty(trimToNull(request.getView().getTableName())))
        {
            throw badRequest("当前视图表格标识不能为空");
        }
        if (!"system-business-dict".equals(request.getView().getTableName().trim()))
        {
            throw badRequest("当前接口不支持表格标识：" + request.getView().getTableName());
        }
        if (request.getView().getColumns() == null || request.getView().getColumns().isEmpty())
        {
            throw badRequest("当前视图至少保留一个可导出业务列");
        }
        if (StringUtils.isEmpty(trimToNull(request.getOrderByColumn()))
                && StringUtils.isNotEmpty(trimToNull(request.getIsAsc())))
        {
            throw badRequest("排序方向必须与排序字段同时提交");
        }
    }

    /** 按全部或所选范围批量查询业务字典类型，并应用当前显式排序。 */
    private List<SfDictType> resolveCurrentViewDictTypes(SfDictType query,
            SfDictTypeCurrentViewExportRequest request)
    {
        SfDictType effectiveQuery = query == null ? new SfDictType() : query;
        List<Long> selectedIds = List.of();
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            selectedIds = normalizeSelectedDictIds(request.getDictIds());
            effectiveQuery.getParams().put("exportDictIds", selectedIds);
        }
        else
        {
            effectiveQuery.setMenuId(request.getMenuId());
            effectiveQuery.setDictName(trimToNull(request.getDictName()));
            effectiveQuery.setDictType(trimToNull(request.getDictType()));
            effectiveQuery.setStatus(trimToNull(request.getStatus()));
            effectiveQuery.setFilter(trimToNull(request.getFilter()));
            String beginTime = trimToNull(request.getBeginTime());
            String endTime = trimToNull(request.getEndTime());
            if (beginTime != null)
            {
                effectiveQuery.getParams().put("beginTime", beginTime);
            }
            if (endTime != null)
            {
                effectiveQuery.getParams().put("endTime", endTime);
            }
        }

        List<SfDictType> queried = selectDictTypeList(effectiveQuery);
        List<SfDictType> dictTypes = queried == null ? new ArrayList<>() : new ArrayList<>(queried);
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            Map<Long, SfDictType> dictTypesById = new LinkedHashMap<>();
            for (SfDictType dictType : dictTypes)
            {
                if (dictType != null && dictType.getDictId() != null)
                {
                    dictTypesById.putIfAbsent(dictType.getDictId(), dictType);
                }
            }
            dictTypes = new ArrayList<>();
            for (Long dictId : selectedIds)
            {
                SfDictType dictType = dictTypesById.get(dictId);
                if (dictType == null)
                {
                    throw badRequest("业务数据字典ID " + dictId + " 不存在或不可导出");
                }
                dictTypes.add(dictType);
            }
        }
        if (StringUtils.isNotEmpty(trimToNull(request.getOrderByColumn())))
        {
            dictTypes.sort(currentViewComparator(request.getOrderByColumn().trim(), request.getIsAsc()));
        }
        return dictTypes;
    }

    /** 校验所选业务数据字典类型 ID，任一非法或重复值都会终止整次导出。 */
    private List<Long> normalizeSelectedDictIds(List<Long> dictIds)
    {
        if (dictIds == null || dictIds.isEmpty())
        {
            throw badRequest("请选择要导出的业务数据字典");
        }
        LinkedHashSet<Long> normalized = new LinkedHashSet<>();
        for (Long dictId : dictIds)
        {
            if (dictId == null || dictId <= 0)
            {
                throw badRequest("业务数据字典ID必须为正整数");
            }
            if (!normalized.add(dictId))
            {
                throw badRequest("业务数据字典ID存在重复值：" + dictId);
            }
        }
        return new ArrayList<>(normalized);
    }

    /** 注册业务数据字典类型主列表允许导出的六个业务列及其页面显示值。 */
    private Map<String, CurrentViewExcelExporter.Column<SfDictType>> currentViewRegistry()
    {
        Map<String, CurrentViewExcelExporter.Column<SfDictType>> registry = new LinkedHashMap<>();
        registry.put("dictName", registeredColumn("dictName", "字典名称", 180, this::dictNameLabel));
        registry.put("dictType", registeredColumn("dictType", "字典类型", 180, SfDictType::getDictType));
        registry.put("refPages", registeredColumn("refPages", "引用页面", 220, this::refPagesLabel));
        registry.put("dataCountText", registeredColumn("dataCountText", "字典项数", 100,
            this::dataCountLabel));
        registry.put("status", registeredColumn("status", "状态", 110,
            dictType -> statusLabel(dictType.getStatus())));
        registry.put("updateTime", registeredColumn("updateTime", "更新时间", 180,
            dictType -> formatDate(dictType.getUpdateTime())));
        registry.put("createTime", registeredColumn("createTime", "创建时间", 180,
            dictType -> formatDate(dictType.getCreateTime())));
        registry.put("remark", registeredColumn("remark", "备注", 240, SfDictType::getRemark));
        return registry;
    }

    /** 创建一个代码注册的业务数据字典类型主列表当前视图导出列。 */
    private <T> CurrentViewExcelExporter.Column<T> registeredColumn(String key, String title, int width,
            Function<T, Object> extractor)
    {
        return new CurrentViewExcelExporter.Column<>(key, title, width, extractor);
    }

    /** 按前端最终列顺序解析白名单列，并校验重复列和列宽。 */
    private <T> List<CurrentViewExcelExporter.Column<T>> resolveCurrentViewColumns(
            List<ExportViewColumn> requested, Map<String, CurrentViewExcelExporter.Column<T>> registry)
    {
        List<CurrentViewExcelExporter.Column<T>> resolved = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ExportViewColumn requestColumn : requested)
        {
            if (requestColumn == null || StringUtils.isEmpty(trimToNull(requestColumn.getColumnKey())))
            {
                throw badRequest("当前视图存在空列标识");
            }
            String columnKey = requestColumn.getColumnKey().trim();
            if (!seen.add(columnKey))
            {
                throw badRequest("当前视图存在重复列：" + columnKey);
            }
            CurrentViewExcelExporter.Column<T> registered = registry.get(columnKey);
            if (registered == null)
            {
                throw badRequest("当前视图包含未注册或不可导出的列：" + columnKey);
            }
            Integer requestedWidth = requestColumn.getWidth();
            if (requestedWidth != null && (requestedWidth < 80 || requestedWidth > 2000))
            {
                throw badRequest("列宽必须在80到2000像素之间：" + columnKey);
            }
            int width = requestedWidth == null ? registered.width() : requestedWidth;
            resolved.add(new CurrentViewExcelExporter.Column<>(registered.key(), registered.title(), width,
                registered.valueExtractor()));
        }
        return resolved;
    }

    /** 按业务数据字典类型主列表排序白名单构造稳定排序。 */
    private Comparator<SfDictType> currentViewComparator(String orderByColumn, String isAsc)
    {
        Comparator<SfDictType> comparator = switch (orderByColumn)
        {
            case "dictName" -> stringComparator(this::dictNameLabel);
            case "dictType" -> stringComparator(SfDictType::getDictType);
            case "refPages" -> stringComparator(this::refPagesLabel);
            case "dataCountText" -> Comparator.comparingInt(this::totalCount)
                .thenComparingInt(this::enabledCount);
            case "status" -> stringComparator(SfDictType::getStatus);
            case "updateTime" -> Comparator.comparing(SfDictType::getUpdateTime,
                Comparator.nullsLast(Date::compareTo));
            case "createTime" -> Comparator.comparing(SfDictType::getCreateTime,
                Comparator.nullsLast(Date::compareTo));
            case "remark" -> stringComparator(SfDictType::getRemark);
            default -> throw badRequest("当前列表不支持排序字段：" + orderByColumn);
        };
        if ("descending".equalsIgnoreCase(isAsc) || "desc".equalsIgnoreCase(isAsc))
        {
            comparator = comparator.reversed();
        }
        else if (StringUtils.isNotEmpty(trimToNull(isAsc)) && !"ascending".equalsIgnoreCase(isAsc)
                && !"asc".equalsIgnoreCase(isAsc))
        {
            throw badRequest("当前列表不支持排序方向：" + isAsc);
        }
        return comparator.thenComparing(SfDictType::getDictId, Comparator.nullsLast(Long::compareTo));
    }

    /** 创建空值后置的字符串字段比较器。 */
    private Comparator<SfDictType> stringComparator(Function<SfDictType, String> extractor)
    {
        return Comparator.comparing(extractor, Comparator.nullsLast(String::compareTo));
    }

    /** 按页面规则解析内置业务字典的最终显示名称。 */
    private String dictNameLabel(SfDictType dictType)
    {
        String registeredName = PAGE_DICT_NAMES.get(dictType.getDictType());
        return registeredName == null ? dictType.getDictName() : registeredName;
    }

    /** 按页面规则生成去重后的引用页面文本。 */
    private String refPagesLabel(SfDictType dictType)
    {
        LinkedHashSet<String> names = new LinkedHashSet<>();
        if (dictType.getRefs() != null)
        {
            for (SfDictRef ref : dictType.getRefs())
            {
                if (ref != null)
                {
                    String name = trimToNull(ref.getMenuName());
                    if (name != null)
                    {
                        names.add(name);
                    }
                }
            }
        }
        if (!names.isEmpty())
        {
            return String.join("、", names);
        }
        String fallback = trimToNull(dictType.getRefPages());
        return fallback == null ? "" : fallback;
    }

    /** 按页面规则生成“启用字典项数 / 字典项总数”文本。 */
    private String dataCountLabel(SfDictType dictType)
    {
        return enabledCount(dictType) + " / " + totalCount(dictType);
    }

    /** 读取字典项总数，空值按页面规则显示为零。 */
    private int totalCount(SfDictType dictType)
    {
        return dictType.getDataCount() == null ? 0 : dictType.getDataCount();
    }

    /** 读取启用字典项数，旧数据缺失时沿用页面对总数的回退。 */
    private int enabledCount(SfDictType dictType)
    {
        return dictType.getEnabledDataCount() == null ? totalCount(dictType) : dictType.getEnabledDataCount();
    }

    /** 将状态编码转换为页面文本。 */
    private String statusLabel(String value)
    {
        String normalized = trimToNull(value);
        return normalized == null || "0".equals(normalized) ? "启用" : "停用";
    }

    /** 将更新时间转换为页面格式，无时间时显示占位符。 */
    private String formatDate(Date value)
    {
        return value == null ? "-" : DateUtils.parseDateToStr("yyyy-MM-dd HH:mm:ss", value);
    }

    /** 清理查询文本两端空白，空文本不下传数据库。 */
    private String trimToNull(String value)
    {
        if (value == null)
        {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** 创建统一的 HTTP 400 业务异常。 */
    private ServiceException badRequest(String message)
    {
        return new ServiceException(message, HttpStatus.BAD_REQUEST);
    }

    @Override
    public SfDictType selectDictTypeById(Long dictId)
    {
        SfDictType dictType = dictTypeMapper.selectDictTypeById(dictId);
        fillRefs(dictType);
        return dictType;
    }

    @Override
    @Transactional
    public int insertDictType(SfDictType dictType)
    {
        List<SfDictRef> refs = normalizeRefs(dictType);
        validateRefs(dictType, refs);
        int rows = dictTypeMapper.insertDictType(dictType);
        saveRefs(dictType, refs);
        return rows;
    }

    @Override
    @Transactional
    public int updateDictType(SfDictType dictType)
    {
        SfDictType existing = dictTypeMapper.selectDictTypeByIdForUpdate(dictType.getDictId());
        if (existing == null)
        {
            throw new ServiceException("字典不存在");
        }
        fillRefs(existing);
        assertDictTypeEditable(existing, dictType);
        List<SfDictRef> refs = normalizeRefs(dictType);
        validateRefs(dictType, refs);
        int rows = dictTypeMapper.updateDictType(dictType);
        dictTypeMapper.deleteRefsByDictId(dictType.getDictId());
        saveRefs(dictType, refs);
        return rows;
    }

    /**
     * 在一个事务中新增字典类型、引用页面和字典项。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfDictType insertDictWithItems(SfBusinessDictSaveRequest request, String createBy)
    {
        validateSaveRequest(request, true);
        SfDictType dictType = request.getDict();
        DictionaryItems.validateBusiness(dictType, request.getItems());
        dictType.setCreateBy(createBy);
        insertDictType(dictType);
        syncDictItems(dictType.getDictId(), Collections.emptyList(), request.getItems(), createBy, dictType);
        return dictType;
    }

    /**
     * 在一个事务中修改字典类型、引用页面和最终字典项集合。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfDictType updateDictWithItems(SfBusinessDictSaveRequest request, String updateBy)
    {
        validateSaveRequest(request, false);
        SfDictType dictType = request.getDict();
        if (dictTypeMapper.selectDictTypeByIdForUpdate(dictType.getDictId()) == null)
        {
            throw new ServiceException("字典不存在");
        }
        List<SfDictData> existingItems = selectDictItems(dictType.getDictId());
        normalizeAndValidateItems(dictType.getDictId(), existingItems, request.getItems(), false, dictType);
        dictType.setUpdateBy(updateBy);
        updateDictType(dictType);
        syncDictItems(dictType.getDictId(), existingItems, request.getItems(), updateBy, dictType);
        return dictType;
    }

    /**
     * 分页客户端只传变更项；在事务内合并数据库当前集合后复用原有差异写入和引用校验。
     * 未加载页不能按全量覆盖接口的“缺失即删除”处理。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveDictDataBatch(SfBusinessDictDataBatchRequest request, String operator)
    {
        if (request == null || request.getDictId() == null || request.getItems() == null
                || request.getDeletedCodes() == null)
        {
            throw new ServiceException("字典编号、修改项和删除项不能为空");
        }
        if (request.getItems().size() + request.getDeletedCodes().size() > 100)
        {
            throw new ServiceException("每次最多保存100个字典项变更");
        }
        SfDictType locked = dictTypeMapper.selectDictTypeByIdForUpdate(request.getDictId());
        if (locked == null)
        {
            throw new ServiceException("字典不存在");
        }
        List<SfDictData> existing = selectDictItems(request.getDictId());
        Map<Long, SfDictData> retained = new LinkedHashMap<>();
        existing.forEach(item -> retained.put(item.getDictCode(), item));
        Set<Long> changedCodes = new HashSet<>();
        for (Long code : request.getDeletedCodes())
        {
            if (code == null || !changedCodes.add(code) || retained.remove(code) == null)
            {
                throw new ServiceException("删除项重复或不属于当前字典，请刷新后重试");
            }
        }
        List<SfDictData> inserts = new ArrayList<>();
        for (SfDictData item : request.getItems())
        {
            if (item == null || StringUtils.isBlank(item.getDictLabel()) || StringUtils.isBlank(item.getDictValue()))
            {
                throw new ServiceException("显示名称和存储值不能为空");
            }
            if (item.getDictLabel().length() > 100 || item.getDictValue().length() > 100
                    || (item.getRemark() != null && item.getRemark().length() > 500))
            {
                throw new ServiceException("显示名称和存储值不能超过100个字符，备注不能超过500个字符");
            }
            if (item.getDictSort() == null || item.getDictSort() < 0
                    || (!"0".equals(item.getStatus()) && !"1".equals(item.getStatus()))
                    || (item.getIsDefault() == null || (item.getIsDefault() != 0 && item.getIsDefault() != 1)))
            {
                throw new ServiceException("字典项排序、状态或默认值不正确");
            }
            Long code = item.getDictCode();
            if (code == null)
            {
                inserts.add(item);
            }
            else
            {
                if (!changedCodes.add(code) || !retained.containsKey(code))
                {
                    throw new ServiceException("字典项重复或不属于当前字典，请刷新后重试");
                }
                retained.put(code, item);
            }
        }
        List<SfDictData> finalItems = new ArrayList<>(retained.values());
        finalItems.addAll(inserts);
        if (request.getDict() != null)
        {
            if (!request.getDictId().equals(request.getDict().getDictId()))
            {
                throw new ServiceException("字典基本信息与字典项归属不一致");
            }
            // 先校验本批数据，再在原事务中保存基本信息，避免分开请求造成部分成功。
            normalizeAndValidateItems(request.getDictId(), existing, finalItems, false, request.getDict());
            request.getDict().setUpdateBy(operator);
            if (!sameDictMetadata(locked, request.getDict())) updateDictType(request.getDict());
        }
        syncDictItems(request.getDictId(), existing, finalItems, operator,
            request.getDict() == null ? locked : request.getDict());
    }

    /** 导入只追加新项；沿用最终集合校验和同步逻辑，避免触及已有项。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int importDictItems(Long dictId, List<SfDictData> items, String operator)
    {
        SfDictType locked = dictId == null ? null : dictTypeMapper.selectDictTypeByIdForUpdate(dictId);
        if (locked == null)
        {
            throw new ServiceException("字典不存在");
        }
        if (items == null || items.isEmpty() || items.size() > 500)
        {
            throw new ServiceException("每次须导入1至500个字典项");
        }
        List<SfDictData> existing = selectDictItems(dictId);
        List<SfDictData> finalItems = new ArrayList<>(existing);
        BigInteger maxValue = existing.stream()
            .map(SfDictData::getDictValue)
            .filter(Objects::nonNull)
            .map(String::trim)
            .filter(value -> value.matches("[0-9]+"))
            .map(BigInteger::new)
            .max(BigInteger::compareTo)
            .orElse(BigInteger.ZERO)
            .max(SfDictDataServiceImpl.reservedMaxValue(dictDataMapper, dictId));
        int index = 0;
        for (SfDictData item : items)
        {
            if (item == null || item.getDictCode() != null)
            {
                throw new ServiceException("导入文件不能包含字典项主键");
            }
            item.setDictId(dictId);
            maxValue = maxValue.add(BigInteger.ONE);
            if (maxValue.toString().length() > 100)
            {
                throw new ServiceException("存储值超出100位，无法自动生成");
            }
            item.setDictValue(maxValue.toString());
            item.setDictSort((long) existing.size() + ++index);
            item.setIsDefault(0);
            finalItems.add(item);
        }
        syncDictItems(dictId, existing, finalItems, operator, locked);
        return items.size();
    }

    private void validateSaveRequest(SfBusinessDictSaveRequest request, boolean insert)
    {
        if (request == null || request.getDict() == null)
        {
            throw new ServiceException("字典信息不能为空");
        }
        if (request.getItems() == null)
        {
            throw new ServiceException("字典项不能为空");
        }
        SfDictType dictType = request.getDict();
        if (insert && dictType.getDictId() != null)
        {
            throw new ServiceException("新增字典不能包含字典编号");
        }
        if (!insert && dictType.getDictId() == null)
        {
            throw new ServiceException("字典编号不能为空");
        }
        if (insert)
        {
            DictionaryItems.validateBusiness(dictType, request.getItems());
            normalizeAndValidateItems(dictType.getDictId(), Collections.emptyList(), request.getItems(), true, dictType);
        }
    }

    private List<SfDictData> selectDictItems(Long dictId)
    {
        SfDictData query = new SfDictData();
        query.setDictId(dictId);
        return dictDataService.selectDictDataList(query);
    }

    /**
     * 根据客户端最终集合计算增删改；未变化项不触发数据库写入。
     */
    private void syncDictItems(Long dictId, List<SfDictData> existingItems,
            List<SfDictData> finalItems, String operator, SfDictType type)
    {
        Map<Long, SfDictData> existingByCode = normalizeAndValidateItems(
            dictId, existingItems, finalItems, false, type);
        Set<Long> retainedCodes = new HashSet<>();
        List<SfDictData> inserts = new ArrayList<>();
        List<SfDictData> updates = new ArrayList<>();

        for (SfDictData item : finalItems)
        {
            item.setDictId(dictId);
            SfDictData existing = item.getDictCode() == null ? null : existingByCode.get(item.getDictCode());
            if (existing == null)
            {
                item.setCreateBy(operator);
                inserts.add(item);
            }
            else
            {
                retainedCodes.add(item.getDictCode());
                if (!sameDictItem(existing, item))
                {
                    item.setUpdateBy(operator);
                    updates.add(item);
                }
            }
        }

        List<Long> deleteCodes = new ArrayList<>();
        for (Long dictCode : existingByCode.keySet())
        {
            if (!retainedCodes.contains(dictCode))
            {
                deleteCodes.add(dictCode);
            }
        }
        List<String> newValues = new ArrayList<>();
        inserts.forEach(item -> newValues.add(item.getDictValue()));
        updates.stream().filter(item -> !Objects.equals(existingByCode.get(item.getDictCode()).getDictValue(), item.getDictValue()))
            .forEach(item -> newValues.add(item.getDictValue()));
        if (!newValues.isEmpty())
        {
            List<SfDictData> reserved = dictDataMapper.selectReservedDictValues(dictId, newValues);
            if (!reserved.isEmpty())
            {
                SfDictData item = reserved.get(0);
                throw new ServiceException("存储值（value）“" + item.getDictValue() + "”已被历史字典项［"
                    + item.getDictCode() + "］占用，本次修改均未保存。");
            }
        }
        List<Long> protectedCodes = new ArrayList<>(deleteCodes);
        for (SfDictData item : updates)
        {
            if (!Objects.equals(existingByCode.get(item.getDictCode()).getDictValue(), item.getDictValue()))
                protectedCodes.add(item.getDictCode());
        }
        if (!protectedCodes.isEmpty())
        {
            List<Long> used = dictDataMapper.selectUsedDictCodes(protectedCodes);
            if (!used.isEmpty())
            {
                SfDictData item = existingByCode.get(used.get(0));
                throw new ServiceException(item.getDictLabel() + "已被使用，无法删除或修改存储值");
            }
        }
        // 批量集合已校验且持有父行锁，直接批量写入，不能再调用逐项查重/审计入口。
        try
        {
            if (!deleteCodes.isEmpty()) dictDataMapper.deleteDictDataByIds(deleteCodes.toArray(new Long[0]));
            if (!updates.isEmpty()) dictDataMapper.updateDictDataBatch(updates);
            if (!inserts.isEmpty()) dictDataMapper.insertDictDataBatch(inserts);
        }
        catch (DuplicateKeyException exception)
        {
            throw new ServiceException("存储值与现有或历史字典项冲突，本次修改均未保存");
        }
        if (!deleteCodes.isEmpty() || !updates.isEmpty() || !inserts.isEmpty())
        {
            if (dictTypeMapper.updateDictTypeAudit(dictId, operator) != 1)
                throw new ServiceException("更新所属字典信息失败，本次修改均未保存");
        }
    }

    /**
     * 统一覆盖 dictId，并在任何类型或字典项写入前验证最终集合和 dictCode 归属。
     */
    private Map<Long, SfDictData> normalizeAndValidateItems(Long dictId,
            List<SfDictData> existingItems, List<SfDictData> finalItems, boolean insert, SfDictType type)
    {
        Map<Long, SfDictData> existingByCode = new LinkedHashMap<>();
        if (existingItems != null)
        {
            for (SfDictData existing : existingItems)
            {
                if (existing != null && existing.getDictCode() != null)
                {
                    existingByCode.put(existing.getDictCode(), existing);
                }
            }
        }

        // 调用方已持有父行锁，复用当前请求内的元数据，不另发一次读取。
        DictionaryItems.validateBusiness(type, finalItems);
        Set<Long> submittedCodes = new HashSet<>();
        for (int index = 0; index < finalItems.size(); index++)
        {
            SfDictData item = finalItems.get(index);
            if (item == null)
            {
                throw new ServiceException("字典项不能为空");
            }
            if (insert && item.getDictCode() != null)
            {
                throw new ServiceException("新增字典项不能包含字典数据主键");
            }
            if (!insert && item.getDictCode() != null
                    && !existingByCode.containsKey(item.getDictCode()))
            {
                throw new ServiceException("字典项不属于当前字典");
            }
            if (item.getDictCode() != null && !submittedCodes.add(item.getDictCode()))
            {
                throw new ServiceException("字典项重复，请刷新后重试");
            }
            if (StringUtils.isBlank(item.getDictLabel()))
            {
                throw new ServiceException("显示名称不能为空");
            }
            if (StringUtils.isBlank(item.getDictValue()))
            {
                throw new ServiceException("存储值不能为空");
            }
            item.setDictId(dictId);
            if (item.getDictSort() == null)
            {
                item.setDictSort((long) index + 1L);
            }
            if (item.getIsDefault() == null)
            {
                item.setIsDefault(0);
            }
            if (StringUtils.isEmpty(item.getStatus()))
            {
                item.setStatus(UserConstants.DICT_NORMAL);
            }
        }
        return existingByCode;
    }

    /** 页面每次都提交基本信息；未变化时不重建引用关系，审计由本批字典项写入统一更新。 */
    private boolean sameDictMetadata(SfDictType old, SfDictType requested)
    {
        List<SfDictRef> refs = normalizeRefs(requested);
        if (!Objects.equals(old.getDictName(), requested.getDictName())
                || !Objects.equals(old.getDictType(), requested.getDictType())
                || !Objects.equals(old.getStatus(), requested.getStatus())
                || !Objects.equals(old.getMenuId(), requested.getMenuId())
                || !StringUtils.defaultString(old.getRemark()).equals(StringUtils.defaultString(requested.getRemark())))
            return false;
        Set<Long> menus = new HashSet<>();
        for (SfDictRef ref : refs)
        {
            if (ref.getMenuId() == null) return false;
            menus.add(ref.getMenuId());
        }
        Set<Long> existingMenus = new HashSet<>();
        for (SfDictRef ref : dictTypeMapper.selectRefsByDictId(old.getDictId()))
            existingMenus.add(ref.getMenuId());
        return !menus.isEmpty() && menus.equals(existingMenus);
    }

    private boolean sameDictItem(SfDictData existing, SfDictData submitted)
    {
        return Objects.equals(existing.getDictSort(), submitted.getDictSort())
            && Objects.equals(existing.getDictLabel(), submitted.getDictLabel())
            && Objects.equals(existing.getDictValue(), submitted.getDictValue())
            && Objects.equals(existing.getCssClass(), submitted.getCssClass())
            && Objects.equals(existing.getListClass(), submitted.getListClass())
            && Objects.equals(existing.getIsDefault(), submitted.getIsDefault())
            && Objects.equals(existing.getStatus(), submitted.getStatus())
            && Objects.equals(existing.getRemark(), submitted.getRemark());
    }

    @Override
    @Transactional
    public int updateDictTypeStatus(Long[] dictIds, String status, String updateBy)
    {
        if (dictIds == null || dictIds.length == 0)
        {
            throw new ServiceException("请选择字典");
        }
        if (!UserConstants.DICT_NORMAL.equals(status) && !"1".equals(status))
        {
            throw new ServiceException("字典状态不正确");
        }
        if (UserConstants.DICT_NORMAL.equals(status))
        {
            for (Long dictId : dictIds)
            {
                SfDictType dictType = dictTypeMapper.selectDictTypeById(dictId);
                if (dictType != null && !checkDictTypeUnique(dictType))
                {
                    throw new ServiceException("字典类型编码已存在，请复用已有字典并维护引用页面");
                }
            }
        }
        return dictTypeMapper.updateDictTypeStatus(dictIds, status, updateBy);
    }

    @Override
    @Transactional
    public void deleteDictTypeByIds(Long[] dictIds)
    {
        if (dictIds == null || dictIds.length == 0)
        {
            throw new ServiceException("请选择字典");
        }
        for (Long dictId : dictIds)
        {
            SfDictType dictType = selectDictTypeById(dictId);
            if (dictType == null)
            {
                continue;
            }
            if (UserConstants.DICT_NORMAL.equals(dictType.getStatus()))
            {
                throw new ServiceException("请先停用字典后再删除");
            }
            assertDictTypeUnused(dictType, "删除");
            dictDataMapper.deleteDictDataByDictId(dictId);
            dictTypeMapper.deleteRefsByDictId(dictId);
            dictTypeMapper.deleteDictTypeById(dictId);
        }
    }

    @Override
    public boolean checkDictTypeUnique(SfDictType dictType)
    {
        SfDictType info = dictTypeMapper.checkDictTypeUnique(dictType);
        if (StringUtils.isNotNull(info))
        {
            return UserConstants.NOT_UNIQUE;
        }
        List<SfDictRef> refs = normalizeRefs(dictType);
        if (!refs.isEmpty() && dictTypeMapper.countRefConflict(dictType) > 0)
        {
            return UserConstants.NOT_UNIQUE;
        }
        return UserConstants.UNIQUE;
    }

    private void assertDictTypeEditable(SfDictType oldDictType, SfDictType newDictType)
    {
        List<Long> existingMenus = normalizeRefs(oldDictType).stream().map(SfDictRef::getMenuId).toList();
        List<Long> requestedMenus = normalizeRefs(newDictType).stream().map(SfDictRef::getMenuId).toList();
        boolean protectedFieldsChanged = !Objects.equals(oldDictType.getDictName(), newDictType.getDictName())
                || !Objects.equals(oldDictType.getDictType(), newDictType.getDictType())
                || !existingMenus.equals(requestedMenus);
        if (protectedFieldsChanged && !SecurityUtils.isAdmin())
        {
            throw new ServiceException("仅管理员可修改字典名称、字典类型和引用页面");
        }
        if (StringUtils.isNotEmpty(newDictType.getDictType())
                && !StringUtils.equals(oldDictType.getDictType(), newDictType.getDictType()))
        {
            assertDictTypeUnused(oldDictType, "修改字典类型");
        }
    }

    private void assertDictTypeUnused(SfDictType dictType, String action)
    {
        if (dictType == null || dictType.getDictId() == null)
        {
            return;
        }
        if (dictTypeMapper.countDictTypeUsage(dictType.getDictId()) > 0)
        {
            throw new ServiceException(String.format("%1$s已被使用，无法%2$s", dictType.getDictName(), action));
        }
    }

    private void fillRefs(SfDictType dictType)
    {
        if (dictType == null || dictType.getDictId() == null)
        {
            return;
        }
        List<SfDictRef> refs = dictTypeMapper.selectRefsByDictId(dictType.getDictId());
        applyRefs(dictType, refs);
    }

    private void fillRefs(List<SfDictType> dictTypes)
    {
        if (dictTypes == null || dictTypes.isEmpty())
        {
            return;
        }
        List<Long> dictIds = new ArrayList<>();
        for (SfDictType dictType : dictTypes)
        {
            if (dictType != null && dictType.getDictId() != null)
            {
                dictIds.add(dictType.getDictId());
            }
        }
        if (dictIds.isEmpty())
        {
            return;
        }
        Map<Long, List<SfDictRef>> refsByDictId = new HashMap<>();
        for (SfDictRef ref : dictTypeMapper.selectRefsByDictIds(dictIds))
        {
            refsByDictId.computeIfAbsent(ref.getDictId(), key -> new ArrayList<>()).add(ref);
        }
        for (SfDictType dictType : dictTypes)
        {
            if (dictType != null)
            {
                applyRefs(dictType, refsByDictId.getOrDefault(dictType.getDictId(), Collections.emptyList()));
            }
        }
    }

    private void applyRefs(SfDictType dictType, List<SfDictRef> refs)
    {
        dictType.setRefs(refs);
        if (StringUtils.isEmpty(dictType.getRefPages()) && refs != null && !refs.isEmpty())
        {
            List<String> labels = new ArrayList<>();
            for (SfDictRef ref : refs)
            {
                labels.add(ref.getMenuName());
            }
            dictType.setRefPages(String.join("、", labels));
        }
    }

    private List<SfDictRef> normalizeRefs(SfDictType dictType)
    {
        List<SfDictRef> refs = new ArrayList<>();
        if (dictType.getRefs() != null)
        {
            Set<String> seen = new HashSet<>();
            for (SfDictRef sourceRef : dictType.getRefs())
            {
                if (sourceRef == null)
                {
                    continue;
                }
                SfDictRef ref = new SfDictRef();
                ref.setMenuId(sourceRef.getMenuId());
                String menuKey = String.valueOf(ref.getMenuId());
                if (!seen.add(menuKey))
                {
                    continue;
                }
                ref.setCreateBy(StringUtils.isNotEmpty(dictType.getCreateBy()) ? dictType.getCreateBy() : dictType.getUpdateBy());
                refs.add(ref);
            }
        }
        if (refs.isEmpty() && dictType.getMenuId() != null)
        {
            SfDictRef ref = new SfDictRef();
            ref.setMenuId(dictType.getMenuId());
            ref.setCreateBy(StringUtils.isNotEmpty(dictType.getCreateBy()) ? dictType.getCreateBy() : dictType.getUpdateBy());
            refs.add(ref);
        }
        if (!refs.isEmpty())
        {
            dictType.setRefs(refs);
            dictType.setMenuId(refs.get(0).getMenuId());
        }
        return refs;
    }

    private void validateRefs(SfDictType dictType, List<SfDictRef> refs)
    {
        if (refs.isEmpty())
        {
            throw new ServiceException("请选择引用页面");
        }
        for (SfDictRef ref : refs)
        {
            if (ref.getMenuId() == null)
            {
                throw new ServiceException("引用页面不能为空");
            }
        }
        if (dictTypeMapper.countInvalidMenuRefs(refs) > 0)
        {
            throw new ServiceException("引用页面只能选择菜单，不能选择目录或按钮");
        }
        if (!checkDictTypeUnique(dictType))
        {
            throw new ServiceException("字典类型编码已存在，请复用已有字典并维护引用页面");
        }
    }

    private void saveRefs(SfDictType dictType, List<SfDictRef> refs)
    {
        for (SfDictRef ref : refs)
        {
            ref.setDictId(dictType.getDictId());
        }
        dictTypeMapper.insertRefs(refs);
    }
}
