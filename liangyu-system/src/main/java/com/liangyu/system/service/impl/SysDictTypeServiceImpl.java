package com.liangyu.system.service.impl;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.core.domain.entity.SysDictData;
import com.liangyu.common.core.domain.entity.SysDictType;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.DictUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.SysDictTypeCurrentViewExportRequest;
import com.liangyu.system.mapper.SysDictDataMapper;
import com.liangyu.system.mapper.SysDictTypeMapper;
import com.liangyu.system.service.ISysDictTypeService;

/**
 * 字典 业务层处理
 * 
 * @author liangyu
 */
@Service
public class SysDictTypeServiceImpl implements ISysDictTypeService
{
    private static final Set<String> REMOVED_DICT_TYPES = Set.of("sys_job_status", "sys_job_group", "sys_notice_type",
            "sys_notice_status");

    @Autowired
    private CurrentViewExportColumnTitleResolver currentViewExportColumnTitleResolver;

    @Autowired
    private SysDictTypeMapper dictTypeMapper;

    @Autowired
    private SysDictDataMapper dictDataMapper;

    /**
     * 项目启动时，初始化字典到缓存
     */
    @PostConstruct
    public void init()
    {
        loadingDictCache();
    }

    /**
     * 根据条件分页查询字典类型
     * 
     * @param dictType 字典类型信息
     * @return 字典类型集合信息
     */
    @Override
    public List<SysDictType> selectDictTypeList(SysDictType dictType)
    {
        return dictTypeMapper.selectDictTypeList(dictType);
    }

    /**
     * 按数据字典类型主列表当前可见列导出全部匹配或所选记录。
     *
     * @param query 数据库筛选载体
     * @param response HTTP响应
     * @param request 当前视图、范围、筛选和排序参数
     */
    @Override
    public void exportCurrentView(SysDictType query, HttpServletResponse response,
            SysDictTypeCurrentViewExportRequest request)
    {
        validateCurrentViewRequest(request);
        List<CurrentViewExcelExporter.Column<SysDictType>> columns = resolveCurrentViewColumns(
            request.getView().getColumns(), currentViewRegistry());
        columns = currentViewExportColumnTitleResolver.resolve(
            request.getView().getTableName(), columns);
        List<SysDictType> rows = resolveCurrentViewDictTypes(query, request);
        if (rows.isEmpty())
        {
            throw badRequest(CurrentViewExportScope.ALL.equals(request.getScope())
                ? "当前筛选条件下没有可导出的字典类型" : "请选择要导出的字典类型");
        }
        CurrentViewExcelExporter.export(response, rows, columns, "数据字典类型当前列表",
            "数据字典类型当前列表.xlsx");
    }

    /** 校验数据字典类型主列表当前视图的结构、表格标识和排序参数。 */
    private void validateCurrentViewRequest(SysDictTypeCurrentViewExportRequest request)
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
        if (!"system-dict".equals(request.getView().getTableName().trim()))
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

