package com.liangyu.system.service;

import jakarta.servlet.http.HttpServletResponse;
import com.liangyu.system.domain.vo.SysDictDataCurrentViewExportRequest;
import java.util.List;
import com.liangyu.common.core.domain.entity.SysDictData;

/**
 * 字典 业务层
 * 
 * @author liangyu
 */
public interface ISysDictDataService
{
    /** 按当前页或勾选ID导出可见业务列，任一记录不可用时整次失败。 */
    void exportCurrentView(HttpServletResponse response, SysDictDataCurrentViewExportRequest request);

    /**
     * 根据条件分页查询字典数据
     * 
     * @param dictData 字典数据信息
     * @return 字典数据集合信息
     */
    public List<SysDictData> selectDictDataList(SysDictData dictData);

    /**
     * 根据字典类型和字典键值查询字典数据信息
     * 
     * @param dictType 字典类型
     * @param dictValue 字典键值
     * @return 字典标签
     */
    public String selectDictLabel(String dictType, String dictValue);

    /**
     * 根据字典数据ID查询信息
     * 
     * @param dictCode 字典数据ID
     * @return 字典数据
     */
    public SysDictData selectDictDataById(Long dictCode);

    /**
     * 批量删除字典数据信息
     * 
     * @param dictCodes 需要删除的字典数据ID
     */
    public void deleteDictDataByIds(Long[] dictCodes);

    /**
     * 新增保存字典数据信息
     * 
     * @param dictData 字典数据信息
     * @return 结果
     */
    public int insertDictData(SysDictData dictData);

    /**
     * 修改保存字典数据信息
     * 
     * @param dictData 字典数据信息
     * @return 结果
     */
    public int updateDictData(SysDictData dictData);
}
