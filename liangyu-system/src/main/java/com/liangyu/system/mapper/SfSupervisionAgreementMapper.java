package com.liangyu.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.liangyu.system.domain.SfSupervisionAgreement;

/**
 * 监造协议台账 Mapper。
 *
 * 功能职责：提供监造协议台账的查询、新增、修改、删除和唯一口径查询。
 * 输入：台账实体、台账ID、厂内工号及容量或ID数组。
 * 输出：台账实体、台账列表或数据库影响行数。
 * 约束：不在 Mapper 层处理导入、字典和风险业务规则。
 *
 * @author codex
 */
public interface SfSupervisionAgreementMapper
{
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
     * 根据厂内工号及容量查询监造协议台账。
     *
     * @param factoryJobNoCapacity 厂内工号及容量
     * @return 监造协议台账
     */
    SfSupervisionAgreement selectSupervisionAgreementByFactoryJobNoCapacity(String factoryJobNoCapacity);

    /**
     * 根据厂内工号及容量查询包含软删状态的台账，用于恢复和唯一校验。
     *
     * @param factoryJobNoCapacity 厂内工号及容量
     * @return 监造协议台账
     */
    SfSupervisionAgreement selectSupervisionAgreementByFactoryJobNoCapacityForRestore(String factoryJobNoCapacity);

    /**
     * 批量按厂内工号及容量查询监造协议台账。
     *
     * @param factoryJobNoCapacityList 厂内工号及容量列表
     * @return 监造协议台账列表
     */
    List<SfSupervisionAgreement> selectSupervisionAgreementByFactoryJobNoCapacityList(List<String> factoryJobNoCapacityList);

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
     * 恢复软删除台账并更新业务内容。
     *
     * @param agreement 监造协议台账
     * @return 数据库影响行数
     */
    int restoreSupervisionAgreement(SfSupervisionAgreement agreement);

    /**
     * 批量删除监造协议台账。
     *
     * @param agreementIds 台账ID数组
     * @return 数据库影响行数
     */
    int softDeleteSupervisionAgreementByIds(@Param("agreementIds") Long[] agreementIds,
        @Param("updateBy") String updateBy);
}
