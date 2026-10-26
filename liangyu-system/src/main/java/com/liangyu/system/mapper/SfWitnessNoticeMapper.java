package com.liangyu.system.mapper;

import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfSupplierWitnessPlan;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.vo.SfWitnessNoticeCandidatePlan;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;

public interface SfWitnessNoticeMapper
{
    List<SfWitnessNotice> selectWitnessNoticeList(SfWitnessNotice notice);

    /** 查询符合通知创建前置条件的厂内、供方统一候选计划。 */
    List<SfWitnessNoticeCandidatePlan> selectCandidateWitnessPlanList(SfWitnessNoticeCandidatePlan plan);

    SfWitnessNotice selectWitnessNoticeById(Long noticeId);

    SfWitnessNotice selectWitnessNoticeByIdForUpdate(Long noticeId);

    /** 查询厂内计划未取消的有效通知单，用于首节点草稿删除校验。 */
    SfWitnessNotice selectActiveWitnessNoticeByInternalPlanId(@Param("internalPlanId") Long internalPlanId);

    /** 查询厂内计划当前草稿或流程进行中的通知单。 */
    SfWitnessNotice selectOngoingWitnessNoticeByInternalPlanId(@Param("internalPlanId") Long internalPlanId);

    /** 查询厂内计划最新一条未删除通知单。 */
    SfWitnessNotice selectLatestWitnessNoticeByInternalPlanId(@Param("internalPlanId") Long internalPlanId);

    /** 统计计划下尚未关闭或终止的未删除通知，作为手工关闭的服务端最终校验。 */
    int countNonTerminalWitnessNoticesByInternalPlanId(@Param("internalPlanId") Long internalPlanId);

    /** 按当前页计划批量查询通知历史、进行中状态和最新通知。 */
    List<SfInternalWitnessPlan> selectInternalPlanNoticeSummaries(@Param("planIds") List<Long> planIds);

    /** 查询厂内见证计划详情页全部未删除关联通知单，按通知 ID 倒序。 */
    List<Map<String, Object>> selectLinkedNoticesByInternalPlanId(@Param("internalPlanId") Long internalPlanId);

    SfWitnessNotice selectActiveWitnessNoticeBySupplierPlanId(Long supplierPlanId);

    SfSupplierWitnessPlan selectSupplierWitnessPlanById(Long planId);

    /** 按供方计划的工号和项目查询唯一有效监造协议中的实际产品类型。 */
    String selectSupplierSourceProductType(@Param("planId") Long planId);

    /** 查询通知单关联的厂内见证计划实时展示信息。 */
    SfInternalWitnessPlan selectInternalWitnessPlanById(Long planId);

    SfInternalWitnessPlan selectInternalWitnessPlanByIdForUpdate(Long planId);

    int insertWitnessNotice(SfWitnessNotice notice);

    int updateWitnessNotice(SfWitnessNotice notice);

    int deleteWitnessNoticeByIds(@Param("noticeIds") Long[] noticeIds, @Param("updateBy") String updateBy);

    /** 释放厂内计划历史终态通知单的技术唯一键，业务快照保持不变。 */
    int releaseTerminalInternalPlanActiveKeys(@Param("internalPlanId") Long internalPlanId);

    /** 确保进行中通知持有计划唯一键，由数据库唯一约束兜底并发重复。 */
    int ensureOngoingInternalPlanActiveKey(@Param("internalPlanId") Long internalPlanId,
            @Param("activeKey") String activeKey);

    int updateInternalWitnessNoticeLink(@Param("planId") Long planId, @Param("noticeDate") Date noticeDate,
            @Param("noticeNo") String noticeNo, @Param("planStatus") Integer planStatus,
            @Param("updateBy") String updateBy);

    int clearInternalWitnessNoticeLink(@Param("planId") Long planId, @Param("planStatus") Integer planStatus,
            @Param("updateBy") String updateBy);
}
