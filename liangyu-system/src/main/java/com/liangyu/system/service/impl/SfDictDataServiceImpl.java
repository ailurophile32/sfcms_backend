package com.liangyu.system.service.impl;

import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.mapper.SfDictDataMapper;
import com.liangyu.system.service.ISfDictDataService;

/**
 * 业务字典数据 Service 实现。
 */
@Service
public class SfDictDataServiceImpl implements ISfDictDataService
{
    @Autowired
    private SfDictDataMapper dictDataMapper;

    @Override
    public List<SfDictData> selectDictDataList(SfDictData dictData)
    {
        return dictDataMapper.selectDictDataList(dictData);
    }

    @Override
    public List<SfDictData> selectDictDataByType(Long menuId, String dictType)
    {
        return dictDataMapper.selectDictDataByType(menuId, dictType);
    }

    @Override
    public SfDictData selectDictDataById(Long dictCode)
    {
        return dictDataMapper.selectDictDataById(dictCode);
    }

    @Override
    public int insertDictData(SfDictData dictData)
    {
        return dictDataMapper.insertDictData(dictData);
    }

    @Override
    public int updateDictData(SfDictData dictData)
    {
        return dictDataMapper.updateDictData(dictData);
    }

    @Override
    public int deleteDictDataByIds(Long[] dictCodes)
    {
        return dictDataMapper.deleteDictDataByIds(dictCodes);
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
}