    /** 按全部或所选范围批量查询字典类型，并应用当前显式排序。 */
    private List<SysDictType> resolveCurrentViewDictTypes(SysDictType query,
            SysDictTypeCurrentViewExportRequest request)
    {
        SysDictType effectiveQuery = query == null ? new SysDictType() : query;
        List<Long> selectedIds = List.of();
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            selectedIds = normalizeSelectedDictIds(request.getDictIds());
            effectiveQuery.getParams().put("exportDictIds", selectedIds);
        }
        else
        {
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

        List<SysDictType> queried = filterRemovedDictTypes(dictTypeMapper.selectDictTypeList(effectiveQuery));
        List<SysDictType> dictTypes = queried == null ? new ArrayList<>() : new ArrayList<>(queried);
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            Map<Long, SysDictType> dictTypesById = dictTypes.stream().collect(Collectors.toMap(
                SysDictType::getDictId, Function.identity(), (left, right) -> left, LinkedHashMap::new));
            dictTypes = new ArrayList<>();
            for (Long dictId : selectedIds)
            {
                SysDictType dictType = dictTypesById.get(dictId);
                if (dictType == null)
                {
                    throw badRequest("字典类型ID " + dictId + " 不存在或不可导出");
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

    /** 校验所选字典类型 ID，任一非法或重复值都会终止整次导出。 */
    private List<Long> normalizeSelectedDictIds(List<Long> dictIds)
    {
        if (dictIds == null || dictIds.isEmpty())
        {
            throw badRequest("请选择要导出的字典类型");
        }
        LinkedHashSet<Long> normalized = new LinkedHashSet<>();
        for (Long dictId : dictIds)
        {
            if (dictId == null || dictId <= 0)
            {
                throw badRequest("字典类型ID必须为正整数");
            }
            if (!normalized.add(dictId))
            {
                throw badRequest("字典类型ID存在重复值：" + dictId);
            }
        }
        return new ArrayList<>(normalized);
    }

    /** 注册数据字典类型主列表允许导出的六个业务列及其页面显示值。 */
    private Map<String, CurrentViewExcelExporter.Column<SysDictType>> currentViewRegistry()
    {
        Map<String, CurrentViewExcelExporter.Column<SysDictType>> registry = new LinkedHashMap<>();
        registry.put("dictId", registeredColumn("dictId", "字典编号", 110, SysDictType::getDictId));
        registry.put("dictName", registeredColumn("dictName", "字典名称", 180, SysDictType::getDictName));
        registry.put("dictType", registeredColumn("dictType", "字典类型", 220, SysDictType::getDictType));
        registry.put("status", registeredColumn("status", "状态", 120, dict -> statusLabel(dict.getStatus())));
        registry.put("remark", registeredColumn("remark", "备注", 240, SysDictType::getRemark));
        registry.put("createTime", registeredColumn("createTime", "创建时间", 180,
            dict -> formatDate(dict.getCreateTime())));
        registry.put("updateTime", registeredColumn("updateTime", "更新时间", 180,
            dict -> formatDate(dict.getUpdateTime())));
        return registry;
    }

    /** 创建一个代码注册的数据字典类型主列表当前视图导出列。 */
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

    /** 按数据字典类型主列表排序白名单构造稳定排序。 */
    private Comparator<SysDictType> currentViewComparator(String orderByColumn, String isAsc)
    {
        Comparator<SysDictType> comparator = switch (orderByColumn)
        {
            case "dictId" -> Comparator.comparing(SysDictType::getDictId,
                Comparator.nullsLast(Long::compareTo));
            case "dictName" -> stringComparator(SysDictType::getDictName);
            case "dictType" -> stringComparator(SysDictType::getDictType);
            case "status" -> stringComparator(SysDictType::getStatus);
            case "remark" -> stringComparator(SysDictType::getRemark);
            case "createTime" -> Comparator.comparing(SysDictType::getCreateTime,
                Comparator.nullsLast(Date::compareTo));
            case "updateTime" -> Comparator.comparing(SysDictType::getUpdateTime,
                Comparator.nullsLast(Date::compareTo));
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
        return comparator.thenComparing(SysDictType::getDictId, Comparator.nullsLast(Long::compareTo));
    }

    /** 创建空值后置的字符串字段比较器。 */
    private Comparator<SysDictType> stringComparator(Function<SysDictType, String> extractor)
    {
        return Comparator.comparing(extractor, Comparator.nullsLast(String::compareTo));
    }

    /** 将状态编码转换为页面文本，空值沿用页面默认启用显示。 */
    private String statusLabel(String value)
    {
        return "0".equals(value == null ? "0" : value) ? "启用" : "停用";
    }

    /** 将创建时间转换为页面格式，无时间时显示占位符。 */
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

    /**
     * 根据所有字典类型
     * 
     * @return 字典类型集合信息
     */
    @Override
    public List<SysDictType> selectDictTypeAll()
    {
        return filterRemovedDictTypes(dictTypeMapper.selectDictTypeAll());
    }

    /**
     * 根据字典类型查询字典数据
     * 
     * @param dictType 字典类型
     * @return 字典数据集合信息
     */
    @Override
    public List<SysDictData> selectDictDataByType(String dictType)
    {
        if (REMOVED_DICT_TYPES.contains(dictType))
        {
            return null;
        }
        List<SysDictData> dictDatas = DictUtils.getDictCache(dictType);
        if (StringUtils.isNotEmpty(dictDatas))
        {
            return dictDatas;
        }
        dictDatas = dictDataMapper.selectDictDataByType(dictType);
        if (StringUtils.isNotEmpty(dictDatas))
        {
            DictUtils.setDictCache(dictType, dictDatas);
            return dictDatas;
        }
        return null;
    }

    /**
     * 根据字典类型ID查询信息
     * 
     * @param dictId 字典类型ID
     * @return 字典类型
     */
    @Override
    public SysDictType selectDictTypeById(Long dictId)
    {
        return dictTypeMapper.selectDictTypeById(dictId);
    }

    /**
     * 根据字典类型查询信息
     * 
     * @param dictType 字典类型
     * @return 字典类型
     */
    @Override
    public SysDictType selectDictTypeByType(String dictType)
    {
        return dictTypeMapper.selectDictTypeByType(dictType);
    }

    /**
     * 批量删除字典类型信息
     * 
     * @param dictIds 需要删除的字典ID
     */
    @Override
    public void deleteDictTypeByIds(Long[] dictIds)
    {
        for (Long dictId : dictIds)
        {
            SysDictType dictType = selectDictTypeById(dictId);
            if (dictDataMapper.countDictDataByType(dictType.getDictType()) > 0)
            {
                throw new ServiceException(String.format("%1$s已分配,不能删除", dictType.getDictName()));
            }
            dictTypeMapper.deleteDictTypeById(dictId);
            DictUtils.removeDictCache(dictType.getDictType());
        }
    }

    /**
     * 加载字典缓存数据
     */
    @Override
    public void loadingDictCache()
    {
        SysDictData dictData = new SysDictData();
        dictData.setStatus("0");
        Map<String, List<SysDictData>> dictDataMap = dictDataMapper.selectDictDataList(dictData).stream()
                .filter(data -> !REMOVED_DICT_TYPES.contains(data.getDictType())).collect(Collectors.groupingBy(SysDictData::getDictType));
        for (Map.Entry<String, List<SysDictData>> entry : dictDataMap.entrySet())
        {
            DictUtils.setDictCache(entry.getKey(), entry.getValue().stream().sorted(Comparator.comparing(SysDictData::getDictSort)).collect(Collectors.toList()));
        }
    }

    /**
     * 清空字典缓存数据
     */
    @Override
    public void clearDictCache()
    {
        DictUtils.clearDictCache();
    }

    /**
     * 重置字典缓存数据
     */
    @Override
    public void resetDictCache()
    {
        clearDictCache();
        loadingDictCache();
    }

    /**
     * 新增保存字典类型信息
     * 
     * @param dict 字典类型信息
     * @return 结果
     */
    @Override
    public int insertDictType(SysDictType dict)
    {
        int row = dictTypeMapper.insertDictType(dict);
        if (row > 0)
        {
            DictUtils.setDictCache(dict.getDictType(), null);
        }
        return row;
    }

    /**
     * 修改保存字典类型信息
     * 
     * @param dict 字典类型信息
     * @return 结果
     */
    @Override
    @Transactional
    public int updateDictType(SysDictType dict)
    {
        SysDictType oldDict = dictTypeMapper.selectDictTypeById(dict.getDictId());
        dictDataMapper.updateDictDataType(oldDict.getDictType(), dict.getDictType());
        int row = dictTypeMapper.updateDictType(dict);
        if (row > 0)
        {
            List<SysDictData> dictDatas = dictDataMapper.selectDictDataByType(dict.getDictType());
            DictUtils.setDictCache(dict.getDictType(), dictDatas);
        }
        return row;
    }

    /**
     * 校验字典类型称是否唯一
     * 
     * @param dict 字典类型
     * @return 结果
     */
    @Override
    public boolean checkDictTypeUnique(SysDictType dict)
    {
        Long dictId = StringUtils.isNull(dict.getDictId()) ? -1L : dict.getDictId();
        SysDictType dictType = dictTypeMapper.checkDictTypeUnique(dict.getDictType());
        if (StringUtils.isNotNull(dictType) && dictType.getDictId().longValue() != dictId.longValue())
        {
            return UserConstants.NOT_UNIQUE;
        }
        return UserConstants.UNIQUE;
    }

    private List<SysDictType> filterRemovedDictTypes(List<SysDictType> dictTypes)
    {
        if (StringUtils.isEmpty(dictTypes))
        {
            return dictTypes;
        }
        return dictTypes.stream().filter(dictType -> !REMOVED_DICT_TYPES.contains(dictType.getDictType())).collect(Collectors.toList());
    }
}
