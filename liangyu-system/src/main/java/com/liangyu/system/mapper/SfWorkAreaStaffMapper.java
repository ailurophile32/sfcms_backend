package com.liangyu.system.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;
import com.liangyu.system.domain.SfWorkAreaStaff;
import com.liangyu.system.domain.SfWorkAreaStaffUser;

/**
 * 工区人员配置 Mapper。
 *
 * 功能职责：提供工区人员配置主表、人员明细和引用检查的数据访问能力。
 * 输入：配置实体、配置ID、工区列表和人员明细列表。
 * 输出：配置列表、详情、引用汇总和数据库影响行数。
 * 约束：业务校验由 Service 层处理，Mapper 只表达 SQL 读写。
 *
 * @author codex
 */
public interface SfWorkAreaStaffMapper
{
    List<SfWorkAreaStaff> selectWorkAreaStaffList(SfWorkAreaStaff workAreaStaff);

    SfWorkAreaStaff selectWorkAreaStaffById(Long configId);

    SfWorkAreaStaff selectWorkAreaStaffByWorkArea(String workArea);

    List<SfWorkAreaStaff> selectWorkAreaStaffByIds(Long[] configIds);

    int insertWorkAreaStaff(SfWorkAreaStaff workAreaStaff);

    int updateWorkAreaStaff(SfWorkAreaStaff workAreaStaff);

    int updateWorkAreaStaffStatus(@Param("configIds") Long[] configIds, @Param("status") String status,
            @Param("updateBy") String updateBy);

    int deleteWorkAreaStaffByIds(Long[] configIds);

    List<SfWorkAreaStaffUser> selectWorkAreaStaffUsersByConfigId(Long configId);

    int insertWorkAreaStaffUsers(List<SfWorkAreaStaffUser> staffUsers);

    int deleteWorkAreaStaffUsersByConfigId(Long configId);

    int deleteWorkAreaStaffUsersByConfigIds(Long[] configIds);

    List<SfWorkAreaStaffUser> selectQualityUsersByConfigId(Long configId);

    /** 按启用工区配置查询当前有效的质控人员，不按姓名匹配用户。 */
    List<SfWorkAreaStaffUser> selectActiveQualityUsersByWorkArea(String workArea);

    int deleteQualityUsersByConfigIds(Long[] configIds);

    int insertQualityUsers(@Param("configId") Long configId, @Param("userIds") List<Long> userIds);

    List<Map<String, Object>> selectWorkAreaReferenceSummary(List<String> workAreas);
}
