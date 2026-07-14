package com.liangyu.system.service.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfSupervisionAgreement;
import com.liangyu.system.mapper.SfSupervisionAgreementMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfSupervisionAgreementService;

/**
 * 监造协议台账 Service 实现。
 *
 * 功能职责：实现监造协议台账查询、保存、删除、导入校验和协议风险识别。
 * 输入：Controller 传入的页面表单、筛选条件、Excel 明细、厂内工号列表和当前操作人。
 * 输出：台账数据、数据库影响行数、导入结果或风险识别结果。
 * 约束：厂内工号及容量必须保持唯一，协议状态和监理方非空时必须来自启用业务字典。
 * 提醒触发扩展点：本实现不包含真实提醒触发逻辑。待通知设置、通知待办、厂内/供方见证计划模块落地后，
 * 在见证计划创建或下达流程中调用 selectAgreementRisks 识别风险，按通知配置发送待办并回写 remind_status。
 *
 * @author codex
 */
@Service
public class SfSupervisionAgreementServiceImpl implements ISfSupervisionAgreementService
{
    private static final Long SUPERVISION_AGREEMENT_MENU_ID = 2010L;

    private static final String AGREEMENT_STATUS_DICT = "agreement_status";

    private static final String SUPERVISOR_PARTY_DICT = "supervisor_party";

    private static final String DECOMPOSE_STATUS_DICT = "sf_decompose_status";

    private static final int NO_SUPERVISION_STATUS = 3;
    private static final String AGREEMENT_RISK_STATUS_DICT = "sf_agreement_risk_status";


    private static final Set<Integer> RISK_STATUSES = Set.of(1, 2);

    @Autowired
    private SfSupervisionAgreementMapper agreementMapper;

    @Autowired
    private ISfDictDataService dictDataService;

    /**
     * 查询监造协议台账列表。
     *
     * @param agreement 查询条件
     * @return 监造协议台账列表
     */
    @Override
    public List<SfSupervisionAgreement> selectSupervisionAgreementList(SfSupervisionAgreement agreement)
    {
        return agreementMapper.selectSupervisionAgreementList(agreement);
    }

    /**
     * 根据ID查询监造协议台账。
     *
     * @param agreementId 台账ID
     * @return 监造协议台账
     */
    @Override
    public SfSupervisionAgreement selectSupervisionAgreementById(Long agreementId)
    {
        return agreementMapper.selectSupervisionAgreementById(agreementId);
    }

    /**
     * 新增监造协议台账。
     *
     * @param agreement 监造协议台账
     * @return 数据库影响行数
     */
    @Override
    public int insertSupervisionAgreement(SfSupervisionAgreement agreement)
    {
        normalize(agreement);
        validateAgreement(agreement, new HashMap<>());
        SfSupervisionAgreement existed = agreementMapper
            .selectSupervisionAgreementByFactoryJobNoCapacityForRestore(agreement.getFactoryJobNoCapacity());
        if (existed != null && "0".equals(existed.getDelFlag()))
        {
            throw new ServiceException("新增失败：厂内工号及容量已存在");
        }
        if (existed != null)
        {
            agreement.setAgreementId(existed.getAgreementId());
            preserveAttachments(agreement, existed);
            agreement.setUpdateBy(agreement.getCreateBy());
            return agreementMapper.restoreSupervisionAgreement(agreement);
        }
        agreement.setCreateTime(DateUtils.getNowDate());
        return agreementMapper.insertSupervisionAgreement(agreement);
    }

    /**
     * 修改监造协议台账。
     *
     * @param agreement 监造协议台账
     * @return 数据库影响行数
     */
    @Override
    public int updateSupervisionAgreement(SfSupervisionAgreement agreement)
    {
        normalize(agreement);
        validateAgreement(agreement, new HashMap<>());
        if (!checkFactoryJobNoCapacityUnique(agreement))
        {
            throw new ServiceException("修改失败：厂内工号及容量已存在");
        }
        agreement.setUpdateTime(DateUtils.getNowDate());
        return agreementMapper.updateSupervisionAgreement(agreement);
    }

