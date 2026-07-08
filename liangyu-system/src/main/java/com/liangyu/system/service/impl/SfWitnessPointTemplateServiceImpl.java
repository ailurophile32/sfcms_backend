package com.liangyu.system.service.impl;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.mapper.SfWitnessPointTemplateMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfWitnessPointTemplateService;

/**
 * 见证点模板明细 Service 实现。
 *
 * 功能职责：实现见证点模板明细查询、保存、删除和导入校验。
 * 输入：Controller 传入的页面表单、筛选条件、Excel 明细和当前操作人。
 * 输出：模板明细数据、数据库影响行数或导入结果提示。
 * 约束：产品类型、工区、部件名称和作业计划工序必须保持唯一；导入不自动写入数据字典。
 *
 * @author codex
 */
@Service
public class SfWitnessPointTemplateServiceImpl implements ISfWitnessPointTemplateService
{
    private static final int MIN_MATCH_OFFSET = -30;

    private static final int MAX_MATCH_OFFSET = 30;

    @Autowired
    private SfWitnessPointTemplateMapper templateMapper;

    @Autowired
    private ISfDictDataService dictDataService;

    /**
     * 查询见证点模板明细列表。
     *
     * @param template 查询条件
     * @return 见证点模板明细列表
     */
    @Override
    public List<SfWitnessPointTemplate> selectWitnessPointTemplateList(SfWitnessPointTemplate template)
    {
        return templateMapper.selectWitnessPointTemplateList(template);
    }

    /**
     * 根据ID查询见证点模板明细。
     *
     * @param templateId 模板明细ID
     * @return 见证点模板明细
     */
    @Override
    public SfWitnessPointTemplate selectWitnessPointTemplateById(Long templateId)
    {
        return templateMapper.selectWitnessPointTemplateById(templateId);
    }

    /**
     * 新增见证点模板明细。
     *
     * @param template 见证点模板明细
     * @return 数据库影响行数
     */
    @Override
    public int insertWitnessPointTemplate(SfWitnessPointTemplate template)
    {
        normalize(template);
        validateTemplate(template);
        if (!checkMatchKeyUnique(template))
        {
            throw new ServiceException("新增失败：产品类型、工区、部件名称和作业计划工序已存在");
        }
        template.setCreateTime(DateUtils.getNowDate());
        return templateMapper.insertWitnessPointTemplate(template);
    }

    /**
     * 修改见证点模板明细。
     *
     * @param template 见证点模板明细
     * @return 数据库影响行数
     */
    @Override
    public int updateWitnessPointTemplate(SfWitnessPointTemplate template)
    {
        normalize(template);
        validateTemplate(template);
        if (template.getTemplateId() != null)
        {
            assertTemplateNotReferenced(template.getTemplateId());
        }
        if (!checkMatchKeyUnique(template))
        {
            throw new ServiceException("修改失败：产品类型、工区、部件名称和作业计划工序已存在");
        }
        template.setUpdateTime(DateUtils.getNowDate());
        return templateMapper.updateWitnessPointTemplate(template);
    }

    /**
     * 批量删除见证点模板明细。
     *
     * @param templateIds 模板明细ID数组
     * @return 数据库影响行数
     */
    @Override
    public int deleteWitnessPointTemplateByIds(Long[] templateIds)
    {
        return templateMapper.deleteWitnessPointTemplateByIds(templateIds);
    }

    /**
     * 导入见证点模板明细。
     *
     * @param templateList Excel 解析后的模板明细列表
     * @param operName 操作人
     * @return 导入结果提示
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public String importWitnessPointTemplate(List<SfWitnessPointTemplate> templateList, String operName)
    {
        if (templateList == null || templateList.isEmpty())
        {
            throw new ServiceException("导入失败：模板明细不能为空");
        }
        Set<String> importMatchKeys = new HashSet<>();
        int rowNumber = 1;
        for (SfWitnessPointTemplate template : templateList)
        {
            rowNumber++;
            normalize(template);
            try
            {
                validateTemplate(template);
            }
            catch (ServiceException e)
            {
                throw new ServiceException("导入失败：第" + rowNumber + "行校验失败，" + e.getMessage());
            }
            String matchKey = buildMatchKey(template);
            if (!importMatchKeys.add(matchKey))
            {
                throw new ServiceException("导入失败：第" + rowNumber + "行存在重复唯一口径");
            }
            if (!checkMatchKeyUnique(template))
            {
                throw new ServiceException("导入失败：第" + rowNumber + "行唯一口径已存在");
            }
        }
        for (SfWitnessPointTemplate template : templateList)
        {
            template.setCreateBy(operName);
            template.setCreateTime(DateUtils.getNowDate());
            templateMapper.insertWitnessPointTemplate(template);
        }
        return "导入成功，共 " + templateList.size() + " 条";
    }

    /**
     * 检查唯一口径是否未被占用。
     *
     * @param template 待检查模板明细
     * @return true 表示唯一，false 表示重复
     */
    @Override
    public boolean checkMatchKeyUnique(SfWitnessPointTemplate template)
    {
        SfWitnessPointTemplate existed = templateMapper.selectWitnessPointTemplateByMatchKey(template);
        if (existed == null)
        {
            return true;
        }
        return template.getTemplateId() != null && template.getTemplateId().equals(existed.getTemplateId());
    }

