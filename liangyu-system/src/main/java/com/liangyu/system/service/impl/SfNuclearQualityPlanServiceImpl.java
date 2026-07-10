package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.service.ISfNuclearQualityPlanService;
import com.liangyu.system.service.ISysFormCodeService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class SfNuclearQualityPlanServiceImpl implements ISfNuclearQualityPlanService
{
    private static final String FORM_KEY = "nuclear_quality_plan";
    private static final int TEMPLATE_CGN = 0;
    private static final int TEMPLATE_CNNC = 1;
    private static final int STATUS_DRAFT = 0;
    private static final int STATUS_EDITING = 1;
    private static final int STATUS_APPROVING = 2;
    private static final int STATUS_COMPLETED = 3;
    private static final int STATUS_CLOSED = 4;

    @Autowired
    private SfNuclearQualityPlanMapper planMapper;

    @Autowired
    private ISysFormCodeService formCodeService;

    @Autowired
    private ISysWorkflowInstanceService workflowInstanceService;

    @Override
    public List<SfNuclearQualityPlan> selectNuclearQualityPlanList(SfNuclearQualityPlan plan)
    {
        normalizeQuery(plan);
        return planMapper.selectNuclearQualityPlanList(plan);
    }

    @Override
    public SfNuclearQualityPlan selectNuclearQualityPlanById(Long planId)
    {
        return requireExisting(planId);
    }

    @Override
    public JSONObject selectNuclearQualityPlanOptions()
    {
        JSONObject data = new JSONObject();
        data.put("templateOptions", optionArray(new Object[][] {
                { "广核", TEMPLATE_CGN },
                { "中核", TEMPLATE_CNNC }
        }));
        data.put("statusOptions", optionArray(new Object[][] {
                { "草稿", STATUS_DRAFT },
                { "编制中", STATUS_EDITING },
                { "审批中", STATUS_APPROVING },
                { "已完成", STATUS_COMPLETED },
                { "已关闭", STATUS_CLOSED }
        }));
        data.put("stageOptions", optionArray(new Object[][] {
                { "导入分发", 1 },
                { "工艺编制", 2 },
                { "工艺内部编审批", 3 },
                { "质控会签", 4 },
                { "完成", 5 }
        }));
        data.put("noticePointOptions", optionArray(new Object[][] {
                { "R", "R" },
                { "W", "W" },
                { "H", "H" }
        }));
        data.put("qualityControlPointOptions", optionArray(new Object[][] {
                { "R", "R" },
                { "W", "W" },
                { "H", "H" }
        }));
        data.put("qaGradeOptions", optionArray(new Object[][] {
                { "Q1", "Q1" },
                { "Q2", "Q2" },
                { "Q3", "Q3" },
                { "NA", "NA" }
        }));
        data.put("nuclearSafetyClassOptions", optionArray(new Object[][] {
                { "NC", "NC" },
                { "1E", "1E" },
                { "非核级", "非核级" }
        }));
        data.put("specGradeOptions", optionArray(new Object[][] {
                { "S1", "S1" },
                { "S2", "S2" },
                { "S3", "S3" },
                { "NA", "NA" }
        }));
        return data;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfNuclearQualityPlan insertNuclearQualityPlan(SfNuclearQualityPlan plan, String operName)
    {
        checkBody(plan);
        normalize(plan);
        if (StringUtils.isEmpty(plan.getPlanNo()))
        {
            plan.setPlanNo(formCodeService.nextCode(FORM_KEY, operName));
            normalize(plan);
        }
        plan.setStatus(STATUS_DRAFT);
        plan.setStage(plan.getStage() == null || plan.getStage() < 1 ? 1 : plan.getStage());
        plan.setDelFlag("0");
        plan.setCreateBy(operName);
        planMapper.insertNuclearQualityPlan(plan);
        return requireExisting(plan.getPlanId());
    }

    @Override
    public int updateNuclearQualityPlan(SfNuclearQualityPlan plan, String operName)
    {
        checkBody(plan);
        SfNuclearQualityPlan old = requireExisting(plan.getPlanId());
        if (isFinished(old))
        {
            throw new ServiceException("质量计划已完成，不能修改");
        }
        mergeStableFields(plan, old);
        normalize(plan);
        plan.setUpdateBy(operName);
        return planMapper.updateNuclearQualityPlan(plan);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfNuclearQualityPlan copyNuclearQualityPlan(Long planId, String operName)
    {
        SfNuclearQualityPlan old = requireExisting(planId);
        SfNuclearQualityPlan copy = new SfNuclearQualityPlan();
        copy.setTemplateType(old.getTemplateType());
        copy.setProjectName(old.getProjectName());
        copy.setPlanTitle(StringUtils.defaultString(old.getPlanTitle()) + " - 副本");
        copy.setSubject(old.getSubject());
        copy.setRevision(old.getRevision());
        String nextCode = formCodeService.nextCode(FORM_KEY, operName);
        copy.setPlanNo(nextCode);
        copy.setFormJson(copyFormJson(old, nextCode, copy.getPlanTitle()));
        copy.setAttachmentJson(old.getAttachmentJson());
        copy.setRemark(old.getRemark());
        return insertNuclearQualityPlan(copy, operName);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfNuclearQualityPlan submitNuclearQualityPlan(Long planId, SfNuclearQualityPlan plan, String operName)
    {
        SfNuclearQualityPlan current = saveIncoming(planId, plan, operName, true);
        int stage = current.getStage() == null ? 1 : current.getStage();
        JSONObject form = readForm(current.getFormJson());
        if (stage == 1)
        {
            validateProjectAndPlanNo(current);
            SysWorkflowInstance instance = workflowInstanceService.startWorkflowInstance(
                    FORM_KEY, String.valueOf(current.getPlanId()), current.getPlanNo(), operName);
            instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(), "submit", operName, operName);
            applyWorkflow(current, instance);
            current.setStage(2);
            current.setStatus(STATUS_EDITING);
        }
        else if (stage == 2)
        {
            validateProcessRows(current, form);
            SysWorkflowInstance instance = workflowInstanceService.advanceWorkflowInstance(
                    requireInstanceId(current), "submit", operName, operName);
            applyWorkflow(current, instance);
            current.setStage(3);
            current.setStatus(STATUS_APPROVING);
        }
        else if (stage == 3)
        {
            validateProcessReview(form);
            SysWorkflowInstance instance = workflowInstanceService.advanceWorkflowInstance(
                    requireInstanceId(current), "approve", operName, operName);
            applyWorkflow(current, instance);
            current.setStage(4);
            current.setStatus(STATUS_APPROVING);
        }
        else if (stage == 4)
        {
            validateQualityReview(form);
            SysWorkflowInstance instance = workflowInstanceService.advanceWorkflowInstance(
                    requireInstanceId(current), "approve", operName, operName);
            applyWorkflow(current, instance);
            current.setStage(5);
            current.setStatus(STATUS_COMPLETED);
        }
        else
        {
            throw new ServiceException("质量计划已完成，不能重复提交");
        }
        current.setUpdateBy(operName);
        planMapper.updateNuclearQualityPlan(current);
        return requireExisting(current.getPlanId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfNuclearQualityPlan rejectNuclearQualityPlan(Long planId, SfNuclearQualityPlan plan, String operName)
    {
        SfNuclearQualityPlan current = saveIncoming(planId, plan, operName, false);
        int stage = current.getStage() == null ? 1 : current.getStage();
        if (stage != 3 && stage != 4)
        {
            throw new ServiceException("当前节点不能退回");
        }
        SysWorkflowInstance instance = workflowInstanceService.rollbackWorkflowInstance(
                requireInstanceId(current), 1, "reject", operName, operName);
        applyWorkflow(current, instance);
        current.setStage(2);
        current.setStatus(STATUS_EDITING);
        current.setUpdateBy(operName);
        planMapper.updateNuclearQualityPlan(current);
        return requireExisting(current.getPlanId());
    }

    @Override
    public int deleteNuclearQualityPlanByIds(Long[] planIds)
    {
        if (planIds == null || planIds.length == 0)
        {
            throw new ServiceException("请选择要删除的质量计划");
        }
        return planMapper.deleteNuclearQualityPlanByIds(planIds);
    }

    @Override
    public JSONObject importProcessRows(MultipartFile file, Integer templateType)
    {
        Integer template = normalizeTemplate(templateType);
        validateImportFile(file);
        JSONArray rows = readImportRows(file, template);
        if (rows.isEmpty())
        {
            throw new ServiceException("导入失败：未识别到工序明细");
        }
        JSONObject result = new JSONObject();
        result.put("templateType", template);
        result.put(Integer.valueOf(TEMPLATE_CGN).equals(template) ? "processRows" : "qualityRows", rows);
        result.put("total", rows.size());
        result.put("fileName", file.getOriginalFilename());
        return result;
    }

    private SfNuclearQualityPlan saveIncoming(Long planId, SfNuclearQualityPlan incoming, String operName,
            boolean validateStageOne)
    {
        SfNuclearQualityPlan current = requireExisting(planId);
        if (isFinished(current))
        {
            throw new ServiceException("质量计划已完成，不能继续办理");
        }
        if (incoming != null)
        {
            incoming.setPlanId(planId);
            mergeStableFields(incoming, current);
            normalize(incoming);
            if (validateStageOne && (current.getStage() == null || current.getStage() == 1))
            {
                validateProjectAndPlanNo(incoming);
            }
            incoming.setUpdateBy(operName);
            planMapper.updateNuclearQualityPlan(incoming);
            current = requireExisting(planId);
        }
        return current;
    }

    private void mergeStableFields(SfNuclearQualityPlan target, SfNuclearQualityPlan old)
    {
        target.setStage(old.getStage());
        target.setStatus(old.getStatus());
        target.setWorkflowInstanceId(old.getWorkflowInstanceId());
        target.setCurrentNodeName(old.getCurrentNodeName());
        target.setCurrentAssigneeName(old.getCurrentAssigneeName());
        target.setDelFlag(old.getDelFlag());
        if (StringUtils.isEmpty(target.getPlanNo()))
        {
            target.setPlanNo(old.getPlanNo());
        }
    }

    private void normalizeQuery(SfNuclearQualityPlan plan)
    {
        if (plan == null)
        {
            return;
        }
        if (plan.getTemplateType() != null)
        {
            plan.setTemplateType(normalizeTemplate(plan.getTemplateType()));
        }
        validateStatus(plan.getStatus());
        plan.setProjectName(trimToNull(plan.getProjectName()));
        plan.setPlanNo(trimToNull(plan.getPlanNo()));
        plan.setFilter(trimToNull(plan.getFilter()));
    }

    private void normalize(SfNuclearQualityPlan plan)
    {
        plan.setTemplateType(normalizeTemplate(plan.getTemplateType()));
        JSONObject form = readForm(plan.getFormJson());
        JSONObject data = form.getJSONObject("data");
        if (data == null)
        {
            data = new JSONObject();
            form.put("data", data);
        }
        if (!StringUtils.isEmpty(plan.getPlanNo()))
        {
            data.put("qualityPlanNo", plan.getPlanNo());
            if (Integer.valueOf(TEMPLATE_CGN).equals(plan.getTemplateType()) && StringUtils.isEmpty(data.getString("internalFileNo")))
            {
                data.put("internalFileNo", plan.getPlanNo());
            }
            if (Integer.valueOf(TEMPLATE_CNNC).equals(plan.getTemplateType()))
            {
                if (StringUtils.isEmpty(data.getString("fileNo")))
                {
                    data.put("fileNo", plan.getPlanNo());
                }
                if (StringUtils.isEmpty(data.getString("internalNo")))
                {
                    data.put("internalNo", plan.getPlanNo());
                }
            }
        }
        plan.setProjectName(first(plan.getProjectName(), data.getString("projectName")));
        plan.setPlanTitle(first(plan.getPlanTitle(), data.getString("planTitle")));
        plan.setPlanNo(first(plan.getPlanNo(), data.getString("qualityPlanNo"), data.getString("internalFileNo"),
                data.getString("internalNo"), data.getString("fileNo")));
        plan.setSubject(Integer.valueOf(TEMPLATE_CGN).equals(plan.getTemplateType())
                ? first(plan.getSubject(), data.getString("process"))
                : first(plan.getSubject(), data.getString("materialName"), data.getString("partName"), data.getString("equipmentName")));
        plan.setRevision(Integer.valueOf(TEMPLATE_CGN).equals(plan.getTemplateType())
                ? first(plan.getRevision(), data.getString("qualityPlanRev"), data.getString("coverRev"))
                : first(plan.getRevision(), lastRevision(form), data.getString("rev")));
        plan.setFormJson(JSON.toJSONString(form));
        plan.setStatus(plan.getStatus() == null ? STATUS_DRAFT : plan.getStatus());
        validateStatus(plan.getStatus());
        plan.setStage(plan.getStage() == null ? 1 : plan.getStage());
        plan.setAttachmentJson(StringUtils.isEmpty(plan.getAttachmentJson()) ? "[]" : plan.getAttachmentJson());
    }

    private Integer normalizeTemplate(Integer value)
    {
        if (value == null)
        {
            return TEMPLATE_CGN;
        }
        if (value != TEMPLATE_CGN && value != TEMPLATE_CNNC)
        {
            throw new ServiceException("模板类型不正确");
        }
        return value;
    }

    private void validateStatus(Integer status)
    {
        if (status != null && (status < STATUS_DRAFT || status > STATUS_CLOSED))
        {
            throw new ServiceException("质量计划状态不正确");
        }
    }

    private void validateProjectAndPlanNo(SfNuclearQualityPlan plan)
    {
        if (StringUtils.isEmpty(plan.getProjectName()))
        {
            throw new ServiceException("请填写项目名称");
        }
        if (StringUtils.isEmpty(plan.getPlanNo()))
        {
            throw new ServiceException("请先填写质量计划编号");
        }
    }

    private void validateProcessRows(SfNuclearQualityPlan plan, JSONObject form)
    {
        JSONArray rows = Integer.valueOf(TEMPLATE_CGN).equals(plan.getTemplateType()) ? form.getJSONArray("processRows") : form.getJSONArray("qualityRows");
        if (rows == null)
        {
            throw new ServiceException("请至少填写一条工序/质量控制点");
        }
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            String text = Integer.valueOf(TEMPLATE_CGN).equals(plan.getTemplateType())
                    ? first(row.getString("desc"), row.getString("appDocNo"))
                    : first(row.getString("procedure"), row.getString("docNo"));
            if (!StringUtils.isEmpty(text))
            {
                return;
            }
        }
        throw new ServiceException("请至少填写一条工序/质量控制点");
    }

    private void validateProcessReview(JSONObject form)
    {
        JSONObject review = review(form);
        if (StringUtils.isEmpty(review.getString("checkedOpinion")) || StringUtils.isEmpty(review.getString("checkedBy")))
        {
            throw new ServiceException("请填写审核意见与审核人");
        }
        if (StringUtils.isEmpty(review.getString("approvedOpinion")) || StringUtils.isEmpty(review.getString("approvedBy")))
        {
            throw new ServiceException("请填写批准意见与批准人");
        }
        if (trim(review.getString("checkedBy")).equals(trim(review.getString("approvedBy"))))
        {
            throw new ServiceException("审核人与批准人须为不同人员");
        }
    }

    private void validateQualityReview(JSONObject form)
    {
        JSONObject review = review(form);
        if (StringUtils.isEmpty(review.getString("qcOpinion")) || StringUtils.isEmpty(review.getString("qcBy")))
        {
            throw new ServiceException("请填写质控会签意见与会签人");
        }
    }

    private JSONObject review(JSONObject form)
    {
        JSONObject review = form.getJSONObject("review");
        if (review == null)
        {
            throw new ServiceException("请填写评审意见");
        }
        return review;
    }

    private JSONObject readForm(String formJson)
    {
        if (StringUtils.isEmpty(formJson))
        {
            return new JSONObject();
        }
        try
        {
            return JSON.parseObject(formJson);
        }
        catch (Exception e)
        {
            throw new ServiceException("质量计划正文格式不正确");
        }
    }

    private void validateImportFile(MultipartFile file)
    {
        if (file == null || file.isEmpty())
        {
            throw new ServiceException("导入失败：请选择工艺 Excel 文件");
        }
        String fileName = StringUtils.defaultString(file.getOriginalFilename()).toLowerCase();
        if (!fileName.endsWith(".xlsx") && !fileName.endsWith(".xls") && !fileName.endsWith(".csv"))
        {
            throw new ServiceException("导入失败：仅支持 .xlsx / .xls / .csv 文件");
        }
    }

    private JSONArray readImportRows(MultipartFile file, Integer templateType)
    {
        String fileName = StringUtils.defaultString(file.getOriginalFilename()).toLowerCase();
        try
        {
            return fileName.endsWith(".csv") ? readCsvRows(file, templateType) : readWorkbookRows(file, templateType);
        }
        catch (ServiceException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            throw new ServiceException("导入失败：文件格式不支持或内容无法解析");
        }
    }

    private JSONArray readWorkbookRows(MultipartFile file, Integer templateType) throws Exception
    {
        try (InputStream inputStream = file.getInputStream(); Workbook workbook = WorkbookFactory.create(inputStream))
        {
            Sheet sheet = workbook.getSheetAt(0);
            Map<String, Integer> header = findImportHeader(sheet, templateType);
            return readRows(sheet, header, templateType);
        }
    }

    private JSONArray readCsvRows(MultipartFile file, Integer templateType) throws Exception
    {
        List<String[]> lines = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8)))
        {
            String line;
            while ((line = reader.readLine()) != null)
            {
                lines.add(splitCsvLine(line));
            }
        }
        Map<String, Integer> header = new HashMap<>();
        int headerRow = -1;
        for (int i = 0; i < Math.min(lines.size(), 20); i++)
        {
            header = findHeader(lines.get(i), templateType);
            if (isImportHeaderValid(header, templateType))
            {
                headerRow = i;
                break;
            }
        }
        if (headerRow < 0)
        {
            throw new ServiceException("导入失败：未找到工序明细表头");
        }
        JSONArray rows = new JSONArray();
        for (int i = headerRow + 1; i < lines.size(); i++)
        {
            JSONObject row = buildImportRow(lines.get(i), header, templateType);
            if (!isImportRowBlank(row, templateType))
            {
                row.put("no", String.valueOf(rows.size() + 1));
                rows.add(row);
            }
        }
        return rows;
    }

    private Map<String, Integer> findImportHeader(Sheet sheet, Integer templateType)
    {
        for (int i = 0; i <= Math.min(sheet.getLastRowNum(), 20); i++)
        {
            Row row = sheet.getRow(i);
            if (row == null)
            {
                continue;
            }
            Map<String, Integer> header = new HashMap<>();
            DataFormatter formatter = new DataFormatter();
            for (int j = 0; j < row.getLastCellNum(); j++)
            {
                putImportHeader(header, normalizeHeader(formatter.formatCellValue(row.getCell(j))), j, templateType);
            }
            if (isImportHeaderValid(header, templateType))
            {
                header.put("_row", i);
                return header;
            }
        }
        throw new ServiceException("导入失败：未找到工序明细表头");
    }

    private Map<String, Integer> findHeader(String[] cells, Integer templateType)
    {
        Map<String, Integer> header = new HashMap<>();
        for (int i = 0; i < cells.length; i++)
        {
            putImportHeader(header, normalizeHeader(cells[i]), i, templateType);
        }
        return header;
    }

    private void putImportHeader(Map<String, Integer> header, String text, int index, Integer templateType)
    {
        if (matches(text, "序号", "no"))
        {
            header.put("no", index);
        }
        if (Integer.valueOf(TEMPLATE_CGN).equals(templateType))
        {
            if (matches(text, "工序内容", "工序描述", "工序", "描述"))
            {
                header.put("desc", index);
            }
            else if (matches(text, "适用文件版本", "文件版本", "版次", "版本"))
            {
                header.put("appRev", index);
            }
            else if (matches(text, "适用文件编号", "适用文件", "文件编号"))
            {
                header.put("appDocNo", index);
            }
            else if (matches(text, "操作者", "操作人", "operator"))
            {
                header.put("operator", index);
            }
            else if (matches(text, "通知点", "控制点", "见证点"))
            {
                header.put("notification", index);
            }
            else if (matches(text, "上发厂代表", "一级见证", "见证i", "见证1"))
            {
                header.put("witnessI", index);
            }
            else if (matches(text, "客户方代表", "二级见证", "见证ii", "见证2"))
            {
                header.put("witnessII", index);
            }
            else if (matches(text, "记录报告号", "记录编号", "记录"))
            {
                header.put("recordNo", index);
            }
            else if (matches(text, "备注", "说明"))
            {
                header.put("annotation", index);
            }
            return;
        }
        if (matches(text, "工序名称", "工序内容", "工序描述", "工序", "质量控制点"))
        {
            header.put("procedure", index);
        }
        else if (matches(text, "文件版本", "版次", "版本"))
        {
            header.put("docRev", index);
        }
        else if (matches(text, "文件编号", "适用文件编号", "适用文件"))
        {
            header.put("docNo", index);
        }
        else if (matches(text, "a控制点", "a质量控制点", "甲方控制点", "甲方", "pointa"))
        {
            header.put("pointA", index);
        }
        else if (matches(text, "b控制点", "b质量控制点", "乙方控制点", "乙方", "pointb"))
        {
            header.put("pointB", index);
        }
        else if (matches(text, "c控制点", "c质量控制点", "丙方控制点", "丙方", "pointc"))
        {
            header.put("pointC", index);
        }
        else if (matches(text, "操作者", "操作人", "operator"))
        {
            header.put("operator", index);
        }
        else if (matches(text, "a实施", "实施情况a", "甲方实施", "impla"))
        {
            header.put("implA", index);
        }
        else if (matches(text, "b实施", "实施情况b", "乙方实施", "implb"))
        {
            header.put("implB", index);
        }
        else if (matches(text, "c实施", "实施情况c", "丙方实施", "implc"))
        {
            header.put("implC", index);
        }
        else if (matches(text, "记录编号", "记录"))
        {
            header.put("recordNo", index);
        }
        else if (matches(text, "备注", "说明"))
        {
            header.put("remark", index);
        }
    }

    private JSONArray readRows(Sheet sheet, Map<String, Integer> header, Integer templateType)
    {
        JSONArray rows = new JSONArray();
        int startRow = header.get("_row") + 1;
        for (int i = startRow; i <= sheet.getLastRowNum(); i++)
        {
            Row sheetRow = sheet.getRow(i);
            if (sheetRow == null)
            {
                continue;
            }
            JSONObject row = buildImportRow(sheetRow, header, templateType);
            if (!isImportRowBlank(row, templateType))
            {
                row.put("no", String.valueOf(rows.size() + 1));
                rows.add(row);
            }
        }
        return rows;
    }

    private JSONObject buildImportRow(Row sheetRow, Map<String, Integer> header, Integer templateType)
    {
        JSONObject row = new JSONObject();
        for (String key : importKeys(templateType))
        {
            row.put(key, readCell(sheetRow, header.get(key)));
        }
        return row;
    }

    private JSONObject buildImportRow(String[] cells, Map<String, Integer> header, Integer templateType)
    {
        JSONObject row = new JSONObject();
        for (String key : importKeys(templateType))
        {
            Integer index = header.get(key);
            row.put(key, index == null || index >= cells.length ? "" : trim(cells[index]));
        }
        return row;
    }

    private String[] importKeys(Integer templateType)
    {
        return Integer.valueOf(TEMPLATE_CGN).equals(templateType)
                ? new String[] { "no", "desc", "appDocNo", "appRev", "operator", "notification", "witnessI", "witnessII", "recordNo", "annotation" }
                : new String[] { "no", "procedure", "docNo", "docRev", "pointA", "pointB", "pointC", "operator", "implA", "implB", "implC", "recordNo", "remark" };
    }

    private boolean isImportHeaderValid(Map<String, Integer> header, Integer templateType)
    {
        return Integer.valueOf(TEMPLATE_CGN).equals(templateType) ? header.containsKey("desc") : header.containsKey("procedure");
    }

    private boolean isImportRowBlank(JSONObject row, Integer templateType)
    {
        return Integer.valueOf(TEMPLATE_CGN).equals(templateType)
                ? StringUtils.isAllBlank(row.getString("desc"), row.getString("appDocNo"))
                : StringUtils.isAllBlank(row.getString("procedure"), row.getString("docNo"));
    }

    private String readCell(Row row, Integer index)
    {
        if (index == null)
        {
            return "";
        }
        Cell cell = row.getCell(index);
        return cell == null ? "" : trim(new DataFormatter().formatCellValue(cell));
    }

    private String normalizeHeader(String text)
    {
        return StringUtils.defaultString(text).replace("\uFEFF", "").replaceAll("[\\s:：/\\\\（）()\\[\\]【】]", "").toLowerCase();
    }

    private boolean matches(String text, String... aliases)
    {
        for (String alias : aliases)
        {
            String normalized = normalizeHeader(alias);
            if (text.equals(normalized) || text.contains(normalized))
            {
                return true;
            }
        }
        return false;
    }

    private String[] splitCsvLine(String line)
    {
        List<String> cells = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++)
        {
            char c = line.charAt(i);
            if (c == '"')
            {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"')
                {
                    cell.append('"');
                    i++;
                }
                else
                {
                    quoted = !quoted;
                }
            }
            else if (c == ',' && !quoted)
            {
                cells.add(trim(cell.toString()));
                cell.setLength(0);
            }
            else
            {
                cell.append(c);
            }
        }
        cells.add(trim(cell.toString()).replace("\uFEFF", ""));
        return cells.toArray(new String[0]);
    }

    private String copyFormJson(SfNuclearQualityPlan old, String planNo, String planTitle)
    {
        JSONObject form = readForm(old.getFormJson());
        JSONObject data = form.getJSONObject("data");
        if (data == null)
        {
            data = new JSONObject();
            form.put("data", data);
        }
        data.put("planTitle", planTitle);
        data.put("qualityPlanNo", planNo);
        if (Integer.valueOf(TEMPLATE_CGN).equals(old.getTemplateType()))
        {
            data.put("internalFileNo", planNo);
        }
        else
        {
            data.put("fileNo", planNo);
            data.put("internalNo", planNo);
        }
        form.put("review", new JSONObject());
        return JSON.toJSONString(form);
    }

    private String lastRevision(JSONObject form)
    {
        JSONArray rows = form.getJSONArray("revisionRows");
        if (rows == null || rows.isEmpty())
        {
            return null;
        }
        JSONObject last = rows.getJSONObject(rows.size() - 1);
        return first(last.getString("rev"), last.getString("state"));
    }

    private void applyWorkflow(SfNuclearQualityPlan plan, SysWorkflowInstance instance)
    {
        plan.setWorkflowInstanceId(instance.getInstanceId());
        plan.setCurrentNodeName(instance.getCurrentNodeName());
        plan.setCurrentAssigneeName(instance.getCurrentAssigneeName());
    }

    private Long requireInstanceId(SfNuclearQualityPlan plan)
    {
        if (plan.getWorkflowInstanceId() == null)
        {
            throw new ServiceException("流程实例不存在，请重新分发");
        }
        return plan.getWorkflowInstanceId();
    }

    private SfNuclearQualityPlan requireExisting(Long planId)
    {
        if (planId == null)
        {
            throw new ServiceException("质量计划ID不能为空");
        }
        SfNuclearQualityPlan plan = planMapper.selectNuclearQualityPlanById(planId);
        if (plan == null)
        {
            throw new ServiceException("质量计划不存在");
        }
        return plan;
    }

    private JSONArray optionArray(Object[][] items)
    {
        JSONArray options = new JSONArray();
        if (items == null)
        {
            return options;
        }
        for (Object[] item : items)
        {
            JSONObject option = new JSONObject();
            option.put("label", item[0]);
            option.put("value", item[1]);
            options.add(option);
        }
        return options;
    }

    private boolean isFinished(SfNuclearQualityPlan plan)
    {
        return plan != null && (Integer.valueOf(STATUS_COMPLETED).equals(plan.getStatus())
                || (plan.getStage() != null && plan.getStage() >= 5));
    }

    private void checkBody(SfNuclearQualityPlan plan)
    {
        if (plan == null)
        {
            throw new ServiceException("请求参数不能为空");
        }
    }

    private String first(String... values)
    {
        if (values == null)
        {
            return null;
        }
        for (String value : values)
        {
            String text = trim(value);
            if (!StringUtils.isEmpty(text))
            {
                return text;
            }
        }
        return null;
    }

    private String trimToNull(String value)
    {
        String text = trim(value);
        return StringUtils.isEmpty(text) ? null : text;
    }

    private String trim(String value)
    {
        return value == null ? "" : value.trim();
    }
}
