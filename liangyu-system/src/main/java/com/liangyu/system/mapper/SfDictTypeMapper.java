package com.liangyu.system.mapper;

import java.util.List;
import com.liangyu.system.domain.SfDictRef;
import com.liangyu.system.domain.SfDictType;
import org.apache.ibatis.annotations.Param;

/**
 * 业务字典类型 Mapper。
 */
public interface SfDictTypeMapper
{
    List<SfDictType> selectDictTypeList(SfDictType dictType);

    SfDictType selectDictTypeById(Long dictId);

    /** 字典项写入前锁定所属类型，串行校验启用显示名称。 */
    SfDictType selectDictTypeByIdForUpdate(Long dictId);

    /**
     * 根据字典类型查询业务字典类型。
     *
     * @param dictType 字典类型
     * @return 业务字典类型
     */
    SfDictType selectDictTypeByType(String dictType);

    /** 导入确认在独立事务内锁定字典类型，串行分配新增编码。 */
    SfDictType selectDictTypeByTypeForUpdate(String dictType);

    SfDictType selectDictTypeByMenuIdAndType(SfDictType dictType);

    SfDictType checkDictTypeUnique(SfDictType dictType);

    List<SfDictRef> selectRefsByDictId(Long dictId);

    List<SfDictRef> selectRefsByDictIds(@Param("dictIds") List<Long> dictIds);

    int countRefConflict(SfDictType dictType);

    int countInvalidMenuRefs(@Param("refs") List<SfDictRef> refs);

    int countDictTypeUsage(Long dictId);

    int insertDictType(SfDictType dictType);

    int updateDictType(SfDictType dictType);

    /** 按字典 ID 同步字典项变更的时间与操作账号，返回未删除主表的更新行数。 */
    int updateDictTypeAudit(@Param("dictId") Long dictId, @Param("updateBy") String updateBy);

    int insertRefs(@Param("refs") List<SfDictRef> refs);

    int deleteRefsByDictId(Long dictId);

    int updateDictTypeStatus(@Param("dictIds") Long[] dictIds, @Param("status") String status, @Param("updateBy") String updateBy);

    int deleteDictTypeById(Long dictId);
}
