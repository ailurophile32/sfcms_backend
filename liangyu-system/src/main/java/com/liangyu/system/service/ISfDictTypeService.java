package com.liangyu.system.service;

import java.util.List;
import com.liangyu.system.domain.SfDictType;

/**
 * 业务字典类型 Service。
 */
public interface ISfDictTypeService
{
    List<SfDictType> selectDictTypeList(SfDictType dictType);

    SfDictType selectDictTypeById(Long dictId);

    int insertDictType(SfDictType dictType);

    int updateDictType(SfDictType dictType);

    int updateDictTypeStatus(Long[] dictIds, String status, String updateBy);

    void deleteDictTypeByIds(Long[] dictIds);

    boolean checkDictTypeUnique(SfDictType dictType);
}
