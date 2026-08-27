package com.liangyu.system.service.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDictRef;
import com.liangyu.system.domain.SfDictType;
import com.liangyu.system.domain.dto.SfBusinessDictSaveRequest;
import com.liangyu.system.mapper.SfDictDataMapper;
import com.liangyu.system.mapper.SfDictTypeMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfDictTypeService;

/**
 * 业务字典类型 Service 实现。
 */
@Service
public class SfDictTypeServiceImpl implements ISfDictTypeService
{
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
        SfDictType existing = selectDictTypeById(dictType.getDictId());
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
        dictType.setCreateBy(createBy);
        insertDictType(dictType);
        syncDictItems(dictType.getDictId(), Collections.emptyList(), request.getItems(), createBy);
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
        if (dictTypeMapper.selectDictTypeById(dictType.getDictId()) == null)
        {
            throw new ServiceException("字典不存在");
        }
        List<SfDictData> existingItems = selectDictItems(dictType.getDictId());
        normalizeAndValidateItems(dictType.getDictId(), existingItems, request.getItems(), false);
        dictType.setUpdateBy(updateBy);
        updateDictType(dictType);
        syncDictItems(dictType.getDictId(), existingItems, request.getItems(), updateBy);
        return dictType;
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
            normalizeAndValidateItems(dictType.getDictId(), Collections.emptyList(), request.getItems(), true);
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
            List<SfDictData> finalItems, String operator)
    {
        Map<Long, SfDictData> existingByCode = normalizeAndValidateItems(
            dictId, existingItems, finalItems, false);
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
        if (!deleteCodes.isEmpty())
        {
            dictDataService.deleteDictDataByIds(deleteCodes.toArray(new Long[0]));
        }
        for (SfDictData item : updates)
        {
            dictDataService.updateDictData(item);
        }
        for (SfDictData item : inserts)
        {
            if (!dictDataService.checkDictDataUnique(item))
            {
                throw duplicateItemException(item, true);
            }
            dictDataService.insertDictData(item);
        }
    }

    /**
     * 统一覆盖 dictId，并在任何类型或字典项写入前验证最终集合和 dictCode 归属。
     */
    private Map<Long, SfDictData> normalizeAndValidateItems(Long dictId,
            List<SfDictData> existingItems, List<SfDictData> finalItems, boolean insert)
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

        Set<Long> submittedCodes = new HashSet<>();
        Set<String> submittedValues = new HashSet<>();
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
            if (!submittedValues.add(item.getDictValue()))
            {
                throw duplicateItemException(item, item.getDictCode() == null);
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

    private ServiceException duplicateItemException(SfDictData item, boolean insert)
    {
        String action = insert ? "新增" : "修改";
        return new ServiceException(action + "字典项'" + item.getDictLabel() + "'失败，存储值已存在");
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
        if (oldDictType == null || newDictType == null || oldDictType.getDictId() == null)
        {
            return;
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
