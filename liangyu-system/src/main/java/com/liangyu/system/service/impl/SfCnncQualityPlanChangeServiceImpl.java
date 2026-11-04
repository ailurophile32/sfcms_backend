package com.liangyu.system.service.impl;

import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.utils.WorkflowNodeActions;

import com.liangyu.system.mapper.SysUserMapper;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.system.domain.SfCnncQualityPlanChange;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.utils.WorkflowHistoryRoundSupport;
import com.liangyu.system.utils.WorkflowBusinessFormAudit;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.SfCnncQualityPlanChangeCurrentViewExportRequest;
import com.liangyu.system.domain.vo.SfCnncQualityPlanChangeExportVo;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.CnncQualityPlanChangeStage;
import com.liangyu.system.enums.CnncQualityPlanChangeStatus;
import com.liangyu.system.enums.NuclearQualityPlanStatus;
import com.liangyu.system.enums.NuclearTemplateType;
import com.liangyu.system.enums.WorkflowAction;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.WorkflowNodeType;
import com.liangyu.system.enums.WorkflowSignMode;
import com.liangyu.system.mapper.SfCnncQualityPlanChangeMapper;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.service.ISfCnncQualityPlanChangeService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 中核质量计划变更单实现：从中核质量计划继承关键字段，并将节点流转委托通用工作流。
 * 业务状态和流程实例在同一事务推进，避免变更单与待办状态不一致。
 */
@Service
public class SfCnncQualityPlanChangeServiceImpl implements ISfCnncQualityPlanChangeService
{
    private static final Integer FORM_KEY = BusinessFormKey.CNNC_QUALITY_PLAN_CHANGE.code();
    private static final int TEMPLATE_CNNC = NuclearTemplateType.CNNC.getCode();
    private static final int SOURCE_STATUS_COMPLETED = NuclearQualityPlanStatus.COMPLETED.getCode();
    private static final int SOURCE_STATUS_CLOSED = NuclearQualityPlanStatus.CLOSED.getCode();
    private static final int SOURCE_STATUS_TERMINATED = NuclearQualityPlanStatus.TERMINATED.getCode();
    private static final int STATUS_DRAFT = CnncQualityPlanChangeStatus.DRAFT.getCode();
    private static final int STATUS_WAIT_REVIEW = CnncQualityPlanChangeStatus.WAIT_REVIEW.getCode();
    private static final int STATUS_WAIT_APPROVAL = CnncQualityPlanChangeStatus.WAIT_APPROVAL.getCode();
    private static final int STATUS_WAIT_SUPERVISION = CnncQualityPlanChangeStatus.WAIT_SUPERVISION.getCode();
    private static final int STATUS_APPROVED = CnncQualityPlanChangeStatus.APPROVED.getCode();
    private static final int STATUS_CLOSED = CnncQualityPlanChangeStatus.CLOSED.getCode();
    private static final int STATUS_TERMINATED = CnncQualityPlanChangeStatus.TERMINATED.getCode();
    private static final int STAGE_CHANGE_DRAFT = CnncQualityPlanChangeStage.CHANGE_DRAFT.getCode();
    private static final int STAGE_SUPPLIER_REVIEW = CnncQualityPlanChangeStage.SUPPLIER_REVIEW.getCode();
    private static final int STAGE_SUPPLIER_APPROVAL = CnncQualityPlanChangeStage.SUPPLIER_APPROVAL.getCode();
    private static final int STAGE_SUPERVISION_CONFIRM = CnncQualityPlanChangeStage.SUPERVISION_CONFIRM.getCode();
    private static final int STAGE_COMPLETED = CnncQualityPlanChangeStage.COMPLETED.getCode();
    private static final String NODE_CHANGE_DRAFT = "CHANGE_DRAFT";
    private static final String NODE_SUPPLIER_REVIEW = "SUPPLIER_REVIEW";
    private static final String NODE_SUPPLIER_APPROVAL = "SUPPLIER_APPROVAL";
    private static final String NODE_SUPERVISION_CONFIRM = "SUPERVISION_CONFIRM";

    @Autowired
    private CurrentViewExportColumnTitleResolver currentViewExportColumnTitleResolver;

    @Autowired
    private SysUserMapper auditUserMapper;

    @Autowired
    private SfCnncQualityPlanChangeMapper changeMapper;

    @Autowired
    private SfNuclearQualityPlanMapper sourcePlanMapper;

    @Autowired
    private ISysWorkflowInstanceService workflowInstanceService;

    public void setChangeMapper(SfCnncQualityPlanChangeMapper changeMapper)
    {
        this.changeMapper = changeMapper;
    }

    @Override
    public List<SfCnncQualityPlanChange> selectCnncQualityPlanChangeList(SfCnncQualityPlanChange change)
    {
        normalizeQuery(change);
        List<SfCnncQualityPlanChange> rows = changeMapper.selectCnncQualityPlanChangeList(change);
        workflowInstanceService.fillWorkflowListPermissions(FORM_KEY, rows, SecurityUtils.getUserId(),
                SfCnncQualityPlanChange::getWorkflowInstanceId,
                row -> CnncQualityPlanChangeStatus.terminalStatuses().contains(row.getStatus()),
                SfCnncQualityPlanChange::setCanOperate);
        return rows;
    }

    @Override
    public List<SfCnncQualityPlanChangeExportVo> selectCnncQualityPlanChangeExportList(
            SfCnncQualityPlanChange change)
    {
        List<SfCnncQualityPlanChangeExportVo> rows = new ArrayList<>();
        for (SfCnncQualityPlanChange item : selectCnncQualityPlanChangeList(change))
        {
            SfCnncQualityPlanChangeExportVo row = new SfCnncQualityPlanChangeExportVo();
            row.setChangeNo(item.getChangeNo());
            row.setQualityPlanName(item.getQualityPlanName());
            row.setQualityPlanNo(item.getQualityPlanNo());
            row.setVersion(item.getVersion());
            row.setStatus(statusLabel(item.getStatus()));
            row.setUpdateTime(item.getUpdateTime() == null ? item.getCreateTime() : item.getUpdateTime());
            rows.add(row);
        }
        return rows;
    }

    /**
     * 按中核质量计划变更单当前可见列导出全部匹配或所选记录。
     *
     * @param response HTTP响应
     * @param request 当前视图、范围、筛选和排序参数
     */
    @Override
    public void exportCurrentView(HttpServletResponse response,
            SfCnncQualityPlanChangeCurrentViewExportRequest request)
    {
        validateCurrentViewRequest(request);
        List<CurrentViewExcelExporter.Column<SfCnncQualityPlanChange>> columns = resolveCurrentViewColumns(
            request.getView().getColumns(), currentViewRegistry());
        columns = currentViewExportColumnTitleResolver.resolve(
            request.getView().getTableName(), columns);
        List<SfCnncQualityPlanChange> rows = resolveCurrentViewChanges(request);
        if (rows.isEmpty())
        {
            throw badRequest(CurrentViewExportScope.ALL.equals(request.getScope())
                ? "当前筛选条件下没有可导出的中核质量计划变更单" : "请选择要导出的中核质量计划变更单");
        }
        CurrentViewExcelExporter.export(response, rows, columns, "中核质量计划变更单当前列表",
            "中核质量计划变更单当前列表.xlsx");
    }

    /** 校验变更单当前视图的结构、表格标识、筛选枚举和排序参数。 */
    private void validateCurrentViewRequest(SfCnncQualityPlanChangeCurrentViewExportRequest request)
    {
        if (request == null)
        {
            throw badRequest("导出参数不能为空");
        }
        request.assertNoUnknownFields();
        if (request.getScope() == null)
        {
            throw badRequest("导出范围必须为 ALL 或 SELECTED");
        }
        if (request.getView() == null || StringUtils.isBlank(trimToNull(request.getView().getTableName())))
        {
            throw badRequest("当前视图表格标识不能为空");
        }
        if (!"plan-cnnc-quality-plan-change".equals(request.getView().getTableName().trim()))
        {
            throw badRequest("当前接口不支持表格标识：" + request.getView().getTableName());
        }
        if (request.getView().getColumns() == null || request.getView().getColumns().isEmpty())
        {
            throw badRequest("当前视图至少保留一个可导出业务列");
        }
        if (request.getStatus() != null
                && (request.getStatus() < STATUS_DRAFT || request.getStatus() > STATUS_TERMINATED))
        {
            throw badRequest("状态筛选值不正确");
        }
        if (StringUtils.isBlank(trimToNull(request.getOrderByColumn()))
                && StringUtils.isNotBlank(trimToNull(request.getIsAsc())))
        {
            throw badRequest("排序方向必须与排序字段同时提交");
        }
    }

