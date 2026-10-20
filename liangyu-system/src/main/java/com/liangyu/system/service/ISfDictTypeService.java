package com.liangyu.system.service;

import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import com.liangyu.system.domain.SfDictType;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.dto.SfBusinessDictSaveRequest;
import com.liangyu.system.domain.dto.SfBusinessDictDataBatchRequest;
import com.liangyu.system.domain.vo.SfDictTypeCurrentViewExportRequest;

/**
 * 业务字典类型 Service。
 */
public interface ISfDictTypeService
{
    List<SfDictType> selectDictTypeList(SfDictType dictType);

    /**
     * 按业务数据字典类型主列表当前最终可见列导出全部匹配或所选记录。
     *
     * @param query 数据库筛选载体
     * @param response HTTP响应
     * @param request 当前视图、范围、筛选和排序参数
     */
    void exportCurrentView(SfDictType query, HttpServletResponse response,
        SfDictTypeCurrentViewExportRequest request);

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

    /** 原子保存当前页的增量；保留未提交项，沿用引用保护和软删除规则。 */
    void saveDictDataBatch(SfBusinessDictDataBatchRequest request, String operator);

    /**
     * 将已校验的字典项仅新增到指定字典，任一冲突回滚整批。
     * @param dictId 当前字典编号
     * @param items 新字典项，不允许包含 dictCode
     * @param operator 操作人
     * @return 实际新增项数
     */
    int importDictItems(Long dictId, List<SfDictData> items, String operator);

    int updateDictTypeStatus(Long[] dictIds, String status, String updateBy);

    void deleteDictTypeByIds(Long[] dictIds);

    boolean checkDictTypeUnique(SfDictType dictType);
}