    /**
     * 批量删除监造协议台账。
     *
     * @param agreementIds 台账ID数组
     * @return 数据库影响行数
     */
    @Override
    public int deleteSupervisionAgreementByIds(Long[] agreementIds, String operName)
    {
        if (agreementIds == null || agreementIds.length == 0)
        {
            throw new ServiceException("请选择要删除的监造协议台账");
        }
        return agreementMapper.softDeleteSupervisionAgreementByIds(agreementIds, operName);
    }

    /**
     * 导入监造协议台账。
     *
     * @param agreementList Excel 解析后的台账列表
     * @param operName 操作人
     * @return 导入结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importSupervisionAgreement(List<SfSupervisionAgreement> agreementList, String operName)
    {
        if (agreementList == null || agreementList.isEmpty())
        {
            throw new ServiceException("导入失败：监造协议台账不能为空");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        Set<String> importKeys = new HashSet<>();
        Map<String, List<SfDictData>> dictCache = new HashMap<>();

        int rowNumber = 1;
        for (SfSupervisionAgreement agreement : agreementList)
        {
            rowNumber++;
            try
            {
                normalize(agreement);
                validateAgreement(agreement, dictCache);
                if (!importKeys.add(agreement.getFactoryJobNoCapacity()))
                {
                    errors.add("第" + rowNumber + "行：厂内工号及容量在导入文件中重复");
                }
                collectSupplementWarnings(agreement, rowNumber, warnings);
            }
            catch (ServiceException e)
            {
                errors.add("第" + rowNumber + "行：" + e.getMessage());
            }
        }

        result.put("total", agreementList.size());
        result.put("failed", errors.size());
        result.put("errors", errors);
        result.put("warnings", warnings);
        result.put("warningCount", warnings.size());
        if (!errors.isEmpty())
        {
            result.put("success", 0);
            result.put("inserted", 0);
            result.put("updated", 0);
            return result;
        }

        int inserted = 0;
        int updated = 0;
        for (SfSupervisionAgreement agreement : agreementList)
        {
            SfSupervisionAgreement existed = agreementMapper
                .selectSupervisionAgreementByFactoryJobNoCapacityForRestore(agreement.getFactoryJobNoCapacity());
            if (existed == null)
            {
                agreement.setCreateBy(operName);
                agreement.setCreateTime(DateUtils.getNowDate());
                agreementMapper.insertSupervisionAgreement(agreement);
                inserted++;
            }
            else
            {
                agreement.setAgreementId(existed.getAgreementId());
                preserveAttachments(agreement, existed);
                agreement.setUpdateBy(operName);
                agreement.setUpdateTime(DateUtils.getNowDate());
                if ("2".equals(existed.getDelFlag()))
                {
                    agreementMapper.restoreSupervisionAgreement(agreement);
                }
                else
                {
                    agreementMapper.updateSupervisionAgreement(agreement);
                }
                updated++;
            }
        }
        result.put("success", inserted + updated);
        result.put("inserted", inserted);
        result.put("updated", updated);
        return result;
    }

    /**
     * 批量识别厂内工号协议风险。
     *
     * @param factoryJobNoCapacityList 厂内工号及容量列表
     * @return 风险识别结果
     */
    @Override
    public List<Map<String, Object>> selectAgreementRisks(List<String> factoryJobNoCapacityList)
    {
        if (factoryJobNoCapacityList == null || factoryJobNoCapacityList.isEmpty())
        {
            return Collections.emptyList();
        }
        List<String> keys = factoryJobNoCapacityList.stream()
            .filter(StringUtils::isNotBlank)
            .map(StringUtils::trim)
            .distinct()
            .collect(Collectors.toList());
        if (keys.isEmpty())
        {
            return Collections.emptyList();
        }
        Map<String, SfSupervisionAgreement> agreements = agreementMapper
            .selectSupervisionAgreementByFactoryJobNoCapacityList(keys)
            .stream()
            .collect(Collectors.toMap(SfSupervisionAgreement::getFactoryJobNoCapacity, Function.identity()));

        Set<String> riskStatuses = selectRiskStatuses();
        List<Map<String, Object>> risks = new ArrayList<>();
        for (String key : keys)
        {
            risks.add(buildRiskResult(key, agreements.get(key), riskStatuses));
        }
        return risks;
    }

