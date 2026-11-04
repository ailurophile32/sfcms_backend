package com.liangyu.system.service.impl;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SysFormCode;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.mapper.SysFormCodeMapper;
import com.liangyu.system.service.ISysFormCodeService;
import com.liangyu.system.utils.FormCodeUtils;

@Service
public class SysFormCodeServiceImpl implements ISysFormCodeService
{
    private static final String STATUS_ENABLED = "0";
    private static final String STATUS_DISABLED = "1";
    private static final String DEL_FLAG_NORMAL = "0";
    private static final String DEFAULT_RESET_CYCLE = "不重置";
    @Autowired
    private SysFormCodeMapper formCodeMapper;

    @Override
    public List<SysFormCode> selectFormCodeList(SysFormCode formCode)
    {
        normalizeQuery(formCode);
        List<SysFormCode> list = formCodeMapper.selectFormCodeList(formCode);
        for (SysFormCode item : list)
        {
            fillFormTypeName(item);
            item.setNextCodePreview(preview(item));
        }
        return list;
    }

    @Override
    public SysFormCode selectFormCodeById(Long ruleId)
    {
        SysFormCode formCode = formCodeMapper.selectFormCodeById(ruleId);
        if (formCode != null)
        {
            fillFormTypeName(formCode);
            formCode.setNextCodePreview(preview(formCode));
        }
        return formCode;
    }

    @Override
    public List<Map<String, Object>> selectFormTypeOptions()
    {
        List<Map<String, Object>> options = new ArrayList<>();
        for (BusinessFormKey form : BusinessFormKey.values())
        {
            Map<String, Object> option = new LinkedHashMap<>();
            option.put("label", form.formName());
            option.put("value", form.code());
            options.add(option);
        }
        return options;
    }

    @Override
    public int insertFormCode(SysFormCode formCode)
    {
        checkFormCodeBody(formCode);
        normalize(formCode);
        validate(formCode);
        formCode.setDelFlag(DEL_FLAG_NORMAL);
        formCode.setCurrentPeriod(FormCodeUtils.period(formCode.getResetCycle(), LocalDate.now()));
        return formCodeMapper.insertFormCode(formCode);
    }

    @Override
    public int updateFormCode(SysFormCode formCode)
    {
        checkFormCodeBody(formCode);
        normalize(formCode);
        if (formCode.getRuleId() == null)
        {
            throw new ServiceException("规则ID不能为空");
        }
        validate(formCode);
        return formCodeMapper.updateFormCode(formCode);
    }

    @Override
    @Transactional
    public int updateFormCodeStatus(Long[] ruleIds, String status, String updateBy)
    {
        if (!STATUS_ENABLED.equals(status) && !STATUS_DISABLED.equals(status))
        {
            throw new ServiceException("状态不正确");
        }
        if (ruleIds == null || ruleIds.length == 0)
        {
            throw new ServiceException("请选择编码规则");
        }
        if (STATUS_ENABLED.equals(status))
        {
            for (Long ruleId : ruleIds)
            {
                SysFormCode formCode = formCodeMapper.selectFormCodeById(ruleId);
                if (formCode == null)
                {
                    throw new ServiceException("编码规则不存在");
                }
                checkEnabledConflict(formCode);
            }
        }
        return formCodeMapper.updateFormCodeStatus(ruleIds, status, updateBy);
    }

    @Override
    public int deleteFormCodeByIds(Long[] ruleIds)
    {
        if (ruleIds == null || ruleIds.length == 0)
        {
            throw new ServiceException("请选择编码规则");
        }
        for (Long ruleId : ruleIds)
        {
            SysFormCode formCode = formCodeMapper.selectFormCodeById(ruleId);
            if (formCode != null && STATUS_ENABLED.equals(formCode.getStatus()))
            {
                throw new ServiceException("请先停用规则后再删除");
            }
        }
        return formCodeMapper.deleteFormCodeByIds(ruleIds);
    }

    @Override
    public String preview(SysFormCode formCode)
    {
        checkFormCodeBody(formCode);
        normalizeSequence(formCode);
        return FormCodeUtils.render(formCode.getTemplate(), formCode.getPrefix(), formCode.getSeqLength(),
                formCode.getCurrentSeq(), LocalDate.now());
    }

    @Override
    @Transactional
    public String nextCode(Integer formType, String updateBy)
    {
        return nextCodes(formType, 1, updateBy).get(0);
    }

    /** 批量分配只锁定并更新一次当前规则，沿用单条取号的周期重置与渲染规则。 */
    @Override
    @Transactional
    public List<String> nextCodes(Integer formType, int count, String updateBy)
    {
        if (formType == null)
        {
            throw new ServiceException("表单类型不能为空");
        }
        if (count < 1) throw new ServiceException("编码数量必须大于0");
        SysFormCode formCode = formCodeMapper.selectEnabledFormCodeByFormTypeForUpdate(normalizeFormType(formType));
        if (formCode == null)
        {
            throw new ServiceException("未找到启用的表单编码规则");
        }
        normalizeSequence(formCode);
        // 取得行锁后确定本次分配日期，整批遵守同一重置周期，不跨请求缓存规则或流水号。
        LocalDate allocationDate = LocalDate.now();
        String period = FormCodeUtils.period(formCode.getResetCycle(), allocationDate);
        Long sequence = formCode.getCurrentSeq();
        if (!period.equals(formCode.getCurrentPeriod()))
        {
            sequence = formCode.getStartSeq();
            formCode.setCurrentPeriod(period);
        }
        List<String> codes = new ArrayList<>(count);
        for (int index = 0; index < count; index++)
            codes.add(FormCodeUtils.render(formCode.getTemplate(), formCode.getPrefix(), formCode.getSeqLength(),
                    Math.addExact(sequence, index), allocationDate));
        formCode.setCurrentSeq(Math.addExact(sequence, count));
        formCode.setUpdateBy(updateBy);
        formCodeMapper.updateFormCode(formCode);
        return codes;
    }