    /** 按全部或所选范围查询变更单，并保留 Mapper 返回的当前列表数据库排序。 */
    private List<SfCnncQualityPlanChange> resolveCurrentViewChanges(
            SfCnncQualityPlanChangeCurrentViewExportRequest request)
    {
        SfCnncQualityPlanChange query = new SfCnncQualityPlanChange();
        query.getParams().put("exportSummary", Boolean.TRUE);
        List<Long> selectedIds = List.of();
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            selectedIds = normalizeSelectedChangeIds(request.getChangeIds());
            query.setChangeIds(selectedIds.stream().map(String::valueOf).collect(Collectors.joining(",")));
        }
        else
        {
            query.setChangeNo(trimToNull(request.getChangeNo()));
            query.setQualityPlanName(trimToNull(request.getQualityPlanName()));
            query.setQualityPlanNo(trimToNull(request.getQualityPlanNo()));
            query.setStatus(request.getStatus());
            query.setFilter(trimToNull(request.getFilter()));
        }
        applyCurrentViewOrder(query, request.getOrderByColumn(), request.getIsAsc());

        List<SfCnncQualityPlanChange> queried = selectCnncQualityPlanChangeList(query);
        List<SfCnncQualityPlanChange> changes = queried == null ? new ArrayList<>() : new ArrayList<>(queried);
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            Set<Long> foundIds = new HashSet<>();
            for (SfCnncQualityPlanChange change : changes)
            {
                if (change != null && change.getChangeId() != null)
                {
                    foundIds.add(change.getChangeId());
                }
            }
            for (Long changeId : selectedIds)
            {
                if (!foundIds.contains(changeId))
                {
                    throw badRequest("中核质量计划变更单ID " + changeId + " 不存在或不可导出");
                }
            }
        }
        return changes;
    }

    /** 校验当前列表排序字段和方向，并写入仅供 Mapper 使用的固定白名单参数。 */
    private void applyCurrentViewOrder(SfCnncQualityPlanChange query, String orderByColumn, String isAsc)
    {
        String requestedColumn = trimToNull(orderByColumn);
        if (requestedColumn == null)
        {
            return;
        }
        String normalizedColumn = switch (requestedColumn)
        {
            case "changeNo", "qualityPlanName", "qualityPlanNo", "version", "status", "updateTime",
                    "supplierName", "qaGrade", "specGrade", "contractNo", "equipmentName", "partName",
                    "reasonDesc", "categoryProcess", "categoryStandard", "categoryControlPoint", "stage",
                    "currentNodeName", "currentAssigneeName", "createTime", "remark", "createBy", "updateBy" ->
                requestedColumn;
            default -> throw badRequest("当前列表不支持排序字段：" + orderByColumn);
        };

        String direction = trimToNull(isAsc);
        boolean descending = "descending".equalsIgnoreCase(direction) || "desc".equalsIgnoreCase(direction);
        if (direction != null && !descending && !"ascending".equalsIgnoreCase(direction)
                && !"asc".equalsIgnoreCase(direction))
        {
            throw badRequest("当前列表不支持排序方向：" + isAsc);
        }
        query.getParams().put("exportOrderByColumn", normalizedColumn);
        query.getParams().put("exportDescending", descending);
    }

    /** 校验并规范化所选变更单ID，禁止空值、非正数和重复值。 */
    private List<Long> normalizeSelectedChangeIds(List<Long> changeIds)
    {
        if (changeIds == null || changeIds.isEmpty())
        {
            throw badRequest("请选择要导出的中核质量计划变更单");
        }
        LinkedHashSet<Long> normalized = new LinkedHashSet<>();
        for (Long changeId : changeIds)
        {
            if (changeId == null || changeId <= 0)
            {
                throw badRequest("中核质量计划变更单ID必须为正整数");
            }
            if (!normalized.add(changeId))
            {
                throw badRequest("中核质量计划变更单ID存在重复值：" + changeId);
            }
        }
        return new ArrayList<>(normalized);
    }

    /** 注册中核质量计划变更单当前列表允许导出的六个业务列及页面显示值。 */
    private Map<String, CurrentViewExcelExporter.Column<SfCnncQualityPlanChange>> currentViewRegistry()
    {
        Map<String, CurrentViewExcelExporter.Column<SfCnncQualityPlanChange>> registry = new LinkedHashMap<>();
        registry.put("changeNo", registeredColumn("changeNo", "变更单编号", 260,
            SfCnncQualityPlanChange::getChangeNo));
        registry.put("qualityPlanName", registeredColumn("qualityPlanName", "质量计划名称", 300,
            SfCnncQualityPlanChange::getQualityPlanName));
        registry.put("qualityPlanNo", registeredColumn("qualityPlanNo", "质量计划编号", 260,
            SfCnncQualityPlanChange::getQualityPlanNo));
        registry.put("version", registeredColumn("version", "版本", 120, SfCnncQualityPlanChange::getVersion));
        registry.put("status", registeredColumn("status", "状态", 140,
            change -> statusLabel(change.getStatus())));
        registry.put("updateTime", registeredColumn("updateTime", "更新时间", 180,
            change -> formatCurrentViewDate(change.getUpdateTime())));
        registry.put("supplierName", registeredColumn("supplierName", "供方名称", 180,
            SfCnncQualityPlanChange::getSupplierName));
        registry.put("qaGrade", registeredColumn("qaGrade", "质保等级", 120,
            SfCnncQualityPlanChange::getQaGrade));
        registry.put("specGrade", registeredColumn("specGrade", "规范等级", 120,
            SfCnncQualityPlanChange::getSpecGrade));
        registry.put("contractNo", registeredColumn("contractNo", "合同号", 160,
            SfCnncQualityPlanChange::getContractNo));
        registry.put("equipmentName", registeredColumn("equipmentName", "设备名称", 180,
            SfCnncQualityPlanChange::getEquipmentName));
        registry.put("partName", registeredColumn("partName", "部件名称", 180,
            SfCnncQualityPlanChange::getPartName));
        registry.put("reasonDesc", registeredColumn("reasonDesc", "变更原因", 240,
            SfCnncQualityPlanChange::getReasonDesc));
        registry.put("categoryProcess", registeredColumn("categoryProcess", "工序变更", 140,
            SfCnncQualityPlanChange::getCategoryProcess));
        registry.put("categoryStandard", registeredColumn("categoryStandard", "标准变更", 140,
            SfCnncQualityPlanChange::getCategoryStandard));
        registry.put("categoryControlPoint", registeredColumn("categoryControlPoint", "控制点变更", 140,
            SfCnncQualityPlanChange::getCategoryControlPoint));
        registry.put("stage", registeredColumn("stage", "流程阶段", 130,
            SfCnncQualityPlanChange::getStage));
        registry.put("currentNodeName", registeredColumn("currentNodeName", "当前节点", 160,
            SfCnncQualityPlanChange::getCurrentNodeName));
        registry.put("currentAssigneeName", registeredColumn("currentAssigneeName", "当前办理人", 140,
            SfCnncQualityPlanChange::getCurrentAssigneeName));
        registry.put("createTime", registeredColumn("createTime", "创建时间", 180,
            change -> formatCurrentViewDate(change.getCreateTime())));
        registry.put("remark", registeredColumn("remark", "备注", 240,
            SfCnncQualityPlanChange::getRemark));
        CurrentViewAuditColumns.register("plan-cnnc-quality-plan-change", registry, auditUserMapper);
        return registry;
    }

    /** 创建服务端固定标题、默认宽度和值提取函数绑定的注册列。 */
    private <T> CurrentViewExcelExporter.Column<T> registeredColumn(String key, String title, int width,
            Function<T, Object> extractor)
    {
        return new CurrentViewExcelExporter.Column<>(key, title, width, extractor);
    }

    /** 按前端最终列顺序解析白名单列，并校验重复列和列宽。 */
    private <T> List<CurrentViewExcelExporter.Column<T>> resolveCurrentViewColumns(
            List<ExportViewColumn> requested, Map<String, CurrentViewExcelExporter.Column<T>> registry)
    {
        List<CurrentViewExcelExporter.Column<T>> resolved = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ExportViewColumn requestColumn : requested)
        {
            if (requestColumn == null || StringUtils.isBlank(trimToNull(requestColumn.getColumnKey())))
            {
                throw badRequest("当前视图存在空列标识");
            }
            String columnKey = requestColumn.getColumnKey().trim();
            if (!seen.add(columnKey))
            {
                throw badRequest("当前视图存在重复列：" + columnKey);
            }
            CurrentViewExcelExporter.Column<T> registered = registry.get(columnKey);
            if (registered == null)
            {
                throw badRequest("当前视图包含未注册或不可导出的列：" + columnKey);
            }
            Integer requestedWidth = requestColumn.getWidth();
            if (requestedWidth != null && (requestedWidth < 80 || requestedWidth > 2000))
            {
                throw badRequest("列宽必须在80到2000像素之间：" + columnKey);
            }
            int width = requestedWidth == null ? registered.width() : requestedWidth;
            resolved.add(new CurrentViewExcelExporter.Column<>(registered.key(), registered.title(), width,
                registered.valueExtractor()));
        }
        return resolved;
    }


    /** 将更新时间转换为页面当前列表沿用的格式。 */
    private String formatCurrentViewDate(Date value)
    {
        return value == null ? "-" : DateUtils.parseDateToStr("yyyy-MM-dd HH:mm:ss", value);
    }

    /** 创建统一的HTTP 400导出参数异常。 */
    private ServiceException badRequest(String message)
    {
        return new ServiceException(message, HttpStatus.BAD_REQUEST);
    }

    @Override
    public List<SfNuclearQualityPlan> selectCnncSourcePlanList(SfNuclearQualityPlan plan)
    {
        SfNuclearQualityPlan query = new SfNuclearQualityPlan();
        query.setPlanNo(plan == null ? null : trim(plan.getPlanNo()).replaceAll("\\s+", ""));
        query.setTemplateType(TEMPLATE_CNNC);
        query.setStatus(SOURCE_STATUS_COMPLETED);
        query.getParams().put("excludedStatusCodes", List.of(SOURCE_STATUS_CLOSED, SOURCE_STATUS_TERMINATED));
        return changeMapper.selectCnncSourcePlanList(query);
    }

    @Override
    public SfCnncQualityPlanChange selectCnncQualityPlanChangeById(Long changeId, Long userId)
    {
        SfCnncQualityPlanChange change = requireExisting(changeId);
        if (change.getWorkflowInstanceId() == null)
        {
            return enrichOperationResult(change, userId);
        }
        // 写入完成后重新读取实例、任务和管理员事实，仅在本次响应组装内复用。
        return workflowInstanceService.withWorkflowReadSnapshot(List.of(change.getWorkflowInstanceId()),
                () -> enrichOperationResult(change, userId));
    }

    /** 共用当前请求的流程事实，完整保留详情与各项按钮权限。 */
    private SfCnncQualityPlanChange enrichOperationResult(SfCnncQualityPlanChange change, Long userId)
    {
        enrichWorkflowSummary(change);
        change.setCanOperate(canOperate(change, userId));
        change.setCanTerminate(canTerminate(change, userId));
        change.setCanWithdraw(canWithdraw(change, userId));
        return change;
    }

    @Override
    // 历史聚合在本次查询内复用实例读取，保留任务、日志、沟通记录的原有校验。
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public JSONObject selectWorkflowHistory(Long changeId)
    {
        SfCnncQualityPlanChange change = requireExisting(changeId);
        JSONObject result = new JSONObject();
        JSONArray rounds = new JSONArray();
        result.put("rounds", rounds);
        if (change.getWorkflowInstanceId() == null)
        {
            return result;
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(change.getWorkflowInstanceId());
        if (instance == null)
        {
            throw new ServiceException("流程实例不存在");
        }
        result.put("instanceStartTime", instance.getCreateTime());
        result.put("instanceEndTime", instance.getUpdateTime());
        result.put("logs", workflowInstanceService.selectWorkflowLogsByInstanceId(instance.getInstanceId()));
        result.put("messages", workflowInstanceService.selectWorkflowMessagesByInstanceId(instance.getInstanceId(), null));
        Map<Integer, JSONObject> grouped = new LinkedHashMap<>();
        List<SysWorkflowTask> tasks = workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId());
        if (tasks != null)
        {
            for (SysWorkflowTask task : tasks)
            {
                JSONObject group = grouped.computeIfAbsent(task.getNodeRound(), key -> workflowRound(task));
                group.getJSONArray("tasks").add(workflowTask(task));
            }
        }
        WorkflowHistoryRoundSupport.applySignModes(grouped.values(), instance, tasks);
        rounds.addAll(grouped.values());
        return result;
    }

    @Override
    public JSONObject selectCnncQualityPlanChangeOptions(boolean includeWorkflow, Long userId)
    {
        JSONObject data = new JSONObject();
        data.put("initialCanOperate", canStartWorkflow(userId));
        data.put("firstNodeHasAssignees", workflowInstanceService.hasFirstNodeAssignees(FORM_KEY));
        data.put("statusOptions", CnncQualityPlanChangeStatus.options());
        data.put("terminalStatuses", CnncQualityPlanChangeStatus.terminalStatuses());
        data.put("deleteCandidateStatuses", CnncQualityPlanChangeStatus.deleteCandidateStatuses());
        if (includeWorkflow)
        {
            JSONArray nodes = workflowNodes(readEnabledNodesOrEmpty());
            data.put("workflowNodes", nodes);
            data.put("stageOptions", stageOptions(nodes));
        }
        return data;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfCnncQualityPlanChange insertCnncQualityPlanChange(SfCnncQualityPlanChange change, String operName,
            Long userId)
    {
        checkBody(change);
        // 暂存时允许 sourcePlanId 为空，选中源计划后才继承字段并生成变更单编号
        if (change.getSourcePlanId() != null)
        {
            SfNuclearQualityPlan source = requireCnncSource(change.getSourcePlanId());
            inheritSource(change, source);
            normalize(change);
            if (StringUtils.isEmpty(change.getChangeNo()))
            {
                change.setChangeNo(nextChangeNo(change.getQualityPlanNo(), source.getPlanId()));
            }
        }
        else
        {
            normalize(change);
        }
        change.setStatus(STATUS_DRAFT);
        change.setStage(STAGE_CHANGE_DRAFT);
        change.setDelFlag("0");
        change.setCreateBy(operName);
        change.setUpdateBy(operName);
        changeMapper.insertCnncQualityPlanChange(change);
        return selectCnncQualityPlanChangeById(change.getChangeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateCnncQualityPlanChange(SfCnncQualityPlanChange change, String operName, Long userId)
    {
        checkBody(change);
        SfCnncQualityPlanChange old = requireLockedExisting(change.getChangeId());
        requireEditable(old);
        if (old.getWorkflowInstanceId() != null)
        {
            requireCanOperate(old, userId, "编辑");
        }
        mergeStableFields(change, old);
        normalize(change);
        change.setUpdateBy(operName);
        int rows = changeMapper.updateCnncQualityPlanChange(change);
        if (rows > 0 && old.getWorkflowInstanceId() != null) recordFormChange(WorkflowBusinessFormAudit.capture(old),
                requireLockedExisting(old.getChangeId()), userId, operName, "暂存");
        return rows;
    }

    @Override
    public SfCnncQualityPlanChange copyCnncQualityPlanChange(Long changeId, String operName, Long userId)
    {
        // 只准备前端可编辑草稿，不生成编号、不写库、不产生流程或审计痕迹。
        SfCnncQualityPlanChange old = requireExisting(changeId);
        SfCnncQualityPlanChange copy = new SfCnncQualityPlanChange();
        copy.setSourcePlanId(old.getSourcePlanId());
        copy.setSupplierName(old.getSupplierName());
        copy.setQaGrade(old.getQaGrade());
        copy.setSpecGrade(old.getSpecGrade());
        copy.setContractNo(old.getContractNo());
        copy.setEquipmentName(old.getEquipmentName());
        copy.setPartName(old.getPartName());
        copy.setReasonDesc(old.getReasonDesc());
        copy.setCategoryProcess(old.getCategoryProcess());
        copy.setCategoryStandard(old.getCategoryStandard());
        copy.setCategoryControlPoint(old.getCategoryControlPoint());
        copy.setFormJson(old.getFormJson());
        copy.setAttachmentJson(old.getAttachmentJson());
        copy.setRemark(old.getRemark());
        return copy;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfCnncQualityPlanChange submitCnncQualityPlanChange(Long changeId, SfCnncQualityPlanChange change,
            String operName, Long userId, boolean hasDraftSubmitPermission)
    {
        SfCnncQualityPlanChange current = requireLockedExisting(changeId);
        SfCnncQualityPlanChange updated = workflowInstanceService.withLockedWorkflowInstance(FORM_KEY,
                current.getWorkflowInstanceId(), userId, () -> submitLockedCnncQualityPlanChange(current, change, operName, userId, hasDraftSubmitPermission));
        // 流程事实先写入，业务阶段随后同步；外层事务统一提交后才返回成功。
        changeMapper.updateCnncQualityPlanChange(updated);
        return selectCnncQualityPlanChangeById(updated.getChangeId(), userId);
    }

    /** 在已锁定的业务与流程事实下复用读取和集中写入，保留原有逐项校验与审计。 */
    private SfCnncQualityPlanChange submitLockedCnncQualityPlanChange(SfCnncQualityPlanChange current, SfCnncQualityPlanChange change,
            String operName, Long userId, boolean hasDraftSubmitPermission)
    {
        requireEditable(current);
        requireCanOperate(current, userId, "提交/审批", hasDraftSubmitPermission);
        current = saveIncoming(current, change, operName, userId, "提交");
        String opinion = change == null ? null : change.getWorkflowOpinion();
        List<Long> additionalTargetAssigneeIds = change == null ? null : change.getAdditionalTargetAssigneeIds();
        SysWorkflowInstance instance;
        if (current.getWorkflowInstanceId() == null)
        {
            validateChangeApply(current);
            instance = workflowInstanceService.startWorkflowInstance(FORM_KEY, current.getChangeId(), current.getChangeNo(), operName);
            instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(), 0, "submit",
                    userId, operName, opinion, operName, additionalTargetAssigneeIds);
        }
        else
        {
            SysWorkflowInstance active = requireWorkflowInstance(current);
            int nodeIndex = active.getCurrentNodeIndex() == null ? 0 : active.getCurrentNodeIndex();
            String nodeCode = trim(active.getCurrentNodeCode()).toUpperCase();
            backfillCurrentSignSnapshot(current, nodeCode, operName);
            validateNodeSubmit(current, nodeCode);
            instance = workflowInstanceService.advanceWorkflowInstance(active.getInstanceId(), nodeIndex, "submit",
                    userId, operName, opinion, operName, additionalTargetAssigneeIds);
        }
        applyWorkflow(current, instance);
        current.setUpdateBy(operName);
        return current;
    }

    @Override
    public JSONObject previewCnncQualityPlanChangeSubmit(Long changeId, Long userId, boolean hasDraftSubmitPermission)
    {
        SfCnncQualityPlanChange current = requireExisting(changeId);
        requireEditable(current);
        requireCanOperate(current, userId, "提交/审批", hasDraftSubmitPermission);
        return workflowInstanceService.previewSubmit(FORM_KEY, current.getChangeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfCnncQualityPlanChange rejectCnncQualityPlanChange(Long changeId, SfCnncQualityPlanChange change,
            String operName, Long userId)
    {
        SfCnncQualityPlanChange current = requireLockedExisting(changeId);
        SfCnncQualityPlanChange updated = workflowInstanceService.withLockedWorkflowInstance(FORM_KEY,
                current.getWorkflowInstanceId(), userId, () -> rejectLockedCnncQualityPlanChange(current, change, operName, userId));
        // 流程事实先写入，业务阶段随后同步；外层事务统一提交后才返回成功。
        changeMapper.updateCnncQualityPlanChange(updated);
        return selectCnncQualityPlanChangeById(updated.getChangeId(), userId);
    }

    /** 在已锁定的业务与流程事实下复用读取和集中写入，保留原有逐项校验与审计。 */
    private SfCnncQualityPlanChange rejectLockedCnncQualityPlanChange(SfCnncQualityPlanChange current, SfCnncQualityPlanChange change,
            String operName, Long userId)
    {
        requireEditable(current);
        requireCanOperate(current, userId, "退回");
        current = saveIncoming(current, change, operName, userId, "退回");
        SysWorkflowInstance active = requireWorkflowInstance(current);
        int nodeIndex = active.getCurrentNodeIndex() == null ? 0 : active.getCurrentNodeIndex();
        if (nodeIndex <= 0)
        {
            throw new ServiceException("当前节点不能退回");
        }
        SysWorkflowInstance instance = workflowInstanceService.rollbackWorkflowInstance(active.getInstanceId(),
                nodeIndex, nodeIndex - 1, "reject", userId, operName,
                change == null ? null : change.getWorkflowOpinion(), operName);
        applyWorkflow(current, instance);
        current.setUpdateBy(operName);
        return current;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfCnncQualityPlanChange rollbackCnncQualityPlanChange(Long changeId, SfCnncQualityPlanChange change,
            String operName, Long userId)
    {
        SfCnncQualityPlanChange current = requireLockedExisting(changeId);
        SfCnncQualityPlanChange updated = workflowInstanceService.withLockedWorkflowInstance(FORM_KEY,
                current.getWorkflowInstanceId(), userId, () -> rollbackLockedCnncQualityPlanChange(current, change, operName, userId));
        // 流程事实先写入，业务阶段随后同步；外层事务统一提交后才返回成功。
        changeMapper.updateCnncQualityPlanChange(updated);
        return selectCnncQualityPlanChangeById(updated.getChangeId(), userId);
    }

    /** 在已锁定的业务与流程事实下复用读取和集中写入，保留原有逐项校验与审计。 */
    private SfCnncQualityPlanChange rollbackLockedCnncQualityPlanChange(SfCnncQualityPlanChange current, SfCnncQualityPlanChange change,
            String operName, Long userId)
    {
        requireEditable(current);
        requireCanOperate(current, userId, "回退");
        current = saveIncoming(current, change, operName, userId, "回退");
        SysWorkflowInstance active = requireWorkflowInstance(current);
        int nodeIndex = active.getCurrentNodeIndex() == null ? 0 : active.getCurrentNodeIndex();
        SysWorkflowInstance instance = workflowInstanceService.rollbackWorkflowInstance(active.getInstanceId(),
                nodeIndex, change == null ? null : change.getRollbackTargetNodeCode(), userId, operName,
                change == null ? null : change.getWorkflowOpinion(), operName);
        applyWorkflow(current, instance);
        current.setUpdateBy(operName);
        return current;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfCnncQualityPlanChange withdrawCnncQualityPlanChange(Long changeId, SfCnncQualityPlanChange change,
            String operName, Long userId)
    {
        SfCnncQualityPlanChange current = requireLockedExisting(changeId);
        requireExpectedStage(current, change);
        SysWorkflowInstance instance = workflowInstanceService.withdrawWorkflowInstance(
                requireInstanceId(current), userId, operName, operName);
        applyWorkflow(current, instance);
        current.setUpdateBy(operName);
        changeMapper.updateCnncQualityPlanChange(current);
        return selectCnncQualityPlanChangeById(current.getChangeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfCnncQualityPlanChange terminateCnncQualityPlanChange(Long changeId, SfCnncQualityPlanChange change,
            String operName, Long userId)
    {
        SfCnncQualityPlanChange current = requireLockedExisting(changeId);
        requireCanTerminate(current, userId);
        String reason = trim(change == null ? null : change.getWorkflowOpinion());
        if (StringUtils.isEmpty(reason))
        {
            throw new ServiceException("请填写终止原因");
        }
        SysWorkflowInstance active = requireWorkflowInstance(current);
        workflowInstanceService.terminateWorkflowInstance(active.getInstanceId(), userId, operName, reason, operName);
        current.setStatus(STATUS_TERMINATED);
        current.setUpdateBy(operName);
        changeMapper.updateCnncQualityPlanChange(current);
        return selectCnncQualityPlanChangeById(current.getChangeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteCnncQualityPlanChangeByIds(Long[] changeIds)
    {
        if (changeIds == null || changeIds.length == 0)
        {
            throw new ServiceException("请选择要删除的中核质量计划变更单");
        }
        List<Long> draftWorkflowInstanceIds = new ArrayList<>();
        for (Long changeId : changeIds)
        {
            requireDeletableCnncQualityPlanChange(requireLockedExisting(changeId), draftWorkflowInstanceIds);
        }
        deleteDraftWorkflowInstances(draftWorkflowInstanceIds);
        return changeMapper.deleteCnncQualityPlanChangeByIds(changeIds);
    }

    private void requireDeletableCnncQualityPlanChange(SfCnncQualityPlanChange change,
            List<Long> draftWorkflowInstanceIds)
    {
        String number = StringUtils.isEmpty(change.getChangeNo()) ? "ID=" + change.getChangeId() : change.getChangeNo();
        String label = "中核质量计划变更单【" + number + "】";
        Integer status = change.getStatus();
        if (status == null)
        {
            throw new ServiceException(label + "业务状态缺失，不能删除");
        }
        try
        {
            CnncQualityPlanChangeStatus.fromCode(status);
        }
        catch (IllegalArgumentException e)
        {
            throw new ServiceException(label + "业务状态未知（" + status + "），不能删除");
        }
        if (Integer.valueOf(STATUS_DRAFT).equals(status) && change.getWorkflowInstanceId() == null)
        {
            return;
        }
        if (Integer.valueOf(STATUS_CLOSED).equals(status))
        {
            throw new ServiceException(label + "业务状态为“已关闭”，当前流程没有可验证的完结映射，不能删除");
        }
        String businessStatus = statusLabel(status);
        if (change.getWorkflowInstanceId() == null)
        {
            throw new ServiceException(label + "缺少流程实例（业务状态：“" + businessStatus + "”），不能删除");
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(change.getWorkflowInstanceId());
        if (instance == null)
        {
            throw new ServiceException(label + "流程实例“" + change.getWorkflowInstanceId() + "”不存在，不能删除");
        }
        Integer workflowStatus = instance.getInstanceStatus();
        if (Integer.valueOf(STATUS_DRAFT).equals(status) && isRunningFirstNode(instance))
        {
            draftWorkflowInstanceIds.add(instance.getInstanceId());
            return;
        }
        if (Integer.valueOf(STATUS_APPROVED).equals(status)
                && Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(workflowStatus))
        {
            return;
        }
        if (Integer.valueOf(STATUS_TERMINATED).equals(status)
                && Integer.valueOf(WorkflowInstanceStatus.TERMINATED.getCode()).equals(workflowStatus))
        {
            return;
        }
        throw new ServiceException(cnncQualityPlanChangeDeleteBlockedReason(label, businessStatus, workflowStatus));
    }

    private void deleteDraftWorkflowInstances(List<Long> workflowInstanceIds)
    {
        if (!workflowInstanceIds.isEmpty())
        {
            workflowInstanceService.deleteWorkflowInstanceByIds(workflowInstanceIds.toArray(Long[]::new));
        }
    }

    private boolean isRunningFirstNode(SysWorkflowInstance instance)
    {
        return instance != null
                && Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus())
                && (instance.getCurrentNodeIndex() == null || instance.getCurrentNodeIndex() <= 0);
    }

    private String cnncQualityPlanChangeDeleteBlockedReason(String label, String businessStatus, Integer workflowStatus)
    {
        if (workflowStatus == null)
        {
            return label + "流程状态缺失，不能删除";
        }
        if (Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(workflowStatus))
        {
            return label + "流程仍在运行（业务状态：“" + businessStatus + "”），不能删除";
        }
        if (Integer.valueOf(WorkflowInstanceStatus.REJECTED.getCode()).equals(workflowStatus))
        {
            return label + "流程处于退回处理中，不能删除";
        }
        if (Integer.valueOf(WorkflowInstanceStatus.CANCELLED.getCode()).equals(workflowStatus))
        {
            return label + "流程已撤回或被系统取消，不能删除";
        }
        if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(workflowStatus))
        {
            return label + "业务状态“" + businessStatus + "”与流程状态“已完成”不一致，不能删除";
        }
        if (Integer.valueOf(WorkflowInstanceStatus.TERMINATED.getCode()).equals(workflowStatus))
        {
            return label + "业务状态“" + businessStatus + "”与流程状态“管理员终止”不一致，不能删除";
        }
        return label + "流程状态未知（" + workflowStatus + "），不能删除";
    }

    private void inheritSource(SfCnncQualityPlanChange change, SfNuclearQualityPlan source)
    {
        change.setSourcePlanId(source.getPlanId());
        change.setQualityPlanName(firstNotEmpty(source.getPlanTitle(), source.getSubject(), "未命名质量计划"));
        change.setQualityPlanNo(sourceQualityPlanNo(source));
        change.setVersion(StringUtils.defaultString(source.getRevision()));
    }

    private String nextChangeNo(String sourcePlanNo, Long sourcePlanId)
    {
        String prefix = trim(sourcePlanNo) + "-BG-";
        return prefix + String.format("%04d", changeMapper.selectMaxChangeNoSequence(sourcePlanId, prefix) + 1);
    }

    private SfCnncQualityPlanChange saveIncoming(SfCnncQualityPlanChange current, SfCnncQualityPlanChange incoming,
            String operName, Long userId, String source)
    {
        if (incoming == null)
        {
            return current;
        }
        JSONObject before = current.getWorkflowInstanceId() == null ? null : WorkflowBusinessFormAudit.capture(current);
        mergeStableFields(incoming, current);
        normalize(incoming);
        // 完全相同的保存值无需先写再重读；最终流程状态写回仍更新操作人和数据库时间。
        if (sameSavedForm(current, incoming))
        {
            return current;
        }
        incoming.setUpdateBy(operName);
        if (changeMapper.updateCnncQualityPlanChange(incoming) <= 0)
            throw new ServiceException("表单保存失败，请刷新后重试");
        SfCnncQualityPlanChange saved = requireLockedExisting(current.getChangeId());
        recordFormChange(before, saved, userId, operName, source);
        return saved;
    }

    /** 比较全部可变落库字段；JSON 按原始字符串比较，任何实际差异仍走保存与留痕路径。 */
    private boolean sameSavedForm(SfCnncQualityPlanChange left, SfCnncQualityPlanChange right)
    {
        return java.util.Objects.equals(left.getVersion(), right.getVersion())
                && java.util.Objects.equals(left.getSupplierName(), right.getSupplierName())
                && java.util.Objects.equals(left.getQaGrade(), right.getQaGrade())
                && java.util.Objects.equals(left.getSpecGrade(), right.getSpecGrade())
                && java.util.Objects.equals(left.getContractNo(), right.getContractNo())
                && java.util.Objects.equals(left.getEquipmentName(), right.getEquipmentName())
                && java.util.Objects.equals(left.getPartName(), right.getPartName())
                && java.util.Objects.equals(left.getReasonDesc(), right.getReasonDesc())
                && java.util.Objects.equals(left.getCategoryProcess(), right.getCategoryProcess())
                && java.util.Objects.equals(left.getCategoryStandard(), right.getCategoryStandard())
                && java.util.Objects.equals(left.getCategoryControlPoint(), right.getCategoryControlPoint())
                && java.util.Objects.equals(left.getSignJson(), right.getSignJson())
                && java.util.Objects.equals(left.getFormJson(), right.getFormJson())
                && java.util.Objects.equals(left.getAttachmentJson(), right.getAttachmentJson())
                && java.util.Objects.equals(left.getRemark(), right.getRemark());
    }

    private void applyWorkflow(SfCnncQualityPlanChange change, SysWorkflowInstance instance)
    {
        // 业务阶段只由冻结流程实例当前节点推导，避免前端篡改 stage 造成错位。
        change.setWorkflowInstanceId(instance.getInstanceId());
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus()))
        {
            change.setStatus(STATUS_APPROVED);
            change.setStage(STAGE_COMPLETED);
            return;
        }
        String nodeCode = trim(instance.getCurrentNodeCode()).toUpperCase();
        if (NODE_CHANGE_DRAFT.equals(nodeCode) || index <= 0)
        {
            change.setStatus(STATUS_DRAFT);
            change.setStage(STAGE_CHANGE_DRAFT);
        }
        else if (NODE_SUPPLIER_REVIEW.equals(nodeCode) || index == 1)
        {
            change.setStatus(STATUS_WAIT_REVIEW);
            change.setStage(STAGE_SUPPLIER_REVIEW);
        }
        else if (NODE_SUPPLIER_APPROVAL.equals(nodeCode) || index == 2)
        {
            change.setStatus(STATUS_WAIT_APPROVAL);
            change.setStage(STAGE_SUPPLIER_APPROVAL);
        }
        else
        {
            change.setStatus(STATUS_WAIT_SUPERVISION);
            change.setStage(STAGE_SUPERVISION_CONFIRM);
        }
    }

    private void enrichWorkflowSummary(SfCnncQualityPlanChange change)
    {
        if (change == null)
        {
            return;
        }
        if (change.getWorkflowInstanceId() == null)
        {
            JSONArray nodes = readEnabledNodesOrEmpty();
            change.setWorkflowNodes(workflowNodes(nodes));
            enrichWorkflowButtons(change, nodes, nodeIndexByStage(change.getStage()));
            change.setCanWithdraw(false);
            return;
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(change.getWorkflowInstanceId());
        if (instance == null)
        {
            return;
        }
        applyWorkflow(change, instance);
        change.setCurrentNodeCode(instance.getCurrentNodeCode());
        change.setCurrentNodeName(instance.getCurrentNodeName());
        change.setCurrentAssigneeName(instance.getCurrentAssigneeName());
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        change.setWorkflowNodes(workflowNodes(nodes));
        int nodeIndex = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        enrichWorkflowButtons(change, nodes, nodeIndex);
        List<Long> pendingIds = new ArrayList<>();
        int completed = 0;
        int total = 0;
        List<SysWorkflowTask> tasks = workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId());
        if (tasks != null)
        {
            for (SysWorkflowTask task : tasks)
            {
                if (!Integer.valueOf(instance.getCurrentNodeRound()).equals(task.getNodeRound())
                        || !Integer.valueOf(0).equals(task.getRecordType())
                        || WorkflowAction.TRANSFER.getCode().equals(task.getActionCode()))
                {
                    continue;
                }
                total++;
                if (Integer.valueOf(1).equals(task.getTaskStatus()))
                {
                    completed++;
                }
                else if (Integer.valueOf(0).equals(task.getTaskStatus()) && task.getAssigneeUserId() != null)
                {
                    pendingIds.add(task.getAssigneeUserId());
                }
            }
        }
        change.setCurrentAssigneeIds(pendingIds);
        change.setCompletedAssigneeCount(completed);
        change.setTotalAssigneeCount(total);
    }

    private void enrichWorkflowButtons(SfCnncQualityPlanChange change, JSONArray nodes, int nodeIndex)
    {
        if (nodeIndex < 0 || nodeIndex >= nodes.size())
        {
            change.setCanReject(false);
            change.setSubmitButtonText("提交");
            return;
        }
        JSONObject node = nodes.getJSONObject(nodeIndex);
        WorkflowNodeType nodeType = WorkflowNodeType.fromValue(node.get("type"));
        change.setCurrentNodeType(nodeType.getCode());
        if (StringUtils.isEmpty(change.getCurrentNodeName()))
        {
            change.setCurrentNodeName(trim(node.getString("name")));
        }
        // 结束节点按流程配置不保存 signMode，也不展示退回/提交类动作。
        if (WorkflowNodeType.END == nodeType)
        {
            change.setCanReject(false);
            change.setSubmitButtonText("提交");
            return;
        }
        change.setSignMode(WorkflowSignMode.fromCode(node.getInteger("signMode"), node.getString("name")).getCode());
        change.setCanReject(WorkflowNodeActions.canReject(nodes, nodeIndex));
        String configuredSubmitButtonText = trim(node.getString("submitButtonText"));
        change.setSubmitButtonText(StringUtils.isEmpty(configuredSubmitButtonText)
                ? submitButtonText(nodes, nodeIndex) : configuredSubmitButtonText);
    }

    private String submitButtonText(JSONArray nodes, int nodeIndex)
    {
        // 旧快照没有提交文案时，按下一节点名称保持原有展示行为。
        if (nodeIndex + 1 >= nodes.size())
        {
            return "提交";
        }
        JSONObject next = nodes.getJSONObject(nodeIndex + 1);
        if (WorkflowNodeType.END == WorkflowNodeType.fromValue(next.get("type")))
        {
            return "提交";
        }
        String nextName = trim(next.getString("name"));
        return StringUtils.isEmpty(nextName) ? "提交" : "提交至" + nextName;
    }

    private boolean canOperate(SfCnncQualityPlanChange change, Long userId)
    {
        if (userId == null || isApproved(change))
        {
            return false;
        }
        if (change.getWorkflowInstanceId() == null)
        {
            return canStartWorkflow(userId);
        }
        return workflowInstanceService.isCurrentAssignee(FORM_KEY, change.getWorkflowInstanceId(), userId);
    }

    private boolean canStartWorkflow(Long userId)
    {
        return userId != null && workflowInstanceService.isFirstNodeAssignee(FORM_KEY, userId);
    }

    private boolean canStartWorkflow(Long userId, boolean hasDraftSubmitPermission)
    {
        // 首节点无办理人时才退回菜单新增/编辑权限；有办理人仍严格按节点办理人。
        if (userId == null)
        {
            return false;
        }
        return workflowInstanceService.hasFirstNodeAssignees(FORM_KEY)
                ? workflowInstanceService.isFirstNodeAssignee(FORM_KEY, userId)
                : hasDraftSubmitPermission;
    }

    private void requireCanOperate(SfCnncQualityPlanChange change, Long userId, String operation)
    {
        requireCanOperate(change, userId, operation, false);
    }

    private void requireCanOperate(SfCnncQualityPlanChange change, Long userId, String operation,
            boolean hasDraftSubmitPermission)
    {
        if (change.getWorkflowInstanceId() == null)
        {
            if (!canStartWorkflow(userId, hasDraftSubmitPermission))
            {
                throw new ServiceException("当前用户没有办理人权限，不能" + operation);
            }
            return;
        }
        boolean canOperate = canOperate(change, userId);
        if (!canOperate && !currentNodeHasAssignees(change))
        {
            throw new ServiceException("当前流程节点未配置办理人，不能提交");
        }
        if (!canOperate)
        {
            throw new ServiceException("当前用户没有办理人权限，不能" + operation);
        }
    }

    private boolean currentNodeHasAssignees(SfCnncQualityPlanChange change)
    {
        // 已启动流程不再使用菜单权限兜底，当前节点缺办理人必须直接阻断流转。
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(change.getWorkflowInstanceId());
        if (instance == null)
        {
            return true;
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        if (index < 0 || index >= nodes.size())
        {
            return true;
        }
        JSONArray assignees = nodes.getJSONObject(index).getJSONArray("assignees");
        return assignees != null && !assignees.isEmpty();
    }

    private void validateChangeApply(SfCnncQualityPlanChange change)
    {
        if (StringUtils.isEmpty(trim(change.getSourcePlanId() == null ? null : String.valueOf(change.getSourcePlanId()))))
        {
            throw new ServiceException("请选择中核质量计划");
        }
        if (StringUtils.isEmpty(trim(change.getReasonDesc())))
        {
            throw new ServiceException("请填写质量计划变更原因描述");
        }
    }

    private void validateSupervisionConfirm(SfCnncQualityPlanChange change)
    {
        signJson(change);
    }

    private void validateNodeSubmit(SfCnncQualityPlanChange change, String nodeCode)
    {
        // 按节点编码校验本节点实际签字字段。
        if (NODE_CHANGE_DRAFT.equals(nodeCode))
        {
            validateChangeApply(change);
            return;
        }
        if (NODE_SUPPLIER_REVIEW.equals(nodeCode))
        {
            signJson(change);
            return;
        }
        if (NODE_SUPPLIER_APPROVAL.equals(nodeCode))
        {
            signJson(change);
            return;
        }
        if (NODE_SUPERVISION_CONFIRM.equals(nodeCode))
        {
            validateSupervisionConfirm(change);
            return;
        }
        throw new ServiceException("当前节点不能提交");
    }

    /** 当前节点签字字段是办理快照，服务端以实际流程办理人覆盖客户端传值。 */
    private void backfillCurrentSignSnapshot(SfCnncQualityPlanChange change, String nodeCode, String operName)
    {
        String signNameKey = signNameKey(nodeCode);
        String signDateKey = signDateKey(nodeCode);
        if (StringUtils.isEmpty(signNameKey) || StringUtils.isEmpty(signDateKey))
        {
            return;
        }
        JSONObject sign = signJson(change);
        sign.put(signNameKey, trim(operName));
        sign.put(signDateKey, DateUtils.dateTime());
        change.setSignJson(sign.toJSONString());
    }

    private JSONObject signJson(SfCnncQualityPlanChange change)
    {
        try
        {
            JSONObject sign = JSON.parseObject(change == null ? "{}" : StringUtils.defaultIfEmpty(change.getSignJson(), "{}"));
            return sign == null ? new JSONObject() : sign;
        }
        catch (Exception ignored)
        {
            return new JSONObject();
        }
    }

    private SfNuclearQualityPlan requireCnncSource(Long planId)
    {
        if (planId == null)
        {
            throw new ServiceException("请选择中核质量计划");
        }
        SfNuclearQualityPlan source = sourcePlanMapper.selectNuclearQualityPlanByIdForUpdate(planId);
        if (source == null || source.getHistorical()
                || !Integer.valueOf(TEMPLATE_CNNC).equals(source.getTemplateType())
                || Integer.valueOf(SOURCE_STATUS_CLOSED).equals(source.getStatus())
                || Integer.valueOf(SOURCE_STATUS_TERMINATED).equals(source.getStatus())
                || !Integer.valueOf(SOURCE_STATUS_COMPLETED).equals(source.getStatus())
                || !"0".equals(source.getDelFlag()))
        {
            throw new ServiceException("请选择已完成的有效中核质量计划");
        }
        if (StringUtils.isEmpty(sourceQualityPlanNo(source)))
        {
            throw new ServiceException("源中核质量计划编号不能为空");
        }
        return source;
    }

    private SfCnncQualityPlanChange requireExisting(Long changeId)
    {
        if (changeId == null)
        {
            throw new ServiceException("中核质量计划变更单ID不能为空");
        }
        SfCnncQualityPlanChange change = changeMapper.selectCnncQualityPlanChangeById(changeId);
        if (change == null)
        {
            throw new ServiceException("中核质量计划变更单不存在");
        }
        return change;
    }

    private SfCnncQualityPlanChange requireLockedExisting(Long changeId)
    {
        SfCnncQualityPlanChange change = changeMapper.selectCnncQualityPlanChangeByIdForUpdate(changeId);
        if (change == null)
        {
            throw new ServiceException("中核质量计划变更单不存在");
        }
        return change;
    }

    private void requireEditable(SfCnncQualityPlanChange change)
    {
        if (isApproved(change))
        {
            throw new ServiceException("中核质量计划变更单已批准，不能修改");
        }
    }

    private boolean isApproved(SfCnncQualityPlanChange change)
    {
        return change != null && Integer.valueOf(STATUS_APPROVED).equals(change.getStatus());
    }

    private boolean canTerminate(SfCnncQualityPlanChange change, Long userId)
    {
        if (change == null || change.getWorkflowInstanceId() == null)
        {
            return false;
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(change.getWorkflowInstanceId());
        return isMiddleWorkflowNode(instance) && workflowInstanceService.isWorkflowManager(FORM_KEY, userId);
    }

    private boolean canWithdraw(SfCnncQualityPlanChange change, Long userId)
    {
        return change != null && change.getWorkflowInstanceId() != null
                && workflowInstanceService.canWithdrawWorkflowInstance(change.getWorkflowInstanceId(), userId);
    }

    private void requireCanTerminate(SfCnncQualityPlanChange change, Long userId)
    {
        if (!canTerminate(change, userId))
        {
            throw new ServiceException("当前用户不是流程管理员，不能终止流程");
        }
    }

    private void requireExpectedStage(SfCnncQualityPlanChange current, SfCnncQualityPlanChange incoming)
    {
        if (incoming != null && incoming.getStage() != null && !incoming.getStage().equals(current.getStage()))
        {
            throw new ServiceException("当前流程节点已变化，请刷新后重试");
        }
    }

    private boolean isMiddleWorkflowNode(SysWorkflowInstance instance)
    {
        if (instance == null || instance.getCurrentNodeIndex() == null)
        {
            return false;
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int nodeIndex = instance.getCurrentNodeIndex();
        return nodeIndex > 0 && nodeIndex < nodes.size() - 1;
    }

    private Long requireInstanceId(SfCnncQualityPlanChange change)
    {
        if (change.getWorkflowInstanceId() == null)
        {
            throw new ServiceException("流程实例不存在");
        }
        return change.getWorkflowInstanceId();
    }

    private SysWorkflowInstance requireWorkflowInstance(SfCnncQualityPlanChange change)
    {
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(requireInstanceId(change));
        if (instance == null)
        {
            throw new ServiceException("流程实例不存在");
        }
        return instance;
    }

    private void mergeStableFields(SfCnncQualityPlanChange target, SfCnncQualityPlanChange old)
    {
        target.setChangeId(old.getChangeId());
        target.setSourcePlanId(old.getSourcePlanId());
        target.setChangeNo(old.getChangeNo());
        target.setQualityPlanName(old.getQualityPlanName());
        target.setQualityPlanNo(old.getQualityPlanNo());
        target.setStatus(old.getStatus());
        target.setStage(old.getStage());
        target.setWorkflowInstanceId(old.getWorkflowInstanceId());
        target.setCreateBy(old.getCreateBy());
        target.setCreateTime(old.getCreateTime());
        target.setDelFlag(old.getDelFlag());
    }

    private void normalizeQuery(SfCnncQualityPlanChange change)
    {
        if (change == null)
        {
            return;
        }
        change.setFilter(trim(change.getFilter()));
        change.setChangeNo(trim(change.getChangeNo()));
        change.setQualityPlanName(trim(change.getQualityPlanName()));
        change.setQualityPlanNo(trim(change.getQualityPlanNo()));
        change.setChangeIds(trim(change.getChangeIds()));
        change.getParams().put("filterStatusCodes", CnncQualityPlanChangeStatus.matchingCodes(change.getFilter()));
    }

    private String statusLabel(Integer code)
    {
        if (code == null)
        {
            return "";
        }
        try
        {
            return CnncQualityPlanChangeStatus.fromCode(code).getLabel();
        }
        catch (IllegalArgumentException ex)
        {
            return String.valueOf(code);
        }
    }

    private void normalize(SfCnncQualityPlanChange change)
    {
        change.setChangeNo(trim(change.getChangeNo()));
        change.setQualityPlanName(trim(change.getQualityPlanName()));
        change.setQualityPlanNo(trim(change.getQualityPlanNo()));
        change.setVersion(trim(change.getVersion()));
        change.setSupplierName(trim(change.getSupplierName()));
        change.setQaGrade(trim(change.getQaGrade()));
        change.setSpecGrade(trim(change.getSpecGrade()));
        change.setContractNo(trim(change.getContractNo()));
        change.setEquipmentName(trim(change.getEquipmentName()));
        change.setPartName(trim(change.getPartName()));
        change.setReasonDesc(trim(change.getReasonDesc()));
        change.setCategoryProcess(trim(change.getCategoryProcess()));
        change.setCategoryStandard(trim(change.getCategoryStandard()));
        change.setCategoryControlPoint(trim(change.getCategoryControlPoint()));
        change.setSignJson(StringUtils.defaultIfEmpty(trim(change.getSignJson()), "{}"));
        change.setFormJson(StringUtils.defaultIfEmpty(trim(change.getFormJson()), "{}"));
        change.setAttachmentJson(StringUtils.defaultIfEmpty(trim(change.getAttachmentJson()), "[]"));
    }

    private void checkBody(SfCnncQualityPlanChange change)
    {
        if (change == null)
        {
            throw new ServiceException("中核质量计划变更单不能为空");
        }
    }

    private JSONArray readNodes(String configSnapshot)
    {
        JSONObject config = JSON.parseObject(StringUtils.defaultIfEmpty(configSnapshot, "{}"));
        JSONArray nodes = config.getJSONArray("nodes");
        return nodes == null ? new JSONArray() : nodes;
    }

    private JSONArray readEnabledNodesOrEmpty()
    {
        try
        {
            return readNodes(workflowInstanceService.ensureEnabledWorkflowSnapshot(FORM_KEY, null).getConfigSnapshot());
        }
        catch (ServiceException ignored)
        {
            // 查询停用流程时保留业务数据，流程节点按空配置展示。
            return new JSONArray();
        }
    }

    private JSONArray workflowNodes(JSONArray nodes)
    {
        JSONArray values = new JSONArray();
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject source = nodes.getJSONObject(i);
            String nodeCode = trim(source.getString("nodeCode")).toUpperCase();
            JSONObject node = workflowNode(source, nodeCode, trim(source.getString("name")), trim(source.getString("role")),
                    trim(source.getString("submitButtonText")), stageForNode(source, i), signNameKey(nodeCode),
                    signDateKey(nodeCode));
            node.put("allowReject", WorkflowNodeActions.canReject(nodes, i));
            values.add(node);
        }
        return values;
    }

    private JSONObject workflowNode(JSONObject source, String nodeCode, String name, String role,
            String submitButtonText, Integer stage, String signNameKey, String signDateKey)
    {
        JSONObject node = new JSONObject();
        node.put("nodeCode", nodeCode);
        node.put("name", name);
        node.put("type", source.get("type"));
        node.put("role", role);
        node.put("submitButtonText", submitButtonText);
        node.put("stage", stage);
        node.put("sectionKeys", source.get("sectionKeys"));
        node.put("actions", source.get("actions"));
        node.put("rollbackRule", source.get("rollbackRule"));
        node.put("signMode", source.get("signMode"));
        if (StringUtils.isNotEmpty(signNameKey))
        {
            node.put("signNameKey", signNameKey);
            node.put("signDateKey", signDateKey);
        }
        if (NODE_SUPERVISION_CONFIRM.equals(nodeCode))
        {
            node.put("note", "注：本栏用于当前节点办理人对变更申请单的确认签字。");
        }
        return node;
    }

    private String signNameKey(String nodeCode)
    {
        if (NODE_SUPPLIER_REVIEW.equals(nodeCode)) return "reviewerName";
        if (NODE_SUPPLIER_APPROVAL.equals(nodeCode)) return "approverName";
        if (NODE_SUPERVISION_CONFIRM.equals(nodeCode)) return "supervisorName";
        return "";
    }

    private String signDateKey(String nodeCode)
    {
        if (NODE_SUPPLIER_REVIEW.equals(nodeCode)) return "reviewerDate";
        if (NODE_SUPPLIER_APPROVAL.equals(nodeCode)) return "approverDate";
        if (NODE_SUPERVISION_CONFIRM.equals(nodeCode)) return "supervisorDate";
        return "";
    }

    private JSONArray stageOptions(JSONArray nodes)
    {
        // 阶段展示名只从流程节点派生，避免前端和后端分别维护节点文案。
        JSONArray options = new JSONArray();
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            Integer stage = stageForNode(node, i);
            if (stage == null)
            {
                continue;
            }
            JSONObject option = new JSONObject();
            option.put("label", trim(node.getString("name")));
            option.put("value", stage);
            options.add(option);
        }
        return options;
    }

    private Integer stageForNode(JSONObject node, int index)
    {
        if (node.getInteger("stage") != null)
        {
            return node.getInteger("stage");
        }
        String nodeCode = trim(node.getString("nodeCode")).toUpperCase();
        if (NODE_CHANGE_DRAFT.equals(nodeCode))
        {
            return STAGE_CHANGE_DRAFT;
        }
        if (NODE_SUPPLIER_REVIEW.equals(nodeCode))
        {
            return STAGE_SUPPLIER_REVIEW;
        }
        if (NODE_SUPPLIER_APPROVAL.equals(nodeCode))
        {
            return STAGE_SUPPLIER_APPROVAL;
        }
        if (NODE_SUPERVISION_CONFIRM.equals(nodeCode))
        {
            return STAGE_SUPERVISION_CONFIRM;
        }
        if (WorkflowNodeType.END == WorkflowNodeType.fromValue(node.get("type")))
        {
            return STAGE_COMPLETED;
        }
        return index + 1;
    }

    private int nodeIndexByStage(Integer stage)
    {
        if (stage == null || stage <= STAGE_CHANGE_DRAFT)
        {
            return 0;
        }
        if (stage == STAGE_SUPPLIER_REVIEW)
        {
            return 1;
        }
        if (stage == STAGE_SUPPLIER_APPROVAL)
        {
            return 2;
        }
        if (stage == STAGE_SUPERVISION_CONFIRM)
        {
            return 3;
        }
        return Math.max(0, stage - 1);
    }

    private JSONObject workflowRound(SysWorkflowTask task)
    {
        JSONObject round = new JSONObject();
        round.put("nodeRound", task.getNodeRound());
        round.put("nodeIndex", task.getNodeIndex());
        round.put("nodeCode", task.getNodeCode());
        round.put("nodeName", task.getNodeName());
        round.put("signMode", task.getSignMode());
        round.put("tasks", new JSONArray());
        return round;
    }

    private JSONObject workflowTask(SysWorkflowTask task)
    {
        JSONObject item = new JSONObject();
        item.put("taskId", task.getTaskId());
        item.put("recordType", task.getRecordType());
        item.put("assigneeUserId", task.getAssigneeUserId());
        item.put("assigneeUserName", task.getAssigneeUserName());
        item.put("taskStatus", task.getTaskStatus());
        item.put("actionCode", task.getActionCode());
        item.put("opinion", task.getOpinion());
        item.put("toNodeCode", task.getToNodeCode());
        item.put("toNodeName", task.getToNodeName());
        item.put("operateTime", task.getOperateTime());
        item.put("remark", task.getRemark());
        return item;
    }

    private JSONArray optionArray(Object[][] rows)
    {
        JSONArray options = new JSONArray();
        for (Object[] row : rows)
        {
            JSONObject option = new JSONObject();
            option.put("label", row[0]);
            option.put("value", row[1]);
            options.add(option);
        }
        return options;
    }

    private String sourceQualityPlanNo(SfNuclearQualityPlan source)
    {
        JSONObject data = sourcePlanFormData(source);
        return firstNotEmpty(source == null ? null : source.getPlanNo(), data.getString("qualityPlanNo"),
                data.getString("fileNo"), data.getString("internalNo"));
    }

    private JSONObject sourcePlanFormData(SfNuclearQualityPlan source)
    {
        JSONObject result = new JSONObject();
        if (source == null || StringUtils.isEmpty(source.getFormJson()))
        {
            return result;
        }
        try
        {
            JSONObject form = JSON.parseObject(source.getFormJson());
            if (form == null)
            {
                return result;
            }
            JSONObject data = form.getJSONObject("data");
            if (data != null)
            {
                result.putAll(data);
            }
        }
        catch (Exception ignored)
        {
            return result;
        }
        return result;
    }

    private String firstNotEmpty(String... values)
    {
        for (String value : values)
        {
            if (!StringUtils.isEmpty(trim(value)))
            {
                return trim(value);
            }
        }
        return "";
    }

    /** 将可选文本筛选去除首尾空格，空白值归一化为null。 */
    private String trimToNull(String value)
    {
        if (value == null || value.trim().isEmpty())
        {
            return null;
        }
        return value.trim();
    }

    private String trim(String value)
    {
        return value == null ? "" : value.trim();
    }

    /** 在业务保存与流程推进之间追加差异；外层事务失败时业务和审计一起回滚，日志归属原节点。 */
    private void recordFormChange(JSONObject before, SfCnncQualityPlanChange current, Long userId, String operName, String source)
    {
        if (current.getWorkflowInstanceId() == null) return;
        workflowInstanceService.recordFormSave(current.getWorkflowInstanceId(), userId, operName, source,
                WorkflowBusinessFormAudit.diff(BusinessFormKey.CNNC_QUALITY_PLAN_CHANGE, before, WorkflowBusinessFormAudit.capture(current)));
    }
}
