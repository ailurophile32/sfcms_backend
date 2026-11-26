package com.liangyu.system.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.text.BusinessTextNormalizer;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.SfSupplierWitnessPlan;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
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
    @Autowired private ISfSupplierWitnessPlanService plans;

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
        JSONObject data = form.getJSONObject("data");
        // 中核部件只取正文“零部件名称”，不回退到物料名称或计划摘要。
        String componentName = cgn ? source.getSubject()
                : StringUtils.trimToEmpty(data == null ? null : data.getString("componentName"));
        JSONArray rows = form.getJSONArray(cgn ? "processRows" : "qualityRows");
        List<JSONObject> result = new ArrayList<>();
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
            for (String type : types)
            {
                JSONObject point = new JSONObject();
                point.put("sourceRowKey", (cgn ? "processRows:" : "qualityRows:") + i + ":" + (cgn ? "II:" : "B:") + type
                        + ":unmatched");
                point.put("serialNo", com.liangyu.system.utils.NuclearWitnessSequence.text(row.getString("no")));
                point.put("sourcePointType", type);
                point.put("sourcePointName", cgn ? "II" : "B");
                point.put("nuclearPlanRevision", source.getRevision());
                point.put("procedure", procedure);
                // 供方见证点直接沿用质量计划原文，不关联模板或业务字典。
                point.put("witnessPoint", procedure);
                point.put("witnessPointLabel", procedure);
                point.put("witnessPointOrigin", "quality-plan-text");
                // 沿用既有原文快照契约，供方保存据此验证来源而不要求字典编码。
                point.put("matchStatus", "unmatched");
                point.put("componentName", componentName);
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
            for (String job : jobs)
            {
                SfSupplierWitnessPlan plan = new SfSupplierWitnessPlan();
                plan.setSourcePlanId(source.getPlanId()); plan.setSourceRowKey(key);
                plan.setSerialNo(point.getString("serialNo"));
                plan.setJobNo(job); plan.setProjectName(source.getProjectName());
                plan.setIsNuclear(1); plan.setComponentName(point.getString("componentName"));
                plan.setWitnessPoint(point.getString("witnessPoint"));
                plan.setWitnessPointLabel(point.getString("witnessPointLabel"));
                plan.setNoticeDays(0); plan.setRemark(point.getString("remark"));
                JSONObject snapshot = new JSONObject(point);
                snapshot.put("planId", source.getPlanId()); snapshot.put("planNo", source.getPlanNo());
                snapshot.put("revision", source.getRevision());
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
                throw new ServiceException("来源质量计划缺少部件名称或见证点，请完善后重新预览");
            // items仅选择工号和来源行；只读字段全部使用服务端重建值，不能被客户端覆盖。
            count += plans.insert(plan, operator, userId, request.isConfirmDuplicate());
        }
        return count;
    }
}
