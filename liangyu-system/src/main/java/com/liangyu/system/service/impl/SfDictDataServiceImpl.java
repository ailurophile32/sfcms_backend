package com.liangyu.system.service.impl;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDictType;
import com.liangyu.system.enums.BusinessYesNo;
import com.liangyu.system.mapper.SfDictDataMapper;
import com.liangyu.system.mapper.SfDictTypeMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.utils.OptionSearchUtils;
import com.liangyu.system.utils.DictionaryItems;
import java.util.ArrayList;
import java.util.Objects;
import org.springframework.dao.DuplicateKeyException;

/**
 * 业务字典数据 Service 实现。
 */
@Service
public class SfDictDataServiceImpl implements ISfDictDataService
{
    @Autowired
    private SfDictDataMapper dictDataMapper;

    @Autowired
    private SfDictTypeMapper dictTypeMapper;

    @Override
    public List<SfDictData> selectDictDataList(SfDictData dictData)
    {
        return dictDataMapper.selectDictDataList(dictData);
    }

    @Override
    public java.util.Map<String, Object> selectDictDataDefaults(Long dictId)
    {
        if (dictId == null || dictId <= 0) throw new ServiceException("字典编号必须为正整数");
        return dictDataMapper.selectDictDataDefaults(dictId);
    }

    @Override
    public List<SfDictData> selectDictDataByType(Long menuId, String dictType)
    {
        return dictDataMapper.selectDictDataByType(menuId, dictType);
    }

    /** 远程字典保持候选查询统一分页口径，避免业务页借参数重新退化为全量加载。 */
    @Override
    public List<SfDictData> selectRemoteDictOptions(Long menuId, String dictType, String keyword,
            int pageNum, int pageSize, Long selectedValue)
    {
        int safePageSize = OptionSearchUtils.normalizePageSize(pageSize);
        int safePageNum = OptionSearchUtils.normalizePageNum(pageNum);
        String normalizedKeyword = StringUtils.trimToNull(OptionSearchUtils.normalizeFilter(keyword));
        return dictDataMapper.selectRemoteDictOptions(menuId, dictType, normalizedKeyword, selectedValue,
                (safePageNum - 1) * safePageSize, safePageSize);
    }

    @Override
    public List<SfDictData> selectDictDataByDictType(String dictType)
    {
        return dictDataMapper.selectDictDataByDictType(dictType);
    }

    @Override
    public SfDictData selectDictDataById(Long dictCode)
    {
        return dictDataMapper.selectDictDataById(dictCode);
    }

