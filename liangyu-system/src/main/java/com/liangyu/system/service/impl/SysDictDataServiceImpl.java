package com.liangyu.system.service.impl;

import jakarta.servlet.http.HttpServletResponse;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter.Column;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.system.domain.vo.SysDictDataCurrentViewExportRequest;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.liangyu.common.core.domain.entity.SysDictData;
import com.liangyu.common.utils.DictUtils;
import com.liangyu.system.mapper.SysDictDataMapper;
import com.liangyu.system.service.ISysDictDataService;
import com.liangyu.system.mapper.SysDictTypeMapper;
import com.liangyu.common.core.domain.entity.SysDictType;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.utils.DictionaryItems;
import com.liangyu.system.utils.DictionaryCache;
import org.springframework.transaction.annotation.Transactional;
import java.util.ArrayList;
import java.util.Objects;
import java.util.TreeSet;

/**
 * 字典 业务层处理
 * 
 * @author liangyu
 */
@Service
public class SysDictDataServiceImpl implements ISysDictDataService
{
    @org.springframework.beans.factory.annotation.Autowired
    private SelectedCurrentViewExportSupport currentViewExport;

    /** 使用现有列表查询与显式列白名单导出，范围固定为请求中的记录ID。 */
    @Override
    public void exportCurrentView(HttpServletResponse response, SysDictDataCurrentViewExportRequest request)
    {
        request.assertNoUnknownFields();
        List<Long> ids = currentViewExport.requireIds(request.getDictCodes());
        List<Column<SysDictData>> columns = currentViewExport.columns(request.getView(), "system-dict-data", List.of(
            new Column<SysDictData>("dictCode", "字典编码", 160, SysDictData::getDictCode),
            new Column<SysDictData>("dictLabel", "字典标签", 160, SysDictData::getDictLabel),
            new Column<SysDictData>("dictValue", "字典键值", 160, SysDictData::getDictValue),
            new Column<SysDictData>("cssClass", "样式属性", 180, SysDictData::getCssClass),
            new Column<SysDictData>("listClass", "回显样式", 140, SysDictData::getListClass),
            new Column<SysDictData>("dictSort", "字典排序", 160, SysDictData::getDictSort),
            new Column<SysDictData>("status", "状态", 160, row -> selectDictLabel("sys_normal_disable", row.getStatus())),
            new Column<SysDictData>("remark", "备注", 160, SysDictData::getRemark),
            new Column<SysDictData>("createTime", "创建时间", 160, row -> row.getCreateTime() == null ? "" : DateUtils.parseDateToStr("yyyy-MM-dd HH:mm:ss", row.getCreateTime())),
            new Column<SysDictData>("dictType", "字典类型", 180, SysDictData::getDictType),
            new Column<SysDictData>("isDefault", "是否默认", 100, row -> "Y".equals(row.getIsDefault()) ? "是" : "否"),
            new Column<SysDictData>("updateTime", "更新时间", 180, row -> row.getUpdateTime() == null ? "" : DateUtils.parseDateToStr("yyyy-MM-dd HH:mm:ss", row.getUpdateTime()))));
        if (request.getDictType() == null || request.getDictType().isBlank())
        {
            throw new com.liangyu.common.exception.ServiceException("字典类型不能为空", 400);
        }
        List<SysDictData> candidates = new java.util.ArrayList<>();
        for (Long id : ids)
        {
            SysDictData row = selectDictDataById(id);
            if (row != null && request.getDictType().equals(row.getDictType())) candidates.add(row);
        }
        List<SysDictData> rows = currentViewExport.orderRows(ids, candidates, SysDictData::getDictCode);
        CurrentViewExcelExporter.export(response, rows, columns, "字典数据", "字典数据.xlsx");
    }

    private static final Set<String> REMOVED_DICT_TYPES = Set.of("sys_job_status", "sys_job_group", "sys_notice_type",
            "sys_notice_status");

    @Autowired
    private SysDictDataMapper dictDataMapper;

    @Autowired
    private SysDictTypeMapper dictTypeMapper;

    /**
     * 根据条件分页查询字典数据
     * 
     * @param dictData 字典数据信息
     * @return 字典数据集合信息
     */
    @Override
    public List<SysDictData> selectDictDataList(SysDictData dictData)
    {
        return dictDataMapper.selectDictDataList(dictData);
    }

