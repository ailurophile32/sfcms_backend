package com.liangyu.system.service.impl;

import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.enums.BusinessYesNo;
import com.liangyu.system.mapper.SfDictDataMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.utils.OptionSearchUtils;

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

    @Override
    public int insertDictData(SfDictData dictData)
    {
        dictData.setIsDefault(normalizeDefaultFlag(dictData.getIsDefault()));
        return dictDataMapper.insertDictData(dictData);
    }

    @Override
    public int updateDictData(SfDictData dictData)
    {
        dictData.setIsDefault(normalizeDefaultFlag(dictData.getIsDefault()));
        SfDictData oldData = selectDictDataById(dictData.getDictCode());
        if (oldData != null
                && StringUtils.isNotEmpty(dictData.getDictValue())
                && !StringUtils.equals(oldData.getDictValue(), dictData.getDictValue()))
        {
            assertDictDataUnused(oldData, "修改存储值");
        }
        return dictDataMapper.updateDictData(dictData);
    }

    @Override
    public int deleteDictDataByIds(Long[] dictCodes)
    {
        if (dictCodes == null || dictCodes.length == 0)
        {
            throw new ServiceException("请选择字典项");
        }
        for (Long dictCode : dictCodes)
        {
            assertDictDataUnused(selectDictDataById(dictCode), "删除");
        }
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
