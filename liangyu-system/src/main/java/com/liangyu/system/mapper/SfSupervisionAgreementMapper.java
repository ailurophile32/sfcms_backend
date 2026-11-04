package com.liangyu.system.mapper;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;
import com.liangyu.system.domain.SfSupervisionAgreement;

/**
 * 监造协议台账 Mapper。
 *
 * 功能职责：提供监造协议台账的查询、新增、修改、删除和唯一口径查询。
 * 输入：台账实体、台账ID、厂内工号及容量与项目名称联合键或ID数组。
 * 输出：台账实体、台账列表或数据库影响行数。
 * 约束：不在 Mapper 层处理导入、字典和风险业务规则。
 *
 * @author codex
 */
public interface SfSupervisionAgreementMapper
{
    /** 锁定稳定台账ID，包括已逻辑删除记录，统一放行与台账修改的锁顺序。 */
    SfSupervisionAgreement selectOwnerAgreementForUpdate(Long agreementId);
    /**
     * 查询监造协议台账列表。
     *
     * @param agreement 查询条件
     * @return 监造协议台账列表
     */
    List<SfSupervisionAgreement> selectSupervisionAgreementList(SfSupervisionAgreement agreement);

    /**
     * 根据ID查询监造协议台账。
     *
     * @param agreementId 台账ID
     * @return 监造协议台账
     */
    SfSupervisionAgreement selectSupervisionAgreementById(Long agreementId);

    /**
     * 根据ID查询生成厂内见证候选所需的协议字段。
     * 候选加载只用到工号、项目、产品类型、P1、状态和负责人，不读取附件、关注内容等大字段。
     *
     * @param agreementId 台账ID
     * @return 仅含候选生成字段的有效监造协议台账
     */
    SfSupervisionAgreement selectAgreementCandidateSourceById(Long agreementId);

    /**
     * 根据ID集合批量查询有效监造协议台账。
     *
     * @param agreementIds 台账ID集合
     * @return 命中的有效监造协议台账，不保证返回顺序
     */
    List<SfSupervisionAgreement> selectSupervisionAgreementByIds(@Param("agreementIds") List<Long> agreementIds);

    /**
     * 根据厂内工号及容量和项目名称查询有效监造协议台账。
     *
     * @param factoryJobNoCapacity 厂内工号及容量
     * @param projectName 项目名称
     * @return 有效监造协议台账，不存在时返回 null
     */
    SfSupervisionAgreement selectSupervisionAgreementByBusinessKey(
        @Param("factoryJobNoCapacity") String factoryJobNoCapacity,
        @Param("projectName") String projectName);

    /**
     * 按工号查询全部有效监造协议。
     *
     * 约束：正常数据最多一条；返回列表用于在历史异常数据下做防御性阻断。
     */
    List<SfSupervisionAgreement> selectSupervisionAgreementsByJobNo(
            @Param("factoryJobNoCapacity") String factoryJobNoCapacity);

    /** 本次导入一次读取所涉工号的全部有效记录，保留历史重复数据的逐行拦截。 */
    List<SfSupervisionAgreement> selectSupervisionAgreementsByJobNos(@Param("jobNos") Collection<String> jobNos);

    /** 按工号查询当前最新有效监造协议，供完成提醒读取负责人。 */
    SfSupervisionAgreement selectCurrentSupervisionAgreementByJobNo(
            @Param("factoryJobNoCapacity") String factoryJobNoCapacity);

    /**
     * 按工号查询监造协议台账项目名称，优先精确匹配厂内工号及容量。
     *
     * @param jobNo 工号
     * @return 匹配到的项目名称，不存在时返回 null
     */
    String selectProjectNameByJobNo(@Param("jobNo") String jobNo);

    /**
     * 按工号精确查询最新有效监造协议的签订状态。
     *
     * @param jobNo 工号
     * @return agreement_status 原始数字值，不存在或最新状态为空时返回 null
     */
    Integer selectAgreementStatusByJobNo(@Param("jobNo") String jobNo);

    /**
     * 按工号查询最新一条有效协议的“是否核电”，与签订情况取同一条协议，供按工号带出核电标识的来源复用。
     *
     * @param jobNo 工号
     * @return is_nuclear 数值，不存在协议时返回 null
     */
    Integer selectAgreementIsNuclearByJobNo(@Param("jobNo") String jobNo);

    /**
     * 查询监造协议台账中的厂内工号远程下拉选项。
     *
     * @param filter 工号或项目关键字
     * @param productType 可选产品类型，唯一性判断完成后再精确筛选
     * @return 工号、选项值和来源标签
     */
    List<Map<String, Object>> selectAgreementJobOptions(@Param("filter") String filter,
            @Param("pageSize") Integer pageSize, @Param("offset") Long offset,
            @Param("productType") String productType);

    /** 查询监造协议记录远程下拉选项，value 使用协议ID。 */
    List<Map<String, Object>> selectAgreementRecordOptions(@Param("filter") String filter,
            @Param("pageSize") Integer pageSize, @Param("offset") Long offset);

    /**
     * 批量按联合键查询监造协议台账。
     *
     * @param keys 厂内工号及容量和项目名称联合键列表
     * @return 监造协议台账列表
     */
    List<SfSupervisionAgreement> selectSupervisionAgreementByBusinessKeys(
        @Param("keys") List<SfSupervisionAgreement> keys);

    /**
     * 新增监造协议台账。
     *
     * @param agreement 监造协议台账
     * @return 数据库影响行数
     */
    int insertSupervisionAgreement(SfSupervisionAgreement agreement);

    /**
     * 修改监造协议台账。
     *
     * @param agreement 监造协议台账
     * @return 数据库影响行数
     */
    int updateSupervisionAgreement(SfSupervisionAgreement agreement);

    /**
     * 批量删除监造协议台账。
     *
     * @param agreementIds 台账ID数组
     * @return 数据库影响行数
     */
    int softDeleteSupervisionAgreementByIds(@Param("agreementIds") Long[] agreementIds,
        @Param("updateBy") String updateBy);

    /**
     * 查询指定工号下重算后分解情况会变化的有效协议。
     * 三个模块写入时都已去除工号首尾空格，因此按等值比较以命中各表工号索引。
     *
     * @param jobNos 已去空格的厂内工号
     * @param decomposedStatus 已分解编码
     * @param undecomposedStatus 未分解编码
     * @return 协议ID及重算后的分解情况
     */
    List<SfSupervisionAgreement> selectDecomposeStatusChangesByJobNos(@Param("jobNos") Collection<String> jobNos,
        @Param("decomposedStatus") String decomposedStatus, @Param("undecomposedStatus") String undecomposedStatus);

    /**
     * 查询指定协议重算后分解情况会变化的记录；工号为空的协议计算结果为未分解。
     *
     * @param agreementIds 协议ID
     * @param decomposedStatus 已分解编码
     * @param undecomposedStatus 未分解编码
     * @return 协议ID及重算后的分解情况
     */
    List<SfSupervisionAgreement> selectDecomposeStatusChangesByAgreementIds(
        @Param("agreementIds") Collection<Long> agreementIds,
        @Param("decomposedStatus") String decomposedStatus, @Param("undecomposedStatus") String undecomposedStatus);

    /**
     * 写入系统计算的分解情况；不改 update_by/update_time，避免派生状态打乱按更新时间排序的列表。
     *
     * @param agreementIds 协议ID
     * @param decomposeStatus 分解情况编码
     * @return 数据库影响行数
     */
    int updateDecomposeStatusByIds(@Param("agreementIds") List<Long> agreementIds,
        @Param("decomposeStatus") String decomposeStatus);
}
