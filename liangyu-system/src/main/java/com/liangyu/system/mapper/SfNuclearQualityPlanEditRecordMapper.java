package com.liangyu.system.mapper;

import com.liangyu.system.domain.SfNuclearQualityPlanEditRecord;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 质量计划修改记录仅允许追加、查询，不提供修改或删除入口。 */
public interface SfNuclearQualityPlanEditRecordMapper
{
    /** 追加本次事务中的正文及附件前后快照。 */
    int insertEditRecord(SfNuclearQualityPlanEditRecord record);

    /** 按计划倒序查询摘要，全文由单条详情按需读取。 */
    List<SfNuclearQualityPlanEditRecord> selectEditRecords(Long planId);

    /** 同时限定计划与记录主键，防止串单读取。 */
    SfNuclearQualityPlanEditRecord selectEditRecord(@Param("planId") Long planId,
            @Param("recordId") Long recordId);
}
