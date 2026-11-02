package com.liangyu.system.service.impl;

import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.utils.WorkflowNodeActions;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfSupplierWitnessPlan;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.utils.WorkflowHistoryRoundSupport;
import com.liangyu.system.utils.WorkflowBusinessFormAudit;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.SfWitnessNoticeCurrentViewExportRequest;
import com.liangyu.system.domain.vo.SfWitnessNoticeCandidatePlan;
import com.liangyu.system.domain.vo.SfWitnessNoticeExportVo;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.BusinessYesNo;
import com.liangyu.system.enums.SfInternalWitnessPlanSourceType;
import com.liangyu.system.enums.SfInternalWitnessPlanStatus;
import com.liangyu.system.enums.SfSupplierWitnessPlanStatus;
import com.liangyu.system.enums.SfWitnessNoticeStage;
import com.liangyu.system.enums.SfWitnessNoticeStatus;
import com.liangyu.system.enums.SfWitnessNoticeParticipation;
import com.liangyu.system.enums.SfWitnessNoticePlanSourceType;
import com.liangyu.system.enums.SfWitnessNoticeYesNo;
import com.liangyu.system.enums.SfWitnessProductClass;
import com.liangyu.system.enums.WorkflowAction;
import com.liangyu.system.enums.WorkflowConfigStatus;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.WorkflowNodeType;
import com.liangyu.system.enums.WorkflowSignMode;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfWitnessNoticeService;
import com.liangyu.system.service.ISfSupplierWitnessPlanService;
import com.liangyu.system.service.ISysFormCodeService;
import com.liangyu.system.service.ISysWorkflowConfigService;
import com.liangyu.system.service.ISysNotificationService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import java.util.ArrayList;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SfWitnessNoticeServiceImpl implements ISfWitnessNoticeService
{
    @Autowired
    private com.liangyu.system.service.SfWitnessMaterialService materialService;
    @Autowired
    private com.liangyu.system.service.SfMeteringReportClient meteringReportClient;

    /** 查询并形成待保存报告副本；每次查询都执行当前节点权限检查。 */
    @Override
    public JSONObject queryMeteringReport(Long noticeId, Long userId, String username, String gaugeNo)
    {
        requireExecutionOperator(requireExisting(noticeId), userId);
        return materialService.report(noticeId, userId, username, meteringReportClient.fetch(gaugeNo));
    }

    /** 文件上传与整单保存使用同一执行节点权限，避免只依赖页面禁用状态。 */
    @Override
    public JSONObject uploadSiteMaterial(Long noticeId, Long userId, String username,
            org.springframework.web.multipart.MultipartFile file)
    {
        SfWitnessNotice notice = requireExisting(noticeId);
        requireExecutionOperator(notice, userId);
        return materialService.upload(noticeId, userId, username, file);
    }

    private boolean isExecutionNode(SfWitnessNotice notice)
    {
        if (notice.getWorkflowInstanceId() == null) return false;
        SysWorkflowInstance instance = requireWorkflowInstance(notice);
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int index = currentNodeIndex(instance);
        return index >= 0 && index < nodes.size()
                && containsText(nodes.getJSONObject(index).getJSONArray("sectionKeys"), "exec_entry");
    }

    private void requireExecutionOperator(SfWitnessNotice notice, Long userId)
    {
        requireEditable(notice);
        if (!isExecutionNode(notice)) throw new ServiceException("只有当前执行节点可修改现场资料和量具报告");
        requireCanOperate(notice, userId, "修改执行资料");
    }

    /** 整单请求仅允许执行办理人改变现场资料；回执将客户端元数据替换为服务端事实。 */
    private void protectExecutionMaterials(SfWitnessNotice incoming, SfWitnessNotice previous, Long userId)
    {
        JSONArray oldAttachments = JSON.parseArray(defaultJsonArray(previous.getAttachmentJson()));
        JSONArray attachments = incoming.getAttachmentJson() == null ? oldAttachments
                : JSON.parseArray(defaultJsonArray(incoming.getAttachmentJson()));
        JSONArray oldSite = siteMaterials(oldAttachments);
        JSONArray site = siteMaterials(attachments);
        if (!oldSite.equals(site))
        {
            requireExecutionOperator(previous, userId);
            JSONArray resolved = materialService.resolve(previous.getNoticeId(), userId, site, oldSite);
            attachments.removeIf(value -> value instanceof JSONObject item && "exec_site".equals(item.getString("sectionKey")));
            attachments.addAll(resolved);
        }
        incoming.setAttachmentJson(attachments.toJSONString());
        JSONObject oldExecution = parseJsonObject(previous.getExecutionJson(), "见证执行信息");
        JSONObject execution = incoming.getExecutionJson() == null ? oldExecution
                : parseJsonObject(incoming.getExecutionJson(), "见证执行信息");
        JSONArray oldReports = oldExecution.getJSONArray("gaugeReports");
        if (oldReports == null) oldReports = new JSONArray();
        JSONArray reports = execution.getJSONArray("gaugeReports");
        if (reports == null) reports = oldReports;
        if (!reports.equals(oldReports))
        {
            requireExecutionOperator(previous, userId);
            if (reports.size() > 50) throw new ServiceException("最多关联50件量具");
            JSONArray resolved = new JSONArray();
            Set<String> numbers = new HashSet<>();
            for (int i = 0; i < reports.size(); i++)
            {
                JSONObject row = reports.getJSONObject(i);
                String no = row == null ? "" : trim(row.getString("gaugeNo"));
                if (no.isEmpty()) continue;
                if (no.length() > 100 || !numbers.add(no)) throw new ServiceException("量具编号过长或重复");
                if (StringUtils.isEmpty(row.getString("uid")))
                {
                    JSONObject pending = new JSONObject();
                    pending.put("gaugeNo", no);
                    resolved.add(pending);
                }
                else
                {
                    if (!"exec_report".equals(row.getString("sectionKey")))
                        throw new ServiceException("量具报告引用无效，请重新查询");
                    JSONArray one = new JSONArray();
                    one.add(row);
                    resolved.addAll(materialService.resolve(previous.getNoticeId(), userId, one, oldReports));
                }
            }
            reports = resolved;
        }
        if (!reports.isEmpty() || execution.containsKey("gaugeReports")) execution.put("gaugeReports", reports);
        // 执行正文也只能在执行节点修改，其他节点整单提交必须保留已保存的执行事实。
        incoming.setExecutionJson(isExecutionNode(previous) ? execution.toJSONString() : previous.getExecutionJson());
        if (!isExecutionNode(previous)) incoming.setWitnessResult(previous.getWitnessResult());
    }

    private JSONArray siteMaterials(JSONArray attachments)
    {
        JSONArray result = new JSONArray();
        for (int i = 0; i < attachments.size(); i++)
        {
            JSONObject item = attachments.getJSONObject(i);
            if (item != null && "exec_site".equals(item.getString("sectionKey"))) result.add(item);
        }
        return result;
    }

    private static final Integer FORM_KEY = BusinessFormKey.WITNESS_NOTICE.code();

    private static final Integer INTERNAL_FORM_KEY = BusinessFormKey.INTERNAL_WITNESS_PLAN.code();
    private static final Integer SOURCE_READY = SfInternalWitnessPlanStatus.NOTICE_READY.getCode();
    private static final Integer SOURCE_WAIT_EXECUTION = SfInternalWitnessPlanStatus.WAIT_EXECUTION.getCode();
    private static final Integer SOURCE_EXECUTING = SfInternalWitnessPlanStatus.EXECUTING.getCode();
    private static final Integer SOURCE_NOTICE_COMPLETED = SfInternalWitnessPlanStatus.NOTICE_COMPLETED.getCode();
    private static final Integer SOURCE_MANUALLY_CLOSED = SfInternalWitnessPlanStatus.MANUALLY_CLOSED.getCode();
    /** 签订情况“核电MQCP”编码（监造协议 agreement_status / 计划 plan_basis 同源）。 */
    private static final int NUCLEAR_PLAN_BASIS = 4;
    private static final int STATUS_DRAFT = SfWitnessNoticeStatus.DRAFT.getCode();
    private static final int STATUS_PROCESSING = SfWitnessNoticeStatus.PROCESSING.getCode();
    private static final int STATUS_CLOSED = SfWitnessNoticeStatus.CLOSED.getCode();
    private static final int STATUS_TERMINATED = SfWitnessNoticeStatus.TERMINATED.getCode();
    private static final int STAGE_ENTRY = SfWitnessNoticeStage.NOTICE_ENTRY.getCode();
    private static final int STAGE_CUSTOMER = SfWitnessNoticeStage.CUSTOMER_ATTEND.getCode();
    private static final int STAGE_INTERNAL = SfWitnessNoticeStage.INTERNAL_ATTEND.getCode();
    private static final int STAGE_EXECUTION = SfWitnessNoticeStage.EXECUTION.getCode();
    private static final int STAGE_CLOSE = SfWitnessNoticeStage.CLOSE.getCode();
    private static final int STAGE_COMPLETED = SfWitnessNoticeStage.COMPLETED.getCode();
    private static final String WORK_AREA_DICT = "work_area";
    private static final String WITNESS_POINT_DICT = "witness_point";
    private static final String PLAN_PROCESS_DICT = "plan_process";
    private static final String SUPPLIER_WITNESS_POINT_DICT = "customer_witness_point";
    private static final String SUPPLIER_PLAN_PROCESS_DICT = "customer_witness_process";

    @Autowired
    private CurrentViewExportColumnTitleResolver currentViewExportColumnTitleResolver;

    @Autowired
    private SfWitnessNoticeMapper witnessNoticeMapper;

    @Autowired
    private ISysWorkflowInstanceService workflowInstanceService;

    @Autowired
    private ISysWorkflowConfigService workflowConfigService;

    @Autowired
    private ISysFormCodeService formCodeService;

    @Autowired
    private ISysNotificationService notificationService;

    @Autowired
    private ISfSupplierWitnessPlanService supplierWitnessPlanService;

    @Autowired
    private ISfDictDataService dictDataService;

    public void setWitnessNoticeMapper(SfWitnessNoticeMapper witnessNoticeMapper)
    {
        this.witnessNoticeMapper = witnessNoticeMapper;
    }

    @Override
    public JSONObject selectWitnessNoticeMeta(boolean includeWorkflow, Long userId)
    {
        JSONArray nodes = readEnabledNodesOrEmpty();
        JSONObject data = witnessNoticeOptions(nodes);
        data.put("initialCanOperate", canStartWorkflow(userId));
        data.put("firstNodeHasAssignees", workflowInstanceService.hasFirstNodeAssignees(FORM_KEY));
        if (includeWorkflow)
        {
            data.put("workflowNodes", workflowNodes(nodes));
        }
        return data;
    }

    /** 业务选项本身只读；未落库预填页不能经普通meta触发工作流快照自动发布。 */
    private JSONObject witnessNoticeOptions(JSONArray nodes)
    {
        JSONObject data = new JSONObject();
        data.put("yesNoOptions", SfWitnessNoticeYesNo.options());
        data.put("reNotifyDefault", SfWitnessNoticeYesNo.NO.getCode());
        data.put("reNotifyOptions", SfWitnessNoticeYesNo.options(SfWitnessNoticeYesNo.YES, SfWitnessNoticeYesNo.NO));
        data.put("participationDefault", SfWitnessNoticeParticipation.PARTICIPATE.getCode());
        data.put("participationOptions", SfWitnessNoticeParticipation.options());
        data.put("statusOptions", SfWitnessNoticeStatus.options());
        data.put("terminalStatuses", SfWitnessNoticeStatus.terminalStatuses());
        JSONArray stageOptions = SfWitnessNoticeStage.options();
        Map<Integer, String> labels = stageLabels(nodes);
        for (int i = 0; i < stageOptions.size(); i++)
        {
            JSONObject option = stageOptions.getJSONObject(i);
            option.put("label", labels.get(option.getInteger("value")));
        }
        data.put("stageOptions", stageOptions);
        data.put("categoryTypeOptions", options(new Object[][] { { "厂内见证", 0 }, { "供方见证", 1 } }));
        data.put("productTypeOptions", options(new Object[][] { { "常规", 0 }, { "核电", 1 } }));
        data.put("menuId", BusinessFormKey.WITNESS_NOTICE.legacyMenuId());
        data.put("dictTypes", Map.of(
                "workArea", WORK_AREA_DICT,
                "planProcess", PLAN_PROCESS_DICT,
                "witnessPoint", WITNESS_POINT_DICT,
                "supplierPlanProcess", SUPPLIER_PLAN_PROCESS_DICT,
                "supplierWitnessPoint", SUPPLIER_WITNESS_POINT_DICT));
        data.put("planProcessOptions", dictOptions(PLAN_PROCESS_DICT));
        data.put("witnessPointOptions", dictOptions(WITNESS_POINT_DICT));
        data.put("supplierPlanProcessOptions", dictOptions(SUPPLIER_PLAN_PROCESS_DICT));
        data.put("supplierWitnessPointOptions", dictOptions(SUPPLIER_WITNESS_POINT_DICT));
        data.put("workAreaOptions", dictOptions(WORK_AREA_DICT));
        data.put("witnessResultOptions", options(new Object[][] { { "合格", 1 }, { "不合格", 2 }, { "待处理", 3 } }));
        data.put("auditResultOptions", options(new Object[][] { { "通过", 1 }, { "退回", 2 } }));
        return data;
    }

    @Override
    public List<SfWitnessNotice> selectWitnessNoticeList(SfWitnessNotice notice)
    {
        normalizeQuery(notice);
        List<SfWitnessNotice> rows = witnessNoticeMapper.selectWitnessNoticeList(notice);
        Map<Integer, String> labels = stageLabels(readEnabledNodesOrEmpty());
        for (SfWitnessNotice row : rows)
        {
            fillLabels(row, labels);
        }
        workflowInstanceService.fillWorkflowListPermissions(FORM_KEY, rows, SecurityUtils.getUserId(),
                SfWitnessNotice::getWorkflowInstanceId, this::isTerminal, SfWitnessNotice::setCanOperate);
        return rows;
    }

    @Override
    public List<SfWitnessNoticeExportVo> selectWitnessNoticeExportList(SfWitnessNotice notice)
    {
        List<SfWitnessNoticeExportVo> rows = new ArrayList<>();
        for (SfWitnessNotice item : selectWitnessNoticeList(notice))
        {
            SfWitnessNoticeExportVo row = new SfWitnessNoticeExportVo();
            row.setNoticeNo(item.getNoticeNo());
            row.setCategoryTypeLabel(item.getCategoryTypeLabel());
            row.setProductTypeLabel(item.getProductTypeLabel());
            row.setComponentName(item.getComponentName());
            row.setSupplierName(item.getSupplierName());
            row.setCustomerWitnessLabel(item.getCustomerWitnessLabel());
            row.setIsNuclearLabel(item.getIsNuclearLabel());
            row.setWitnessDate(item.getWitnessDate());
            row.setProgress(item.getProgress());
            row.setStageLabel(item.getStageLabel());
            row.setStatusLabel(item.getStatusLabel());
            rows.add(row);
        }
        return rows;
    }

    /**
     * 按见证通知当前可见列导出全部匹配或所选记录。
     *
     * @param response HTTP响应
     * @param request 当前视图、范围、筛选和排序参数
     */
    @Override
    public void exportCurrentView(HttpServletResponse response, SfWitnessNoticeCurrentViewExportRequest request)
    {
        validateCurrentViewRequest(request);
        List<CurrentViewExcelExporter.Column<SfWitnessNotice>> columns = resolveCurrentViewColumns(
            request.getView().getColumns(), currentViewRegistry());
        columns = currentViewExportColumnTitleResolver.resolve(
            request.getView().getTableName(), columns);
        List<SfWitnessNotice> rows = resolveCurrentViewNotices(request);
        if (rows.isEmpty())
        {
            throw badRequest(CurrentViewExportScope.ALL.equals(request.getScope())
                ? "当前筛选条件下没有可导出的见证通知" : "请选择要导出的见证通知");
        }
        CurrentViewExcelExporter.export(response, rows, columns, "见证通知当前列表",
            "见证通知当前列表.xlsx");
    }

    /** 校验见证通知当前视图的结构、表格标识、筛选枚举和排序参数。 */
    private void validateCurrentViewRequest(SfWitnessNoticeCurrentViewExportRequest request)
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
        if (!"plan-witness-notice".equals(request.getView().getTableName().trim()))
        {
            throw badRequest("当前接口不支持表格标识：" + request.getView().getTableName());
        }
        if (request.getView().getColumns() == null || request.getView().getColumns().isEmpty())
        {
            throw badRequest("当前视图至少保留一个可导出业务列");
        }
        validateRange(request.getCustomerWitness(), 0, 1, "客户见证筛选值不正确");
        validateRange(request.getIsNuclear(), 0, 1, "是否核电筛选值不正确");
        validateRange(request.getStage(), STAGE_ENTRY, STAGE_COMPLETED, "阶段筛选值不正确");
        validateRange(request.getStatus(), STATUS_DRAFT, STATUS_TERMINATED, "状态筛选值不正确");
        if (StringUtils.isBlank(trimToNull(request.getOrderByColumn()))
                && StringUtils.isNotBlank(trimToNull(request.getIsAsc())))
        {
            throw badRequest("排序方向必须与排序字段同时提交");
        }
    }

    /** 导出请求的日期是字符串；非法日期明确报错，避免静默丢弃筛选后导出超出预期的数据。 */
    private Date parseExportDate(String value, String label)
    {
        String text = trimToNull(value);
        if (text == null) return null;
        Date parsed = DateUtils.parseDate(text);
        if (parsed == null) throw badRequest(label + "格式不正确");
        return parsed;
    }

    /** 按全部或所选范围查询见证通知，并保留 Mapper 返回的当前列表数据库排序。 */
    private List<SfWitnessNotice> resolveCurrentViewNotices(SfWitnessNoticeCurrentViewExportRequest request)
    {
        SfWitnessNotice query = new SfWitnessNotice();
        query.getParams().put("exportSummary", Boolean.TRUE);
        List<Long> selectedIds = List.of();
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            selectedIds = normalizeSelectedNoticeIds(request.getNoticeIds());
            query.setNoticeIds(selectedIds.stream().map(String::valueOf).collect(Collectors.joining(",")));
        }
        else
        {
            query.setNoticeNo(trimToNull(request.getNoticeNo()));
            query.setComponentName(trimToNull(request.getComponentName()));
            query.setSupplierName(trimToNull(request.getSupplierName()));
            query.setCustomerWitness(request.getCustomerWitness());
            query.setIsNuclear(request.getIsNuclear());
            query.setStage(request.getStage());
            query.setStatus(request.getStatus());
            query.setBeginCreateTime(parseExportDate(request.getBeginCreateTime(), "开始创建时间"));
            query.setEndCreateTime(parseExportDate(request.getEndCreateTime(), "结束创建时间"));
            query.setFilter(trimToNull(request.getFilter()));
        }
        applyCurrentViewOrder(query, request.getOrderByColumn(), request.getIsAsc());

        List<SfWitnessNotice> queried = selectWitnessNoticeList(query);
        List<SfWitnessNotice> notices = queried == null ? new ArrayList<>() : new ArrayList<>(queried);
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            Set<Long> foundNoticeIds = new HashSet<>();
            for (SfWitnessNotice notice : notices)
            {
                if (notice != null && notice.getNoticeId() != null)
                {
                    foundNoticeIds.add(notice.getNoticeId());
                }
            }
            for (Long noticeId : selectedIds)
            {
                if (!foundNoticeIds.contains(noticeId))
                {
                    throw badRequest("见证通知ID " + noticeId + " 不存在或不可导出");
                }
            }
        }
        return notices;
    }

    /** 校验当前列表排序字段和方向，并写入仅供 Mapper 使用的固定白名单参数。 */
    private void applyCurrentViewOrder(SfWitnessNotice query, String orderByColumn, String isAsc)
    {
        String requestedColumn = trimToNull(orderByColumn);
        if (requestedColumn == null)
        {
            return;
        }
        String normalizedColumn = switch (requestedColumn)
        {
            case "noticeNo", "categoryType", "productType", "componentName", "supplierName",
                    "customerWitness", "isNuclear", "witnessDate", "progress", "stage", "status",
                    "jobNo", "projectName", "planBasis", "planProcess", "witnessPoint",
                    "plannedWitnessDate", "noticeDays", "noticeDate", "workArea", "serialNo",
                    "supplierWitness", "supplierContact", "supplierPhone", "customerAttendDate",
                    "witnessResult", "auditResult", "currentNodeName", "currentAssigneeName",
                    "createBy", "createTime", "remark", "updateBy", "updateTime" -> requestedColumn;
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

    /** 校验并规范化所选见证通知ID，禁止空值、非正数和重复值。 */
    private List<Long> normalizeSelectedNoticeIds(List<Long> noticeIds)
    {
        if (noticeIds == null || noticeIds.isEmpty())
        {
            throw badRequest("请选择要导出的见证通知");
        }
        LinkedHashSet<Long> normalized = new LinkedHashSet<>();
        for (Long noticeId : noticeIds)
        {
            if (noticeId == null || noticeId <= 0)
            {
                throw badRequest("见证通知ID必须为正整数");
            }
            if (!normalized.add(noticeId))
            {
                throw badRequest("见证通知ID存在重复值：" + noticeId);
            }
        }
        return new ArrayList<>(normalized);
    }

    /** 注册见证通知当前列表允许导出的业务列及页面显示值。 */
    private Map<String, CurrentViewExcelExporter.Column<SfWitnessNotice>> currentViewRegistry()
    {
        Map<String, CurrentViewExcelExporter.Column<SfWitnessNotice>> registry = new LinkedHashMap<>();
        registry.put("noticeNo", registeredColumn("noticeNo", "通知单编号", 190, SfWitnessNotice::getNoticeNo));
        registry.put("categoryType", registeredColumn("categoryType", "大分类", 120,
            SfWitnessNotice::getCategoryTypeLabel));
        registry.put("productType", registeredColumn("productType", "产品类型", 120,
            SfWitnessNotice::getProductTypeLabel));
        registry.put("componentName", registeredColumn("componentName", "部件名称", 180,
            SfWitnessNotice::getComponentName));
        registry.put("supplierName", registeredColumn("supplierName", "供方名称", 180,
            SfWitnessNotice::getSupplierName));
        registry.put("customerWitness", registeredColumn("customerWitness", "客户见证", 110,
            notice -> currentViewText(notice.getCustomerWitnessLabel())));
        registry.put("isNuclear", registeredColumn("isNuclear", "是否核电", 110,
            notice -> currentViewText(notice.getIsNuclearLabel())));
        registry.put("witnessDate", registeredColumn("witnessDate", "见证日期", 130,
            notice -> formatCurrentViewDate(notice.getWitnessDate())));
        registry.put("progress", registeredColumn("progress", "进度", 160, SfWitnessNotice::getProgress));
        registry.put("stage", registeredColumn("stage", "当前阶段", 190, SfWitnessNotice::getStageLabel));
        registry.put("status", registeredColumn("status", "状态", 120, SfWitnessNotice::getStatus));
        registry.put("jobNo", registeredColumn("jobNo", "项目工号", 150, SfWitnessNotice::getJobNo));
        registry.put("projectName", registeredColumn("projectName", "项目名称", 180, SfWitnessNotice::getProjectName));
        registry.put("planBasis", registeredColumn("planBasis", "计划依据类型", 150, SfWitnessNotice::getPlanBasis));
        registry.put("planProcess", registeredColumn("planProcess", "工序名称", 180, SfWitnessNotice::getPlanProcess));
        registry.put("witnessPoint", registeredColumn("witnessPoint", "见证点", 220, SfWitnessNotice::getWitnessPoint));
        registry.put("plannedWitnessDate", registeredColumn("plannedWitnessDate", "计划见证日期", 140,
            notice -> formatCurrentViewDate(notice.getPlannedWitnessDate())));
        registry.put("noticeDays", registeredColumn("noticeDays", "提前通知天数", 120, SfWitnessNotice::getNoticeDays));
        registry.put("noticeDate", registeredColumn("noticeDate", "提前通知日期", 140,
            notice -> formatCurrentViewDate(notice.getNoticeDate())));
        registry.put("workArea", registeredColumn("workArea", "工区", 130, SfWitnessNotice::getWorkArea));
        registry.put("serialNo", registeredColumn("serialNo", "序号", 100, SfWitnessNotice::getSerialNo));
        registry.put("supplierWitness", registeredColumn("supplierWitness", "供方见证人", 130, SfWitnessNotice::getSupplierWitness));
        registry.put("supplierContact", registeredColumn("supplierContact", "供方联系人", 130, SfWitnessNotice::getSupplierContact));
        registry.put("supplierPhone", registeredColumn("supplierPhone", "供方联系电话", 140, SfWitnessNotice::getSupplierPhone));
        registry.put("customerAttendDate", registeredColumn("customerAttendDate", "客户参加日期", 140,
            notice -> formatCurrentViewDate(notice.getCustomerAttendDate())));
        registry.put("witnessResult", registeredColumn("witnessResult", "见证结果", 140, SfWitnessNotice::getWitnessResult));
        registry.put("auditResult", registeredColumn("auditResult", "审核结果", 140, SfWitnessNotice::getAuditResult));
        registry.put("currentNodeName", registeredColumn("currentNodeName", "当前节点", 160, SfWitnessNotice::getCurrentNodeName));
        registry.put("currentAssigneeName", registeredColumn("currentAssigneeName", "当前办理人", 140, SfWitnessNotice::getCurrentAssigneeName));
        registry.put("createBy", registeredColumn("createBy", "创建人", 130, SfWitnessNotice::getCreateBy));
        registry.put("createTime", registeredColumn("createTime", "创建时间", 180,
            notice -> formatCurrentViewDate(notice.getCreateTime())));
        registry.put("remark", registeredColumn("remark", "备注", 240, SfWitnessNotice::getRemark));
        registry.put("updateBy", registeredColumn("updateBy", "更新人", 130, SfWitnessNotice::getUpdateBy));
        registry.put("updateTime", registeredColumn("updateTime", "更新时间", 180,
            notice -> formatCurrentViewDate(notice.getUpdateTime())));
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

    /** 校验可选整数筛选范围。 */
    private void validateRange(Integer value, int min, int max, String message)
    {
        if (value != null && (value < min || value > max))
        {
            throw badRequest(message);
        }
    }

    /** 将页面以短横线展示的空文本转换为相同导出值。 */
    private String currentViewText(String value)
    {
        return StringUtils.isEmpty(value) ? "-" : value;
    }

    /** 将见证日期转换为当前列表使用的日期格式。 */
    private String formatCurrentViewDate(Date value)
    {
        return value == null ? "-" : DateUtils.parseDateToStr("yyyy-MM-dd", value);
    }

    /** 创建统一的HTTP 400导出参数异常。 */
    private ServiceException badRequest(String message)
    {
        return new ServiceException(message, HttpStatus.BAD_REQUEST);
    }

    @Override
    public List<SfWitnessNoticeCandidatePlan> selectCandidateWitnessPlanList(SfWitnessNoticeCandidatePlan plan)
    {
        normalizeCandidate(plan);
        SfWitnessNoticeCandidatePlan query = plan == null ? new SfWitnessNoticeCandidatePlan() : plan;
        if (query.getSourceType() != null && SfWitnessNoticePlanSourceType.fromCode(query.getSourceType()) == null)
        {
            throw badRequest("来源类型仅支持0（厂内）或1（供方）");
        }
        query.getParams().put("internalCandidatePlanStatus", SfInternalWitnessPlanStatus.NOTICE_READY.getCode());
        query.getParams().put("supplierCandidatePlanStatus", SfSupplierWitnessPlanStatus.NOTICE_READY.getCode());
        query.getParams().put("internalSourceType", SfWitnessNoticePlanSourceType.INTERNAL.getCode());
        query.getParams().put("supplierSourceType", SfWitnessNoticePlanSourceType.SUPPLIER.getCode());
        query.getParams().put("internalSourceLabel", SfWitnessNoticePlanSourceType.INTERNAL.getLabel());
        query.getParams().put("supplierSourceLabel", SfWitnessNoticePlanSourceType.SUPPLIER.getLabel());
        return witnessNoticeMapper.selectCandidateWitnessPlanList(query);
    }

    @Override
    public SfWitnessNotice selectWitnessNoticeById(Long noticeId, Long userId)
    {
        SfWitnessNotice notice = requireExisting(noticeId);
        fillSourcePlanText(notice);
        enrichWorkflowSummary(notice);
        // 先确定实例真实阶段，再生成文案，避免旧业务阶段与完成节点名称混用。
        fillLabels(notice, stageLabels(notice.getWorkflowNodes()));
        notice.setCanOperate(canOperate(notice, userId));
        notice.setCanTerminate(canTerminate(notice, userId));
        notice.setCanWithdraw(canWithdraw(notice, userId));
        return notice;
    }

    @Override
    // 历史聚合在本次查询内复用实例读取，保留任务、日志、沟通记录的原有校验。
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public JSONObject selectWorkflowHistory(Long noticeId)
    {
        SfWitnessNotice notice = requireExisting(noticeId);
        JSONObject result = new JSONObject();
        JSONArray rounds = new JSONArray();
        result.put("rounds", rounds);
        if (notice.getWorkflowInstanceId() == null)
        {
            result.put("logs", new JSONArray());
            return result;
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(notice.getWorkflowInstanceId());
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
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice createFromInternalPlan(Long planId, String operName, Long userId)
    {
        SfInternalWitnessPlan source = requireLockedInternalPlan(planId);
        SfWitnessNotice exists = witnessNoticeMapper.selectOngoingWitnessNoticeByInternalPlanId(planId);
        if (exists != null)
        {
            throw new ServiceException("已有进行中的见证通知单，不能再次发起");
        }
        if (witnessNoticeMapper.selectLatestWitnessNoticeByInternalPlanId(planId) != null)
        {
            throw new ServiceException("该厂内见证计划已发起过通知单，请使用再开通知单");
        }
        SysWorkflowInstance sourceInstance = workflowInstanceService.selectWorkflowInstanceByBusiness(
                INTERNAL_FORM_KEY, planId);
        if (sourceInstance != null
                && Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(sourceInstance.getInstanceStatus()))
        {
            return createFromInternalPlanWorkflowTask(source, sourceInstance, operName, userId);
        }
        requireCreatePlanStatus(source);
        SfWitnessNotice notice = insertFromInternalPlan(source, operName);
        reconcileInternalPlanNoticeState(planId, operName);
        return selectWitnessNoticeById(notice.getNoticeId(), userId);
    }

    /**
     * 历史通知保持创建时快照；重开在计划行锁内重新读取计划当前值。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice reopenFromInternalPlan(Long planId, String operName, Long userId)
    {
        SfInternalWitnessPlan source = requireLockedInternalPlan(planId);
        if (witnessNoticeMapper.selectOngoingWitnessNoticeByInternalPlanId(planId) != null)
        {
            throw new ServiceException("已有进行中的见证通知单，不能再次发起");
        }
        requireReopenPlanStatus(source);
        SfWitnessNotice latest = witnessNoticeMapper.selectLatestWitnessNoticeByInternalPlanId(planId);
        if (latest == null)
        {
            throw new ServiceException("该厂内见证计划从未发起过通知单，请使用发通知单");
        }
        if (!Integer.valueOf(STATUS_CLOSED).equals(latest.getStatus())
                && !Integer.valueOf(STATUS_TERMINATED).equals(latest.getStatus()))
        {
            throw new ServiceException("最新见证通知单尚未结束，不能再次发起");
        }
        // 兼容历史关闭数据：只释放技术唯一键，不修改旧通知的业务快照。
        witnessNoticeMapper.releaseTerminalInternalPlanActiveKeys(planId);
        SfWitnessNotice notice = insertFromInternalPlan(source, operName);
        reconcileInternalPlanNoticeState(planId, operName);
        return selectWitnessNoticeById(notice.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice createFromInternalPlanWorkflowTask(Long planId, SfWitnessNotice incoming,
            String operName, Long userId)
    {
        SfInternalWitnessPlan source = requireLockedInternalPlan(planId);
        SysWorkflowInstance instance = requireInternalWorkflowTask(source, userId);
        SfWitnessNotice notice = insertWorkflowTaskEntry(source, incoming, operName);
        finishInternalWorkflowTask(source, instance, userId, operName);
        return selectWitnessNoticeById(notice.getNoticeId(), userId);
    }

    /** 打开待办只准备表单，既不占用单号，也不改变来源任务或关联状态。 */
    @Override
    public JSONObject prepareFromInternalPlanWorkflowTask(Long planId, String operName, Long userId)
    {
        SfInternalWitnessPlan source = witnessNoticeMapper.selectInternalWitnessPlanById(planId);
        requireInternalWorkflowTask(source, userId);
        SfWitnessNotice notice = inheritSource(source);
        notice.setInternalPlanId(planId);
        notice.setCreateBy(operName);
        fillSourcePlanText(notice);
        JSONObject context;
        try
        {
            context = workflowInstanceService.prepareUnstartedWorkflow(FORM_KEY, userId, true);
        }
        catch (ServiceException error)
        {
            // 停用或缺少配置仍能保存普通草稿；默认文档模板不能授予提交权限。
            context = new JSONObject();
            context.put("nodes", readNodes(workflowConfigService.buildWorkflowConfigDraft(
                    BusinessFormKey.WITNESS_NOTICE.legacyMenuId()).getConfigJson()));
            context.put("canOperate", false);
            JSONObject action = new JSONObject();
            action.put("code", "submit");
            action.put("label", "提交");
            action.put("visible", true);
            action.put("enabled", false);
            action.put("disabledReason", error.getMessage());
            JSONArray actions = new JSONArray();
            actions.add(action);
            JSONObject runtime = new JSONObject();
            runtime.put("actions", actions);
            context.put("runtimeActions", runtime);
        }
        JSONArray nodes = context.getJSONArray("nodes");
        notice.setWorkflowNodes(workflowNodes(nodes));
        notice.setCanOperate(context.getBoolean("canOperate"));
        enrichWorkflowButtons(notice, nodes, 0);
        if (!nodes.isEmpty())
        {
            notice.setCurrentNodeCode(nodes.getJSONObject(0).getString("nodeCode"));
            JSONArray assignees = nodes.getJSONObject(0).getJSONArray("assignees");
            if (assignees != null)
            {
                List<Long> ids = new ArrayList<>();
                List<String> names = new ArrayList<>();
                for (int i = 0; i < assignees.size(); i++)
                {
                    JSONObject person = assignees.getJSONObject(i);
                    ids.add(person.getLong("userId"));
                    names.add(firstNotBlank(person.getString("nickName"), person.getString("userName")));
                }
                notice.setCurrentAssigneeIds(ids);
                notice.setCurrentAssigneeName(String.join("、", names));
            }
        }
        fillLabels(notice, stageLabels(nodes));
        JSONObject result = new JSONObject();
        result.put("notice", notice);
        result.put("runtimeActions", context.getJSONObject("runtimeActions"));
        result.put("firstNodeHasAssignees", context.getBoolean("firstNodeHasAssignees"));
        JSONObject meta = witnessNoticeOptions(nodes);
        meta.put("firstNodeHasAssignees", context.getBoolean("firstNodeHasAssignees"));
        meta.put("initialCanOperate", context.getBoolean("canOperate"));
        result.put("meta", meta);
        return result;
    }

    /** 未落库通知不借用来源计划ID充当通知业务ID。 */
    @Override
    public JSONObject previewInternalPlanWorkflowTaskSubmit(Long planId, Long userId)
    {
        requireInternalWorkflowTask(witnessNoticeMapper.selectInternalWitnessPlanById(planId), userId);
        return workflowInstanceService.previewStartSubmit(FORM_KEY, userId, true);
    }

    /** 两个流程的写入同事务提交；任一权限、必填或推进失败都不能留下半张通知。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice submitFromInternalPlanWorkflowTask(Long planId, SfWitnessNotice incoming,
            String operName, Long userId)
    {
        SfInternalWitnessPlan source = requireLockedInternalPlan(planId);
        SysWorkflowInstance instance = requireInternalWorkflowTask(source, userId);
        SfWitnessNotice notice = insertWorkflowTaskEntry(source, incoming, operName);
        SfWitnessNotice submitted = submitWitnessNotice(notice.getNoticeId(), notice, operName, userId, true);
        finishInternalWorkflowTask(source, instance, userId, operName);
        return submitted;
    }

    /** 来源待办权限独立于通知首节点权限，且所有写入前必须重新校验。 */
    private SysWorkflowInstance requireInternalWorkflowTask(SfInternalWitnessPlan source, Long userId)
    {
        if (source == null) throw new ServiceException("厂内见证计划不存在");
        if (witnessNoticeMapper.selectOngoingWitnessNoticeByInternalPlanId(source.getPlanId()) != null)
            throw new ServiceException("已有进行中的见证通知单，不能再次发起");
        requireCandidatePlanStatus(source);
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceByBusiness(
                INTERNAL_FORM_KEY, source.getPlanId());
        if (instance == null || !Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
            throw new ServiceException("厂内见证计划当前没有可办理的待发通知单流程任务");
        requireInternalNoticeNode(instance, userId);
        return instance;
    }

    /** 仅接收通知首节点可编辑字段；来源身份、后续节点、流程和审计字段全部由后端确定。 */
    private SfWitnessNotice insertWorkflowTaskEntry(SfInternalWitnessPlan source, SfWitnessNotice incoming, String operName)
    {
        SfWitnessNotice notice = inheritSource(source);
        if (incoming != null)
        {
            notice.setCategoryType(incoming.getCategoryType());
            notice.setProductType(incoming.getProductType());
            notice.setIsNuclear(incoming.getIsNuclear());
            notice.setComponentName(incoming.getComponentName());
            notice.setJobNo(incoming.getJobNo());
            notice.setSupplierName(incoming.getSupplierName());
            notice.setWitnessPoint(incoming.getWitnessPoint());
            notice.setPlanProcess(incoming.getPlanProcess());
            notice.setWitnessDate(incoming.getWitnessDate());
            notice.setNoticeDate(incoming.getNoticeDate());
            notice.setWorkArea(incoming.getWorkArea());
            JSONObject form = parseJsonObject(incoming.getFormJson(), "见证通知表单");
            form.keySet().retainAll(Set.of("witnessLocation", "onsiteContacts", "mqcpNo", "contactPhone"));
            notice.setFormJson(form.toJSONString());
            JSONArray attachments = JSON.parseArray(notice.getAttachmentJson());
            attachments.removeIf(value -> value instanceof JSONObject item && "notice_entry".equals(item.getString("sectionKey")));
            if (incoming.getAttachmentJson() != null)
            {
                JSONArray uploaded = JSON.parseArray(normalizeJsonArray(incoming.getAttachmentJson(), "附件信息"));
                for (int i = 0; i < uploaded.size(); i++)
                {
                    JSONObject item = uploaded.getJSONObject(i);
                    if (item != null && "notice_entry".equals(item.getString("sectionKey"))) attachments.add(item);
                }
            }
            notice.setAttachmentJson(attachments.toJSONString());
            notice.setWorkflowOpinion(incoming.getWorkflowOpinion());
            notice.setAdditionalTargetAssigneeIds(incoming.getAdditionalTargetAssigneeIds());
        }
        notice.setInternalPlanId(source.getPlanId());
        notice.setActiveKey("IWP:" + source.getPlanId());
        notice.setCreateBy(operName);
        normalize(notice);
        notice.setNoticeNo(formCodeService.nextCode(FORM_KEY, operName));
        witnessNoticeMapper.insertWitnessNotice(notice);
        return notice;
    }

    /** 保存草稿和直接提交都算完成来源办理，通知实例则只由首次提交创建。 */
    private void finishInternalWorkflowTask(SfInternalWitnessPlan source, SysWorkflowInstance instance,
            Long userId, String operName)
    {
        workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(), currentNodeIndex(instance),
                WorkflowAction.GENERATE_NOTICE.getCode(), userId, operName, null, operName);
        reconcileInternalPlanNoticeState(source.getPlanId(), operName);
    }

    /** 创建草稿与完成来源计划节点必须同事务，避免出现有通知单但待办仍未办结。 */
    private SfWitnessNotice createFromInternalPlanWorkflowTask(SfInternalWitnessPlan source,
            SysWorkflowInstance instance, String operName, Long userId)
    {
        requireCandidatePlanStatus(source);
        requireInternalNoticeNode(instance, userId);
        SfWitnessNotice notice = insertFromInternalPlan(source, operName);
        ensureWorkflowTaskDraft(notice, userId, operName);
        workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(), currentNodeIndex(instance),
                WorkflowAction.GENERATE_NOTICE.getCode(), userId, operName, null, operName);
        reconcileInternalPlanNoticeState(source.getPlanId(), operName);
        return selectWitnessNoticeById(notice.getNoticeId(), userId);
    }

    /**
     * 来源节点办理人继续作为通知单首节点办理人，避免来源流程办结后动态菜单和草稿编辑权限失效。
     */
    private void ensureWorkflowTaskDraft(SfWitnessNotice notice, Long userId, String operName)
    {
        if (notice.getWorkflowInstanceId() != null)
        {
            return;
        }
        SysWorkflowInstance noticeInstance = workflowInstanceService.startWorkflowInstance(FORM_KEY,
                notice.getNoticeId(), notice.getNoticeNo(), operName, Map.of(0, List.of(userId)));
        applyWorkflow(notice, noticeInstance);
        notice.setVersion((notice.getVersion() == null ? 0 : notice.getVersion()) + 1);
        notice.setUpdateBy(operName);
        if (witnessNoticeMapper.updateWitnessNotice(notice) <= 0)
        {
            throw new ServiceException("见证通知单流程状态写回失败");
        }
    }

    /**
     * 供方计划通知创建先复查有效通知，再锁定来源计划；第二次复查用于封闭并发重复点击窗口。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice createFromSupplierPlan(Long planId, String operName, Long userId)
    {
        SfWitnessNotice exists = witnessNoticeMapper.selectActiveWitnessNoticeBySupplierPlanId(planId);
        if (exists != null)
        {
            return selectWitnessNoticeById(exists.getNoticeId(), userId);
        }
        SfSupplierWitnessPlan source = supplierWitnessPlanService.requireNoticeReadyForCreate(planId);
        exists = witnessNoticeMapper.selectActiveWitnessNoticeBySupplierPlanId(planId);
        if (exists != null)
        {
            return selectWitnessNoticeById(exists.getNoticeId(), userId);
        }
        SfWitnessNotice notice = inheritSupplierSource(source);
        notice.setSourceProductType(trimToNull(
                witnessNoticeMapper.selectSupplierSourceProductType(source.getPlanId())));
        notice.setNoticeNo(formCodeService.nextCode(FORM_KEY, operName));
        notice.setSupplierPlanId(source.getPlanId());
        notice.setSupplierPlanVersion(source.getVersion());
        notice.setActiveKey("SWP:" + source.getPlanId());
        notice.setCreateBy(operName);
        witnessNoticeMapper.insertWitnessNotice(notice);
        supplierWitnessPlanService.bindCreatedNotice(source.getPlanId(), notice.getNoticeId(), notice.getNoticeNo(),
                operName, userId);
        return selectWitnessNoticeById(notice.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateWitnessNotice(SfWitnessNotice notice, String operName, Long userId,
            boolean hasDraftMenuPermission)
    {
        checkBody(notice);
        SfWitnessNotice old = requireLockedExisting(notice.getNoticeId());
        requireEditable(old);
        requireExpectedStage(old, notice);
        if (old.getWorkflowInstanceId() != null)
        {
            requireCanOperate(old, userId, "编辑");
        }
        else if (!hasDraftMenuPermission)
        {
            throw new ServiceException("当前用户没有对应按钮权限，不能编辑");
        }
        protectExecutionMaterials(notice, old, userId);
        mergeStableFields(notice, old);
        normalize(notice);
        syncSupplierWitnessFromSource(notice);
        syncCustomerWitnessFromCustomerAttendance(notice, old);
        notice.setUpdateBy(operName);
        notice.setVersion((old.getVersion() == null ? 0 : old.getVersion()) + 1);
        int rows = witnessNoticeMapper.updateWitnessNotice(notice);
        if (rows > 0 && old.getWorkflowInstanceId() != null) recordFormChange(WorkflowBusinessFormAudit.capture(old),
                requireLockedExisting(old.getNoticeId()), userId, operName, "暂存");
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice copyWitnessNotice(Long noticeId, String operName, Long userId)
    {
        SfWitnessNotice old = requireExisting(noticeId);
        if (old.getSupplierPlanId() != null)
        {
            throw new ServiceException("供方来源通知不能直接复制，请从原供方见证计划重新下发");
        }
        SfWitnessNotice copy = new SfWitnessNotice();
        copyEditableFields(copy, old);
        copy.setNoticeNo(formCodeService.nextCode(FORM_KEY, operName));
        copy.setInternalPlanId(null);
        copy.setSupplierPlanId(null);
        copy.setSupplierPlanVersion(null);
        copy.setSourceProductType(null);
        copy.setActiveKey(null);
        copy.setCustomerWitness(defaultCustomerWitness());
        copy.setSupplierWitness(null);
        copy.setWorkflowInstanceId(null);
        copy.setStage(STAGE_ENTRY);
        copy.setProgress(SfWitnessNoticeStage.NOTICE_ENTRY.getProgress());
        copy.setStatus(STATUS_DRAFT);
        copy.setVersion(0);
        copy.setDelFlag("0");
        copy.setCreateBy(operName);
        normalize(copy);
        witnessNoticeMapper.insertWitnessNotice(copy);
        return selectWitnessNoticeById(copy.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice linkInternalWitnessPlan(Long noticeId, Long planId, String operName, Long userId,
            boolean hasDraftMenuPermission)
    {
        SfWitnessNotice current = requireLockedExisting(noticeId);
        requireLinkableDraft(current);
        if (!hasDraftMenuPermission)
        {
            throw new ServiceException("当前用户没有对应按钮权限，不能选择来源计划");
        }
        SfInternalWitnessPlan source = requireCandidatePlan(planId);
        SfWitnessNotice exists = witnessNoticeMapper.selectOngoingWitnessNoticeByInternalPlanId(planId);
        if (exists != null && !current.getNoticeId().equals(exists.getNoticeId()))
        {
            throw new ServiceException("该厂内见证计划已生成见证通知");
        }
        SfWitnessNotice latest = witnessNoticeMapper.selectLatestWitnessNoticeByInternalPlanId(planId);
        if (latest != null && !current.getNoticeId().equals(latest.getNoticeId()))
        {
            throw new ServiceException("该厂内见证计划已发起过通知单，请从厂内见证计划再开通知单");
        }
        applySource(current, source);
        current.setInternalPlanId(source.getPlanId());
        current.setActiveKey("IWP:" + source.getPlanId());
        syncSupplierWitnessFromSource(current);
        current.setUpdateBy(operName);
        current.setVersion((current.getVersion() == null ? 0 : current.getVersion()) + 1);
        witnessNoticeMapper.updateWitnessNotice(current);
        reconcileInternalPlanNoticeState(planId, operName);
        return selectWitnessNoticeById(current.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice submitWitnessNotice(Long noticeId, SfWitnessNotice incoming, String operName, Long userId,
            boolean hasDraftSubmitPermission)
    {
        SfWitnessNotice current = requireLockedExisting(noticeId);
        requireEditable(current);
        requireExpectedStage(current, incoming);
        requireCanOperate(current, userId, "提交", hasDraftSubmitPermission);
        requireLinkedSourceBeforeStart(current);
        current = saveIncoming(current, incoming, operName, userId, "提交");
        syncSupplierWitnessFromSource(current);
        syncCustomerWitnessFromCustomerAttendance(current, current);
        backfillCloseAuditSnapshot(current, operName);
        validateCurrentStage(current);
        String opinion = incoming == null ? null : incoming.getWorkflowOpinion();
        List<Long> additionalTargetAssigneeIds = incoming == null ? null : incoming.getAdditionalTargetAssigneeIds();
        SysWorkflowInstance instance;
        boolean startWorkflow = current.getWorkflowInstanceId() == null;
        boolean firstSubmit = startWorkflow
                || (Integer.valueOf(STAGE_ENTRY).equals(current.getStage())
                    && Integer.valueOf(STATUS_DRAFT).equals(current.getStatus()));
        if (startWorkflow)
        {
            instance = workflowInstanceService.startWorkflowInstance(FORM_KEY, current.getNoticeId(), current.getNoticeNo(), operName);
            instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(), 0, primaryAction(instance),
                    userId, operName, opinion, operName, additionalTargetAssigneeIds);
            // 首次提交只进入预览确认的下一节点，后续节点必须由对应待办人办理。
        }
        else
        {
            SysWorkflowInstance active = requireWorkflowInstance(current);
            int nodeIndex = active.getCurrentNodeIndex() == null ? 0 : active.getCurrentNodeIndex();
            instance = workflowInstanceService.advanceWorkflowInstance(active.getInstanceId(), nodeIndex, primaryAction(active),
                    userId, operName, opinion, operName, additionalTargetAssigneeIds);
        }
        applyWorkflow(current, instance);
        if (current.getInternalPlanId() != null
                && Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus()))
        {
            current.setActiveKey(null);
        }
        current.setUpdateBy(operName);
        witnessNoticeMapper.updateWitnessNotice(current);
        syncSourcePlanAfterSubmit(current, firstSubmit, instance, operName, userId);
        return selectWitnessNoticeById(current.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice rejectWitnessNotice(Long noticeId, SfWitnessNotice incoming, String operName, Long userId)
    {
        SfWitnessNotice current = requireLockedExisting(noticeId);
        requireEditable(current);
        requireExpectedStage(current, incoming);
        requireCanOperate(current, userId, "退回");
        if (current.getWorkflowInstanceId() == null)
        {
            throw new ServiceException("流程尚未启动，不能退回");
        }
        current = saveIncoming(current, incoming, operName, userId, "退回");
        SysWorkflowInstance active = requireWorkflowInstance(current);
        int nodeIndex = active.getCurrentNodeIndex() == null ? 0 : active.getCurrentNodeIndex();
        if (nodeIndex <= 0)
        {
            throw new ServiceException("当前已经是首节点，不能退回");
        }
        String opinion = trim(incoming == null ? null : incoming.getWorkflowOpinion());
        SysWorkflowInstance instance = workflowInstanceService.rollbackWorkflowInstance(
                active.getInstanceId(), nodeIndex, nodeIndex - 1, "reject", userId, operName, opinion, operName);
        applyWorkflow(current, instance);
        current.setUpdateBy(operName);
        witnessNoticeMapper.updateWitnessNotice(current);
        reconcileInternalPlanNoticeState(current.getInternalPlanId(), operName);
        return selectWitnessNoticeById(current.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice rollbackWitnessNotice(Long noticeId, SfWitnessNotice incoming, String operName, Long userId)
    {
        SfWitnessNotice current = requireLockedExisting(noticeId);
        requireEditable(current);
        requireExpectedStage(current, incoming);
        requireCanOperate(current, userId, "回退");
        if (current.getWorkflowInstanceId() == null)
        {
            throw new ServiceException("流程尚未启动，不能回退");
        }
        current = saveIncoming(current, incoming, operName, userId, "回退");
        SysWorkflowInstance active = requireWorkflowInstance(current);
        int nodeIndex = active.getCurrentNodeIndex() == null ? 0 : active.getCurrentNodeIndex();
        SysWorkflowInstance instance = workflowInstanceService.rollbackWorkflowInstance(
                active.getInstanceId(), nodeIndex, incoming == null ? null : incoming.getRollbackTargetNodeCode(),
                userId, operName, trim(incoming == null ? null : incoming.getWorkflowOpinion()), operName);
        applyWorkflow(current, instance);
        current.setUpdateBy(operName);
        witnessNoticeMapper.updateWitnessNotice(current);
        reconcileInternalPlanNoticeState(current.getInternalPlanId(), operName);
        return selectWitnessNoticeById(current.getNoticeId(), userId);
    }

    @Override
    public JSONObject previewWitnessNoticeSubmit(Long noticeId, Long userId, boolean hasDraftSubmitPermission)
    {
        SfWitnessNotice current = requireExisting(noticeId);
        requireEditable(current);
        requireCanOperate(current, userId, "提交", hasDraftSubmitPermission);
        requireLinkedSourceBeforeStart(current);
        return workflowInstanceService.previewSubmit(FORM_KEY, current.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice withdrawWitnessNotice(Long noticeId, SfWitnessNotice incoming, String operName, Long userId)
    {
        SfWitnessNotice current = requireLockedExisting(noticeId);
        requireExpectedStage(current, incoming);
        SysWorkflowInstance instance = workflowInstanceService.withdrawWorkflowInstance(
                requireInstanceId(current), userId, operName, operName);
        applyWorkflow(current, instance);
        current.setUpdateBy(operName);
        witnessNoticeMapper.updateWitnessNotice(current);
        reconcileInternalPlanNoticeState(current.getInternalPlanId(), operName);
        return selectWitnessNoticeById(current.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice terminateWitnessNotice(Long noticeId, SfWitnessNotice incoming, String operName, Long userId)
    {
        SfWitnessNotice current = requireLockedExisting(noticeId);
        requireEditable(current);
        requireExpectedStage(current, incoming);
        requireCanTerminate(current, userId);
        String reason = trim(incoming == null ? null : incoming.getWorkflowOpinion());
        if (StringUtils.isEmpty(reason))
        {
            reason = trim(incoming == null ? null : incoming.getRemark());
        }
        if (StringUtils.isEmpty(reason))
        {
            throw new ServiceException("请填写终止原因");
        }
        if (current.getWorkflowInstanceId() != null)
        {
            workflowInstanceService.terminateWorkflowInstance(current.getWorkflowInstanceId(), userId, operName, reason, operName);
        }
        current.setStatus(STATUS_TERMINATED);
        current.setUpdateBy(operName);
        current.setRemark(reason);
        if (current.getSupplierPlanId() != null || current.getInternalPlanId() != null)
        {
            current.setActiveKey(null);
        }
        witnessNoticeMapper.updateWitnessNotice(current);
        reconcileInternalPlanNoticeState(current.getInternalPlanId(), operName);
        supplierWitnessPlanService.invalidateNotice(current, reason, operName, userId);
        return selectWitnessNoticeById(current.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteWitnessNoticeByIds(Long[] noticeIds, String operName, Long userId)
    {
        if (noticeIds == null || noticeIds.length == 0)
        {
            throw new ServiceException("请选择要删除的见证通知");
        }
        List<Long> draftWorkflowInstanceIds = new ArrayList<>();
        List<SfWitnessNotice> notices = new ArrayList<>();
        for (Long noticeId : noticeIds)
        {
            SfWitnessNotice notice = witnessNoticeMapper.selectWitnessNoticeByIdForUpdate(noticeId);
            if (notice == null)
            {
                throw new ServiceException("见证通知【ID=" + noticeId + "】不存在或已删除，不能删除");
            }
            requireDeletable(notice, draftWorkflowInstanceIds);
            notices.add(notice);
        }
        deleteDraftWorkflowInstances(draftWorkflowInstanceIds);
        int rows = witnessNoticeMapper.deleteWitnessNoticeByIds(noticeIds, operName);
        Set<Long> internalPlanIds = new LinkedHashSet<>();
        for (SfWitnessNotice notice : notices)
        {
            supplierWitnessPlanService.invalidateNotice(notice, "见证通知已删除或作废", operName, userId);
            if (notice.getInternalPlanId() != null)
            {
                internalPlanIds.add(notice.getInternalPlanId());
            }
        }
        for (Long internalPlanId : internalPlanIds)
        {
            reconcileInternalPlanNoticeState(internalPlanId, operName);
        }
        return rows;
    }

    private void requireDeletable(SfWitnessNotice notice, List<Long> draftWorkflowInstanceIds)
    {
        String number = StringUtils.isEmpty(notice.getNoticeNo()) ? "ID=" + notice.getNoticeId() : notice.getNoticeNo();
        String label = "见证通知【" + number + "】";
        Integer status = notice.getStatus();
        if (status == null)
        {
            throw new ServiceException(label + "业务状态缺失，不能删除");
        }
        if (Integer.valueOf(STATUS_DRAFT).equals(status))
        {
            if (notice.getWorkflowInstanceId() == null)
            {
                return;
            }
        }
        if (!Integer.valueOf(STATUS_DRAFT).equals(status)
                && !Integer.valueOf(STATUS_PROCESSING).equals(status)
                && !Integer.valueOf(STATUS_CLOSED).equals(status)
                && !Integer.valueOf(STATUS_TERMINATED).equals(status))
        {
            throw new ServiceException(label + "业务状态未知（" + status + "），不能删除");
        }
        String businessStatus = witnessNoticeStatusLabel(status);
        if (notice.getWorkflowInstanceId() == null)
        {
            throw new ServiceException(label + "缺少流程实例（业务状态：“" + businessStatus + "”），不能删除");
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(notice.getWorkflowInstanceId());
        if (instance == null)
        {
            throw new ServiceException(label + "流程实例“" + notice.getWorkflowInstanceId() + "”不存在，不能删除");
        }
        Integer workflowStatus = instance.getInstanceStatus();
        if (Integer.valueOf(STATUS_DRAFT).equals(status) && isRunningFirstNode(instance))
        {
            draftWorkflowInstanceIds.add(instance.getInstanceId());
            return;
        }
        if (Integer.valueOf(STATUS_CLOSED).equals(status)
                && Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(workflowStatus))
        {
            return;
        }
        if (Integer.valueOf(STATUS_TERMINATED).equals(status)
                && Integer.valueOf(WorkflowInstanceStatus.TERMINATED.getCode()).equals(workflowStatus))
        {
            return;
        }
        if (workflowStatus == null)
        {
            throw new ServiceException(label + "流程状态缺失，不能删除");
        }
        if (Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(workflowStatus))
        {
            throw new ServiceException(label + "流程仍在运行（业务状态：“" + businessStatus + "”），不能删除");
        }
        if (Integer.valueOf(WorkflowInstanceStatus.REJECTED.getCode()).equals(workflowStatus))
        {
            throw new ServiceException(label + "流程处于退回处理中，不能删除");
        }
        if (Integer.valueOf(WorkflowInstanceStatus.CANCELLED.getCode()).equals(workflowStatus))
        {
            throw new ServiceException(label + "流程已撤回或被系统取消，不能删除");
        }
        if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(workflowStatus))
        {
            throw new ServiceException(label + "业务状态“" + businessStatus + "”与流程状态“已完成”不一致，不能删除");
        }
        if (Integer.valueOf(WorkflowInstanceStatus.TERMINATED.getCode()).equals(workflowStatus))
        {
            throw new ServiceException(label + "业务状态“" + businessStatus + "”与流程状态“管理员终止”不一致，不能删除");
        }
        throw new ServiceException(label + "流程状态未知（" + workflowStatus + "），不能删除");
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

    private String witnessNoticeStatusLabel(Integer status)
    {
        for (SfWitnessNoticeStatus value : SfWitnessNoticeStatus.values())
        {
            if (Integer.valueOf(value.getCode()).equals(status))
            {
                return value.getLabel();
            }
        }
        return String.valueOf(status);
    }

    private SfInternalWitnessPlan requireCandidatePlan(Long planId)
    {
        SfInternalWitnessPlan source = requireLockedInternalPlan(planId);
        requireCandidatePlanStatus(source);
        return source;
    }

    private SfInternalWitnessPlan requireLockedInternalPlan(Long planId)
    {
        if (planId == null)
        {
            throw new ServiceException("请选择厂内见证计划");
        }
        SfInternalWitnessPlan source = witnessNoticeMapper.selectInternalWitnessPlanByIdForUpdate(planId);
        if (source == null)
        {
            throw new ServiceException("请选择待发通知单且没有有效通知单的厂内见证计划");
        }
        return source;
    }

    private void requireCandidatePlanStatus(SfInternalWitnessPlan source)
    {
        if (!Integer.valueOf(SOURCE_READY).equals(source.getPlanStatus()))
        {
            throw new ServiceException("请选择待发通知单且没有有效通知单的厂内见证计划");
        }
    }

    /** 历史通知全部软删除时按从未发起处理，兼容计划仍为执行完成状态。 */
    private void requireCreatePlanStatus(SfInternalWitnessPlan source)
    {
        if (Integer.valueOf(SOURCE_READY).equals(source.getPlanStatus()))
        {
            return;
        }
        if (Integer.valueOf(SOURCE_NOTICE_COMPLETED).equals(source.getPlanStatus()))
        {
            return;
        }
        throw new ServiceException("请选择待发通知单且没有有效通知单的厂内见证计划");
    }

    private void requireReopenPlanStatus(SfInternalWitnessPlan source)
    {
        if (!Integer.valueOf(SOURCE_READY).equals(source.getPlanStatus())
                && !Integer.valueOf(SOURCE_NOTICE_COMPLETED).equals(source.getPlanStatus()))
        {
            throw new ServiceException("只有待发通知单或见证通知已完成的厂内见证计划可以再开通知单");
        }
    }

    private boolean isInternalPlanNoticeCreatedStatus(Integer planStatus)
    {
        return Integer.valueOf(SOURCE_WAIT_EXECUTION).equals(planStatus)
                || Integer.valueOf(SOURCE_EXECUTING).equals(planStatus)
                || Integer.valueOf(SOURCE_NOTICE_COMPLETED).equals(planStatus);
    }

    /** 兼容新三节点和旧四节点，只按冻结节点的通知语义校验，不依赖历史下标。 */
    private void requireInternalNoticeNode(SysWorkflowInstance instance, Long userId)
    {
        int index = currentNodeIndex(instance);
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        JSONObject node = index >= 0 && index < nodes.size() ? nodes.getJSONObject(index) : null;
        JSONArray sections = node == null ? null : node.getJSONArray("sectionKeys");
        JSONArray actions = node == null ? null : node.getJSONArray("actions");
        boolean noticeNode = containsText(sections, "notice_ready")
                || containsText(actions, WorkflowAction.GENERATE_NOTICE.getCode());
        if (!noticeNode)
        {
            throw new ServiceException("当前流程节点不是待发通知单节点");
        }
        if (userId == null || !workflowInstanceService.isCurrentAssignee(INTERNAL_FORM_KEY,
                instance.getInstanceId(), userId))
        {
            throw new ServiceException("当前用户不是厂内见证计划当前节点办理人，不能创建见证通知单");
        }
    }

    private int currentNodeIndex(SysWorkflowInstance instance)
    {
        return instance == null || instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
    }

    private boolean containsText(JSONArray values, String expected)
    {
        if (values == null)
        {
            return false;
        }
        for (int i = 0; i < values.size(); i++)
        {
            if (expected.equals(values.getString(i)))
            {
                return true;
            }
        }
        return false;
    }

    private SfWitnessNotice insertFromInternalPlan(SfInternalWitnessPlan source, String operName)
    {
        SfWitnessNotice notice = inheritSource(source);
        notice.setNoticeNo(formCodeService.nextCode(FORM_KEY, operName));
        notice.setInternalPlanId(source.getPlanId());
        notice.setActiveKey("IWP:" + source.getPlanId());
        notice.setCreateBy(operName);
        witnessNoticeMapper.insertWitnessNotice(notice);
        return notice;
    }

    private SfWitnessNotice inheritSource(SfInternalWitnessPlan source)
    {
        SfWitnessNotice notice = new SfWitnessNotice();
        notice.setCategoryType(0);
        // 统计看板按通知产品分类区分常规/核电；原先固定写常规会让核电来源的点被算成常规，发起人仍可在通知页修改。
        boolean nuclear = isNuclearSource(source);
        notice.setProductType(nuclear ? SfWitnessProductClass.NUCLEAR.getCode() : SfWitnessProductClass.REGULAR.getCode());
        applySource(notice, source);
        notice.setCustomerWitness(defaultCustomerWitness());
        notice.setIsNuclear(nuclear ? SfWitnessNoticeYesNo.YES.getCode() : SfWitnessNoticeYesNo.NO.getCode());
        notice.setSupplierWitness(SfWitnessNoticeYesNo.NO.getCode());
        notice.setStage(STAGE_ENTRY);
        notice.setProgress(SfWitnessNoticeStage.NOTICE_ENTRY.getProgress());
        notice.setStatus(STATUS_DRAFT);
        notice.setVersion(0);
        notice.setDelFlag("0");
        normalize(notice);
        return notice;
    }

    /**
     * 以厂内计划上的“是否核电”为准（用户可在计划上手工修改）；
     * 升级前未回填的空值仍按核电计划来源或签订情况为核电MQCP兜底。
     */
    private static boolean isNuclearSource(SfInternalWitnessPlan source)
    {
        if (source.getIsNuclear() != null)
        {
            return Objects.equals(source.getIsNuclear(), BusinessYesNo.YES.getCode());
        }
        return Objects.equals(source.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode())
                || Objects.equals(source.getPlanBasis(), NUCLEAR_PLAN_BASIS);
    }

    /** 将供方计划当前版本复制成通知草稿快照；通知表后续编辑不反向覆盖计划内容。 */
    private SfWitnessNotice inheritSupplierSource(SfSupplierWitnessPlan source)
    {
        SfWitnessNotice notice = new SfWitnessNotice();
        notice.setCategoryType(1);
        // 产品类型沿用通知单现有必填口径，由发起人在通知页补充。
        notice.setProductType(null);
        notice.setJobNo(source.getJobNo());
        notice.setProjectName(source.getProjectName());
        notice.setPlanBasis(source.getPlanBasis());
        notice.setComponentName(source.getComponentName());
        notice.setSupplierName(source.getSupplierName());
        notice.setPlanProcess(source.getPlanProcess());
        notice.setWitnessPoint(source.getWitnessPoint());
        notice.setPlannedWitnessDate(source.getPlannedWitnessDate());
        notice.setWitnessDate(source.getPlannedWitnessDate());
        notice.setNoticeDays(source.getNoticeDays());
        notice.setNoticeDate(source.getNoticeDate());
        notice.setCustomerWitness(defaultCustomerWitness());
        notice.setIsNuclear(source.getIsNuclear());
        notice.setSupplierWitness(SfWitnessNoticeYesNo.YES.getCode());
        notice.setSupplierContact(source.getSupplierContact());
        notice.setSupplierPhone(source.getSupplierPhone());
        notice.setWitnessResult(source.getWitnessResult());
        notice.setStage(STAGE_ENTRY);
        notice.setProgress(SfWitnessNoticeStage.NOTICE_ENTRY.getProgress());
        notice.setStatus(STATUS_DRAFT);
        notice.setVersion(0);
        notice.setDelFlag("0");
        notice.setRemark(source.getRemark());
        normalize(notice);
        return notice;
    }

    /** 通知草稿先按数据库默认口径初始化，客户出席节点办理后再按“参与/放弃”覆盖。 */
    private Integer defaultCustomerWitness()
    {
        return SfWitnessNoticeYesNo.YES.getCode();
    }

    /** 将厂内计划快照写入通知单灰色来源字段，复制草稿重新选点时使用同一口径。 */
    private void applySource(SfWitnessNotice notice, SfInternalWitnessPlan source)
    {
        notice.setJobNo(source.getJobNo());
        notice.setProjectName(source.getProjectName());
        notice.setPlanBasis(source.getPlanBasis());
        notice.setComponentName(source.getComponentName());
        notice.setSourceProductType(trimToNull(source.getProductType()));
        notice.setPlanProcess(source.getPlanProcessValue());
        notice.setWitnessPoint(source.getWitnessPointValue());
        notice.setPlannedWitnessDate(source.getPlannedWitnessDate());
        notice.setWitnessDate(source.getPlannedWitnessDate());
        notice.setNoticeDays(source.getNoticeDays());
        notice.setNoticeDate(source.getNoticeDate());
        notice.setWorkArea(source.getWorkAreaValue());
        notice.setSerialNo(source.getSerialNo());
        notice.setIsAb(source.getIsAb());
        notice.setMatchOffset(source.getMatchOffset());
        notice.setAttachmentJson(defaultJsonArray(source.getAttachmentJson()));
    }

    private SfWitnessNotice saveIncoming(SfWitnessNotice current, SfWitnessNotice incoming, String operName, Long userId, String source)
    {
        if (incoming == null)
        {
            return current;
        }
        JSONObject before = current.getWorkflowInstanceId() == null ? null : WorkflowBusinessFormAudit.capture(current);
        protectExecutionMaterials(incoming, current, userId);
        mergeStableFields(incoming, current);
        normalize(incoming);
        syncSupplierWitnessFromSource(incoming);
        syncCustomerWitnessFromCustomerAttendance(incoming, current);
        incoming.setUpdateBy(operName);
        incoming.setVersion((current.getVersion() == null ? 0 : current.getVersion()) + 1);
        if (witnessNoticeMapper.updateWitnessNotice(incoming) <= 0)
            throw new ServiceException("表单保存失败，请刷新后重试");
        SfWitnessNotice saved = requireLockedExisting(current.getNoticeId());
        recordFormChange(before, saved, userId, operName, source);
        return saved;
    }

    /**
     * 客户见证摘要只跟随节点2的见证参与选择；其它节点不能用旧 payload 提前覆盖。
     */
    private void syncCustomerWitnessFromCustomerAttendance(SfWitnessNotice target, SfWitnessNotice previous)
    {
        if (target == null)
        {
            return;
        }
        Integer previousCustomerWitness = previous == null ? target.getCustomerWitness() : previous.getCustomerWitness();
        if (!Integer.valueOf(STAGE_CUSTOMER).equals(target.getStage()))
        {
            target.setCustomerWitness(previousCustomerWitness);
            return;
        }
        JSONObject data = parseAttendJsonObject(target.getCustomerAttendJson(), "客户出席信息");
        Integer participate = data.getInteger("participate");
        int customerWitness = Integer.valueOf(SfWitnessNoticeParticipation.WAIVE.getCode()).equals(participate)
                ? SfWitnessNoticeYesNo.NO.getCode()
                : SfWitnessNoticeYesNo.YES.getCode();
        target.setCustomerWitness(customerWitness);
    }

    /**
     * 供方见证摘要是来源事实：供方计划生成写是，厂内计划生成写否，客户端 payload 不能改写。
     */
    private void syncSupplierWitnessFromSource(SfWitnessNotice target)
    {
        if (target == null)
        {
            return;
        }
        if (target.getSupplierPlanId() != null)
        {
            target.setSupplierWitness(SfWitnessNoticeYesNo.YES.getCode());
            return;
        }
        if (target.getInternalPlanId() != null)
        {
            target.setSupplierWitness(SfWitnessNoticeYesNo.NO.getCode());
        }
    }

    /** 完成态仅来自真实完成的实例；审核节点仍可办理，终止不等同于完成。 */
    private void applyWorkflow(SfWitnessNotice notice, SysWorkflowInstance instance)
    {
        notice.setWorkflowInstanceId(instance.getInstanceId());
        if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus()))
        {
            notice.setStage(STAGE_COMPLETED);
            notice.setProgress(SfWitnessNoticeStage.COMPLETED.getProgress());
            notice.setStatus(STATUS_CLOSED);
            return;
        }
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        int stage = Math.max(STAGE_ENTRY, Math.min(STAGE_CLOSE, index));
        notice.setStage(stage);
        notice.setProgress(SfWitnessNoticeStage.fromCode(stage).getProgress());
        notice.setStatus(Integer.valueOf(WorkflowInstanceStatus.TERMINATED.getCode()).equals(instance.getInstanceStatus())
                ? STATUS_TERMINATED : index <= 0 ? STATUS_DRAFT : STATUS_PROCESSING);
    }

    /**
     * 见证通知流转成功后回写源计划台账：首次提交进入执行态，最终审核关闭后才完成。
     */
    private void syncSourcePlanAfterSubmit(SfWitnessNotice notice, boolean firstSubmit,
            SysWorkflowInstance instance, String operName, Long userId)
    {
        if (notice.getSupplierPlanId() != null)
        {
            if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus()))
            {
                supplierWitnessPlanService.markNoticeCompleted(notice, operName, userId);
            }
            else if (firstSubmit)
            {
                supplierWitnessPlanService.markNoticeSubmitted(notice, operName, userId);
            }
        }
        if (notice.getInternalPlanId() == null)
        {
            return;
        }
        boolean completed = Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode())
                .equals(instance.getInstanceStatus());
        if (firstSubmit || completed)
        {
            reconcileInternalPlanNoticeState(notice.getInternalPlanId(), operName);
        }
    }

    /**
     * 计划状态由全部未删除通知事实推导；用户手工关闭后不再允许通知事件覆盖终态。
     */
    private void reconcileInternalPlanNoticeState(Long planId, String operName)
    {
        if (planId == null)
        {
            return;
        }
        SfInternalWitnessPlan source = witnessNoticeMapper.selectInternalWitnessPlanByIdForUpdate(
                planId);
        if (source == null)
        {
            return;
        }
        if (Integer.valueOf(SOURCE_MANUALLY_CLOSED).equals(source.getPlanStatus()))
        {
            return;
        }

        witnessNoticeMapper.releaseTerminalInternalPlanActiveKeys(planId);
        SfWitnessNotice ongoing = witnessNoticeMapper.selectOngoingWitnessNoticeByInternalPlanId(planId);
        SfWitnessNotice latest = witnessNoticeMapper.selectLatestWitnessNoticeByInternalPlanId(planId);
        SfWitnessNotice linked = ongoing;
        Integer targetStatus;
        if (ongoing != null)
        {
            witnessNoticeMapper.ensureOngoingInternalPlanActiveKey(planId, "IWP:" + planId);
            targetStatus = Integer.valueOf(STATUS_PROCESSING).equals(ongoing.getStatus())
                    ? SOURCE_EXECUTING : SOURCE_WAIT_EXECUTION;
        }
        else if (latest != null
                && witnessNoticeMapper.countNonTerminalWitnessNoticesByInternalPlanId(planId) == 0)
        {
            linked = latest;
            targetStatus = SOURCE_NOTICE_COMPLETED;
        }
        else
        {
            linked = null;
            targetStatus = isInternalPlanNoticeCreatedStatus(source.getPlanStatus())
                    ? SOURCE_READY : source.getPlanStatus();
        }

        int rows;
        if (linked == null)
        {
            rows = witnessNoticeMapper.clearInternalWitnessNoticeLink(planId, targetStatus, operName);
        }
        else
        {
            Date noticeDate = linked.getCustomerAttendDate() == null
                    ? linked.getWitnessDate() : linked.getCustomerAttendDate();
            rows = witnessNoticeMapper.updateInternalWitnessNoticeLink(planId, noticeDate, linked.getNoticeNo(),
                    targetStatus, operName);
        }
        notificationService.syncInternalWitnessPlan(planId);
    }

    private void enrichWorkflowSummary(SfWitnessNotice notice)
    {
        if (notice.getWorkflowInstanceId() == null)
        {
            JSONArray nodes = readEnabledNodesOrEmpty();
            notice.setWorkflowNodes(workflowNodes(nodes));
            enrichWorkflowButtons(notice, nodes, nodeIndexByStage(notice.getStage()));
            notice.setCanWithdraw(false);
            return;
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(notice.getWorkflowInstanceId());
        if (instance == null)
        {
            return;
        }
        applyWorkflow(notice, instance);
        notice.setCurrentNodeCode(instance.getCurrentNodeCode());
        notice.setCurrentNodeName(instance.getCurrentNodeName());
        notice.setCurrentAssigneeName(instance.getCurrentAssigneeName());
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        notice.setWorkflowNodes(workflowNodes(nodes));
        enrichWorkflowButtons(notice, nodes, instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex());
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
        notice.setCurrentAssigneeIds(pendingIds);
        notice.setCompletedAssigneeCount(completed);
        notice.setTotalAssigneeCount(total);
    }

    private void enrichWorkflowButtons(SfWitnessNotice notice, JSONArray nodes, int nodeIndex)
    {
        if (nodeIndex < 0 || nodeIndex >= nodes.size())
        {
            notice.setCanReject(false);
            notice.setSubmitButtonText("提交");
            return;
        }
        JSONObject node = nodes.getJSONObject(nodeIndex);
        WorkflowNodeType nodeType = WorkflowNodeType.fromValue(node.get("type"));
        notice.setCurrentNodeType(nodeType.getCode());
        if (StringUtils.isEmpty(notice.getCurrentNodeName()))
        {
            notice.setCurrentNodeName(trim(node.getString("name")));
        }
        // 结束节点按流程配置不保存 signMode，也不展示退回/提交类动作。
        if (WorkflowNodeType.END == nodeType)
        {
            notice.setCanReject(false);
            notice.setSubmitButtonText("提交");
            return;
        }
        notice.setSignMode(WorkflowSignMode.fromCode(node.getInteger("signMode"), node.getString("name")).getCode());
        notice.setCanReject(WorkflowNodeActions.canReject(nodes, nodeIndex));
        String configured = trim(node.getString("submitButtonText"));
        notice.setSubmitButtonText(StringUtils.isEmpty(configured) ? submitButtonText(nodes, nodeIndex) : configured);
    }

    private boolean canOperate(SfWitnessNotice notice, Long userId)
    {
        if (userId == null || isTerminal(notice))
        {
            return false;
        }
        return workflowInstanceService.isCurrentAssignee(FORM_KEY, notice.getWorkflowInstanceId(), userId);
    }

    /** 终止权限只代表见证通知流程管理员权限，当前办理人不能等同终止人。 */
    private boolean canTerminate(SfWitnessNotice notice, Long userId)
    {
        if (notice == null || notice.getWorkflowInstanceId() == null)
        {
            return false;
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(notice.getWorkflowInstanceId());
        return isMiddleWorkflowNode(instance) && workflowInstanceService.isWorkflowManager(FORM_KEY, userId);
    }

    private boolean canWithdraw(SfWitnessNotice notice, Long userId)
    {
        return notice != null && notice.getWorkflowInstanceId() != null
                && workflowInstanceService.canWithdrawWorkflowInstance(notice.getWorkflowInstanceId(), userId);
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

    private void requireCanOperate(SfWitnessNotice notice, Long userId, String operation)
    {
        requireCanOperate(notice, userId, operation, false);
    }

    private void requireCanOperate(SfWitnessNotice notice, Long userId, String operation,
            boolean hasDraftSubmitPermission)
    {
        // 首节点无办理人提交只在草稿态退回菜单权限；实例启动后缺办理人必须报配置错误。
        if (notice.getWorkflowInstanceId() == null && !currentNodeHasAssignees(notice) && hasDraftSubmitPermission)
        {
            return;
        }
        boolean canOperate = canOperate(notice, userId);
        if (notice.getWorkflowInstanceId() != null && !currentNodeHasAssignees(notice) && !canOperate)
        {
            throw new ServiceException("当前流程节点未配置办理人，不能提交");
        }
        if (!canOperate)
        {
            throw new ServiceException("当前用户没有办理人权限，不能" + operation);
        }
    }

    private void requireLinkableDraft(SfWitnessNotice notice)
    {
        if (notice.getWorkflowInstanceId() != null || !Integer.valueOf(STATUS_DRAFT).equals(notice.getStatus()))
        {
            throw new ServiceException("见证通知已启动流程，不能重新选择来源计划");
        }
    }

    private void requireLinkedSourceBeforeStart(SfWitnessNotice notice)
    {
        if (notice.getWorkflowInstanceId() == null && notice.getInternalPlanId() == null
                && notice.getSupplierPlanId() == null)
        {
            throw new ServiceException("请先选择来源见证计划后再提交");
        }
    }

    /** 读取当前节点冻结办理人；实例或节点缺失时按已配置处理，让后续办理人校验失败关闭。 */
    private boolean currentNodeHasAssignees(SfWitnessNotice notice)
    {
        if (notice == null)
        {
            return true;
        }
        if (notice.getWorkflowInstanceId() == null)
        {
            return workflowInstanceService.hasFirstNodeAssignees(FORM_KEY);
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(notice.getWorkflowInstanceId());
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

    private void requireCanTerminate(SfWitnessNotice notice, Long userId)
    {
        if (notice == null || notice.getWorkflowInstanceId() == null)
        {
            throw new ServiceException("流程尚未启动，不能终止");
        }
        if (!canTerminate(notice, userId))
        {
            throw new ServiceException("当前用户不是流程管理员，不能终止流程");
        }
    }

    private Long requireInstanceId(SfWitnessNotice notice)
    {
        if (notice.getWorkflowInstanceId() == null)
        {
            throw new ServiceException("流程实例不存在，不能撤回");
        }
        return notice.getWorkflowInstanceId();
    }

    private void requireExpectedStage(SfWitnessNotice current, SfWitnessNotice incoming)
    {
        if (incoming != null && incoming.getStage() != null
                && !incoming.getStage().equals(current.getStage()))
        {
            throw new ServiceException("见证通知当前节点已变化，请刷新后重试");
        }
    }

    /** 主流程按钮动作统一使用 submit，按钮文字由节点配置决定。 */
    private String primaryAction(SysWorkflowInstance instance)
    {
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        if (index < 0 || index >= nodes.size())
        {
            throw new ServiceException("当前工作流节点配置无效");
        }
        return "submit";
    }

    /** 保存允许不完整草稿，只有提交时按当前业务节点校验原型必填项。 */
    private void validateCurrentStage(SfWitnessNotice notice)
    {
        if (isExecutionNode(notice))
        {
            JSONArray reports = parseJsonObject(notice.getExecutionJson(), "见证执行信息").getJSONArray("gaugeReports");
            if (reports != null) for (int i = 0; i < reports.size(); i++)
                if (StringUtils.isEmpty(reports.getJSONObject(i).getString("uid")))
                    throw new ServiceException("请查询量具报告后提交，或移除未关联的量具编号");
        }
        int stage = notice.getStage() == null ? STAGE_ENTRY : notice.getStage();
        if (stage == STAGE_ENTRY)
        {
            requireValue(notice.getCategoryType(), "大分类");
            requireValue(notice.getProductType(), "产品类型");
            requireText(notice.getComponentName(), "部件名称");
            requireText(notice.getJobNo(), "项目工号");
            requireText(notice.getWitnessPoint(), "见证点");
            requireText(notice.getPlanProcess(), "工序名称");
            requireValue(notice.getWitnessDate(), "见证日期");
            requireValue(notice.getNoticeDate(), "提前通知日期");
            requireText(notice.getWorkArea(), "发起通知的处室 / 工区");
            return;
        }
        if (stage == STAGE_CUSTOMER)
        {
            JSONObject data = parseAttendJsonObject(notice.getCustomerAttendJson(), "客户出席信息");
            if (!validateAttend(data, "客户出席人员", "放弃依据"))
            {
                requireValue(notice.getCustomerAttendDate(), "客户出席计划日期");
            }
            return;
        }
        if (stage == STAGE_INTERNAL)
        {
            JSONObject data = parseAttendJsonObject(notice.getInternalAttendJson(), "内部出席信息");
            if (!validateAttend(data, "内部出席人员", "放弃原因"))
            {
                requireText(data.getString("confirmedDate"), "内部出席确认日期");
            }
            return;
        }
        if (stage == STAGE_EXECUTION)
        {
            JSONObject data = parseJsonObject(notice.getExecutionJson(), "见证执行信息");
            requireText(data.getString("detail"), "见证详细情况");
            requireValue(notice.getWitnessResult(), "见证结论");
            requirePeople(data.getJSONArray("personnel"), "见证人员");
            if (StringUtils.isEmpty(trim(data.getString("executionDate"))) && notice.getWitnessDate() == null)
            {
                throw new ServiceException("请填写见证日期");
            }
            return;
        }
        if (stage == STAGE_CLOSE)
        {
            parseJsonObject(notice.getAuditJson(), "审核信息");
        }
    }

    /** 审核关闭签字来自本次流程实际办理人，避免客户端伪造或被要求手工填写。 */
    private void backfillCloseAuditSnapshot(SfWitnessNotice notice, String operName)
    {
        if (notice == null || !Integer.valueOf(STAGE_CLOSE).equals(notice.getStage()))
        {
            return;
        }
        JSONObject data = parseJsonObject(notice.getAuditJson(), "审核信息");
        data.put("reviewer", trim(operName));
        data.put("reviewDate", DateUtils.dateTime());
        notice.setAuditJson(data.toJSONString());
    }

    /** Returns true when the node chose waiver, so attendance-only fields stay optional. */
    private boolean validateAttend(JSONObject data, String peopleLabel, String waiverLabel)
    {
        Integer participate = data.getInteger("participate");
        requireValue(participate, "见证参与 / 放弃");
        if (Integer.valueOf(0).equals(participate))
        {
            requireText(data.getString("waiverReason"), waiverLabel);
            return true;
        }
        requirePeople(data.getJSONArray("attendees"), peopleLabel);
        requireText(data.getString("coordinator"), "经办人员");
        return false;
    }

    private void requirePeople(JSONArray people, String label)
    {
        if (people == null || people.isEmpty())
        {
            throw new ServiceException("请填写" + label);
        }
        for (int i = 0; i < people.size(); i++)
        {
            Object item = people.get(i);
            String name = item instanceof JSONObject
                    ? ((JSONObject) item).getString("name")
                    : String.valueOf(item == null ? "" : item);
            if (!StringUtils.isEmpty(trim(name)))
            {
                return;
            }
        }
        throw new ServiceException("请填写" + label);
    }

    private void requireText(String value, String label)
    {
        if (StringUtils.isEmpty(trim(value)))
        {
            throw new ServiceException("请填写" + label);
        }
    }

    private void requireValue(Object value, String label)
    {
        if (value == null)
        {
            throw new ServiceException("请填写" + label);
        }
    }

    private boolean canStartWorkflow(Long userId)
    {
        return userId != null && workflowInstanceService.isFirstNodeAssignee(FORM_KEY, userId);
    }

    private void requireEditable(SfWitnessNotice notice)
    {
        if (isTerminal(notice))
        {
            throw new ServiceException("见证通知已关闭或终止，不能修改");
        }
    }

    private boolean isTerminal(SfWitnessNotice notice)
    {
        return notice != null && (Integer.valueOf(STATUS_CLOSED).equals(notice.getStatus())
                || Integer.valueOf(STATUS_TERMINATED).equals(notice.getStatus()));
    }

    private SfWitnessNotice requireExisting(Long noticeId)
    {
        if (noticeId == null)
        {
            throw new ServiceException("见证通知ID不能为空");
        }
        SfWitnessNotice notice = witnessNoticeMapper.selectWitnessNoticeById(noticeId);
        if (notice == null)
        {
            throw new ServiceException("见证通知不存在");
        }
        return notice;
    }

    private SfWitnessNotice requireLockedExisting(Long noticeId)
    {
        SfWitnessNotice notice = witnessNoticeMapper.selectWitnessNoticeByIdForUpdate(noticeId);
        if (notice == null)
        {
            throw new ServiceException("见证通知不存在");
        }
        return notice;
    }

    private SysWorkflowInstance requireWorkflowInstance(SfWitnessNotice notice)
    {
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(notice.getWorkflowInstanceId());
        if (instance == null)
        {
            throw new ServiceException("流程实例不存在");
        }
        return instance;
    }

    private void mergeStableFields(SfWitnessNotice target, SfWitnessNotice old)
    {
        target.setNoticeId(old.getNoticeId());
        target.setInternalPlanId(old.getInternalPlanId());
        target.setSupplierPlanId(old.getSupplierPlanId());
        target.setSupplierPlanVersion(old.getSupplierPlanVersion());
        target.setSourceProductType(old.getSourceProductType());
        target.setWorkflowInstanceId(old.getWorkflowInstanceId());
        target.setActiveKey(old.getActiveKey());
        target.setNoticeNo(old.getNoticeNo());
        target.setStage(old.getStage());
        target.setProgress(old.getProgress());
        target.setStatus(old.getStatus());
        target.setVersion(old.getVersion());
        target.setCreateBy(old.getCreateBy());
        target.setCreateTime(old.getCreateTime());
        target.setDelFlag(old.getDelFlag());
        // 兼容未携带新字段的旧客户端；显式空字符串仍表示清空号码。
        JSONObject form = parseJsonObject(target.getFormJson(), "见证通知表单");
        JSONObject oldForm = parseJsonObject(old.getFormJson(), "见证通知表单");
        if (!form.containsKey("contactPhone") && oldForm.containsKey("contactPhone"))
        {
            form.put("contactPhone", oldForm.get("contactPhone"));
        }
        target.setFormJson(form.toJSONString());
    }

    private void copyEditableFields(SfWitnessNotice target, SfWitnessNotice source)
    {
        target.setCategoryType(source.getCategoryType());
        target.setProductType(source.getProductType());
        target.setJobNo(source.getJobNo());
        target.setProjectName(source.getProjectName());
        target.setPlanBasis(source.getPlanBasis());
        target.setComponentName(source.getComponentName());
        target.setSupplierName(source.getSupplierName());
        target.setPlanProcess(source.getPlanProcess());
        target.setWitnessPoint(source.getWitnessPoint());
        target.setPlannedWitnessDate(source.getPlannedWitnessDate());
        target.setWitnessDate(source.getWitnessDate());
        target.setNoticeDays(source.getNoticeDays());
        target.setNoticeDate(source.getNoticeDate());
        target.setWorkArea(source.getWorkArea());
        target.setSerialNo(source.getSerialNo());
        target.setIsAb(source.getIsAb());
        target.setMatchOffset(source.getMatchOffset());
        target.setCustomerWitness(source.getCustomerWitness());
        target.setIsNuclear(source.getIsNuclear());
        target.setSupplierWitness(source.getSupplierWitness());
        target.setSupplierContact(source.getSupplierContact());
        target.setSupplierPhone(source.getSupplierPhone());
        target.setCustomerAttendJson(source.getCustomerAttendJson());
        target.setInternalAttendJson(source.getInternalAttendJson());
        target.setCustomerAttendDate(source.getCustomerAttendDate());
        target.setExecutionJson(source.getExecutionJson());
        target.setWitnessResult(source.getWitnessResult());
        target.setAuditJson(source.getAuditJson());
        target.setAuditResult(source.getAuditResult());
        target.setFormJson(source.getFormJson());
        target.setAttachmentJson(source.getAttachmentJson());
        target.setRemark(source.getRemark());
    }

    private void normalize(SfWitnessNotice notice)
    {
        notice.setNoticeNo(trim(notice.getNoticeNo()));
        notice.setJobNo(trim(notice.getJobNo()));
        notice.setProjectName(trim(notice.getProjectName()));
        notice.setComponentName(trim(notice.getComponentName()));
        notice.setSupplierName(trim(notice.getSupplierName()));
        notice.setPlanProcess(trim(notice.getPlanProcess()));
        notice.setWitnessPoint(trim(notice.getWitnessPoint()));
        notice.setWorkArea(trim(notice.getWorkArea()));
        notice.setSerialNo(trim(notice.getSerialNo()));
        notice.setSupplierContact(trim(notice.getSupplierContact()));
        notice.setCustomerAttendJson(normalizeAttendJsonObject(notice.getCustomerAttendJson(), "客户出席信息"));
        notice.setInternalAttendJson(normalizeAttendJsonObject(notice.getInternalAttendJson(), "内部出席信息"));
        notice.setExecutionJson(normalizeJsonObject(notice.getExecutionJson(), "见证执行信息"));
        notice.setAuditJson(normalizeJsonObject(notice.getAuditJson(), "审核信息"));
        JSONObject form = parseJsonObject(notice.getFormJson(), "见证通知表单");
        validateContactPhone(form.get("contactPhone"), "联系方式");
        notice.setFormJson(form.toJSONString());
        notice.setAttachmentJson(normalizeJsonArray(notice.getAttachmentJson(), "附件信息"));
        if (notice.getVersion() == null)
        {
            notice.setVersion(0);
        }
    }

    private void normalizeQuery(SfWitnessNotice notice)
    {
        if (notice == null)
        {
            return;
        }
        notice.setNoticeNo(trim(notice.getNoticeNo()));
        notice.setJobNo(trim(notice.getJobNo()));
        notice.setComponentName(trim(notice.getComponentName()));
        notice.setSupplierName(trim(notice.getSupplierName()));
        notice.setFilter(trim(notice.getFilter()));
        notice.setNoticeIds(trim(notice.getNoticeIds()));
    }

    private void normalizeCandidate(SfWitnessNoticeCandidatePlan plan)
    {
        if (plan == null)
        {
            return;
        }
        plan.setJobNo(trim(plan.getJobNo()));
        plan.setProjectName(trim(plan.getProjectName()));
        plan.setComponentName(trim(plan.getComponentName()));
        plan.setPlanProcessName(trim(plan.getPlanProcessName()));
        plan.setWitnessPointName(trim(plan.getWitnessPointName()));
        plan.setOwnerName(trim(plan.getOwnerName()));
        plan.setSourceTypeLabel(trim(plan.getSourceTypeLabel()));
        plan.setFilter(trim(plan.getFilter()));
    }

    /** 已有实例使用冻结节点名，草稿使用本次请求的启用配置；未知编码不冒充合法阶段。 */
    private void fillLabels(SfWitnessNotice notice, Map<Integer, String> labels)
    {
        syncSupplierWitnessFromSource(notice);
        if (notice.getCategoryType() == null)
        {
            notice.setCategoryType(0);
        }
        if (notice.getProductType() == null)
        {
            notice.setProductType(0);
        }
        notice.setCategoryTypeLabel(notice.getCategoryType() == 0 ? "厂内见证"
                : notice.getCategoryType() == 1 ? "供方见证" : String.valueOf(notice.getCategoryType()));
        notice.setProductTypeLabel(notice.getProductType() == 0 ? "常规" : "核电");
        notice.setCustomerWitnessLabel(SfWitnessNoticeYesNo.label(notice.getCustomerWitness()));
        notice.setIsNuclearLabel(SfWitnessNoticeYesNo.label(notice.getIsNuclear()));
        SfWitnessNoticeStage stage = SfWitnessNoticeStage.fromCode(notice.getStage());
        notice.setStageLabel(stage == null ? "阶段异常"
                : firstNotBlank(notice.getCurrentNodeName(), labels.get(stage.getCode())));
        notice.setStatusLabel(SfWitnessNoticeStatus.fromCode(notice.getStatus()).getLabel());
    }

    /** 来源计划展示以对应来源台账实时值为准，避免通知单快照旧值误导页面。 */
    private void fillSourcePlanText(SfWitnessNotice notice)
    {
        if (notice == null)
        {
            return;
        }
        if (notice.getSupplierPlanId() != null)
        {
            SfSupplierWitnessPlan source = witnessNoticeMapper.selectSupplierWitnessPlanById(notice.getSupplierPlanId());
            if (source != null)
            {
                List<String> parts = new ArrayList<>();
                addText(parts, StringUtils.isEmpty(trim(source.getProjectName()))
                        ? source.getJobNo() : source.getProjectName());
                addText(parts, source.getComponentName());
                addText(parts, dictLabel(dictLabelMap(SUPPLIER_WITNESS_POINT_DICT), source.getWitnessPoint()));
                notice.setSourcePlanText(String.join(" · ", parts));
            }
            return;
        }
        if (notice.getInternalPlanId() == null)
        {
            return;
        }
        SfInternalWitnessPlan source = witnessNoticeMapper.selectInternalWitnessPlanById(notice.getInternalPlanId());
        if (source == null)
        {
            return;
        }
        List<String> parts = new ArrayList<>();
        addText(parts, StringUtils.isEmpty(trim(source.getProjectName()))
                ? source.getJobNo() : source.getProjectName());
        addText(parts, source.getComponentName());
        addText(parts, firstNotBlank(source.getWitnessPointName(),
                dictLabel(dictLabelMap(WITNESS_POINT_DICT), source.getWitnessPointValue())));
        notice.setSourcePlanText(String.join(" · ", parts));
    }

    private void addText(List<String> parts, String value)
    {
        String text = trim(value);
        if (!StringUtils.isEmpty(text))
        {
            parts.add(text);
        }
    }

    private JSONArray readNodes(String configSnapshot)
    {
        JSONObject config = JSON.parseObject(StringUtils.defaultIfEmpty(configSnapshot, "{}"));
        JSONArray nodes = config.getJSONArray("nodes");
        return nodes == null ? new JSONArray() : nodes;
    }

    /** 仅查询启用配置，不为列表、筛选或草稿展示自动发布流程快照。 */
    private JSONArray readEnabledNodesOrEmpty()
    {
        SysWorkflowConfig query = new SysWorkflowConfig();
        query.setFormKey(FORM_KEY);
        query.setStatus(WorkflowConfigStatus.ENABLED.getCode());
        List<SysWorkflowConfig> configs = workflowConfigService.selectWorkflowConfigList(query);
        return configs == null || configs.isEmpty() ? new JSONArray() : readNodes(configs.getFirst().getConfigJson());
    }

    /** 六阶段标准名只作展示兜底，实例或启用配置的有效节点名称优先。 */
    private Map<Integer, String> stageLabels(JSONArray nodes)
    {
        Map<Integer, String> labels = new LinkedHashMap<>();
        for (SfWitnessNoticeStage stage : SfWitnessNoticeStage.values())
        {
            labels.put(stage.getCode(), stage.getLabel());
        }
        if (nodes != null)
        {
            for (int i = 0; i < nodes.size(); i++)
            {
                JSONObject node = nodes.getJSONObject(i);
                Integer stage = stageForNode(node, i);
                String name = trim(node.getString("name"));
                if (labels.containsKey(stage) && !StringUtils.isEmpty(name))
                {
                    labels.put(stage, name);
                }
            }
        }
        return labels;
    }

    private JSONArray workflowNodes(JSONArray nodes)
    {
        JSONArray values = new JSONArray();
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject source = nodes.getJSONObject(i);
            JSONObject node = new JSONObject();
            // 未启动草稿读取原配置时也沿用运行时的默认编码，保持步骤锚点和节点身份稳定。
            String nodeCode = trim(source.getString("nodeCode")).toUpperCase();
            node.put("nodeCode", StringUtils.isEmpty(nodeCode) ? "NODE_" + (i + 1) : nodeCode);
            node.put("name", trim(source.getString("name")));
            node.put("type", source.get("type"));
            node.put("role", trim(source.getString("role")));
            node.put("note", trim(source.getString("note")));
            node.put("submitButtonText", trim(source.getString("submitButtonText")));
            node.put("stage", stageForNode(source, i));
            node.put("sectionKeys", source.get("sectionKeys"));
            node.put("actions", source.get("actions"));
            node.put("allowReject", WorkflowNodeActions.canReject(nodes, i));
            node.put("rollbackRule", source.get("rollbackRule"));
            node.put("signMode", source.get("signMode"));
            values.add(node);
        }
        return values;
    }

    private Integer stageForNode(JSONObject node, int index)
    {
        // 旧快照可能把结束节点标为阶段4；只修正响应映射，不改写冻结快照。
        if (WorkflowNodeType.END == WorkflowNodeType.fromValue(node.get("type")))
        {
            return STAGE_COMPLETED;
        }
        if (node.getInteger("stage") != null)
        {
            return node.getInteger("stage");
        }
        return Math.max(STAGE_ENTRY, Math.min(STAGE_CLOSE, index));
    }

    private int nodeIndexByStage(Integer stage)
    {
        return stage == null ? 0 : Math.max(0, Math.min(STAGE_COMPLETED, stage));
    }

    private String submitButtonText(JSONArray nodes, int nodeIndex)
    {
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

    private JSONArray options(Object[][] rows)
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

    private JSONArray dictOptions(String dictType)
    {
        JSONArray options = new JSONArray();
        if (dictDataService == null)
        {
            return options;
        }
        List<SfDictData> rows = dictDataService.selectDictDataByDictType(dictType);
        if (rows == null)
        {
            return options;
        }
        for (SfDictData row : rows)
        {
            JSONObject option = new JSONObject();
            option.put("label", row.getDictLabel());
            option.put("value", row.getDictValue());
            options.add(option);
        }
        return options;
    }

    private Map<String, String> dictLabelMap(String dictType)
    {
        Map<String, String> labels = new LinkedHashMap<>();
        if (dictDataService == null)
        {
            return labels;
        }
        List<SfDictData> rows = dictDataService.selectDictDataByDictType(dictType);
        if (rows == null)
        {
            return labels;
        }
        for (SfDictData row : rows)
        {
            labels.put(row.getDictValue(), row.getDictLabel());
        }
        return labels;
    }

    private String dictLabel(Map<String, String> labels, String value)
    {
        return labels.getOrDefault(value, value);
    }

    private String firstNotBlank(String... values)
    {
        for (String value : values)
        {
            if (StringUtils.isNotBlank(value))
            {
                return value;
            }
        }
        return null;
    }

    private String defaultJsonObject(String value)
    {
        return StringUtils.defaultIfEmpty(trim(value), "{}");
    }

    private String defaultJsonArray(String value)
    {
        return StringUtils.defaultIfEmpty(trim(value), "[]");
    }

    private JSONObject parseJsonObject(String value, String label)
    {
        try
        {
            JSONObject object = JSON.parseObject(defaultJsonObject(value));
            if (object == null)
            {
                throw new ServiceException(label + "格式不正确");
            }
            return object;
        }
        catch (ServiceException exception)
        {
            throw exception;
        }
        catch (Exception exception)
        {
            throw new ServiceException(label + "格式不正确");
        }
    }

    /** JSON 字段在写入边界统一校验，格式错误转换为可读业务异常而不是 500。 */
    private String normalizeJsonObject(String value, String label)
    {
        return parseJsonObject(value, label).toJSONString();
    }

    /** 出席节点页面默认显示参与；保存和校验时补齐该值，避免展示默认值未落入 JSON。 */
    private JSONObject parseAttendJsonObject(String value, String label)
    {
        JSONObject data = parseJsonObject(value, label);
        Object participate = data.get("participate");
        if (participate == null || StringUtils.isEmpty(trim(String.valueOf(participate))))
        {
            data.put("participate", SfWitnessNoticeParticipation.PARTICIPATE.getCode());
        }
        return data;
    }

    /** JSON 联系号码必须保持字符串，避免数值转换丢失前导零；不限制号码格式。 */
    private void validateContactPhone(Object value, String label)
    {
        if (value == null)
        {
            return;
        }
        if (!(value instanceof String))
        {
            throw new ServiceException(label + "必须为文本");
        }
        if (((String) value).length() > 50)
        {
            throw new ServiceException(label + "长度不能超过50个字符");
        }
    }

    private String normalizeAttendJsonObject(String value, String label)
    {
        return parseAttendJsonObject(value, label).toJSONString();
    }

    private String normalizeJsonArray(String value, String label)
    {
        try
        {
            JSONArray array = JSON.parseArray(defaultJsonArray(value));
            if (array == null)
            {
                throw new ServiceException(label + "格式不正确");
            }
            return array.toJSONString();
        }
        catch (ServiceException exception)
        {
            throw exception;
        }
        catch (Exception exception)
        {
            throw new ServiceException(label + "格式不正确");
        }
    }

    private void checkBody(SfWitnessNotice notice)
    {
        if (notice == null)
        {
            throw new ServiceException("见证通知不能为空");
        }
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
    private void recordFormChange(JSONObject before, SfWitnessNotice current, Long userId, String operName, String source)
    {
        if (current.getWorkflowInstanceId() == null) return;
        workflowInstanceService.recordFormSave(current.getWorkflowInstanceId(), userId, operName, source,
                WorkflowBusinessFormAudit.diff(BusinessFormKey.WITNESS_NOTICE, before, WorkflowBusinessFormAudit.capture(current)));
    }
}