    private void normalizeQuery(SysFormCode formCode)
    {
        if (formCode == null)
        {
            return;
        }
        formCode.setRuleCode(trimToNull(formCode.getRuleCode()));
        formCode.setRuleName(trimToNull(formCode.getRuleName()));
        formCode.setFormType(normalizeFormType(formCode.getFormType()));
        formCode.setTemplate(trimToNull(formCode.getTemplate()));
        formCode.setResetCycle(trimToNull(formCode.getResetCycle()));
        formCode.setStatus(trimToNull(formCode.getStatus()));
        formCode.setFilter(trimToNull(formCode.getFilter()));
    }

    private void checkFormCodeBody(SysFormCode formCode)
    {
        if (formCode == null)
        {
            throw new ServiceException("请求参数不能为空");
        }
    }

    private void normalize(SysFormCode formCode)
    {
        formCode.setRuleCode(trim(formCode.getRuleCode()));
        formCode.setRuleName(trim(formCode.getRuleName()));
        formCode.setFormType(normalizeFormType(formCode.getFormType()));
        formCode.setTemplate(trim(formCode.getTemplate()));
        formCode.setPrefix(trim(formCode.getPrefix()));
        formCode.setResetCycle(StringUtils.isEmpty(formCode.getResetCycle()) ? DEFAULT_RESET_CYCLE : trim(formCode.getResetCycle()));
        formCode.setStatus(STATUS_DISABLED.equals(formCode.getStatus()) ? STATUS_DISABLED : STATUS_ENABLED);
        normalizeSequence(formCode);
    }

    private void normalizeSequence(SysFormCode formCode)
    {
        if (formCode.getSeqLength() == null || formCode.getSeqLength() < 1)
        {
            formCode.setSeqLength(4);
        }
        if (formCode.getStartSeq() == null || formCode.getStartSeq() < 1)
        {
            formCode.setStartSeq(1L);
        }
        if (formCode.getCurrentSeq() == null || formCode.getCurrentSeq() < 1)
        {
            formCode.setCurrentSeq(formCode.getStartSeq());
        }
    }

    private void validate(SysFormCode formCode)
    {
        if (!FormCodeUtils.isValidRuleCode(formCode.getRuleCode()))
        {
            throw new ServiceException("规则编码须为大写字母开头的3-32位标识");
        }
        if (StringUtils.isEmpty(formCode.getRuleName()))
        {
            throw new ServiceException("规则名称不能为空");
        }
        if (formCode.getFormType() == null || BusinessFormKey.fromCode(formCode.getFormType()) == null)
        {
            throw new ServiceException("表单类型不能为空");
        }
        if (!FormCodeUtils.hasSequenceVariable(formCode.getTemplate()))
        {
            throw new ServiceException("编码模板须包含 {SEQ} 或 {SEQ:n} 流水号变量");
        }
        SysFormCode sameCode = formCodeMapper.selectFormCodeByRuleCode(formCode.getRuleCode());
        if (sameCode != null && !sameCode.getRuleId().equals(formCode.getRuleId()))
        {
            throw new ServiceException("规则编码已存在");
        }
        if (STATUS_ENABLED.equals(formCode.getStatus()))
        {
            checkEnabledConflict(formCode);
        }
        try
        {
            preview(formCode);
        }
        catch (IllegalArgumentException e)
        {
            throw new ServiceException(e.getMessage());
        }
    }

    private void checkEnabledConflict(SysFormCode formCode)
    {
        SysFormCode conflict = formCodeMapper.selectEnabledFormCodeByFormType(formCode.getFormType(), formCode.getRuleId());
        if (conflict != null)
        {
            throw new ServiceException("「" + formCode.getFormType() + "」已有启用规则「" + conflict.getRuleName() + "」，请先停用后再启用本规则");
        }
    }

    private void fillFormTypeName(SysFormCode formCode)
    {
        if (formCode == null)
        {
            return;
        }
        BusinessFormKey businessForm = BusinessFormKey.fromCode(formCode.getFormType());
        formCode.setFormTypeName(businessForm == null ? null : businessForm.formName());
    }

    private String trim(String value)
    {
        return value == null ? null : value.trim();
    }

    private String trimToNull(String value)
    {
        String text = trim(value);
        return StringUtils.isEmpty(text) ? null : text;
    }

    private Integer normalizeFormType(Integer value)
    {
        if (value == null)
        {
            return null;
        }
        if (BusinessFormKey.fromCode(value) == null)
        {
            throw new ServiceException("表单类型不正确");
        }
        return value;
    }

}
