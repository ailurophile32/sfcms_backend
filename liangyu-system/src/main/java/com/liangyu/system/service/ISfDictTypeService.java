package com.liangyu.system.service;

import java.util.List;
import com.liangyu.system.domain.SfDictType;
import com.liangyu.system.domain.dto.SfBusinessDictSaveRequest;

/**
 * 业务字典类型 Service。
 */
public interface ISfDictTypeService
{
    List<SfDictType> selectDictTypeList(SfDictType dictType);

    SfDictType selectDictTypeById(Long dictId);

    int insertDictType(SfDictType dictType);

    int updateDictType(SfDictType dictType);

    /**
     * 在一个事务中新增字典类型、引用页面和最终字典项集合。
     *
     * @param request 聚合保存请求，items 空集合表示不保存字典项
     * @param createBy 创建人
     * @return 包含生成字典编号的字典类型
     */
    SfDictType insertDictWithItems(SfBusinessDictSaveRequest request, String createBy);

    /**
     * 在一个事务中修改字典类型、引用页面和最终字典项集合。
     *
     * @param request 聚合保存请求，items 空集合表示清空字典项
     * @param updateBy 更新人
     * @return 保存后的字典类型
     */
    SfDictType updateDictWithItems(SfBusinessDictSaveRequest request, String updateBy);

    int updateDictTypeStatus(Long[] dictIds, String status, String updateBy);

    void deleteDictTypeByIds(Long[] dictIds);

    boolean checkDictTypeUnique(SfDictType dictType);
}
