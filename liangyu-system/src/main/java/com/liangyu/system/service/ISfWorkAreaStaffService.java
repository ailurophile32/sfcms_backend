package com.liangyu.system.service;

import java.util.List;
import java.util.Map;
import com.liangyu.system.domain.SfWorkAreaStaff;

/**
 * 工区人员配置 Service。
 *
 * 功能职责：定义工区人员配置查询、详情、保存、批量状态、删除和人员下拉能力。
 * 输入：Controller 传入的筛选条件、表单数据、配置ID和当前操作人。
 * 输出：配置数据、人员选项或数据库影响行数。
 * 约束：工区字典、人员有效性、唯一性和引用保护在实现层统一校验。
 *
 * @author codex
 */
public interface ISfWorkAreaStaffService
{
    List<SfWorkAreaStaff> selectWorkAreaStaffList(SfWorkAreaStaff workAreaStaff);

    SfWorkAreaStaff selectWorkAreaStaffById(Long configId);

    int insertWorkAreaStaff(SfWorkAreaStaff workAreaStaff);

    int updateWorkAreaStaff(SfWorkAreaStaff workAreaStaff);

    int updateWorkAreaStaffStatus(Long[] configIds, String status, String operName);

    int deleteWorkAreaStaffByIds(Long[] configIds);

    List<Map<String, Object>> selectUserOptions();

    List<Map<String, Object>> selectWorkAreaOptions();
}
