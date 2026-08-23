package com.liangyu.system.mapper;

import com.liangyu.system.domain.SfQualityMonitorRelease;
import java.util.List;

/** 质量监装放行业务表的数据访问接口。 */
public interface SfQualityMonitorReleaseMapper
{
    /** 查询质量监装放行列表。 */
    List<SfQualityMonitorRelease> selectQualityMonitorReleaseList(SfQualityMonitorRelease release);

    /** 按主键查询质量监装放行单。 */
    SfQualityMonitorRelease selectQualityMonitorReleaseById(Long releaseId);

    /** 流程办理前加行锁读取业务单，防止阶段并发推进。 */
    SfQualityMonitorRelease selectQualityMonitorReleaseByIdForUpdate(Long releaseId);

    /** 按单据编号查询未删除放行单，用于唯一口径校验。 */
    SfQualityMonitorRelease selectQualityMonitorReleaseByNo(String releaseNo);

    /** 新增质量监装放行草稿。 */
    int insertQualityMonitorRelease(SfQualityMonitorRelease release);

    /** 更新质量监装放行和流程摘要字段。 */
    int updateQualityMonitorRelease(SfQualityMonitorRelease release);

    /** 批量逻辑删除服务层已校验为可删除的放行单。 */
    int deleteQualityMonitorReleaseByIds(Long[] releaseIds);
}
