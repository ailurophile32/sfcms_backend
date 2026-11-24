package com.liangyu.system.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.text.BusinessTextNormalizer;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.SfSupplierWitnessPlan;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.mapper.SysMenuMapper;
import com.liangyu.system.utils.NuclearQualityPlanRevision;
import com.liangyu.system.utils.OptionSearchUtils;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import lombok.Data;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 从供方质量计划生成供方见证计划；来源、版本、控制点均由服务端重查。 */
@Service
public class SupplierNuclearPlanSelectionService
{
    @Autowired private SfNuclearQualityPlanMapper nuclearMapper;
    @Autowired private SysMenuMapper menuMapper;
    @Autowired private ISfDictDataService dictionaries;
    @Autowired private ISfSupplierWitnessPlanService plans;
    @Autowired private com.liangyu.system.mapper.SfWitnessPointTemplateMapper templates;

    @Data
    public static class Request
    {
        private Long sourcePlanId;
        private List<String> sourceRowKeys;
        private List<String> jobNos;
        private List<SfSupplierWitnessPlan> items;
        private boolean confirmDuplicate;
    }

    public List<SfNuclearQualityPlan> options(String keyword, String projectName, Integer pageNum, Integer pageSize)
    {
        return nuclearMapper.selectSupplierNuclearOptions(OptionSearchUtils.normalizeKeyword(keyword), projectName,
                OptionSearchUtils.normalizePageSize(pageSize), OptionSearchUtils.pageOffset(pageNum, pageSize));
    }

    public List<Map<String, String>> jobOptions(String keyword, Integer pageNum, Integer pageSize)
    {
        return nuclearMapper.selectSupplierJobOptions(OptionSearchUtils.normalizeKeyword(keyword),
                OptionSearchUtils.normalizePageSize(pageSize), OptionSearchUtils.pageOffset(pageNum, pageSize));
    }

    private SfNuclearQualityPlan source(Long id, boolean lock)
    {
        SfNuclearQualityPlan plan = lock ? nuclearMapper.selectNuclearQualityPlanByIdForUpdate(id)
                : nuclearMapper.selectNuclearQualityPlanById(id);
        if (plan == null || !Integer.valueOf(1).equals(plan.getPlanScope())
                || !Integer.valueOf(3).equals(plan.getStatus()) || plan.getNextPlanId() != null)
            throw new ServiceException("请选择最新已入库的供方核电质量计划");
        return NuclearQualityPlanRevision.apply(plan);
    }

    public List<JSONObject> points(Long id)
    {
        return points(source(id, false));
    }

