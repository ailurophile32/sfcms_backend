package com.liangyu.system.mapper;

import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.SfCnncQualityPlanChange;
import java.util.List;

/** 核电质量计划业务表的数据访问接口。 */
public interface SfNuclearQualityPlanMapper
{
    /** ponytail: 供方低频登记共用事务锁；并发量增长时改为业务键锁。 */
    @org.apache.ibatis.annotations.Select("select pg_advisory_xact_lock(731221992)")
    @org.apache.ibatis.annotations.ResultType(Object.class)
    void lockSupplierImport();
    int countSupplierPlanReferences(Long planId);
    /** 被厂内核电见证计划引用的原版本，不允许覆盖工序身份和控制要求。 */
    boolean hasInternalWitnessReferences(Long planId);
    java.util.List<java.util.Map<String, String>> selectSupplierJobOptions(
        @org.apache.ibatis.annotations.Param("keyword") String keyword,
        @org.apache.ibatis.annotations.Param("limit") int limit,
        @org.apache.ibatis.annotations.Param("offset") long offset);
    java.util.List<com.liangyu.system.domain.SfNuclearQualityPlan> selectSupplierNuclearOptions(
        @org.apache.ibatis.annotations.Param("keyword") String keyword,
        @org.apache.ibatis.annotations.Param("projectName") String projectName,
        @org.apache.ibatis.annotations.Param("limit") int limit,
        @org.apache.ibatis.annotations.Param("offset") long offset);
    /** 查询质量计划列表。 */
    List<SfNuclearQualityPlan> selectNuclearQualityPlanList(SfNuclearQualityPlan plan);

    /** 一次查询指定计划的全部未删除中核变更单，供列表批量补齐关联编号。 */
    List<SfCnncQualityPlanChange> selectNuclearQualityPlanChangeLinks(Long[] planIds);

    /** 按主键查询质量计划。 */
    SfNuclearQualityPlan selectNuclearQualityPlanById(Long planId);

    /** 流程办理前加行锁读取业务单，防止阶段并发推进。 */
    SfNuclearQualityPlan selectNuclearQualityPlanByIdForUpdate(Long planId);

    /** 按项目、编号和版本查询未删除质量计划，用于唯一口径校验。 */
    SfNuclearQualityPlan selectNuclearQualityPlanByUniqueKey(SfNuclearQualityPlan plan);

    /** 返回同系列历史摘要，不携带正文和附件。 */
    List<SfNuclearQualityPlan> selectVersionHistory(Long planId);

    /** 历史分页使用原生 COUNT 和白名单排序，查询参数不接受客户端 SQL。 */
    List<SfNuclearQualityPlan> selectVersionHistoryPage(SfNuclearQualityPlan query);

    /** 检查同系列版本号；由持有最新版行锁的升版事务调用。 */
    int countVersionRevision(SfNuclearQualityPlan plan);

    /** 只关联版本，不改动旧版正文、流程及更新时间。 */
    int linkNextVersion(SfNuclearQualityPlan plan);

    /** 新增质量计划草稿。 */
    int insertNuclearQualityPlan(SfNuclearQualityPlan plan);

    /** 更新质量计划和流程摘要字段。 */
    int updateNuclearQualityPlan(SfNuclearQualityPlan plan);

    int manualCompleteNuclearQualityPlan(SfNuclearQualityPlan plan);

    /** 批量逻辑删除服务层已校验为可删除的质量计划。 */
    int deleteNuclearQualityPlanByIds(Long[] planIds);
}
