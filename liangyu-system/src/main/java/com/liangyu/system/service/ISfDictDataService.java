package com.liangyu.system.service;

import java.util.List;
import com.liangyu.system.domain.SfDictData;

/**
 * 业务字典数据 Service。
 */
public interface ISfDictDataService
{
    List<SfDictData> selectDictDataList(SfDictData dictData);

    /** 查询新增项默认值基线，只返回全字典汇总，不返回明细。 */
    java.util.Map<String, Object> selectDictDataDefaults(Long dictId);

    List<SfDictData> selectDictDataByType(Long menuId, String dictType);

    /** 查询菜单授权范围内的远程业务字典选项。 */
    List<SfDictData> selectRemoteDictOptions(Long menuId, String dictType, String keyword,
            int pageNum, int pageSize, String selectedValue);

    List<SfDictData> selectDictDataByDictType(String dictType);

    SfDictData selectDictDataById(Long dictCode);

    int insertDictData(SfDictData dictData);

    /** 在字典行锁内复用已存在名称，仅创建用户已确认的缺失项，返回本次新增项。 */
    List<SfDictData> createMissingImportItems(String dictType, List<String> labels, String operator);

    int updateDictData(SfDictData dictData);

    int deleteDictDataByIds(Long[] dictCodes);

    boolean checkDictDataUnique(SfDictData dictData);
}
