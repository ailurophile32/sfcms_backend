package com.liangyu.system.service.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SfDictRef;
import com.liangyu.system.domain.SfDictType;
import com.liangyu.system.mapper.SfDictDataMapper;
import com.liangyu.system.mapper.SfDictTypeMapper;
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