    private List<JSONObject> points(SfNuclearQualityPlan source)
    {
        JSONObject form = JSON.parseObject(source.getFormJson());
        boolean cgn = Integer.valueOf(0).equals(source.getTemplateType());
        JSONArray rows = form.getJSONArray(cgn ? "processRows" : "qualityRows");
        Map<String, String> processes = dictionary("plan_process");
        Map<String, String> witnesses = dictionary("witness_point");
        List<JSONObject> result = new ArrayList<>();
        Map<String, List<com.liangyu.system.domain.SfWitnessPointTemplate>> templateCache = new LinkedHashMap<>();
        String productType = StringUtils.trimToNull(source.getProductType());
        if (rows == null) return result;
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            String text = row.getString(cgn ? "notificationPoint2" : "pointB");
            if (text == null) continue;
            LinkedHashSet<String> types = new LinkedHashSet<>();
            for (char type : text.toUpperCase(java.util.Locale.ROOT).toCharArray())
                if (type == 'W' || type == 'H') types.add(String.valueOf(type));
            String procedure = StringUtils.trimToEmpty(row.getString(cgn ? "desc" : "procedure"));
            List<com.liangyu.system.domain.SfWitnessPointTemplate> matches = procedure == null || procedure.isBlank() ? List.of()
                    : templateCache.computeIfAbsent(procedure, value -> templates.selectNuclearTemplatesByProductTypeAndProcess(productType, value));
            List<com.liangyu.system.domain.SfWitnessPointTemplate> candidates = matches == null || matches.isEmpty()
                    ? java.util.Collections.singletonList(null) : matches;
            for (String type : types) for (var template : candidates)
            {
                JSONObject point = new JSONObject();
                point.put("sourceRowKey", (cgn ? "processRows:" : "qualityRows:") + i + ":" + (cgn ? "II:" : "B:") + type
                        + ":" + (template == null ? "unmatched" : template.getTemplateId()));
                point.put("serialNo", com.liangyu.system.utils.NuclearWitnessSequence.text(row.getString("no")));
                point.put("sourcePointType", type);
                point.put("sourcePointName", cgn ? "II" : "B");
                point.put("nuclearPlanRevision", source.getRevision());
                point.put("procedure", procedure);
                String process = template == null ? null : match(processes, template.getPlanProcessName());
                String witness = template == null ? procedure : match(witnesses, template.getWitnessPointName());
                point.put("planProcess", process);
                point.put("planProcessLabel", process == null ? null : processes.get(process));
                point.put("witnessPoint", witness);
                point.put("witnessPointLabel", template == null ? procedure : witness == null ? null : witnesses.get(witness));
                // 仅未匹配模板的来源点允许原文；已匹配但字典失效不能退回原文绕过校验。
                if (template == null) point.put("witnessPointOrigin", "quality-plan-text");
                point.put("componentName", template == null ? source.getSubject()
                        : StringUtils.defaultIfBlank(template.getComponentName(), source.getSubject()));
                point.put("templateId", template == null ? null : template.getTemplateId());
                point.put("matchStatus", template == null ? "unmatched" : "matched");
                point.put("sourceRow", row);
                String remark = row.getString(cgn ? "annotation" : "remark");
                if (!cgn && row.getString("pointC") != null && row.getString("pointC").matches(".*[WHwh].*"))
                    remark = (remark == null || remark.isBlank() ? "" : remark + "；") + "业主见证点";
                point.put("remark", remark);
                result.add(point);
            }
        }
        result.sort((a, b) -> com.liangyu.system.utils.NuclearWitnessSequence.compareForDisplay(a.getString("serialNo"), b.getString("serialNo")));
        return result;
    }

    private Map<String, String> dictionary(String type)
    {
        Long menuId = menuMapper.selectMenuIdByPermission("planManagement:supplierWitnessPlan:list");
        if (menuId == null) throw new ServiceException("供方见证计划菜单未配置");
        Map<String, String> result = new LinkedHashMap<>();
        for (SfDictData item : dictionaries.selectDictDataByType(menuId, type))
            if (StringUtils.isNotBlank(item.getDictValue()) && StringUtils.isNotBlank(item.getDictLabel()))
                result.put(item.getDictValue(), item.getDictLabel());
        return result;
    }

    private String match(Map<String, String> dictionary, String label)
    {
        if (label == null) return null;
        return dictionary.entrySet().stream().filter(entry -> label.trim().equalsIgnoreCase(entry.getValue().trim()))
                .map(Map.Entry::getKey).findFirst().orElse(null);
    }

    public List<SfSupplierWitnessPlan> preview(Request request)
    {
        return preview(request, source(requireRequest(request), false));
    }

    private Long requireRequest(Request request)
    {
        if (request == null || request.getSourcePlanId() == null) throw new ServiceException("请选择供方质量计划");
        return request.getSourcePlanId();
    }

    private List<SfSupplierWitnessPlan> preview(Request request, SfNuclearQualityPlan source)
    {
        if (request.getSourceRowKeys() == null || request.getSourceRowKeys().isEmpty()) throw new ServiceException("请选择见证点");
        if (request.getSourceRowKeys().size() > 1000) throw new ServiceException("一次最多选择1000个见证点");
        if (request.getJobNos() == null || request.getJobNos().isEmpty()) throw new ServiceException("请填写项目工号");
        if (request.getJobNos().size() > 100) throw new ServiceException("一次最多100个工号");
        List<String> jobs = request.getJobNos().stream().map(value -> value == null ? "" : value.trim()).distinct().toList();
        if (jobs.size() > 100 || jobs.stream().anyMatch(value -> value.isEmpty() || value.length() > 100))
            throw new ServiceException("工号必填且不能超过100个字符，一次最多100个工号");
        Map<String, JSONObject> points = new LinkedHashMap<>();
        points(source).forEach(point -> points.put(point.getString("sourceRowKey"), point));
        List<SfSupplierWitnessPlan> result = new ArrayList<>();
        for (String key : new LinkedHashSet<>(request.getSourceRowKeys()))
        {
            JSONObject point = points.get(key);
            if (point == null) throw new ServiceException("来源见证点已变化，请刷新后重新选择");
            if (point.getLong("templateId") != null)
            {
                List<String> invalid = new ArrayList<>();
                if (StringUtils.isBlank(point.getString("planProcess"))) invalid.add("作业计划工序字典");
                if (StringUtils.isBlank(point.getString("witnessPoint"))) invalid.add("见证点字典");
                if (!invalid.isEmpty()) throw new ServiceException("质量计划工序「" + point.getString("procedure")
                        + "」已匹配见证点模板（ID：" + point.getLong("templateId") + "），但"
                        + String.join("、", invalid) + "无有效映射，请维护模板或对应业务字典后刷新");
            }
            for (String job : jobs)
            {
                SfSupplierWitnessPlan plan = new SfSupplierWitnessPlan();
                plan.setSourcePlanId(source.getPlanId()); plan.setSourceRowKey(key);
                plan.setSerialNo(point.getString("serialNo"));
                plan.setJobNo(job); plan.setProjectName(source.getProjectName()); plan.setProductType(source.getProductType());
                plan.setIsNuclear(1); plan.setComponentName(point.getString("componentName"));
                plan.setPlanProcess(point.getString("planProcess")); plan.setWitnessPoint(point.getString("witnessPoint"));
                plan.setPlanProcessLabel(point.getString("planProcessLabel")); plan.setWitnessPointLabel(point.getString("witnessPointLabel"));
                plan.setNoticeDays(0); plan.setRemark(point.getString("remark"));
                JSONObject snapshot = new JSONObject(point);
                snapshot.put("planId", source.getPlanId()); snapshot.put("planNo", source.getPlanNo());
                snapshot.put("revision", source.getRevision()); snapshot.put("productType", source.getProductType());
                plan.setSourceSnapshotJson(snapshot.toJSONString());
                // 与实际插入使用相同文本规范化，预览显示即最终保存值；原始来源仍保留在快照中。
                BusinessTextNormalizer.normalizeBean(plan);
                if ("quality-plan-text".equals(point.getString("witnessPointOrigin"))) plan.setWitnessPointLabel(plan.getWitnessPoint());
                result.add(plan);
                if (result.size() > 1000) throw new ServiceException("一次最多生成1000条供方见证计划");
            }
        }
        result.sort((a, b) -> com.liangyu.system.utils.NuclearWitnessSequence.compareForDisplay(a.getSerialNo(), b.getSerialNo()));
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public int create(Request request, String operator, Long userId)
    {
        SfNuclearQualityPlan source = source(requireRequest(request), true);
        List<SfSupplierWitnessPlan> candidates = preview(request, source);
        if (request.getItems() == null || request.getItems().isEmpty()) throw new ServiceException("请勾选要创建的供方见证计划");
        Map<String, SfSupplierWitnessPlan> expected = new LinkedHashMap<>();
        candidates.forEach(plan -> expected.put(plan.getJobNo() + "\u001f" + plan.getSourceRowKey(), plan));
        int count = 0;
        List<SfSupplierWitnessPlan> inputs = new ArrayList<>(request.getItems());
        inputs.sort((a, b) -> {
            SfSupplierWitnessPlan left = a == null ? null : expected.get(a.getJobNo() + "\u001f" + a.getSourceRowKey());
            SfSupplierWitnessPlan right = b == null ? null : expected.get(b.getJobNo() + "\u001f" + b.getSourceRowKey());
            return com.liangyu.system.utils.NuclearWitnessSequence.compareForDisplay(left == null ? null : left.getSerialNo(), right == null ? null : right.getSerialNo());
        });
        for (SfSupplierWitnessPlan input : inputs)
        {
            if (input == null) throw new ServiceException("创建预览记录无效，请重新预览");
            SfSupplierWitnessPlan plan = expected.remove(input.getJobNo() + "\u001f" + input.getSourceRowKey());
            if (plan == null) throw new ServiceException("预览记录重复或与当前来源不一致，请重新预览");
            if (StringUtils.isBlank(plan.getComponentName()) || StringUtils.isBlank(plan.getWitnessPoint()))
                throw new ServiceException("来源质量计划缺少部件名称或工序，请完善后重新预览");
            // items仅选择工号和来源行；只读字段全部使用服务端重建值，不能被客户端覆盖。
            count += plans.insert(plan, operator, userId, request.isConfirmDuplicate());
        }
        return count;
    }
}
