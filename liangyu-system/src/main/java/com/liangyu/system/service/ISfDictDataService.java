package com.liangyu.system.service;

import java.util.List;
import com.liangyu.system.domain.SfDictData;

/**
 * 业务字典数据 Service。
 */
public interface ISfDictDataService
{
    List<SfDictData> selectDictDataList(SfDictData dictData);

    List<SfDictData> selectDictDataByType(Long menuId, String dictType);

    List<SfDictData> selectEnabledDictDataByType(String dictType);

    SfDictData selectDictDataById(Long dictCode);

    int insertDictData(SfDictData dictData);

    int updateDictData(SfDictData dictData);

    int deleteDictDataByIds(Long[] dictCodes);

    boolean checkDictDataUnique(SfDictData dictData);
}
