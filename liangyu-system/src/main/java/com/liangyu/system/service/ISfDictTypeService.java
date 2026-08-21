package com.liangyu.system.service;

import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import com.liangyu.system.domain.SfDictType;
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

    int updateDictTypeStatus(Long[] dictIds, String status, String updateBy);

    void deleteDictTypeByIds(Long[] dictIds);

    boolean checkDictTypeUnique(SfDictType dictType);
}
