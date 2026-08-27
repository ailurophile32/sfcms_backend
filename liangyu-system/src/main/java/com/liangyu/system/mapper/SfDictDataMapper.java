package com.liangyu.system.mapper;

import java.util.List;
import com.liangyu.system.domain.SfDictData;
import org.apache.ibatis.annotations.Param;

/**
 * 业务字典数据 Mapper。
 */
public interface SfDictDataMapper
{
    List<SfDictData> selectDictDataList(SfDictData dictData);

    List<SfDictData> selectDictDataByType(@Param("menuId") Long menuId, @Param("dictType") String dictType);

    List<SfDictData> selectRemoteDictOptions(@Param("menuId") Long menuId,
            @Param("dictType") String dictType, @Param("keyword") String keyword,
            @Param("selectedValue") Long selectedValue, @Param("offset") int offset,
            @Param("pageSize") int pageSize);

    List<SfDictData> selectDictDataByDictType(@Param("dictType") String dictType);

    SfDictData selectDictDataById(Long dictCode);

    int countDictDataByDictId(Long dictId);

    int countDictDataUsage(Long dictCode);

    SfDictData checkDictDataUnique(SfDictData dictData);

    int insertDictData(SfDictData dictData);

    int updateDictData(SfDictData dictData);

    int deleteDictDataById(Long dictCode);

    int deleteDictDataByIds(Long[] dictCodes);

    int deleteDictDataByDictId(Long dictId);
}
