package com.liangyu.system.mapper;

import com.liangyu.system.domain.SfMonthlyReport;
import com.liangyu.system.domain.SfMonthlyReportStaff;
import java.util.Date;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 监造管理月报及驻厂人员行；只读未删除记录，删除一律写本行主键到 del_flag。 */
public interface SfMonthlyReportMapper
{
    /** 某年全部月报的轻量列表（不含快照与正文）。 */
    List<SfMonthlyReport> selectReportList(@Param("reportYear") int reportYear);

    /** 未删除月报的完整字段（含快照 JSON）。 */
    SfMonthlyReport selectReportById(Long reportId);

    /** 按月份取未删除月报，用于新建前的重复判断。 */
    SfMonthlyReport selectReportByPeriod(@Param("reportYear") int reportYear, @Param("reportMonth") int reportMonth);

    /** 新建月报只写期间与快照，人工字段保持 NULL（未填写）。 */
    int insertReport(SfMonthlyReport report);

    /** 按 revision 乐观锁更新人工数据与正文，返回 0 表示已被他人修改。 */
    int updateReport(SfMonthlyReport report);

    /** 按 revision 乐观锁替换系统快照，人工数据与正文保持不变。 */
    int updateSnapshot(@Param("reportId") Long reportId, @Param("snapshotJson") String snapshotJson,
            @Param("snapshotTime") Date snapshotTime, @Param("revision") Integer revision,
            @Param("updateBy") String updateBy);

    /** 某月报未删除的人员行，按排序号。 */
    List<SfMonthlyReportStaff> selectStaffByReportId(Long reportId);

    int insertStaff(SfMonthlyReportStaff staff);

    /** 只更新属于该月报的未删除行，防止借 ID 改写其他月报。 */
    int updateStaff(SfMonthlyReportStaff staff);

    /** 逻辑删除：每行 del_flag 写为本行 staff_id。 */
    int deleteStaffByIds(@Param("reportId") Long reportId, @Param("staffIds") List<Long> staffIds,
            @Param("updateBy") String updateBy);
}
