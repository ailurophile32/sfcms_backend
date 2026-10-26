package com.liangyu.system.mapper;

import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfSupplierWitnessPlan;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.vo.SfWitnessNoticeCandidatePlan;
import java.util.Date;
import java.util.List;
import org.apache.ibatis.annotations.Param;

public interface SfWitnessNoticeMapper
{
    List<SfWitnessNotice> selectWitnessNoticeList(SfWitnessNotice notice);

    /** 查询符合通知创建前置条件的厂内、供方统一候选计划。 */
    List<SfWitnessNoticeCandidatePlan> selectCandidateWitnessPlanList(SfWitnessNoticeCandidatePlan plan);

    SfWitnessNotice selectWitnessNoticeById(Long noticeId);

    SfWitnessNotice selectWitnessNoticeByIdForUpdate(Long noticeId);

    SfWitnessNotice selectActiveWitnessNoticeByInternalPlanId(Long internalPlanId);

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

    int updateInternalWitnessNoticeLink(@Param("planId") Long planId, @Param("noticeDate") Date noticeDate,
            @Param("noticeNo") String noticeNo, @Param("planStatus") Integer planStatus,
            @Param("updateBy") String updateBy);

    int clearInternalWitnessNoticeLink(@Param("planId") Long planId, @Param("planStatus") Integer planStatus,
            @Param("updateBy") String updateBy);
}