    /**
     * 规范化输入字段，避免空值、首尾空格和默认值造成重复口径漏判。
     *
     * @param template 待规范化模板明细
     */
    private void normalize(SfWitnessPointTemplate template)
    {
        template.setProductType(StringUtils.trimToEmpty(template.getProductType()));
        template.setIsNuclear(StringUtils.defaultIfBlank(template.getIsNuclear(), "N"));
        template.setWorkArea(StringUtils.trimToEmpty(template.getWorkArea()));
        template.setComponentName(StringUtils.trimToEmpty(template.getComponentName()));
        template.setWitnessPoint(StringUtils.trimToEmpty(template.getWitnessPoint()));
        template.setPlanProcess(StringUtils.trimToEmpty(template.getPlanProcess()));
        if (template.getMatchOffset() == null)
        {
            template.setMatchOffset(0);
        }
        template.setStatus(StringUtils.defaultIfBlank(template.getStatus(), "0"));
    }

    /**
     * 校验模板明细必填项和匹配修正范围。
     *
     * @param template 待校验模板明细
     */
    private void validateTemplate(SfWitnessPointTemplate template)
    {
        if (StringUtils.isBlank(template.getProductType()))
        {
            throw new ServiceException("产品类型不能为空");
        }
        if (StringUtils.isBlank(template.getWorkArea()))
        {
            throw new ServiceException("工区不能为空");
        }
        // 校验 工区 (work_area) 字典项有效性 (menuId = 2001)
        String inputWorkArea = template.getWorkArea().trim();
        List<SfDictData> workAreas = dictDataService.selectDictDataByType(2001L, "work_area");
        SfDictData matchedWorkArea = null;
        if (workAreas != null)
        {
            for (SfDictData dict : workAreas)
            {
                if (inputWorkArea.equalsIgnoreCase(dict.getDictValue()) || inputWorkArea.equals(dict.getDictLabel()))
                {
                    matchedWorkArea = dict;
                    break;
                }
            }
        }
        if (matchedWorkArea == null)
        {
            throw new ServiceException("工区[" + inputWorkArea + "]在数据字典中不存在，请去数据字典进行维护");
        }
        if ("1".equals(matchedWorkArea.getStatus()))
        {
            throw new ServiceException("工区[" + inputWorkArea + "]在数据字典中已被停用，请去数据字典进行维护");
        }
        template.setWorkArea(matchedWorkArea.getDictValue());
        if (StringUtils.isBlank(template.getComponentName()))
        {
            throw new ServiceException("部件名称不能为空");
        }
        if (StringUtils.isBlank(template.getWitnessPoint()))
        {
            throw new ServiceException("见证点不能为空");
        }
        if (StringUtils.isBlank(template.getPlanProcess()))
        {
            throw new ServiceException("作业计划工序不能为空");
        }
        if (!"Y".equals(template.getIsNuclear()) && !"N".equals(template.getIsNuclear()))
        {
            throw new ServiceException("是否核电只能为 Y 或 N");
        }
        if (template.getMatchOffset() == null)
        {
            throw new ServiceException("匹配修正天数不能为空");
        }
        int offset = template.getMatchOffset();
        if (offset < MIN_MATCH_OFFSET || offset > MAX_MATCH_OFFSET)
        {
            throw new ServiceException("匹配修正天数应在" + MIN_MATCH_OFFSET + "至" + MAX_MATCH_OFFSET + "之间");
        }

        // 校验 见证点 (witness_point) 字典项有效性 (menuId = 2001)
        String inputWitness = template.getWitnessPoint().trim();
        List<SfDictData> witnessPoints = dictDataService.selectDictDataByType(2001L, "witness_point");
        SfDictData matchedWitness = null;
        if (witnessPoints != null)
        {
            for (SfDictData dict : witnessPoints)
            {
                if (inputWitness.equalsIgnoreCase(dict.getDictValue()) || inputWitness.equals(dict.getDictLabel()))
                {
                    matchedWitness = dict;
                    break;
                }
            }
        }
        if (matchedWitness == null)
        {
            throw new ServiceException("见证点[" + inputWitness + "]在数据字典中不存在，请去数据字典进行维护");
        }
        if ("1".equals(matchedWitness.getStatus()))
        {
            throw new ServiceException("见证点[" + inputWitness + "]在数据字典中已被停用，请去数据字典进行维护");
        }
        template.setWitnessPoint(matchedWitness.getDictValue());

        // 校验 作业计划工序 (plan_process) 字典项有效性 (menuId = 2001)
        String inputProcess = template.getPlanProcess().trim();
        List<SfDictData> planProcesses = dictDataService.selectDictDataByType(2001L, "plan_process");
        SfDictData matchedProcess = null;
        if (planProcesses != null)
        {
            for (SfDictData dict : planProcesses)
            {
                if (inputProcess.equalsIgnoreCase(dict.getDictValue()) || inputProcess.equals(dict.getDictLabel()))
                {
                    matchedProcess = dict;
                    break;
                }
            }
        }
        if (matchedProcess == null)
        {
            throw new ServiceException("作业计划工序[" + inputProcess + "]在数据字典中不存在，请去数据字典进行维护");
        }
        if ("1".equals(matchedProcess.getStatus()))
        {
            throw new ServiceException("作业计划工序[" + inputProcess + "]在数据字典中已被停用，请去数据字典进行维护");
        }
        template.setPlanProcess(matchedProcess.getDictValue());
    }

    /**
     * 生成唯一口径字符串，用于导入文件内重复判断。
     *
     * @param template 模板明细
     * @return 唯一口径字符串
     */
    private String buildMatchKey(SfWitnessPointTemplate template)
    {
        return template.getProductType() + "|" + template.getWorkArea() + "|" + template.getComponentName() + "|"
            + template.getPlanProcess();
    }

    /**
     * 断言模板明细未被厂内见证计划引用。
     *
     * 输入：模板明细ID。
     * 输出：无返回；被引用时抛出业务异常。
     * 约束：ponytail: 当前厂内见证计划引用表尚未落地，后续接入时在此补充真实查询。
     */
    private void assertTemplateNotReferenced(Long templateId)
    {
    }
}