    /** 新增字典项，并在同一事务中同步所属字典的审计信息。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertDictData(SfDictData dictData)
    {
        SfDictType type = lockDictType(dictData.getDictId());
        dictData.setIsDefault(normalizeDefaultFlag(dictData.getIsDefault()));
        assertUniqueItems(type, null, dictData);
        int rows;
        try { rows = dictDataMapper.insertDictData(dictData); }
        catch (DuplicateKeyException exception)
        {
            throw new ServiceException("存储值“" + dictData.getDictValue() + "”已被使用（含历史记录），无法新增");
        }
        if (rows > 0)
        {
            touchDictTypes(dictData.getCreateBy(), dictData.getDictId());
        }
        return rows;
    }

    /** 编辑字典项；所属字典发生变化时，同时更新原字典和目标字典。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateDictData(SfDictData dictData)
    {
        SfDictData oldData = selectDictDataById(dictData.getDictCode());
        if (oldData == null) throw new ServiceException("字典项不存在，请刷新后重试");
        Long targetDictId = dictData.getDictId() == null ? oldData.getDictId() : dictData.getDictId();
        Set<Long> lockIds = new TreeSet<>(List.of(oldData.getDictId(), targetDictId));
        SfDictType target = null;
        for (Long id : lockIds)
        {
            SfDictType locked = lockDictType(id);
            if (id.equals(targetDictId)) target = locked;
        }
        // 先取得字典锁再重读，避免等待锁期间使用了已被其他请求修改的行快照。
        SfDictData latest = selectDictDataById(dictData.getDictCode());
        if (latest == null || !Objects.equals(latest.getDictId(), oldData.getDictId()))
            throw new ServiceException("字典项归属已变化，请刷新后重试");
        oldData = latest;
        dictData.setDictId(targetDictId);
        if (dictData.getDictLabel() == null) dictData.setDictLabel(oldData.getDictLabel());
        if (dictData.getDictValue() == null) dictData.setDictValue(oldData.getDictValue());
        dictData.setIsDefault(normalizeDefaultFlag(dictData.getIsDefault()));
        assertUniqueItems(target, dictData.getDictCode(), dictData);
        if (!StringUtils.equals(oldData.getDictValue(), dictData.getDictValue()))
            assertDictDataUnused(oldData, "修改存储值");
        int rows;
        try { rows = dictDataMapper.updateDictData(dictData); }
        catch (DuplicateKeyException exception)
        {
            throw new ServiceException("存储值“" + dictData.getDictValue() + "”已被使用（含历史记录），无法修改");
        }
        if (rows > 0)
        {
            touchDictTypes(dictData.getUpdateBy(), oldData == null ? null : oldData.getDictId(),
                    dictData.getDictId());
        }
        return rows;
    }

    /** 校验引用后批量删除字典项，并按所属字典去重同步审计信息。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteDictDataByIds(Long[] dictCodes)
    {
        if (dictCodes == null || dictCodes.length == 0)
        {
            throw new ServiceException("请选择字典项");
        }
        List<Long> codes = java.util.Arrays.asList(dictCodes);
        List<SfDictData> items = dictDataMapper.selectDictDataByCodes(codes);
        Set<Long> dictIds = new TreeSet<>();
        items.forEach(item -> dictIds.add(item.getDictId()));
        for (Long dictId : dictIds) lockDictType(dictId);
        items = dictDataMapper.selectDictDataByCodes(codes);
        if (items.stream().anyMatch(item -> !dictIds.contains(item.getDictId())))
            throw new ServiceException("字典项归属已变化，请刷新后重试");
        List<Long> used = dictDataMapper.selectUsedDictCodes(codes);
        if (!used.isEmpty())
        {
            SfDictData item = items.stream().filter(data -> used.contains(data.getDictCode())).findFirst().orElseThrow();
            throw new ServiceException(item.getDictLabel() + "已被使用，无法删除");
        }
        int rows = dictDataMapper.deleteDictDataByIds(dictCodes);
        if (rows > 0 && !dictIds.isEmpty())
            touchDictTypes(SecurityUtils.getUsername(), dictIds.toArray(new Long[0]));
        return rows;
    }

    /** 只触碰审计列；固定主表更新顺序，且主表更新失败时回滚字典项写入。 */
    private void touchDictTypes(String operator, Long... dictIds)
    {
        Set<Long> uniqueIds = new TreeSet<>();
        for (Long dictId : dictIds)
        {
            if (dictId != null) uniqueIds.add(dictId);
        }
        for (Long dictId : uniqueIds)
        {
            if (dictTypeMapper.updateDictTypeAudit(dictId, operator) != 1)
            {
                throw new ServiceException("更新所属字典信息失败，请刷新后重试");
            }
        }
    }

    @Override
    public boolean checkDictDataUnique(SfDictData dictData)
    {
        Long dictCode = StringUtils.isNull(dictData.getDictCode()) ? -1L : dictData.getDictCode();
        SfDictData info = dictDataMapper.checkDictDataUnique(dictData);
        if (StringUtils.isNotNull(info) && info.getDictCode().longValue() != dictCode.longValue())
        {
            return UserConstants.NOT_UNIQUE;
        }
        return UserConstants.UNIQUE;
    }

    private void assertDictDataUnused(SfDictData dictData, String action)
    {
        if (dictData == null || dictData.getDictCode() == null)
        {
            return;
        }
        if (dictDataMapper.countDictDataUsage(dictData.getDictCode()) > 0)
        {
            throw new ServiceException(String.format("%1$s已被使用，无法%2$s", dictData.getDictLabel(), action));
        }
    }

    /** 类型行锁覆盖停用字典，所有单项写入口与聚合保存使用同一锁顺序。 */
    private SfDictType lockDictType(Long dictId)
    {
        if (dictId == null) throw new ServiceException("所属字典不能为空");
        SfDictType type = dictTypeMapper.selectDictTypeByIdForUpdate(dictId);
        if (type == null) throw new ServiceException("所属字典已删除，请刷新后重试");
        return type;
    }

    /** 一次读取最终集合并排除当前项自身，不按状态或页面分页过滤。 */
    private void assertUniqueItems(SfDictType type, Long currentCode, SfDictData requested)
    {
        SfDictData query = new SfDictData();
        query.setDictId(type.getDictId());
        List<SfDictData> items = new ArrayList<>(dictDataMapper.selectDictDataList(query));
        items.removeIf(item -> Objects.equals(currentCode, item.getDictCode()));
        items.add(requested);
        DictionaryItems.validateBusiness(type, items);
    }

    private Integer normalizeDefaultFlag(Object value)
    {
        Integer code = BusinessYesNo.parseCode(value);
        if (code != null)
        {
            return code;
        }
        if (value == null || StringUtils.isBlank(String.valueOf(value)))
        {
            return BusinessYesNo.NO.getCode();
        }
        throw new ServiceException("是否默认只能为0或1");
    }
}
