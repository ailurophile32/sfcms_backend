package com.liangyu.system.service;

import java.util.List;
import java.util.Map;
import com.liangyu.system.domain.SfSupervisionAgreement;

/**
 * 监造协议台账 Service。
 *
 * 功能职责：封装监造协议台账的查询、保存、删除、导入和后续业务风险识别。
 * 输入：页面表单、筛选条件、Excel 解析结果、厂内工号列表和当前操作人。
 * 输出：台账数据、数据库影响行数、导入结果或风险识别结果。
 * 约束：厂内工号及容量必须保持唯一，字典项只允许使用启用值。
 *
 * @author codex
 */
public interface ISfSupervisionAgreementService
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
    int deleteSupervisionAgreementByIds(Long[] agreementIds, String operName);

    /**
     * 导入监造协议台账。
     *
     * @param agreementList Excel 解析后的台账列表
     * @param operName 操作人
     * @return 导入结果
     */
    Map<String, Object> importSupervisionAgreement(List<SfSupervisionAgreement> agreementList, String operName);

    /**
     * 批量识别厂内工号协议风险。
     *
     * @param factoryJobNoCapacityList 厂内工号及容量列表
     * @return 风险识别结果
     */
    List<Map<String, Object>> selectAgreementRisks(List<String> factoryJobNoCapacityList);

    /**
     * 检查厂内工号及容量是否唯一。
     *
     * @param agreement 待检查台账
     * @return true 表示唯一，false 表示重复
     */
    boolean checkFactoryJobNoCapacityUnique(SfSupervisionAgreement agreement);
}
