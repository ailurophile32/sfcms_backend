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

    /** 当前字典未删除项数量，及含已删除项在内的最大非负整数存储值（唯一索引仍占用软删值），不套用分页或搜索条件。 */
    java.util.Map<String, Object> selectDictDataDefaults(Long dictId);

    List<SfDictData> selectDictDataByType(@Param("menuId") Long menuId, @Param("dictType") String dictType);

    List<SfDictData> selectRemoteDictOptions(@Param("menuId") Long menuId,
            @Param("dictType") String dictType, @Param("keyword") String keyword,
            @Param("selectedCode") Long selectedCode, @Param("selectedValue") String selectedValue,
            @Param("offset") int offset, @Param("pageSize") int pageSize);

    List<SfDictData> selectDictDataByDictType(@Param("dictType") String dictType);

    SfDictData selectDictDataById(Long dictCode);

    int countDictDataByDictId(Long dictId);

    int countDictDataUsage(Long dictCode);

    SfDictData checkDictDataUnique(SfDictData dictData);

    int insertDictData(SfDictData dictData);

    /** 已持有类型行锁并完成最终集合校验后，一条 SQL 新增整个批次。 */
    int insertDictDataBatch(@Param("items") List<SfDictData> items);

    /** 仅更新本批变化项，避免远程数据库逐项写入产生往返延迟。 */
    int updateDictDataBatch(@Param("items") List<SfDictData> items);

    /** 一次核对全部待删/改码项的既有引用保护。 */
    List<Long> selectUsedDictCodes(@Param("codes") List<Long> codes);

    /** 既有唯一索引仍保留已删除编码，一次定位整批历史冲突并返回具体编号和值。 */
    List<SfDictData> selectReservedDictValues(@Param("dictId") Long dictId, @Param("values") List<String> values);

    int updateDictData(SfDictData dictData);

    int deleteDictDataById(Long dictCode);

    int deleteDictDataByIds(Long[] dictCodes);

    /** 一次读取待操作项，避免批量删除时逐项往返数据库。 */
    List<SfDictData> selectDictDataByCodes(@Param("codes") List<Long> codes);


    int deleteDictDataByDictId(Long dictId);
}