    /**
     * 检查厂内工号及容量是否唯一。
     *
     * @param agreement 待检查台账
     * @return true 表示唯一，false 表示重复
     */
    @Override
    public boolean checkFactoryJobNoCapacityUnique(SfSupervisionAgreement agreement)
    {
        SfSupervisionAgreement existed = agreementMapper
            .selectSupervisionAgreementByFactoryJobNoCapacityForRestore(agreement.getFactoryJobNoCapacity());
        if (existed == null)
        {
            return true;
        }
        return agreement.getAgreementId() != null && agreement.getAgreementId().equals(existed.getAgreementId());
    }

    /**
     * 导入和软删恢复不管理附件，空附件值沿用原台账引用。
     *
     * @param target 待保存台账
     * @param existed 原台账
     */
    private void preserveAttachments(SfSupervisionAgreement target, SfSupervisionAgreement existed)
    {
        if (StringUtils.isBlank(target.getAttachmentJson()))
        {
            target.setAttachmentJson(existed.getAttachmentJson());
        }
    }

    /**
     * 规范化输入字段，避免空值、首尾空格和默认值导致保存或导入结果不一致。
     *
     * @param agreement 待规范化台账
     */
    private void normalize(SfSupervisionAgreement agreement)
    {
        agreement.setFactoryJobNoCapacity(StringUtils.trimToEmpty(agreement.getFactoryJobNoCapacity()));
        agreement.setProjectName(StringUtils.trimToEmpty(agreement.getProjectName()));
        agreement.setSupervisorParty(StringUtils.trimToEmpty(agreement.getSupervisorParty()));
        agreement.setSupervisors(StringUtils.trimToEmpty(agreement.getSupervisors()));
        agreement.setDecomposeStatus(StringUtils.defaultIfBlank(agreement.getDecomposeStatus(), "0"));
        agreement.setOwnerNames(StringUtils.trimToEmpty(agreement.getOwnerNames()));
        agreement.setHasAbWitness(StringUtils.defaultIfBlank(agreement.getHasAbWitness(), "N"));
        agreement.setFocusContent(StringUtils.trimToEmpty(agreement.getFocusContent()));
        agreement.setSourceFileName(StringUtils.trimToEmpty(agreement.getSourceFileName()));
        agreement.setRemindStatus(StringUtils.defaultIfBlank(agreement.getRemindStatus(), "0"));
        if (agreement.getInternalWitnessCount() != null && agreement.getInternalWitnessCount() < 0)
        {
            throw new ServiceException("厂内见证点数不能小于0");
        }
        if (agreement.getSupplierWitnessCount() != null && agreement.getSupplierWitnessCount() < 0)
        {
            throw new ServiceException("供方见证点数不能小于0");
        }
    }

    /**
     * 校验台账必填、枚举和字典项。
     *
     * @param agreement 待校验台账
     * @param dictCache 字典缓存
     */
    private void validateAgreement(SfSupervisionAgreement agreement, Map<String, List<SfDictData>> dictCache)
    {
        if (StringUtils.isBlank(agreement.getFactoryJobNoCapacity()))
        {
            throw new ServiceException("厂内工号及容量不能为空");
        }
        if (StringUtils.isBlank(agreement.getProjectName()))
        {
            throw new ServiceException("项目名称不能为空");
        }
        agreement.setAgreementStatus(matchAgreementStatus(agreement.getAgreementStatus(), dictCache));
        agreement.setSupervisorParty(matchDictValue(SUPERVISOR_PARTY_DICT, agreement.getSupervisorParty(), "监理方", dictCache, true));
        agreement.setDecomposeStatus(matchDictValue(DECOMPOSE_STATUS_DICT, agreement.getDecomposeStatus(), "见证计划分解情况", dictCache, false));
        if (!"Y".equals(agreement.getHasAbWitness()) && !"N".equals(agreement.getHasAbWitness()))
        {
            throw new ServiceException("含A、B类见证点只能为 Y 或 N");
        }
        if (!"0".equals(agreement.getRemindStatus()) && !"1".equals(agreement.getRemindStatus())
            && !"2".equals(agreement.getRemindStatus()))
        {
            throw new ServiceException("提醒状态只能为0、1或2");
        }
    }