    /**
     * 根据字典类型和字典键值查询字典数据信息
     * 
     * @param dictType 字典类型
     * @param dictValue 字典键值
     * @return 字典标签
     */
    @Override
    public String selectDictLabel(String dictType, String dictValue)
    {
        if (REMOVED_DICT_TYPES.contains(dictType))
        {
            return "";
        }
        return dictDataMapper.selectDictLabel(dictType, dictValue);
    }

    /**
     * 根据字典数据ID查询信息
     * 
     * @param dictCode 字典数据ID
     * @return 字典数据
     */
    @Override
    public SysDictData selectDictDataById(Long dictCode)
    {
        SysDictData dictData = dictDataMapper.selectDictDataById(dictCode);
        if (dictData != null && REMOVED_DICT_TYPES.contains(dictData.getDictType()))
        {
            return null;
        }
        return dictData;
    }

    /**
     * 批量删除字典数据信息
     * 
     * @param dictCodes 需要删除的字典数据ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteDictDataByIds(Long[] dictCodes)
    {
        if (dictCodes == null || dictCodes.length == 0) throw new ServiceException("请选择字典项");
        List<Long> codes = java.util.Arrays.asList(dictCodes);
        List<SysDictData> items = dictDataMapper.selectDictDataByCodes(codes);
        Set<String> types = new TreeSet<>();
        items.forEach(item -> types.add(item.getDictType()));
        for (String type : types) lockType(type);
        List<SysDictData> latest = dictDataMapper.selectDictDataByCodes(codes);
        if (latest.stream().anyMatch(item -> !types.contains(item.getDictType())))
            throw new ServiceException("字典项归属已变化，请刷新后重试");
        dictDataMapper.deleteDictDataByIds(dictCodes);
        types.forEach(DictionaryCache::invalidateAfterCommit);
    }

    /**
     * 新增保存字典数据信息
     * 
     * @param data 字典数据信息
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertDictData(SysDictData data)
    {
        SysDictType type = lockType(data.getDictType());
        assertUniqueItems(type, null, data);
        int row = dictDataMapper.insertDictData(data);
        if (row > 0)
        {
            DictionaryCache.invalidateAfterCommit(data.getDictType());
        }
        return row;
    }

    /**
     * 修改保存字典数据信息
     * 
     * @param data 字典数据信息
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateDictData(SysDictData data)
    {
        SysDictData old = selectDictDataById(data.getDictCode());
        if (old == null) throw new ServiceException("字典项不存在，请刷新后重试");
        String targetType = StringUtils.isBlank(data.getDictType()) ? old.getDictType() : data.getDictType();
        SysDictType target = null;
        for (String code : new TreeSet<>(List.of(old.getDictType(), targetType)))
        {
            SysDictType locked = lockType(code);
            if (code.equals(targetType)) target = locked;
        }
        SysDictData latest = selectDictDataById(data.getDictCode());
        if (latest == null || !Objects.equals(latest.getDictType(), old.getDictType()))
            throw new ServiceException("字典项归属已变化，请刷新后重试");
        data.setDictType(targetType);
        if (data.getDictLabel() == null) data.setDictLabel(latest.getDictLabel());
        if (data.getDictValue() == null) data.setDictValue(latest.getDictValue());
        assertUniqueItems(target, data.getDictCode(), data);
        int row = dictDataMapper.updateDictData(data);
        if (row > 0) DictionaryCache.invalidateAfterCommit(old.getDictType());
        if (row > 0)
        {
            DictionaryCache.invalidateAfterCommit(data.getDictType());
        }
        return row;
    }
    /** 单项写入与聚合保存锁住同一父记录，不使用进程锁或跨字典全局锁。 */
    private SysDictType lockType(String dictType)
    {
        SysDictType type = dictTypeMapper.selectDictTypeByTypeForUpdate(dictType);
        if (type == null) throw new ServiceException("所属字典不存在，请刷新后重试");
        return type;
    }

    /** 包含启用和停用项；替换当前项后一次验证最终集合。 */
    private void assertUniqueItems(SysDictType type, Long currentCode, SysDictData requested)
    {
        SysDictData query = new SysDictData();
        query.setDictType(type.getDictType());
        List<SysDictData> items = new ArrayList<>(dictDataMapper.selectDictDataList(query));
        items.removeIf(item -> Objects.equals(currentCode, item.getDictCode()));
        items.add(requested);
        DictionaryItems.validateSystem(type, items);
    }

}
