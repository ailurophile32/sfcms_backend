package com.liangyu.system.service;

import java.util.List;
import java.util.Map;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.system.domain.SfSupervisionAgreement;

/**
 * 监造协议台账 Service。
 *
 * 功能职责：封装监造协议台账的查询、保存、删除、导入和后续业务风险识别。
 * 输入：页面表单、筛选条件、Excel 解析结果、协议联合键列表和当前操作人。
 * 输出：台账数据、数据库影响行数、导入结果或风险识别结果。
 * 约束：厂内工号及容量和项目名称共同保持唯一，字典项只允许使用启用值。
 *
 * @author codex
 */
public interface ISfSupervisionAgreementService
{
    /**
     * 查询监造协议模块元数据。
     *
     * @return 字典类型和附件策略
     */
    Map<String, Object> selectSupervisionAgreementMeta();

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
     * @param overwriteExisting 是否覆盖已存在联合键
     * @param operName 操作人
     * @return 导入结果
     */
    Map<String, Object> importSupervisionAgreement(List<SfSupervisionAgreement> agreementList,
        boolean overwriteExisting, String operName);

    /**
     * 带 Excel 行列坐标上下文导入监造协议台账，用于生成字段级错误标注文件。
     *
     * @param agreementList Excel 解析后的台账列表
     * @param overwriteExisting 是否覆盖已存在联合键
     * @param operName 操作人
     * @param rowContexts 与 agreementList 顺序一致的 Excel 行列坐标
     * @return 导入结果
     */
    Map<String, Object> importSupervisionAgreement(List<SfSupervisionAgreement> agreementList,
        boolean overwriteExisting, String operName, List<ImportRowContext> rowContexts);

    /**
     * Excel 导入行坐标上下文，字段级错误标注通过列名反查原始列号。
     */
    record ImportRowContext(String sheetName, Integer rowNumber, Map<String, Integer> columns)
    {
        public Integer columnIndex(String columnName)
        {
            return columns == null ? null : columns.get(String.valueOf(columnName).replaceAll("\\s+", ""));
        }
    }

    /**
     * 批量识别协议风险。
     *
     * @param agreementKeys 厂内工号及容量和项目名称联合键列表
     * @return 风险识别结果
     */
    List<Map<String, Object>> selectAgreementRisks(List<SfSupervisionAgreement> agreementKeys);

    /**
     * 检查厂内工号及容量和项目名称联合键是否唯一。
     *
     * @param agreement 待检查台账
     * @return true 表示唯一，false 表示重复
     */
    boolean checkBusinessKeyUnique(SfSupervisionAgreement agreement);

    /**
     * 校验待上传协议附件。
     *
     * @param file 待上传文件
     */
    void validateAttachmentFile(MultipartFile file);
}