    /**
     * 匹配启用业务字典项，允许用户输入字典标签或存储值。
     *
     * @param dictType 字典类型
     * @param input 输入值
     * @param fieldName 字段名称
     * @param dictCache 字典缓存
     * @param allowBlank 是否允许空值
     * @return 标准字典存储值
     */
    private String matchDictValue(String dictType, String input, String fieldName, Map<String, List<SfDictData>> dictCache,
        boolean allowBlank)
    {
        String value = StringUtils.trimToEmpty(input);
        if (StringUtils.isBlank(value))
        {
            if (allowBlank)
            {
                return "";
            }
            throw new ServiceException(fieldName + "不能为空");
        }
        List<SfDictData> dictItems = dictCache.computeIfAbsent(dictType,
            key -> dictDataService.selectDictDataByType(SUPERVISION_AGREEMENT_MENU_ID, key));
        for (SfDictData dict : dictItems)
        {
            if (value.equals(dict.getDictValue()) || value.equals(dict.getDictLabel()))
            {
                return dict.getDictValue();
            }
        }
        throw new ServiceException(fieldName + "[" + value + "]在数据字典中不存在或已停用，请先维护有效字典项");
    }

    private Integer matchAgreementStatus(Integer input, Map<String, List<SfDictData>> dictCache)
    {
        if (input == null)
        {
            return null;
        }
        String value = String.valueOf(input);
        for (SfDictData dict : dictCache.computeIfAbsent(AGREEMENT_STATUS_DICT,
                key -> dictDataService.selectDictDataByType(SUPERVISION_AGREEMENT_MENU_ID, key)))
        {
            if (value.equals(dict.getDictValue()))
            {
                return input;
            }
        }
        throw new ServiceException("签订情况[" + value + "]在数据字典中不存在或已停用，请先维护有效字典项");
    }

    /**
     * 收集允许保存但需要用户补充的导入提示。
     *
     * @param agreement 台账行
     * @param rowNumber Excel 行号
     * @param warnings 提示列表
     */
    private void collectSupplementWarnings(SfSupervisionAgreement agreement, int rowNumber, List<String> warnings)
    {
        if (agreement.getAgreementStatus() == null)
        {
            warnings.add("第" + rowNumber + "行：签订情况为空，建议补充");
        }
        if (StringUtils.isBlank(agreement.getSupervisorParty()))
        {
            warnings.add("第" + rowNumber + "行：监理方为空，建议补充");
        }
    }

    /**
     * 查询启用的协议风险状态字典值。
     *
     * @return 协议风险状态值集合
     */
    private Set<String> selectRiskStatuses()
    {
        return dictDataService.selectDictDataByType(SUPERVISION_AGREEMENT_MENU_ID, AGREEMENT_RISK_STATUS_DICT)
            .stream()
            .map(SfDictData::getDictValue)
            .filter(StringUtils::isNotBlank)
            .collect(Collectors.toSet());
    }

    /**
     * 构造供后续模块使用的协议风险结果。
     *
     * @param factoryJobNoCapacity 厂内工号及容量
     * @param agreement 台账记录
     * @param riskStatuses 风险状态字典值集合
     * @return 风险结果
     */
    private Map<String, Object> buildRiskResult(String factoryJobNoCapacity, SfSupervisionAgreement agreement,
        Set<String> riskStatuses)
    {
        // 扩展点：下游模块依据 risk/riskReason 决定是否触发通知设置，并回写 remind_status。
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("factoryJobNoCapacity", factoryJobNoCapacity);
        result.put("exists", agreement != null);
        if (agreement == null)
        {
            result.put("risk", true);
            result.put("riskReason", "未维护监造协议台账");
            return result;
        }
        Integer status = agreement.getAgreementStatus();
        List<String> reasons = new ArrayList<>();
        if (status == null)
        {
            reasons.add("签订情况缺失");
        }
        if (riskStatuses.contains(status))
        {
            reasons.add("协议未完成签订");
        }
        if (!Integer.valueOf(NO_SUPERVISION_STATUS).equals(status) && StringUtils.isBlank(agreement.getSupervisorParty()))
        {
            reasons.add("监理方缺失");
        }
        result.put("agreementId", agreement.getAgreementId());
        result.put("projectName", agreement.getProjectName());
        result.put("agreementStatus", agreement.getAgreementStatus());
        result.put("supervisorParty", agreement.getSupervisorParty());
        result.put("supervisors", agreement.getSupervisors());
        result.put("risk", !reasons.isEmpty());
        result.put("riskReason", String.join("；", reasons));
        return result;
    }
}
