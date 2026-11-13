package com.liangyu.system.service.impl;

import com.liangyu.system.utils.WorkflowNodeActions;

import com.liangyu.common.utils.poi.CurrentViewExcelExporter.Column;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.system.domain.vo.SfRcaReportCurrentViewExportRequest;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.utils.RcaAnalysisBatches;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.ExceptionMessages;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.utils.file.FileUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import com.liangyu.common.utils.security.BusinessIntegrity;
import java.util.TreeMap;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorDetail;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorMark;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ImportSummary;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.system.domain.SfRcaReport;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfKnowledgeDocument;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.SysBusinessNotification;
import com.liangyu.system.domain.dto.SfRcaAnalysisAutosaveRequest;
import com.liangyu.system.domain.dto.SfRcaAnalysisFillSaveRequest;
import com.liangyu.system.domain.dto.SfRcaInvitationRequest;
import com.liangyu.system.domain.dto.SfRcaMeasureExecutionAutosaveRequest;
import com.liangyu.system.domain.dto.SfRcaMeasureFillSaveRequest;
import com.liangyu.system.domain.vo.SfRcaReportExportVo;
import com.liangyu.system.domain.vo.SfRcaSourcePlanOptionVo;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.SfRcaCloseResult;
import com.liangyu.system.enums.SfRcaIssueCategory;
import com.liangyu.system.enums.SfRcaIssueLevel;
import com.liangyu.system.enums.SfRcaMeasureStatus;
import com.liangyu.system.enums.SfRcaStage;
import com.liangyu.system.enums.SfRcaStatus;
import com.liangyu.system.enums.WorkflowAction;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.WorkflowNodeType;
import com.liangyu.system.enums.WorkflowTaskStatus;
import com.liangyu.system.enums.WorkflowTaskRecordType;
import com.liangyu.system.utils.OptionSearchUtils;
import com.liangyu.system.utils.WorkflowFormDiff;
import com.liangyu.system.utils.WorkflowHistoryRoundSupport;
import com.liangyu.system.mapper.SfRcaReportMapper;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfKnowledgeDocumentMapper;
import com.liangyu.system.mapper.SfWorkContactMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.mapper.SysDeptMapper;
import com.liangyu.system.service.ISfRcaReportService;
import com.liangyu.system.service.ISysFormCodeService;
import com.liangyu.system.service.ISysWorkflowConfigService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.service.ISysNotificationService;
import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.Date;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/** RCA 纵向切片实现；业务 JSON 行权限和通用工作流任务在同一事务内更新。 */
@Service
public class SfRcaReportServiceImpl implements ISfRcaReportService
{
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(SfRcaReportServiceImpl.class);

    @org.springframework.beans.factory.annotation.Autowired
    private SelectedCurrentViewExportSupport currentViewExport;

    /** 使用现有列表查询与显式列白名单导出完整筛选结果或明确勾选记录。 */
    @Override
    public void exportCurrentView(HttpServletResponse response, SfRcaReportCurrentViewExportRequest request)
    {
        request.assertNoUnknownFields();
        if (request.getScope() == null) throw badRequest("导出范围必须为 ALL 或 SELECTED");
        if (request.getView() == null || request.getView().getColumns() == null
                || request.getView().getColumns().isEmpty())
            throw badRequest("当前视图至少保留一个可导出业务列");
        List<Column<SfRcaReport>> columns = currentViewExport.columns(request.getView(), "plan-rca", List.of(
            new Column<SfRcaReport>("reportNo", "意见整改单编号", 160, SfRcaReport::getReportNo),
            new Column<SfRcaReport>("projectName", "项目名称", 160, this::projectJobLabel),
            new Column<SfRcaReport>("issueCategory", "问题归类", 160, row -> enumLabel(row.getIssueCategory(), true)),
            new Column<SfRcaReport>("issueLevel", "问题等级", 160, row -> enumLabel(row.getIssueLevel(), false)),
            new Column<SfRcaReport>("stage", "当前阶段", 160, SfRcaReport::getStageLabel),
            new Column<SfRcaReport>("progress", "流程进度", 160, row -> row.getProgress() == null ? "" : row.getProgress() + "%"),
            new Column<SfRcaReport>("compilerUserName", "编制人", 160, SfRcaReport::getCompilerUserName),
            new Column<SfRcaReport>("compileDate", "编制日期", 160, row -> row.getCompileDate() == null ? "" : DateUtils.parseDateToStr("yyyy-MM-dd", row.getCompileDate())),
            new Column<SfRcaReport>("status", "状态", 120,
                row -> row.getStatus() == null ? "" : SfRcaStatus.fromCode(row.getStatus()).getLabel()),
            new Column<SfRcaReport>("componentName", "部件名称", 180, SfRcaReport::getComponentName),
            new Column<SfRcaReport>("productType", "产品类型", 140, SfRcaReport::getProductType),
            new Column<SfRcaReport>("currentNodeName", "当前节点", 160, SfRcaReport::getCurrentNodeName),
            new Column<SfRcaReport>("jobNo", "项目工号", 150, SfRcaReport::getJobNo),
            new Column<SfRcaReport>("workContactNo", "工作联系单号", 180, SfRcaReport::getWorkContactNo),
            new Column<SfRcaReport>("problemDescription", "问题描述", 260, SfRcaReport::getProblemDescription),
            new Column<SfRcaReport>("processName", "工序名称", 180, SfRcaReport::getProcessName),
            new Column<SfRcaReport>("witnessPointName", "见证点", 200, SfRcaReport::getWitnessPointName),
            new Column<SfRcaReport>("currentAssigneeName", "当前办理人", 140, SfRcaReport::getCurrentAssigneeName),
            new Column<SfRcaReport>("updateTime", "更新时间", 180,
                row -> row.getUpdateTime() == null ? "" : DateUtils.parseDateToStr("yyyy-MM-dd HH:mm:ss", row.getUpdateTime())),
            new Column<SfRcaReport>("createTime", "创建时间", 180,
                row -> row.getCreateTime() == null ? "" : DateUtils.parseDateToStr("yyyy-MM-dd HH:mm:ss", row.getCreateTime())),
            new Column<SfRcaReport>("remark", "备注", 240, SfRcaReport::getRemark)));
        List<SfRcaReport> rows;
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            if (request.hasAllOnlyConditions()) throw badRequest("导出所选不能同时提交筛选或排序条件");
            List<Long> ids = currentViewExport.requireIds(request.getReportIds());
            SfRcaReport query = new SfRcaReport();
            query.setReportIds(ids.toArray(new Long[0]));
            rows = currentViewExport.orderRows(ids, selectRcaReportList(query), SfRcaReport::getReportId);
        }
        else
        {
            if (request.getReportIds() != null && !request.getReportIds().isEmpty())
                throw badRequest("导出全部不能同时提交报告ID");
            SfRcaReport query = currentViewQuery(request);
            rows = new ArrayList<>(selectRcaReportList(query));
        }
        sortCurrentViewRows(rows, request.getOrderByColumn(), request.getIsAsc());
        if (rows.isEmpty()) throw badRequest(CurrentViewExportScope.ALL.equals(request.getScope())
                ? "当前筛选条件下没有可导出的 意见整改单" : "请选择要导出的 意见整改单");
        CurrentViewExcelExporter.export(response, rows, columns, "意见整改单", "意见整改单.xlsx");
    }

    private SfRcaReport currentViewQuery(SfRcaReportCurrentViewExportRequest request)
    {
        SfRcaReport query = new SfRcaReport();
        query.setReportNo(trimToNull(request.getReportNo()));
        query.setProjectName(trimToNull(request.getProjectName()));
        query.setEquipmentKeyword(trimToNull(request.getEquipmentKeyword()));
        query.setIssueCategory(request.getIssueCategory());
        query.setIssueLevel(request.getIssueLevel());
        query.setStatus(request.getStatus());
        query.setStage(request.getStage());
        query.setCompilerKeyword(trimToNull(request.getCompilerKeyword()));
        query.setFilter(trimToNull(request.getFilter()));
        query.setBeginCompileDate(exportDate(request.getBeginCompileDate(), "开始编制日期"));
        query.setEndCompileDate(exportDate(request.getEndCompileDate(), "结束编制日期"));
        return query;
    }

    private Date exportDate(String value, String label)
    {
        if (StringUtils.isEmpty(trim(value))) return null;
        Date parsed = DateUtils.parseDate(value);
        if (parsed == null) throw badRequest(label + "格式不正确");
        return parsed;
    }

    private void sortCurrentViewRows(List<SfRcaReport> rows, String property, String direction)
    {
        String requestedDirection = trim(direction);
        if (StringUtils.isEmpty(trim(property)) && !StringUtils.isEmpty(requestedDirection))
            throw badRequest("排序方向必须与排序字段同时提交");
        if (!StringUtils.isEmpty(requestedDirection)
                && !List.of("ascending", "descending", "asc", "desc").contains(requestedDirection.toLowerCase()))
            throw badRequest("排序方向不正确");
        String key = StringUtils.defaultIfEmpty(trim(property), "reportId");
        Comparator<SfRcaReport> comparator = switch (key)
        {
            case "reportNo" -> Comparator.comparing(SfRcaReport::getReportNo,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "projectName" -> Comparator.comparing(SfRcaReport::getProjectName,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "issueCategory" -> Comparator.comparing(SfRcaReport::getIssueCategory,
                    Comparator.nullsLast(Integer::compareTo));
            case "issueLevel" -> Comparator.comparing(SfRcaReport::getIssueLevel,
                    Comparator.nullsLast(Integer::compareTo));
            case "stage" -> Comparator.comparing(SfRcaReport::getStage, Comparator.nullsLast(Integer::compareTo));
            case "progress" -> Comparator.comparing(SfRcaReport::getProgress, Comparator.nullsLast(Integer::compareTo));
            case "compilerUserName" -> Comparator.comparing(SfRcaReport::getCompilerUserName,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "compileDate" -> Comparator.comparing(SfRcaReport::getCompileDate,
                    Comparator.nullsLast(Date::compareTo));
            case "status" -> Comparator.comparing(SfRcaReport::getStatus, Comparator.nullsLast(Integer::compareTo));
            case "componentName" -> Comparator.comparing(SfRcaReport::getComponentName,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "productType" -> Comparator.comparing(SfRcaReport::getProductType,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "currentNodeName" -> Comparator.comparing(SfRcaReport::getCurrentNodeName,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "jobNo" -> Comparator.comparing(SfRcaReport::getJobNo,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "workContactNo" -> Comparator.comparing(SfRcaReport::getWorkContactNo,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "problemDescription" -> Comparator.comparing(SfRcaReport::getProblemDescription,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "processName" -> Comparator.comparing(SfRcaReport::getProcessName,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "witnessPointName" -> Comparator.comparing(SfRcaReport::getWitnessPointName,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "currentAssigneeName" -> Comparator.comparing(SfRcaReport::getCurrentAssigneeName,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "reportId" -> Comparator.comparing(SfRcaReport::getReportId, Comparator.nullsLast(Long::compareTo));
            case "updateTime" -> Comparator.comparing(SfRcaReport::getUpdateTime,
                    Comparator.nullsLast(Date::compareTo));
            case "createTime" -> Comparator.comparing(SfRcaReport::getCreateTime,
                    Comparator.nullsLast(Date::compareTo));
            case "remark" -> Comparator.comparing(SfRcaReport::getRemark,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "createBy" -> Comparator.comparing(SfRcaReport::getCreateBy,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "updateBy" -> Comparator.comparing(SfRcaReport::getUpdateBy,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            default -> throw badRequest("不支持的排序字段：" + key);
        };
        boolean ascending = "ascending".equalsIgnoreCase(direction) || "asc".equalsIgnoreCase(direction);
        rows.sort(ascending ? comparator : comparator.reversed());
    }

    private String projectJobLabel(SfRcaReport report)
    {
        String project = StringUtils.defaultString(trim(report.getProjectName()));
        String jobNo = StringUtils.defaultString(trim(report.getJobNo()));
        return project.isEmpty() ? jobNo : jobNo.isEmpty() ? project : project + " / " + jobNo;
    }

    private ServiceException badRequest(String message)
    {
        return new ServiceException(message, HttpStatus.BAD_REQUEST);
    }

    @org.springframework.beans.factory.annotation.Autowired
    private com.liangyu.system.service.impl.SfImportTemplateService importTemplateService;

    /** 导入模板版本，模板表头或结构变化时提升，文件名随之变为 {业务名}导入模板_v{版本}.xlsx。 */
    private static final int IMPORT_TEMPLATE_VERSION = 3;

    private static final int TEXTAREA_MAX_LENGTH = 500;
    private static final Integer FORM_KEY = BusinessFormKey.RCA.code();
    private static final int RECORD_TYPE_TASK = 0;
    private static final int RECORD_TYPE_NOTICE = 2;
    private static final String ADDED_ASSIGNEE_REMARK = "当前节点追加办理人";
    private static final String NODE_ANALYSIS = "ANALYSIS";
    private static final String NODE_ANALYSIS_NAME = "组织原因分析";
    private static final String NODE_DUTY_MEASURE = "DUTY_MEASURE";
    private static final String NODE_DUTY_MEASURE_NAME = "责任判定与纠正措施";
    private static final String REMARK_ANALYST = "分析人员";
    private static final String REMARK_MEASURE_EXECUTOR = "纠正措施执行人";
    private static final String ACTION_ANALYSIS_FILL = "analysisFill";
    private static final String REMARK_ANALYSIS_FILL_NOTICE = "原因分析协填通知";
    private static final String ACTION_MEASURE_FILL = "measureFill";
    private static final String REMARK_MEASURE_FILL_NOTICE = "纠正措施协填通知";
    private static final String REMARK_NODE_ASSIGNEE = "当前节点办理人";
    private static final String SECTION_PROBLEM = "problem";
    private static final String SECTION_ANALYSIS = "analysis";
    /** 前后端约定的恢复分支：内容冲突刷新页面，邀请失效刷新后重开授权抽屉。 */
    private static final int EDIT_CONFLICT = 40901;
    private static final int INVITATION_EXPIRED = 40902;
    private static final String SECTION_DUTY_MEASURE = "duty_measure";
    private static final String SECTION_CLOSE_VERIFY = "close_verify";

    /** RCA 表单留痕规则：系统回填的人员/日期、ID 列、流程状态标记和业务事件不算人工修改。 */
    private static final WorkflowFormDiff.Rules FORM_CHANGE_RULES = new WorkflowFormDiff.Rules()
            .rowKeys("rowId", "uid", "fileName")
            .label("projectName", "项目名称").label("jobNo", "项目工号").label("componentName", "部件名称")
            .label("productType", "产品类型").label("issueCategory", "问题归类").label("issueLevel", "问题等级").label("workContactNo", "工作联系单")
            .label("problemDescription", "问题描述").label("processName", "工序名称").label("witnessPointName", "见证点")
            .label("ncNo", "NC编号")
            .label("remark", "备注").label("attachments", "附件").label("attachments[].name", "文件名")
            .label("analysis", "组织原因分析").label("analysis.participants", "分析人员")
            .label("analysis.participants[].deptName", "部门").label("analysis.participants[].analystUserName", "分析人员")
            .label("analysis.participants[].professionalOpinion", "回复意见")
            .label("analysis.participants[].attachments", "个人附件")
            .label("analysis.participants[].attachments[].name", "文件名")
            .label("analysis.rootCauseAttachments", "分析结论附件")
            .label("analysis.rootCauseAttachments[].name", "文件名")
            .label("analysis.directCause", "直接原因").label("analysis.rootCause", "分析结论")
            .label("measurePlan", "制定纠正方案").label("measurePlan.measures", "纠正方案")
            .label("measurePlan.measures[].responsibleDeptName", "纠正部门")
            .label("measurePlan.measures[].executorUserName", "执行人")
            .label("measurePlan.measures[].content", "措施内容")
            .label("measurePlan.measures[].planCompleteDate", "计划完成")
            .label("combined", "纠正措施")
            .label("combined.measures", "纠正措施").label("combined.measures[].responsibleDeptName", "纠正部门")
            .label("combined.measures[].executorUserName", "执行人").label("combined.measures[].content", "措施内容")
            .label("combined.measures[].planCompleteDate", "计划完成").label("combined.measures[].status", "状态")
            .label("combined.measures[].completionEvidence", "完成依据")
            .label("combined.measures[].completionAttachments", "完成依据附件")
            .label("combined.measures[].completionAttachments[].name", "文件名")
            .label("closeVerify", "关闭验证").label("closeVerify.items", "确认清单")
            .label("closeVerify.items[].item", "确认项").label("closeVerify.items[].result", "结果")
            .label("closeVerify.items[].confirmerUserName", "确认人").label("closeVerify.items[].confirmDate", "确认日期")
            .label("closeVerify.opinion", "关闭意见")
            .format("issueCategory", WorkflowFormDiff.codeLabel(code -> SfRcaIssueCategory.fromCode(code).getLabel()))
            .format("issueLevel", WorkflowFormDiff.codeLabel(code -> SfRcaIssueLevel.fromCode(code).getLabel()))
            .format("combined.measures[].status",
                    WorkflowFormDiff.codeLabel(code -> SfRcaMeasureStatus.fromCode(code).getLabel()))
            .format("closeVerify.items[].result",
                    WorkflowFormDiff.codeLabel(code -> SfRcaCloseResult.fromCode(code).getLabel()))
            .ignore("businessEvents", "analysis.analysisInvited", "combined.measureInvited",
                    "analysis.invitationVersion", "combined.invitationVersion", "analysis.invitationBatches",
                    "analysis.participants[].invitationBatchId",
                    "analysis.participants[].deptId", "analysis.participants[].analystUserId", "analysis.participants[].lead",
                    "analysis.participants[].fillDate", "analysis.participants[].canEdit",
                    "measurePlan.measures[].responsibleDeptId", "measurePlan.measures[].executorUserId",
                    "combined.measures[].responsibleDeptId", "combined.measures[].executorUserId",
                    "combined.measures[].canEdit", "closeVerify.closerUserId", "closeVerify.closerUserName",
                    "closeVerify.closeDate", "closeVerify.items[].confirmerUserId");

    @Autowired private SfRcaReportMapper reportMapper;
    @Autowired private ISysNotificationService notificationService;
    @Autowired private SfKnowledgeDocumentMapper knowledgeDocumentMapper;
    @Autowired private SfWorkContactMapper workContactMapper;
    @Autowired private SfInternalWitnessPlanMapper internalWitnessPlanMapper;
    @Autowired private SysUserMapper userMapper;
    @Autowired private SysDeptMapper deptMapper;
    @Autowired private ISysFormCodeService formCodeService;
    @Autowired private ISysWorkflowConfigService workflowConfigService;
    @Autowired private ISysWorkflowInstanceService workflowInstanceService;
    @Autowired private PlatformTransactionManager transactionManager;

    @Override
    public List<SfRcaReport> selectRcaReportList(SfRcaReport report)
    {
        normalizeQuery(report);
        List<SfRcaReport> rows = reportMapper.selectRcaReportList(report);
        if (rows != null) rows.forEach(this::enrichListProjection);
        workflowInstanceService.fillWorkflowListPermissions(FORM_KEY, rows, SecurityUtils.getUserId(),
                SfRcaReport::getWorkflowInstanceId, this::isFinished, SfRcaReport::setCanOperate);
        return rows;
    }

    @Override
    public List<SfRcaReportExportVo> selectRcaReportExportList(SfRcaReport report)
    {
        List<SfRcaReportExportVo> rows = new ArrayList<>();
        for (SfRcaReport item : selectRcaReportList(report))
        {
            SfRcaReportExportVo row = new SfRcaReportExportVo();
            row.setReportNo(item.getReportNo());
            row.setProjectName(item.getProjectName());
            row.setJobNo(item.getJobNo());
            row.setComponentName(item.getComponentName());
            row.setProductType(item.getProductType());
            row.setIssueCategory(enumLabel(item.getIssueCategory(), true));
            row.setIssueLevel(enumLabel(item.getIssueLevel(), false));
            row.setCompilerUserName(item.getCompilerUserName());
            row.setCompileDate(item.getCompileDate());
            row.setProblemDescription(item.getProblemDescription());
            row.setStatus(item.getStatus() == null ? "" : SfRcaStatus.fromCode(item.getStatus()).getLabel());
            row.setStage(item.getStageLabel());
            row.setProgress(item.getProgress());
            rows.add(row);
        }
        return rows;
    }

    @Override
    public SfRcaReport selectRcaReportById(Long reportId, Long userId)
    {
        return selectRcaReportById(reportId, userId, false);
    }

    @Override
    public SfRcaReport selectRcaReportById(Long reportId, Long userId, boolean hasDraftSubmitPermission)
    {
        SfRcaReport report = requireExisting(reportId);
        // 未启动草稿没有实例可复用，沿用当前启用配置的原判权路径。
        if (report.getWorkflowInstanceId() == null) return enrichDetailPermissions(report, userId, hasDraftSubmitPermission);
        // 完整详情共用当次实时读取的流程事实，协填身份与真实办理权限仍分别按原规则判定。
        return workflowInstanceService.withWorkflowReadSnapshot(List.of(report.getWorkflowInstanceId()),
                () -> enrichDetailPermissions(report, userId, hasDraftSubmitPermission));
    }

    /** 单张详情始终补齐相同流程摘要、编辑版本和两类人员权限。 */
    private SfRcaReport enrichDetailPermissions(SfRcaReport report, Long userId, boolean hasDraftSubmitPermission)
    {
        enrichWorkflowSummary(report, userId, hasDraftSubmitPermission);
        report.setNodeEditVersion(nodeEditVersion(report));
        enrichRowPermissions(report, userId, hasDraftSubmitPermission);
        return report;
    }

    @Override
    // 历史聚合在本次查询内复用实例读取，保留任务、日志、沟通记录的原有校验。
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public JSONObject selectWorkflowHistory(Long reportId)
    {
        SfRcaReport report = requireExisting(reportId);
        JSONObject form = readForm(report.getFormJson());
        JSONArray analysisParticipants = array(form.getJSONObject(SECTION_ANALYSIS), "participants");
        JSONArray measureRows = array(form.getJSONObject("combined"), "measures");
        JSONObject result = new JSONObject();
        result.put("rounds", new JSONArray());
        result.put("businessEvents", array(form, "businessEvents"));
        if (report.getWorkflowInstanceId() == null) return result;
        SysWorkflowInstance instance = requireWorkflowInstance(report);
        result.put("instanceStartTime", instance.getCreateTime());
        result.put("instanceEndTime", isTerminalInstance(instance) ? instance.getUpdateTime() : null);
        result.put("logs", workflowInstanceService.selectWorkflowLogsByInstanceId(instance.getInstanceId()));
        result.put("messages", workflowInstanceService.selectWorkflowMessagesByInstanceId(instance.getInstanceId(), null));
        Map<Integer, JSONObject> grouped = new LinkedHashMap<>();
        List<SysWorkflowTask> tasks = safeTasks(workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId()));
        for (SysWorkflowTask task : tasks)
        {
            if (!shouldShowCurrentRcaAssistTask(task, analysisParticipants, measureRows))
            {
                continue;
            }
            JSONObject round = grouped.computeIfAbsent(task.getNodeRound(), key -> workflowRound(task));
            round.getJSONArray("tasks").add(workflowTask(task, analysisParticipants, measureRows));
        }
        WorkflowHistoryRoundSupport.applySignModes(grouped.values(), instance, tasks);
        result.getJSONArray("rounds").addAll(grouped.values());
        return result;
    }

    @Override
    public JSONObject selectRcaOptions(Long userId, String userName, String nickName)
    {
        JSONObject data = new JSONObject();
        data.put("formKey", FORM_KEY);
        data.put("statusOptions", SfRcaStatus.options());
        data.put("stageOptions", SfRcaStage.options());
        data.put("issueCategoryOptions", SfRcaIssueCategory.options());
        data.put("issueLevelOptions", SfRcaIssueLevel.options());
        JSONArray simplificationOptions = yesNoOptions();
        simplificationOptions.forEach(item -> {
            JSONObject option = (JSONObject) item;
            option.put("meta", new JSONObject().fluentPut("completesReport", Integer.valueOf(1).equals(option.getInteger("value"))));
        });
        data.put("simplificationOptions", simplificationOptions);
        data.put("leadOptions", yesNoOptions());
        data.put("measureStatusOptions", SfRcaMeasureStatus.options());
        data.put("closeResultOptions", SfRcaCloseResult.options());
        data.put("closeResultLegacyOptions", SfRcaCloseResult.legacyOptions());
        data.put("deleteCandidateStatuses", JSON.parseArray("[0,2]"));
        data.put("terminalStatuses", JSON.parseArray("[2,3]"));
        JSONObject currentUser = new JSONObject();
        currentUser.put("userId", userId);
        currentUser.put("userName", userName);
        currentUser.put("nickName", nickName);
        data.put("currentUser", currentUser);
        JSONArray nodes = new JSONArray();
        boolean enabled = false;
        String workflowStartDisabledReason = null;
        try
        {
            nodes = readNodes(workflowInstanceService.ensureEnabledWorkflowSnapshot(FORM_KEY, null).getConfigSnapshot());
            enabled = true;
        }
        catch (ServiceException exception)
        {
            // 业务模板只维持文档结构；新实例仍必须通过启用快照校验。
            nodes = readBusinessTemplateNodes();
            workflowStartDisabledReason = StringUtils.defaultIfEmpty(trim(exception.getMessage()),
                    "意见整改单 流程未启用，请先启用流程");
        }
        data.put("workflowNodes", workflowNodes(nodes));
        data.put("workflowStartEnabled", enabled);
        if (!enabled) data.put("workflowStartDisabledReason", workflowStartDisabledReason);
        data.put("initialCanOperate", enabled && canStartWorkflow(userId, false));
        data.put("firstNodeHasAssignees", enabled && workflowInstanceService.hasFirstNodeAssignees(FORM_KEY));
        return data;
    }

    @Override
    public List<SfRcaSourcePlanOptionVo> selectSourcePlanOptions(String keyword, int pageNum, int pageSize, Long selectedValue)
    {
        return withOptionMeta(reportMapper.selectSourcePlanOptions(trimToNull(OptionSearchUtils.normalizeFilter(keyword)), selectedValue,
                optionOffset(pageNum, pageSize), optionPageSize(pageSize)));
    }

    @Override
    public List<JSONObject> selectProjectOptions(String keyword, int pageNum, int pageSize, String selectedValue)
    {
        return reportMapper.selectProjectOptions(trimToNull(OptionSearchUtils.normalizeFilter(keyword)), trimToNull(selectedValue),
                optionOffset(pageNum, pageSize), optionPageSize(pageSize)).stream()
                .map(project -> new JSONObject().fluentPut("label", project).fluentPut("value", project)).toList();
    }

    /** 产品类型按厂内见证计划台账去重检索。 */
    @Override
    public List<JSONObject> selectProductTypeOptions(String keyword, int pageNum, int pageSize, String selectedValue)
    {
        return reportMapper.selectProductTypeOptions(trimToNull(OptionSearchUtils.normalizeFilter(keyword)), trimToNull(selectedValue),
                optionOffset(pageNum, pageSize), optionPageSize(pageSize)).stream()
                .map(value -> new JSONObject().fluentPut("label", value).fluentPut("value", value)).toList();
    }

    /** 工号可手输；选择台账候选时附带来源计划与设备快照供前端回填。 */
    @Override
    public List<JSONObject> selectJobNoOptions(String projectName, String keyword, int pageNum, int pageSize,
            String selectedValue)
    {
        String normalizedProject = trimToNull(projectName);
        if (normalizedProject == null) throw new ServiceException("请先选择项目名称");
        return reportMapper.selectJobNoOptions(normalizedProject, trimToNull(OptionSearchUtils.normalizeFilter(keyword)), trimToNull(selectedValue),
                optionOffset(pageNum, pageSize), optionPageSize(pageSize)).stream().map(row -> {
                    JSONObject meta = new JSONObject();
                    meta.put("projectName", row.get("projectName"));
                    meta.put("jobNo", row.get("jobNo"));
                    meta.put("sourcePlanId", row.get("sourcePlanId"));
                    meta.put("componentName", row.get("componentName"));
                    meta.put("productType", row.get("productType"));
                    return new JSONObject().fluentPut("label", row.get("label")).fluentPut("value", row.get("value"))
                            .fluentPut("meta", meta);
                }).toList();
    }

    @Override
    public List<SfRcaSourcePlanOptionVo> selectWorkContactOptions(String keyword, int pageNum, int pageSize, Long selectedValue)
    {
        Long userId = SecurityUtils.getUserId();
        Map<String, Object> params = Map.of(
                "workContactFormKey", BusinessFormKey.WORK_CONTACT.code(),
                "workflowRunningStatus", WorkflowInstanceStatus.RUNNING.getCode(),
                "visibleWorkflowRecordTypes", WorkflowTaskRecordType.visibleRecordTypes());
        return withOptionMeta(reportMapper.selectWorkContactOptions(trimToNull(OptionSearchUtils.normalizeFilter(keyword)), selectedValue,
                optionOffset(pageNum, pageSize), optionPageSize(pageSize), SecurityUtils.getUsername(), userId,
                SecurityUtils.isAdmin(userId), params));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport insertRcaReport(SfRcaReport report, String operName, String operatorDisplayName, Long userId,
            boolean hasDraftSubmitPermission)
    {
        checkBody(report);
        normalize(report);
        report.setCompilerUserId(userId);
        report.setCompilerUserName(first(operatorDisplayName, operName));
        if (report.getCompileDate() == null) report.setCompileDate(new Date());
        resolveReferenceSnapshots(report);
        resolveWorkContactSnapshot(report, operName, userId);
        validateDraftMainFields(report);
        validateProductTypeSelection(report, null);
        // 新增只接收问题登记的路径选择和 NC 编号，不能提前写入后续节点内容。
        JSONObject problemForm = emptyForm();
        problemForm.put("simplified", simplifiedValue(readForm(report.getFormJson())));
        problemForm.put("ncNo", readForm(report.getFormJson()).getString("ncNo"));
        report.setFormJson(problemForm.toJSONString());
        if (StringUtils.isEmpty(report.getReportNo())) report.setReportNo(formCodeService.nextCode(FORM_KEY, operName));
        ensureReportNoUnique(report);
        report.setStatus(SfRcaStatus.DRAFT.getCode());
        report.setStage(SfRcaStage.PROBLEM.getCode());
        report.setWorkflowInstanceId(null);
        report.setDelFlag("0");
        report.setCreateBy(operName);
        reportMapper.insertRcaReport(report);
        return selectRcaReportById(report.getReportId(), userId, hasDraftSubmitPermission);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateRcaReport(SfRcaReport incoming, String operName, Long userId)
    {
        checkBody(incoming);
        SfRcaReport current = requireLockedExisting(incoming.getReportId());
        if (isFinished(current)) throw new ServiceException("意见整改单 已结束，不能修改");
        if (current.getWorkflowInstanceId() != null)
            throw new ServiceException("流程已启动，请通过当前节点办理接口保存内容");
        mergeProblemForm(current, incoming);
        String previousProductType = current.getProductType();
        Long previousProcessDictId = current.getProcessDictId();
        String previousProcessName = current.getProcessName();
        Long previousWitnessPointDictId = current.getWitnessPointDictId();
        String previousWitnessPointName = current.getWitnessPointName();
        copyMainFields(current, incoming);
        current.setAttachmentJson(incoming.getAttachmentJson());
        current.setRemark(incoming.getRemark());
        normalize(current);
        resolveReferenceSnapshots(current, previousProcessDictId, previousProcessName,
                previousWitnessPointDictId, previousWitnessPointName);
        resolveWorkContactSnapshot(current, operName, userId);
        validateDraftMainFields(current);
        validateProductTypeSelection(current, previousProductType);
        ensureReportNoUnique(current);
        current.setUpdateBy(operName);
        return reportMapper.updateRcaReport(current);
    }

    @Override
    public SfRcaReport copyRcaReport(Long reportId, String operName, String operatorDisplayName, Long userId)
    {
        // 只准备前端可编辑草稿，不生成编号、不写库、不产生流程或审计痕迹。
        SfRcaReport source = requireExisting(reportId);
        SfRcaReport copy = new SfRcaReport();
        copyMainFields(copy, source);
        copy.setReportNo(null);
        copy.setFormJson(emptyForm().toJSONString());
        copy.setAttachmentJson(source.getAttachmentJson());
        copy.setRemark(source.getRemark());
        copy.setCompilerUserId(userId);
        copy.setCompilerUserName(first(operatorDisplayName, operName));
        copy.setCompileDate(new Date());
        return copy;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport saveRcaDraft(Long reportId, SfRcaReport incoming, String operName, Long userId,
            boolean hasDraftSubmitPermission)
    {
        SfRcaReport current = requireLockedExisting(reportId);
        JSONObject before = formChangeView(current);
        requireNodeEditVersion(current, incoming);
        requireExpectedStage(current, incoming);
        requireCanOperate(current, userId, "暂存", hasDraftSubmitPermission);
        int stage = current.getStage() == null ? 0 : current.getStage();
        if (stage == SfRcaStage.PROBLEM.getCode())
        {
            saveProblem(current, incoming, operName, userId, false);
        }
        else if (stage == SfRcaStage.ANALYSIS.getCode())
        {
            saveAnalysisForCoordinatorDraft(current, incoming);
            syncAnalysisBatch(current, operName);
            reportMapper.updateRcaReport(stampUpdate(current, operName));
        }
        else if (stage == SfRcaStage.MEASURE_PLAN.getCode())
        {
            saveMeasurePlan(current, incoming);
            reportMapper.updateRcaReport(stampUpdate(current, operName));
        }
        else if (stage == SfRcaStage.DUTY_MEASURE.getCode())
        {
            saveCombinedDraftForCoordinator(current, incoming);
            reportMapper.updateRcaReport(stampUpdate(current, operName));
        }
        else if (stage == SfRcaStage.CLOSE_VERIFY.getCode())
        {
            saveCloseVerifyDraft(current, incoming);
            reportMapper.updateRcaReport(stampUpdate(current, operName));
        }
        else
        {
            throw new ServiceException("当前阶段不允许暂存");
        }
        recordFormChange(before, current, userId, operName, "暂存");
        return selectRcaReportById(reportId, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport saveAnalysisFill(Long reportId, SfRcaAnalysisFillSaveRequest request, String operName,
            Long userId)
    {
        return saveAnalysisFillInternal(reportId, request, operName, userId, true);
    }

    @Override
    public boolean canSaveAnalysisFill(Long reportId, Long userId)
    {
        try
        {
            return canSaveAnalysisFill(requireExisting(reportId), userId);
        }
        catch (Exception ignored)
        {
            return false;
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport saveMeasureFill(Long reportId, SfRcaMeasureFillSaveRequest request, String operName,
            Long userId)
    {
        return saveMeasureFillInternal(reportId, request, operName, userId, true);
    }

    @Override
    public boolean canSaveMeasureFill(Long reportId, Long userId)
    {
        try
        {
            return canSaveMeasureFill(requireExisting(reportId), userId);
        }
        catch (Exception ignored)
        {
            return false;
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport autosaveAnalysis(Long reportId, SfRcaAnalysisAutosaveRequest request, String operName, Long userId)
    {
        if (request == null) throw new ServiceException("原因分析自动保存内容不能为空");
        return saveAnalysisFillInternal(reportId, toAnalysisFillRequest(request), operName, userId, false);
    }

    @Override
    public boolean canAutosaveAnalysis(Long reportId, Long userId)
    {
        try
        {
            return canAutosaveAnalysis(requireExisting(reportId), userId);
        }
        catch (Exception ignored)
        {
            return false;
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport autosaveMeasureExecution(Long reportId, SfRcaMeasureExecutionAutosaveRequest request,
            String operName, Long userId)
    {
        if (request == null) throw new ServiceException("纠正措施自动保存内容不能为空");
        return saveMeasureFillInternal(reportId, toMeasureFillRequest(request), operName, userId, false);
    }

    @Override
    public boolean canAutosaveMeasureExecution(Long reportId, Long userId)
    {
        try
        {
            return canAutosaveMeasureExecution(requireExisting(reportId), userId);
        }
        catch (Exception ignored)
        {
            return false;
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport submitRcaReport(Long reportId, SfRcaReport incoming, String operName,
            String operatorDisplayName, Long userId, boolean hasDraftSubmitPermission)
    {
        SfRcaReport current = requireLockedExisting(reportId);
        JSONObject before = formChangeView(current);
        requireNodeEditVersion(current, incoming);
        requireExpectedStage(current, incoming);
        SysWorkflowInstance instance = current.getWorkflowInstanceId() == null ? null : requireWorkflowInstance(current);
        if (isFinished(current)) throw new ServiceException("意见整改单 已结束，不能提交");
        int stage = current.getStage() == null ? 0 : current.getStage();
        String opinion = incoming == null ? null : incoming.getWorkflowOpinion();
        List<Long> additionalTargetAssigneeIds = incoming == null ? null : incoming.getAdditionalTargetAssigneeIds();
        if (stage == SfRcaStage.PROBLEM.getCode())
        {
            saveProblem(current, incoming, operName, userId, true);
            recordFormChange(before, current, userId, operName, "提交");
            // 显式简化只完成业务单据，不创建流程实例或后续待办。
            if (simplifiedValue(readForm(current.getFormJson())) == 1)
            {
                if (instance != null) throw new ServiceException("流程已启动，不能简化处理");
                requireCanOperate(current, userId, "提交/处理", hasDraftSubmitPermission);
                validateMainFields(current);
                JSONObject form = readForm(current.getFormJson());
                form.put("simplified", 1);
                current.setFormJson(form.toJSONString());
                appendBusinessEvent(current, "SIMPLIFIED_COMPLETE",
                        "用户选择简化处理，提交后直接完成 意见整改单",
                        userId, operatorDisplayName);
                current.setStatus(SfRcaStatus.CLOSED.getCode());
                current.setStage(SfRcaStage.COMPLETED.getCode());
                reportMapper.updateRcaReport(stampUpdate(current, operName));
                return selectRcaReportById(reportId, userId);
            }
            requireCanOperate(current, userId, "提交/审批", hasDraftSubmitPermission);
            validateProblem(current);
            instance = workflowInstanceService.startWorkflowInstance(FORM_KEY, current.getReportId(),
                    current.getReportNo(), operName);
            instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(), 0, "submit",
                    userId, operName, opinion, operName, additionalTargetAssigneeIds);
        }
        else if (stage == SfRcaStage.ANALYSIS.getCode())
        {
            requireCanOperate(current, userId, "提交/审批", false);
            saveAnalysisForCoordinatorDraft(current, incoming);
            syncAnalysisBatch(current, operName);
            List<Long> participantIds = analysisParticipantIds(readForm(current.getFormJson()));
            validateAnalysisCoordinatorConfirmation(current, instance, participantIds);
            reportMapper.updateRcaReport(stampUpdate(current, operName));
            recordFormChange(before, current, userId, operName, "提交");
            instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(),
                    instance.getCurrentNodeIndex(), "submit", userId, operName, opinion, operName,
                    additionalTargetAssigneeIds);
        }
        else if (stage == SfRcaStage.MEASURE_PLAN.getCode())
        {
            requireCanOperate(current, userId, "提交/审批", false);
            saveMeasurePlan(current, incoming);
            validateMeasurePlan(current, instance);
            reportMapper.updateRcaReport(stampUpdate(current, operName));
            recordFormChange(before, current, userId, operName, "提交");
            instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(),
                    instance.getCurrentNodeIndex(), "submit", userId, operName, opinion, operName, additionalTargetAssigneeIds);
        }
        else if (stage == SfRcaStage.MEASURE_PLAN_APPROVAL.getCode())
        {
            requireCanOperate(current, userId, "提交/审批", false);
            requireText(opinion, "审批意见不能为空");
            // 审批仅消费服务端已保存方案；客户端提交的正文没有写权限。
            validateMeasurePlan(current, instance);
            instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(),
                    instance.getCurrentNodeIndex(), "submit", userId, operName, opinion, operName, additionalTargetAssigneeIds);
            if (stageForInstance(instance, readNodes(instance.getConfigSnapshot())) == SfRcaStage.DUTY_MEASURE.getCode())
                copyApprovedMeasurePlan(current);
        }
        else if (stage == SfRcaStage.DUTY_MEASURE.getCode())
        {
            requireCanOperate(current, userId, "提交/审批", false);
            saveCombinedForCoordinator(current, incoming, operName, false, userId);
            validateCoordinatorCompletion(current, instance);
            workflowInstanceService.finishRcaAssistFillTasks(instance.getInstanceId(), instance.getCurrentNodeRound(),
                    userIds(array(readForm(current.getFormJson()).getJSONObject("combined"), "measures"), "executorUserId"),
                    ACTION_MEASURE_FILL, REMARK_MEASURE_FILL_NOTICE, ADDED_ASSIGNEE_REMARK, operName);
            reportMapper.updateRcaReport(stampUpdate(current, operName));
            // 流转后才能确定是否真正进入关闭验证；冻结来源节点，避免提交留痕误归到下一节点。
            SysWorkflowInstance sourceNode = new SysWorkflowInstance();
            BeanUtils.copyProperties(instance, sourceNode);
            instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(),
                    instance.getCurrentNodeIndex(), "submit", userId, operName, opinion, operName,
                    additionalTargetAssigneeIds);
            if (Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus())
                    && stageForInstance(instance, readNodes(instance.getConfigSnapshot())) == SfRcaStage.CLOSE_VERIFY.getCode())
                rebuildCloseVerifyChecklist(current);
            workflowInstanceService.recordFormSaveAtNode(sourceNode, userId, operName, "提交",
                    WorkflowFormDiff.diff(before, formChangeView(current), FORM_CHANGE_RULES));
        }
        else if (stage == SfRcaStage.CLOSE_VERIFY.getCode())
        {
            requireCanOperate(current, userId, "提交/审批", false);
            saveCloseVerify(current, incoming, operName, userId, operatorDisplayName);
            validateCloseVerify(current);
            reportMapper.updateRcaReport(stampUpdate(current, operName));
            recordFormChange(before, current, userId, operName, "提交");
            instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(),
                    instance.getCurrentNodeIndex(), "submit", userId, operName, opinion, operName,
                    additionalTargetAssigneeIds);
        }
        else
        {
            throw new ServiceException("意见整改单 已结束，不能重复提交");
        }
        applyWorkflow(current, instance);
        reportMapper.updateRcaReport(stampUpdate(current, operName));
        return selectRcaReportById(reportId, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport inviteAnalysisParticipants(Long reportId, SfRcaReport incoming, String operName, Long userId)
    {
        SfRcaReport current = requireLockedExisting(reportId);
        // 业务行锁与流程行锁处于同一事务；保留协填/真实办理人隔离，最终版本在任务同步落库后计算。
        workflowInstanceService.withLockedWorkflowInstance(FORM_KEY, current.getWorkflowInstanceId(), userId, () -> {
            JSONObject before = formChangeView(current);
            requireExpectedStage(current, incoming);
            if (!Integer.valueOf(SfRcaStage.ANALYSIS.getCode()).equals(current.getStage()))
                throw new ServiceException("仅组织原因分析节点允许邀请分析人员");
            requireCanOperate(current, userId, "邀请分析人员", false);
            SysWorkflowInstance instance = requireWorkflowInstance(current);
            if (isAddedExecutor(instance, userId)) throw new ServiceException("分析人员无权邀请其他分析人员");
            projectAnalysisCompletion(current);
            if (RcaAnalysisBatches.active(readForm(current.getFormJson()).getJSONObject(SECTION_ANALYSIS)) != null) return null;
            requireNodeEditVersion(current, incoming);
            saveAnalysisRosterForCoordinator(current, incoming, operName);
            JSONObject analysis = readForm(current.getFormJson()).getJSONObject(SECTION_ANALYSIS);
            long batchId = RcaAnalysisBatches.id(RcaAnalysisBatches.active(analysis));
            List<Long> participantIds = userIds(RcaAnalysisBatches.rows(analysis, batchId), "analystUserId");
            requireNoCurrentAnalysisCoordinatorOverlap(instance, participantIds);
            reportMapper.updateRcaReport(stampUpdate(current, operName));
            recordFormChange(before, current, userId, operName, "邀请分析人员");
            workflowInstanceService.appendRcaAnalysisBatchNotices(instance.getInstanceId(), instance.getCurrentNodeIndex(),
                    participantIds, batchId, userId, operName);
            return null;
        });
        return selectRcaReportById(reportId, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport inviteMeasureExecutors(Long reportId, SfRcaReport incoming, String operName, Long userId)
    {
        SfRcaReport current = requireLockedExisting(reportId);
        // 业务行锁与流程行锁处于同一事务；保留协填/真实办理人隔离，最终版本在任务同步落库后计算。
        workflowInstanceService.withLockedWorkflowInstance(FORM_KEY, current.getWorkflowInstanceId(), userId, () -> {
            JSONObject before = formChangeView(current);
            requireExpectedStage(current, incoming);
            if (!Integer.valueOf(SfRcaStage.DUTY_MEASURE.getCode()).equals(current.getStage()))
                throw new ServiceException("仅纠正措施节点允许邀请执行人");
            requireCanOperate(current, userId, "邀请执行人", false);
            SysWorkflowInstance instance = requireWorkflowInstance(current);
            if (isAddedExecutor(instance, userId)) throw new ServiceException("措施执行人无权邀请其他执行人");
            if (Boolean.TRUE.equals(readForm(current.getFormJson()).getJSONObject("combined")
                    .getBoolean("measureInvited"))) return null;
            requireNodeEditVersion(current, incoming);
            saveCombinedForCoordinator(current, incoming, operName, true, userId);
            JSONObject form = readForm(current.getFormJson());
            JSONArray measures = form.getJSONObject("combined").getJSONArray("measures");
            List<Long> executorIds = userIds(measures, "executorUserId");
            if (executorIds.isEmpty()) throw new ServiceException("至少需要指定一名措施执行人");
            requireNoCurrentMeasureCoordinatorOverlap(instance, executorIds);
            reportMapper.updateRcaReport(stampUpdate(current, operName));
            recordFormChange(before, current, userId, operName, "邀请措施执行人");
            workflowInstanceService.appendCurrentNodeNotices(instance.getInstanceId(), instance.getCurrentNodeIndex(),
                    executorIds, ACTION_MEASURE_FILL, REMARK_MEASURE_FILL_NOTICE, userId, operName);
            return null;
        });
        return selectRcaReportById(reportId, userId);
    }

    /** 撤回协填通知只重置本轮填写痕迹，分析名单继续作为重新邀请基础。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport withdrawAnalysisInvitation(Long reportId, SfRcaInvitationRequest request, String operName, Long userId)
    {
        SfRcaReport current = requireLockedExisting(reportId);
        JSONObject before = formChangeView(current);
        if (!Integer.valueOf(SfRcaStage.ANALYSIS.getCode()).equals(current.getStage()))
            throw new ServiceException("仅组织原因分析节点允许撤回分析邀请");
        requireCanOperate(current, userId, "撤回分析邀请", false);
        SysWorkflowInstance instance = requireWorkflowInstance(current);
        if (isAddedExecutor(instance, userId)) throw new ServiceException("分析人员无权撤回分析邀请");
        projectAnalysisCompletion(current);
        JSONObject form = readForm(current.getFormJson());
        JSONObject analysis = form.getJSONObject(SECTION_ANALYSIS);
        if (!Boolean.TRUE.equals(analysis.getBoolean("analysisInvited")))
            throw expiredInvitation();
        requireInvitationVersion(current, SECTION_ANALYSIS, request == null ? null : request.getInvitationVersion());
        requireAnalysisBatch(analysis, request == null ? null : request.getInvitationBatchId());
        JSONObject batch = RcaAnalysisBatches.active(analysis);
        long batchId = RcaAnalysisBatches.id(batch);
        List<Long> participantIds = userIds(RcaAnalysisBatches.rows(analysis, batchId), "analystUserId");
        analysis.put("invitationVersion", nextInvitationVersion(analysis));
        clearAnalysisInvitationFill(analysis);
        batch.put("status", 0);
        analysis.put("analysisInvited", false);
        current.setFormJson(normalizeForm(form).toJSONString());
        workflowInstanceService.updateRcaAnalysisBatchTasks(instance.getInstanceId(),
                instance.getCurrentNodeIndex(), batchId, participantIds, true, operName);
        reportMapper.updateRcaReport(stampUpdate(current, operName));
        recordFormChange(before, current, userId, operName, "撤回分析邀请");
        return selectRcaReportById(reportId, userId);
    }

    /** 撤回措施邀请只重置执行人填写字段，责任判定和执行人分派继续作为重新邀请基础。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport withdrawMeasureInvitation(Long reportId, SfRcaInvitationRequest request, String operName, Long userId)
    {
        SfRcaReport current = requireLockedExisting(reportId);
        JSONObject before = formChangeView(current);
        if (!Integer.valueOf(SfRcaStage.DUTY_MEASURE.getCode()).equals(current.getStage()))
            throw new ServiceException("仅纠正措施节点允许撤回措施邀请");
        requireCanOperate(current, userId, "撤回措施邀请", false);
        SysWorkflowInstance instance = requireWorkflowInstance(current);
        if (isAddedExecutor(instance, userId)) throw new ServiceException("措施执行人无权撤回措施邀请");
        JSONObject form = readForm(current.getFormJson());
        JSONObject combined = form.getJSONObject("combined");
        if (!Boolean.TRUE.equals(combined.getBoolean("measureInvited")))
            throw expiredInvitation();
        requireInvitationVersion(current, "combined", request == null ? null : request.getInvitationVersion());
        combined.put("invitationVersion", nextInvitationVersion(combined));
        clearMeasureInvitationFill(combined);
        combined.put("measureInvited", false);
        current.setFormJson(normalizeForm(form).toJSONString());
        workflowInstanceService.cancelCurrentNodeRcaAssistFillTasks(instance.getInstanceId(),
                instance.getCurrentNodeIndex(), ACTION_MEASURE_FILL, REMARK_MEASURE_FILL_NOTICE,
                ADDED_ASSIGNEE_REMARK, "邀请已撤回", operName);
        reportMapper.updateRcaReport(stampUpdate(current, operName));
        recordFormChange(before, current, userId, operName, "撤回措施邀请");
        return selectRcaReportById(reportId, userId);
    }

    @Override
    public JSONObject previewRcaSubmit(Long reportId, Long userId, boolean hasDraftSubmitPermission)
    {
        SfRcaReport current = requireExisting(reportId);
        requireCanOperate(current, userId, "提交/审批", hasDraftSubmitPermission);
        if (current.getWorkflowInstanceId() == null && simplifiedValue(readForm(current.getFormJson())) == 1)
            return new JSONObject().fluentPut("completed", true).fluentPut("assignees", new JSONArray());
        return workflowInstanceService.previewSubmit(FORM_KEY, reportId, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport rejectRcaReport(Long reportId, SfRcaReport incoming, String operName, Long userId)
    {
        SfRcaReport current = requireLockedExisting(reportId);
        Integer sourceStage = current.getStage();
        requireExpectedStage(current, incoming);
        requireCanOperate(current, userId, "退回", false);
        SysWorkflowInstance instance = requireWorkflowInstance(current);
        String opinion = incoming == null ? null : incoming.getWorkflowOpinion();
        if (StringUtils.isEmpty(trim(opinion))) throw new ServiceException("退回意见不能为空");
        cancelMeasureFillForReturn(current, instance, operName);
        instance = workflowInstanceService.rollbackWorkflowInstance(instance.getInstanceId(),
                instance.getCurrentNodeIndex(), instance.getCurrentNodeIndex() - 1, "reject",
                userId, operName, opinion, operName);
        applyWorkflow(current, instance);
        resetInvitationsForReturnedStage(current, sourceStage);
        reportMapper.updateRcaReport(stampUpdate(current, operName));
        return selectRcaReportById(reportId, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport rollbackRcaReport(Long reportId, SfRcaReport incoming, String operName, Long userId)
    {
        SfRcaReport current = requireLockedExisting(reportId);
        Integer sourceStage = current.getStage();
        requireExpectedStage(current, incoming);
        requireCanOperate(current, userId, "回退", false);
        SysWorkflowInstance instance = requireWorkflowInstance(current);
        cancelMeasureFillForReturn(current, instance, operName);
        instance = workflowInstanceService.rollbackWorkflowInstance(instance.getInstanceId(),
                instance.getCurrentNodeIndex(), incoming == null ? null : incoming.getRollbackTargetNodeCode(),
                userId, operName, incoming == null ? null : incoming.getWorkflowOpinion(), operName);
        applyWorkflow(current, instance);
        resetInvitationsForReturnedStage(current, sourceStage);
        reportMapper.updateRcaReport(stampUpdate(current, operName));
        return selectRcaReportById(reportId, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport withdrawRcaReport(Long reportId, SfRcaReport incoming, String operName, Long userId)
    {
        SfRcaReport current = requireLockedExisting(reportId);
        Integer sourceStage = current.getStage();
        SysWorkflowInstance instance = requireWorkflowInstance(current);
        cancelMeasureFillForReturn(current, instance, operName);
        instance = workflowInstanceService.withdrawWorkflowInstance(requireInstanceId(current), userId, operName, operName);
        applyWorkflow(current, instance);
        resetInvitationsForReturnedStage(current, sourceStage);
        reportMapper.updateRcaReport(stampUpdate(current, operName));
        return selectRcaReportById(reportId, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfRcaReport terminateRcaReport(Long reportId, SfRcaReport incoming, String operName, Long userId)
    {
        SfRcaReport current = requireLockedExisting(reportId);
        String reason = incoming == null ? null : incoming.getWorkflowOpinion();
        if (StringUtils.isEmpty(trim(reason))) throw new ServiceException("终止原因不能为空");
        workflowInstanceService.terminateWorkflowInstance(requireInstanceId(current), userId, operName, reason, operName);
        current.setStatus(SfRcaStatus.TERMINATED.getCode());
        reportMapper.updateRcaReport(stampUpdate(current, operName));
        return selectRcaReportById(reportId, userId);
    }

    @Override
    public JSONObject importRcaDrafts(MultipartFile file, String operName, String operatorDisplayName, Long userId)
    {
        if (file == null || file.isEmpty()) throw new ServiceException("请选择要导入的文件");
        byte[] workbookBytes;
        int parsedTotal = 0;
        try
        {
            workbookBytes = file.getBytes();
            ExcelUtil<SfRcaReportExportVo> util = new ExcelUtil<>(SfRcaReportExportVo.class);
            List<SfRcaReportExportVo> input = util.importExcel(new ByteArrayInputStream(workbookBytes));
            parsedTotal = input.size();
            if (input.isEmpty()) throw new ServiceException("文件中没有可导入的数据");
            List<SfRcaReport> drafts = new ArrayList<>();
            JSONArray errors = new JSONArray();
            List<ErrorMark> marks = new ArrayList<>();
            String sheetName = firstSheetName(workbookBytes);
            Set<String> reportNos = new LinkedHashSet<>();
            for (int i = 0; i < input.size(); i++)
            {
                try
                {
                    SfRcaReport draft = fromImportRow(input.get(i));
                    normalize(draft);
                    validateMainFields(draft);
                    if (draft.getReportNo() != null && !reportNos.add(draft.getReportNo()))
                        throw new ServiceException("意见整改单编号在导入文件中重复");
                    if (draft.getReportNo() != null && reportMapper.selectRcaReportByNo(draft.getReportNo()) != null)
                        throw new ServiceException("意见整改单编号已存在");
                    drafts.add(draft);
                }
                catch (RuntimeException e)
                {
                    log.error("意见整改单导入行校验失败", e);
                    String message = ExceptionMessages.importMessage(e);
                    JSONObject error = new JSONObject();
                    error.put("sheetName", sheetName);
                    error.put("rowNumber", util.getImportedRowNumbers().get(i));
                    error.put("reason", message);
                    errors.add(error);
                    marks.add(new ErrorMark(sheetName, util.getImportedRowNumbers().get(i) - 1, -1, 0, 11, message));
                }
            }
            if (!errors.isEmpty())
            {
                int total = input.size();
                ImportSummary summary = new ImportSummary(total, 0, total, 0, null,
                        "导入文件存在业务校验错误，已回滚全部数据", "意见整改单导入模板", "修正错误标注后重新导入");
                String errorFileName = ExcelImportErrorFileUtils.markAndSave(workbookBytes,
                        file.getOriginalFilename(), marks, summary, ExcelImportErrorFileUtils.errorDetailsFrom(errors));
                return importFailureResult(file.getOriginalFilename(), total, errors, errorFileName,
                        "导入文件存在业务校验错误，已回滚全部数据");
            }
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);
            transaction.executeWithoutResult(status -> {
                for (SfRcaReport draft : drafts) insertImportedDraft(draft, operName, operatorDisplayName, userId);
            });
            JSONObject result = new JSONObject();
            result.put("total", drafts.size());
            result.put("success", drafts.size());
            result.put("failedCount", 0);
            result.put("skipped", 0);
            result.put("failed", false);
            result.put("draftOnly", true);
            return result;
        }
        catch (Exception e)
        {
            try
            {
                workbookBytes = file.getBytes();
                log.error("意见整改单导入失败", e);
                String message = "导入 意见整改单 失败：" + ExceptionMessages.importMessage(e);
                ImportSummary summary = new ImportSummary(parsedTotal, 0, parsedTotal, 0, null,
                        message, "意见整改单导入模板", "请使用最新模板并保留标准表头");
                String errorFileName = ExcelImportErrorFileUtils.markAndSaveDetails(workbookBytes,
                        file.getOriginalFilename(), summary, List.of(new ErrorDetail(null, null, null, message)));
                return importFailureResult(file.getOriginalFilename(), parsedTotal, new JSONArray(), errorFileName, message);
            }
            catch (Exception errorFileException)
            {
                log.error("意见整改单导入错误文件生成失败", errorFileException);
                throw new ServiceException("导入 意见整改单 失败：" + ExceptionMessages.importMessage(e));
            }
        }
    }

    @Override
    public void writeImportTemplate(HttpServletResponse response)
    {
        new ExcelUtil<>(SfRcaReportExportVo.class).importTemplateExcel(response, "意见整改单导入模板", "意见整改单", IMPORT_TEMPLATE_VERSION, workbook -> importTemplateService.decorate(workbook, "rca"));
    }

    @Override
    public JSONObject selectRcaDeleteImpact(Long[] reportIds)
    {
        Long[] validReportIds = requireReportIds(reportIds);
        List<SfKnowledgeDocument> documents = knowledgeDocumentMapper.selectKnowledgeDocumentsByRcaReportIds(validReportIds);
        JSONObject result = new JSONObject();
        JSONArray items = new JSONArray();
        Map<Long, JSONObject> byReport = new LinkedHashMap<>();
        int total = 0;
        if (documents != null)
        {
            for (SfKnowledgeDocument document : documents)
            {
                if (document.getRcaReportId() == null) continue;
                JSONObject item = byReport.computeIfAbsent(document.getRcaReportId(), reportId -> {
                    JSONObject value = new JSONObject();
                    value.put("reportId", reportId);
                    value.put("rcaNo", document.getRcaNo());
                    value.put("documents", new JSONArray());
                    items.add(value);
                    return value;
                });
                JSONArray affectedDocuments = item.getJSONArray("documents");
                JSONObject affected = new JSONObject();
                affected.put("documentId", document.getDocumentId());
                affected.put("documentNo", document.getDocumentNo());
                affected.put("title", document.getTitle());
                affectedDocuments.add(affected);
                item.put("knowledgeCount", affectedDocuments.size());
                total++;
            }
        }
        result.put("affectedRcaCount", items.size());
        result.put("totalKnowledgeDocuments", total);
        result.put("items", items);
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteRcaReportByIds(Long[] reportIds, String operName, String operatorDisplayName, Long userId)
    {
        Long[] validReportIds = requireReportIds(reportIds);
        List<Long> draftWorkflowInstanceIds = new ArrayList<>();
        for (Long reportId : validReportIds) requireDeletable(requireLockedExisting(reportId), draftWorkflowInstanceIds);
        deleteDraftWorkflowInstances(draftWorkflowInstanceIds);
        softDeleteLinkedKnowledgeDocuments(validReportIds, operName, operatorDisplayName, userId);
        return reportMapper.deleteRcaReportByIds(validReportIds);
    }

    /** 发起阶段只保存问题登记字段；未来分析节点内容不得由请求提前写入。 */
    private void saveProblem(SfRcaReport current, SfRcaReport incoming, String operName, Long userId, boolean submitting)
    {
        if (incoming == null) return;
        mergeProblemForm(current, incoming);
        // 正式提交在任何写入或流程事件之前检查；普通暂存允许缺少 NC 编号。
        if (submitting) validateNcNoForSubmit(readForm(current.getFormJson()));
        String previousProductType = current.getProductType();
        Long previousProcessDictId = current.getProcessDictId();
        String previousProcessName = current.getProcessName();
        Long previousWitnessPointDictId = current.getWitnessPointDictId();
        String previousWitnessPointName = current.getWitnessPointName();
        copyMainFields(current, incoming);
        current.setAttachmentJson(incoming.getAttachmentJson());
        current.setRemark(incoming.getRemark());
        normalize(current);
        validateDraftMainFields(current);
        validateProductTypeSelection(current, previousProductType);
        resolveReferenceSnapshots(current, previousProcessDictId, previousProcessName,
                previousWitnessPointDictId, previousWitnessPointName);
        resolveWorkContactSnapshot(current, operName, userId);
        reportMapper.updateRcaReport(stampUpdate(current, operName));
    }

    /** 分析人只允许覆盖本人意见和附件；填写日期由服务端回填，不合并结论及其附件。 */
    private void mergeAnalysisResponse(SfRcaReport current, SfRcaReport incoming, Long userId)
    {
        if (incoming == null) throw new ServiceException("分析内容不能为空");
        JSONObject currentForm = readForm(current.getFormJson());
        JSONObject incomingForm = readForm(incoming.getFormJson());
        JSONObject currentAnalysis = currentForm.getJSONObject(SECTION_ANALYSIS);
        JSONObject incomingAnalysis = incomingForm.getJSONObject(SECTION_ANALYSIS);
        JSONArray existingRows = activeAnalysisRows(currentAnalysis);
        JSONArray incomingRows = activeAnalysisRows(incomingAnalysis);
        mergeOwnedRows(existingRows, incomingRows, "analystUserId", userId,
                List.of("professionalOpinion"));
        for (int i = 0; i < existingRows.size(); i++)
        {
            JSONObject row = existingRows.getJSONObject(i);
            if (userId.equals(row.getLong("analystUserId"))) row.put("fillDate", LocalDate.now().toString());
        }
        if (analysisParticipant(existingRows, userId) == null)
            throw new ServiceException("当前用户不在原因分析人员名单中");
        JSONObject owner = analysisParticipant(existingRows, userId);
        JSONObject submittedOwner = analysisParticipant(incomingRows, userId);
        if (submittedOwner != null) mergePersonalAnalysisAttachments(owner, submittedOwner.getJSONArray("attachments"));
        current.setFormJson(normalizeForm(currentForm).toJSONString());
    }

    /** 协填抽屉和旧 autosave 共享同一字段白名单，差异只在是否要求一次填完整。 */
    private SfRcaReport saveAnalysisFillInternal(Long reportId, SfRcaAnalysisFillSaveRequest request,
            String operName, Long userId, boolean requireComplete)
    {
        if (request == null) throw new ServiceException("原因分析协填内容不能为空");
        SfRcaReport current = requireLockedExisting(reportId);
        projectAnalysisCompletion(current);
        JSONObject before = formChangeView(current);
        requireInvitationVersion(current, SECTION_ANALYSIS, request.getInvitationVersion());
        requireAnalysisBatch(readForm(current.getFormJson()).getJSONObject(SECTION_ANALYSIS), request.getInvitationBatchId());
        requireExpectedAnalysisFillStage(current, request);
        if (!canSaveAnalysisFill(current, userId))
            throw new ServiceException("当前用户没有原因分析协填权限，不能保存原因分析内容");
        boolean assistFillCompleted = mergeAnalysisFill(current, request, userId, requireComplete);
        SysWorkflowInstance instance = requireWorkflowInstance(current);
        if (assistFillCompleted && hasPendingAnalysisFillTask(instance, userId, activeAnalysisBatchId(readForm(current.getFormJson()).getJSONObject(SECTION_ANALYSIS))))
        {
            JSONObject analysis = readForm(current.getFormJson()).getJSONObject(SECTION_ANALYSIS);
            workflowInstanceService.updateRcaAnalysisBatchTasks(instance.getInstanceId(), instance.getCurrentNodeIndex(),
                    RcaAnalysisBatches.id(RcaAnalysisBatches.active(analysis)), List.of(userId), false, operName);
            notifyAnalysisFillCompleted(current, instance, userId, operName);
        }
        projectAnalysisCompletion(current);
        reportMapper.updateRcaReport(stampUpdate(current, operName));
        recordFormChange(before, current, userId, operName, requireComplete ? "协填保存" : "自动保存");
        return selectRcaReportById(reportId, userId);
    }

    /** 本人协填任务首次完成时通知当前节点办理人，与协填保存同事务提交。 */
    private void notifyAnalysisFillCompleted(SfRcaReport report, SysWorkflowInstance instance, Long analystId, String operName)
    {
        JSONObject participant = currentAnalysisParticipant(readForm(report.getFormJson()).getJSONObject(SECTION_ANALYSIS), analystId);
        String analystName = participant == null ? operName : first(participant.getString("analystUserName"), operName);
        JSONObject payload = new JSONObject().fluentPut("projectName", report.getProjectName()).fluentPut("jobNo", report.getJobNo());
        for (SysWorkflowTask task : workflowInstanceService.selectCurrentRcaAnalysisHandlers(instance.getInstanceId(), instance.getCurrentNodeIndex()))
        {
            SysBusinessNotification notification = new SysBusinessNotification();
            notification.setRuleCode("RCA_ANALYSIS_FILL_COMPLETED");
            notification.setBusinessType("RCA_ANALYSIS_FILL_COMPLETED");
            notification.setBusinessId(report.getReportId());
            notification.setBusinessKey("rca:" + instance.getInstanceId() + ":" + instance.getCurrentNodeRound() + ":analysis:" + analystId
                    + ":invitation:" + invitationVersion(readForm(report.getFormJson()).getJSONObject(SECTION_ANALYSIS)));
            notification.setFormKey(FORM_KEY);
            notification.setRecipientUserId(task.getAssigneeUserId());
            notification.setRecipientNameSnapshot(task.getAssigneeUserName());
            notification.setTitle("意见整改单原因分析协填完成通知");
            notification.setContent("意见整改单【" + report.getReportNo() + "】分析人员" + analystName + "已完成原因分析协填，请及时查看。");
            notification.setPriority(0);
            notification.setPayloadJson(payload.toJSONString());
            notification.setTriggerTime(new Date());
            notification.setCreateBy(operName);
            notification.setUpdateBy(operName);
            notificationService.saveBusinessNotification(notification);
        }
    }

    /** 意见与个人附件只写本人行；结论及其附件只由当前节点处理人保存。 */
    private boolean mergeAnalysisFill(SfRcaReport current, SfRcaAnalysisFillSaveRequest request, Long userId,
            boolean requireComplete)
    {
        requireTextareaLength(request.getProfessionalOpinion(), "回复意见");
        JSONObject currentForm = readForm(current.getFormJson());
        JSONObject analysis = currentForm.getJSONObject(SECTION_ANALYSIS);
        if (analysis == null)
        {
            analysis = new JSONObject();
            currentForm.put(SECTION_ANALYSIS, analysis);
        }
        JSONArray rows = array(analysis, "participants");
        JSONObject participant = currentAnalysisParticipant(analysis, userId);
        if (participant == null) throw new ServiceException("当前用户不是原因分析人员，不能保存原因分析内容");
        if (requireComplete)
        {
            requireText(request.getProfessionalOpinion(), "回复意见不能为空");
        }
        String opinion = trimToNull(request.getProfessionalOpinion());
        mergePersonalAnalysisAttachments(participant, request.getAttachments());
        participant.put("professionalOpinion", opinion);
        participant.put("fillDate", opinion == null ? null : LocalDate.now().toString());
        current.setFormJson(normalizeForm(currentForm).toJSONString());
        return isAnalysisAssistFillComplete(participant);
    }

    /** 省略字段兼容旧客户端；显式空数组表示用户删除全部个人附件。 */
    private void mergePersonalAnalysisAttachments(JSONObject participant, JSONArray submitted)
    {
        if (submitted == null) return;
        validateRcaAttachments(submitted, "分析人员");
        participant.put("attachments", submitted);
    }

    /** 共享列表按原始快照比较；未编辑的旧列表不能覆盖其他处理人刚保存的附件。 */
    private void mergeSharedAnalysisAttachments(JSONObject analysis, JSONArray submitted, JSONArray original)
    {
        if (submitted == null) return;
        Object next = analysisAttachmentSnapshot(submitted);
        Object previous = analysisAttachmentSnapshot(original);
        Object latest = analysisAttachmentSnapshot(analysis.getJSONArray("rootCauseAttachments"));
        if (original != null && java.util.Objects.equals(next, previous)) return;
        if (!java.util.Objects.equals(latest, previous) && !java.util.Objects.equals(latest, next))
            throw new ServiceException("分析结论附件已被其他人员修改，请重新加载后再保存", EDIT_CONFLICT);
        validateRcaAttachments(submitted, "分析结论");
        analysis.put("rootCauseAttachments", submitted);
    }

    /** URL 是展示派生值，比较稳定附件元数据而非客户端预览地址。 */
    private Object analysisAttachmentSnapshot(JSONArray items)
    {
        if (items == null) return List.of();
        return items.stream().map(item -> {
            // HTTP 的 Jackson 绑定产生 Map，库存 JSON 解析产生 JSONObject，两者都是合法对象。
            if (!(item instanceof Map<?, ?>)) throw new ServiceException("分析结论附件无效，请重新上传");
            JSONObject copy = JSON.parseObject(JSON.toJSONString(item));
            copy.remove("url");
            return canonicalEditSnapshot(copy);
        }).toList();
    }

    /** 名单重建按稳定行和人员保留附件，换人时剔除前一人员的引用，允许保留新上传文件。 */
    private void preserveAnalysisRosterAttachments(JSONObject current, JSONObject submitted)
    {
        Map<String, JSONObject> previousRows = byRowId(array(current, "participants"));
        JSONArray rows = array(submitted, "participants");
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            JSONObject previous = previousRows.get(row.getString("rowId"));
            JSONArray attachments = row.getJSONArray("attachments");
            if (previous != null && java.util.Objects.equals(previous.getLong("analystUserId"), row.getLong("analystUserId")))
            {
                if (attachments == null) attachments = previous.getJSONArray("attachments");
            }
            else if (previous != null && attachments != null)
            {
                JSONArray old = previous.getJSONArray("attachments");
                if (old != null) attachments.removeIf(item -> item instanceof JSONObject file && old.stream().anyMatch(prior ->
                    prior instanceof JSONObject oldFile && java.util.Objects.equals(oldFile.getString("fileName"), file.getString("fileName"))));
            }
            mergePersonalAnalysisAttachments(row, attachments);
        }
    }

    /** 未编辑的旧值不覆盖最新值；同时修改同一原因时保留已提交内容并提示重新加载。 */
    private void mergeSharedAnalysisCause(JSONObject analysis, String key, String label, String submitted, String original)
    {
        if (submitted == null) return;
        String next = trimToNull(submitted);
        String previous = trimToNull(original);
        String latest = trimToNull(analysis.getString(key));
        if (original != null && java.util.Objects.equals(next, previous)) return;
        if (!java.util.Objects.equals(latest, previous) && !java.util.Objects.equals(latest, next))
            throw new ServiceException(label + "已被其他人员修改，请重新加载后再保存", EDIT_CONFLICT);
        analysis.put(key, next);
    }

    /** 失焦自动保存只合并当前办理人的授权字段，避免后台静默覆盖他人意见或推进流程。 */
    private boolean mergeAnalysisAutosave(SfRcaReport current, SfRcaAnalysisAutosaveRequest request, Long userId)
    {
        requireTextareaLength(request.getProfessionalOpinion(), "回复意见");
        JSONObject currentForm = readForm(current.getFormJson());
        JSONObject analysis = currentForm.getJSONObject(SECTION_ANALYSIS);
        if (analysis == null)
        {
            analysis = new JSONObject();
            currentForm.put(SECTION_ANALYSIS, analysis);
        }
        JSONArray rows = array(analysis, "participants");
        JSONObject participant = currentAnalysisParticipant(analysis, userId);
        if (participant == null) throw new ServiceException("当前用户不是原因分析人员，不能自动保存原因分析内容");
        String opinion = trimToNull(request.getProfessionalOpinion());
        mergePersonalAnalysisAttachments(participant, request.getAttachments());
        participant.put("professionalOpinion", opinion);
        participant.put("fillDate", opinion == null ? null : LocalDate.now().toString());
        current.setFormJson(normalizeForm(currentForm).toJSONString());
        return isAnalysisAssistFillComplete(participant);
    }

    /** 执行人协填自动保存只合并本人措施执行字段，分派字段仍由协调人控制。 */
    private boolean mergeMeasureExecutionAutosave(SfRcaReport current, SfRcaMeasureExecutionAutosaveRequest request,
            Long userId)
    {
        if (request.getMeasures() == null || request.getMeasures().isEmpty())
            throw new ServiceException("纠正措施自动保存内容不能为空");
        for (SfRcaMeasureExecutionAutosaveRequest.Row row : request.getMeasures())
        {
            requireTextareaLength(row == null ? null : row.getCompletionEvidence(), "完成依据");
        }
        JSONObject currentForm = readForm(current.getFormJson());
        JSONArray existing = array(currentForm.getJSONObject("combined"), "measures");
        Map<String, SfRcaMeasureExecutionAutosaveRequest.Row> submitted = new LinkedHashMap<>();
        for (SfRcaMeasureExecutionAutosaveRequest.Row row : request.getMeasures())
        {
            if (row != null && !StringUtils.isEmpty(trim(row.getRowId()))) submitted.put(row.getRowId(), row);
        }
        boolean found = false;
        for (int i = 0; i < existing.size(); i++)
        {
            JSONObject row = existing.getJSONObject(i);
            if (!userId.equals(row.getLong("executorUserId"))) continue;
            SfRcaMeasureExecutionAutosaveRequest.Row source = submitted.get(row.getString("rowId"));
            if (source == null) continue;
            found = true;
            row.put("completionEvidence", trimToNull(source.getCompletionEvidence()));
            row.put("completionAttachments", source.getCompletionAttachments());
            validateCompletionAttachments(row);
        }
        if (!found) throw new ServiceException("当前用户没有可执行的纠正措施行");
        current.setFormJson(normalizeForm(currentForm).toJSONString());
        return areOwnedMeasureExecutionFieldsFilled(existing, userId);
    }

    /** 协填抽屉和旧 autosave 共享同一措施行白名单，差异只在是否要求一次填完整。 */
    private SfRcaReport saveMeasureFillInternal(Long reportId, SfRcaMeasureFillSaveRequest request,
            String operName, Long userId, boolean requireComplete)
    {
        if (request == null) throw new ServiceException("纠正措施协填内容不能为空");
        SfRcaReport current = requireLockedExisting(reportId);
        JSONObject before = formChangeView(current);
        requireInvitationVersion(current, "combined", request.getInvitationVersion());
        requireExpectedMeasureFillStage(current, request);
        if (!canSaveMeasureFill(current, userId))
            throw new ServiceException("当前用户没有纠正措施协填权限，不能保存纠正措施内容");
        // 在单据行锁内保留旧完成事实；重试请求会读到已提交的新状态，不会重复产生完成事件。
        JSONArray previousMeasures = array(readForm(current.getFormJson()).getJSONObject("combined"), "measures");
        boolean assistFillCompleted = mergeMeasureFill(current, request, userId, requireComplete);
        reportMapper.updateRcaReport(stampUpdate(current, operName));
        recordFormChange(before, current, userId, operName, requireComplete ? "协填保存" : "自动保存");
        if (assistFillCompleted && hasPendingMeasureFillTask(requireWorkflowInstance(current), userId))
            finishCurrentAssistFillTask(current, userId, ACTION_MEASURE_FILL, REMARK_MEASURE_FILL_NOTICE, operName);
        notifyMeasureFillCompleted(current, previousMeasures, userId, operName);
        return selectRcaReportById(reportId, userId);
    }

    /** 每条本人措施从未完成变为完成时通知真实办理人；再次完成使用新事件，已完成的重复保存不发。 */
    private void notifyMeasureFillCompleted(SfRcaReport report, JSONArray previousMeasures, Long executorId,
            String operName)
    {
        Map<String, JSONObject> previousById = byRowId(previousMeasures);
        JSONObject combined = readForm(report.getFormJson()).getJSONObject("combined");
        JSONArray measures = array(combined, "measures");
        Map<Long, SysWorkflowTask> handlers = null;
        SysWorkflowInstance instance = null;
        for (int i = 0; i < measures.size(); i++)
        {
            JSONObject row = measures.getJSONObject(i);
            JSONObject previous = previousById.get(row.getString("rowId"));
            if (!executorId.equals(row.getLong("executorUserId")) || previous == null
                    || hasMeasureCompletionEvidence(previous) || !hasMeasureCompletionEvidence(row)) continue;
            // 多行同次完成只查询一次；锁定实例并排除旧版协填任务，避免通知人员被当作办理人。
            if (handlers == null)
            {
                instance = requireWorkflowInstance(report);
                handlers = new LinkedHashMap<>();
                for (SysWorkflowTask handler : workflowInstanceService.selectCurrentRcaMeasureHandlers(
                        instance.getInstanceId(), instance.getCurrentNodeIndex(), instance.getCurrentNodeRound()))
                    handlers.putIfAbsent(handler.getAssigneeUserId(), handler);
                if (handlers.isEmpty()) throw new ServiceException("当前纠正措施节点没有有效办理人，请刷新后重试");
            }
            String eventId = UUID.randomUUID().toString().replace("-", "");
            String executorName = first(row.getString("executorUserName"), operName);
            JSONObject payload = new JSONObject().fluentPut("projectName", report.getProjectName())
                    .fluentPut("jobNo", report.getJobNo()).fluentPut("instanceId", instance.getInstanceId())
                    .fluentPut("nodeRound", instance.getCurrentNodeRound())
                    .fluentPut("invitationVersion", invitationVersion(combined)).fluentPut("eventId", eventId)
                    .fluentPut("rowId", row.getString("rowId")).fluentPut("measureIndex", i + 1)
                    .fluentPut("executorUserId", executorId).fluentPut("executorUserName", executorName);
            for (SysWorkflowTask handler : handlers.values())
            {
                SysBusinessNotification notification = new SysBusinessNotification();
                notification.setRuleCode("RCA_MEASURE_FILL_COMPLETED");
                notification.setBusinessType("RCA_MEASURE_FILL_COMPLETED");
                notification.setBusinessId(report.getReportId());
                notification.setBusinessKey("rca:" + instance.getInstanceId() + ":" + instance.getCurrentNodeRound()
                        + ":" + invitationVersion(combined) + ":measure:" + eventId);
                notification.setFormKey(FORM_KEY);
                notification.setRecipientUserId(handler.getAssigneeUserId());
                notification.setRecipientNameSnapshot(handler.getAssigneeUserName());
                notification.setTitle("意见整改单纠正措施完成通知");
                notification.setContent("意见整改单【" + report.getReportNo() + "】执行人" + executorName
                        + "已完成第" + (i + 1) + "条纠正措施，请及时查看。");
                notification.setPriority(0);
                notification.setPayloadJson(payload.toJSONString());
                notification.setTriggerTime(new Date());
                notification.setCreateBy(operName);
                notification.setUpdateBy(operName);
                notificationService.saveBusinessNotification(notification);
            }
        }
    }

    /** 执行人只按稳定 rowId 更新本人所有措施执行字段，纠正部门和执行人分派不可覆盖。 */
    private boolean mergeMeasureFill(SfRcaReport current, SfRcaMeasureFillSaveRequest request, Long userId,
            boolean requireComplete)
    {
        if (request.getMeasures() == null || request.getMeasures().isEmpty())
            throw new ServiceException("纠正措施协填内容不能为空");
        Map<String, SfRcaMeasureFillSaveRequest.Row> submitted = new LinkedHashMap<>();
        for (SfRcaMeasureFillSaveRequest.Row row : request.getMeasures())
        {
            if (row == null) continue;
            requireTextareaLength(row.getCompletionEvidence(), "完成依据");
            if (!StringUtils.isEmpty(trim(row.getRowId()))) submitted.put(row.getRowId(), row);
        }
        JSONObject currentForm = readForm(current.getFormJson());
        JSONArray existing = array(currentForm.getJSONObject("combined"), "measures");
        boolean found = false;
        int ownedIndex = 0;
        for (int i = 0; i < existing.size(); i++)
        {
            JSONObject row = existing.getJSONObject(i);
            if (!userId.equals(row.getLong("executorUserId"))) continue;
            found = true;
            ownedIndex++;
            SfRcaMeasureFillSaveRequest.Row source = submitted.get(row.getString("rowId"));
            if (source == null)
            {
                if (requireComplete) throw new ServiceException("提交内容缺少本人可编辑行");
                continue;
            }
            row.put("completionEvidence", trimToNull(source.getCompletionEvidence()));
            row.put("completionAttachments", source.getCompletionAttachments());
            validateCompletionAttachments(row);
            if (requireComplete)
            {
                requireText(row.getString("content"), "第" + ownedIndex + "行措施内容不能为空");
                requireText(row.getString("planCompleteDate"), "第" + ownedIndex + "行计划完成不能为空");
                requireTextareaLength(row.getString("completionEvidence"), "完成依据");
            }
        }
        if (!found) throw new ServiceException("当前用户没有可执行的纠正措施行");
        current.setFormJson(normalizeForm(currentForm).toJSONString());
        return areOwnedMeasureExecutionFieldsFilled(existing, userId);
    }

    private SfRcaAnalysisFillSaveRequest toAnalysisFillRequest(SfRcaAnalysisAutosaveRequest request)
    {
        SfRcaAnalysisFillSaveRequest result = new SfRcaAnalysisFillSaveRequest();
        result.setStage(request.getStage());
        result.setInvitationVersion(request.getInvitationVersion());
        result.setInvitationBatchId(request.getInvitationBatchId());
        result.setProfessionalOpinion(request.getProfessionalOpinion());
        result.setAttachments(request.getAttachments());
        result.setRootCauseAttachments(request.getRootCauseAttachments());
        result.setOriginalRootCauseAttachments(request.getOriginalRootCauseAttachments());
        result.setDirectCause(request.getDirectCause());
        result.setRootCause(request.getRootCause());
        result.setOriginalDirectCause(request.getOriginalDirectCause());
        result.setOriginalRootCause(request.getOriginalRootCause());
        return result;
    }

    private SfRcaMeasureFillSaveRequest toMeasureFillRequest(SfRcaMeasureExecutionAutosaveRequest request)
    {
        SfRcaMeasureFillSaveRequest result = new SfRcaMeasureFillSaveRequest();
        result.setStage(request.getStage());
        result.setInvitationVersion(request.getInvitationVersion());
        List<SfRcaMeasureFillSaveRequest.Row> rows = new ArrayList<>();
        if (request.getMeasures() != null)
        {
            for (SfRcaMeasureExecutionAutosaveRequest.Row source : request.getMeasures())
            {
                if (source == null) continue;
                SfRcaMeasureFillSaveRequest.Row row = new SfRcaMeasureFillSaveRequest.Row();
                row.setRowId(source.getRowId());
                row.setCompletionEvidence(source.getCompletionEvidence());
                row.setCompletionAttachments(source.getCompletionAttachments());
                rows.add(row);
            }
        }
        result.setMeasures(rows);
        return result;
    }

    /** 协填完成只取决于本人回复意见，结论由当前节点处理人填写。 */
    private boolean isAnalysisAssistFillComplete(JSONObject participant)
    {
        return participant != null && !StringUtils.isEmpty(trim(participant.getString("professionalOpinion")));
    }

    /** 本人所有措施均有内容、日期和有效完成依据时才归档协填待办，单行状态不能代替完成事实。 */
    private boolean areOwnedMeasureExecutionFieldsFilled(JSONArray rows, Long userId)
    {
        boolean found = false;
        if (rows == null) return false;
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            if (!userId.equals(row.getLong("executorUserId"))) continue;
            found = true;
            if (StringUtils.isEmpty(trim(row.getString("content")))) return false;
            if (StringUtils.isEmpty(trim(row.getString("planCompleteDate")))) return false;
            if (!hasMeasureCompletionEvidence(row)) return false;
        }
        return found;
    }

    /** 完成本人协填待办只改变 sys_workflow_task 展示事实，不推进流程也不写流程日志。 */
    private void finishCurrentAssistFillTask(SfRcaReport current, Long userId, String actionCode, String remark,
            String operName)
    {
        SysWorkflowInstance instance = requireWorkflowInstance(current);
        workflowInstanceService.finishRcaAssistFillTasks(instance.getInstanceId(), instance.getCurrentNodeRound(),
                List.of(userId), actionCode, remark, ADDED_ASSIGNEE_REMARK, operName);
    }

    /** 只邀请当前未邀批次，历史分派与回复不可覆盖；进行中重复邀请保持幂等。 */
    private void saveAnalysisRosterForCoordinator(SfRcaReport current, SfRcaReport incoming, String operName)
    {
        saveAnalysisForCoordinatorDraft(current, incoming);
        JSONObject form = readForm(current.getFormJson());
        JSONObject analysis = form.getJSONObject(SECTION_ANALYSIS);
        if (RcaAnalysisBatches.active(analysis) != null) return;
        JSONObject batch = RcaAnalysisBatches.draft(analysis);
        if (batch == null) throw new ServiceException("请先新增分析人员");
        JSONArray rows = effectiveAnalysisInvitationRows(RcaAnalysisBatches.rows(analysis, RcaAnalysisBatches.id(batch)));
        validateAnalysisRoster(new JSONObject().fluentPut("participants", rows));
        hydrateUserSnapshots(rows, "analystUserId", "analystUserName");
        for (Object value : rows)
        {
            JSONObject row = (JSONObject) value;
            row.put("professionalOpinion", null);
            row.put("fillDate", null);
        }
        batch.put("status", 1);
        analysis.put("invitationVersion", nextInvitationVersion(analysis));
        analysis.put("analysisInvited", true);
        current.setFormJson(normalizeForm(form).toJSONString());
    }

    /** 邀请接口兼容前端表格视觉占位行；半填写名单仍交给正式校验返回精确错误。 */
    private JSONArray effectiveAnalysisInvitationRows(JSONArray rows)
    {
        JSONArray result = new JSONArray();
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            if (!isBlankAnalysisInvitationRow(row)) result.add(row);
        }
        return result;
    }

    private boolean isBlankAnalysisInvitationRow(JSONObject row)
    {
        if (row == null) return true;
        return row.getLong("deptId") == null
                && StringUtils.isEmpty(trim(row.getString("deptName")))
                && row.getLong("analystUserId") == null
                && StringUtils.isEmpty(trim(row.getString("analystUserName")))
                && StringUtils.isEmpty(trim(row.getString("professionalOpinion")))
                && StringUtils.isEmpty(trim(row.getString("fillDate")))
                && (row.getJSONArray("attachments") == null || row.getJSONArray("attachments").isEmpty());
    }

    /** 撤回仅清当前批意见、个人附件和日期，保留分派、历史批次及处理人结论。 */
    private void clearAnalysisInvitationFill(JSONObject analysis)
    {
        RcaAnalysisBatches.normalize(analysis);
        JSONObject batch = RcaAnalysisBatches.active(analysis);
        if (batch == null) return;
        for (Object value : RcaAnalysisBatches.rows(analysis, RcaAnalysisBatches.id(batch)))
        {
            JSONObject row = (JSONObject) value;
            row.put("professionalOpinion", null);
            row.put("fillDate", null);
            row.put("attachments", new JSONArray());
        }
    }

    /** 撤回执行邀请只清完成依据，已审批的四个方案字段保持冻结。 */
    private void clearMeasureInvitationFill(JSONObject combined)
    {
        JSONArray measures = array(combined, "measures");
        for (int i = 0; i < measures.size(); i++)
        {
            JSONObject row = measures.getJSONObject(i);
            clearMeasureCompletionEvidence(row);
            row.put("status", SfRcaMeasureStatus.NOT_STARTED.getCode());
        }
    }

    private void saveSection(SfRcaReport current, SfRcaReport incoming, String section, String operName)
    {
        if (incoming == null) return;
        JSONObject currentForm = readForm(current.getFormJson());
        JSONObject source = readForm(incoming.getFormJson()).getJSONObject(section);
        if (source != null) currentForm.put(section, source);
        current.setFormJson(normalizeForm(currentForm).toJSONString());
        reportMapper.updateRcaReport(stampUpdate(current, operName));
    }

    /** 节点 2 真实办理人暂存时可编辑分析正文和所有分析人员意见，但不能由客户端改写已锁定名单。 */
    private void saveAnalysisForCoordinatorDraft(SfRcaReport current, SfRcaReport incoming)
    {
        if (incoming == null) return;
        projectAnalysisCompletion(current);
        JSONObject form = readForm(current.getFormJson());
        JSONObject analysis = form.getJSONObject(SECTION_ANALYSIS);
        JSONObject submitted = readForm(incoming.getFormJson()).getJSONObject(SECTION_ANALYSIS);
        JSONArray submittedRows = effectiveAnalysisInvitationRows(array(submitted, "participants"));
        requireUniqueRowIds(submittedRows, "原因分析人员");
        Map<String, JSONObject> sources = byRowId(submittedRows);
        JSONArray rows = new JSONArray();
        Set<String> locked = new LinkedHashSet<>();
        JSONObject active = RcaAnalysisBatches.active(analysis);
        for (Object value : array(analysis, "participants"))
        {
            JSONObject row = (JSONObject) value;
            boolean history = RcaAnalysisBatches.completed(analysis, row);
            if (!history && active == null) continue;
            JSONObject source = sources.get(row.getString("rowId"));
            if (source == null) throw new ServiceException("已邀请的分析人员不能删除，请刷新后重试", EDIT_CONFLICT);
            for (String key : List.of("deptId", "deptName", "analystUserId", "analystUserName"))
                if (!java.util.Objects.equals(row.getString(key), source.getString(key)))
                    throw new ServiceException("已邀请的分析人员不能修改", EDIT_CONFLICT);
            if (history)
            {
                if (!java.util.Objects.equals(trimToNull(row.getString("professionalOpinion")), trimToNull(source.getString("professionalOpinion")))
                        || !java.util.Objects.equals(row.getString("fillDate"), source.getString("fillDate"))
                        || !java.util.Objects.equals(analysisAttachmentSnapshot(row.getJSONArray("attachments")),
                                analysisAttachmentSnapshot(source.getJSONArray("attachments"))))
                    throw new ServiceException("已完成的分析记录不能修改", EDIT_CONFLICT);
            }
            else
            {
                requireTextareaLength(source.getString("professionalOpinion"), "回复意见");
                String opinion = trimToNull(source.getString("professionalOpinion"));
                mergePersonalAnalysisAttachments(row, source.getJSONArray("attachments"));
                if (!java.util.Objects.equals(opinion, trimToNull(row.getString("professionalOpinion"))))
                    row.put("fillDate", opinion == null ? null : LocalDate.now().toString());
                row.put("professionalOpinion", opinion);
            }
            row.remove("canEdit");
            rows.add(row);
            locked.add(row.getString("rowId"));
        }
        JSONArray draftSources = new JSONArray();
        for (Object value : submittedRows)
            if (!locked.contains(((JSONObject) value).getString("rowId"))) draftSources.add(value);
        preserveAnalysisRosterAttachments(analysis, new JSONObject().fluentPut("participants", draftSources));
        for (Object value : submittedRows)
        {
            JSONObject source = (JSONObject) value;
            if (locked.contains(source.getString("rowId"))) continue;
            if (active != null) throw new ServiceException("当前分析邀请完成后才能新增人员");
            JSONObject row = new JSONObject();
            for (String key : List.of("rowId", "deptId", "deptName", "analystUserId", "analystUserName", "lead"))
                if (source.containsKey(key)) row.put(key, source.get(key));
            row.put("invitationBatchId", RcaAnalysisBatches.id(RcaAnalysisBatches.ensureDraft(analysis)));
            requireTextareaLength(source.getString("professionalOpinion"), "回复意见");
            row.put("professionalOpinion", source.getString("professionalOpinion"));
            mergePersonalAnalysisAttachments(row, source.getJSONArray("attachments"));
            rows.add(row);
        }
        analysis.put("participants", rows);
        requireTextareaLength(submitted.getString("directCause"), "直接原因");
        requireTextareaLength(submitted.getString("rootCause"), "分析结论");
        mergeSharedAnalysisAttachments(analysis, submitted.getJSONArray("rootCauseAttachments"), incoming.getOriginalRootCauseAttachments());
        mergeSharedAnalysisCause(analysis, "directCause", "直接原因", submitted.getString("directCause"), incoming.getOriginalDirectCause());
        mergeSharedAnalysisCause(analysis, "rootCause", "分析结论", submitted.getString("rootCause"), incoming.getOriginalRootCause());
        current.setFormJson(normalizeForm(form).toJSONString());
    }

    /** 方案保存只接收四个业务字段；空白占位行忽略，半填行允许暂存。 */
    private void saveMeasurePlan(SfRcaReport current, SfRcaReport incoming)
    {
        if (incoming == null) throw new ServiceException("纠正方案不能为空");
        JSONObject form = readForm(current.getFormJson());
        JSONArray rows = new JSONArray();
        for (Object value : array(readForm(incoming.getFormJson()).getJSONObject("measurePlan"), "measures"))
        {
            if (!(value instanceof JSONObject source)) throw new ServiceException("纠正方案行格式无效");
            if (source.getLong("responsibleDeptId") == null && source.getLong("executorUserId") == null
                    && StringUtils.isEmpty(trim(source.getString("content")))
                    && StringUtils.isEmpty(trim(source.getString("planCompleteDate")))) continue;
            JSONObject row = new JSONObject();
            for (String key : List.of("rowId", "responsibleDeptId", "executorUserId", "content", "planCompleteDate"))
                if (source.containsKey(key)) row.put(key, source.get(key));
            row.put("content", trimToNull(row.getString("content")));
            row.put("planCompleteDate", trimToNull(row.getString("planCompleteDate")));
            requireTextareaLength(row.getString("content"), "纠正措施内容");
            if (row.getString("planCompleteDate") != null) requirePlanDate(row.getString("planCompleteDate"));
            rows.add(row);
        }
        requireUniqueRowIds(rows, "纠正方案表");
        hydratePlanDepartments(rows);
        hydrateUserSnapshots(rows, "executorUserId", "executorUserName");
        form.put("measurePlan", new JSONObject().fluentPut("measures", rows));
        current.setFormJson(normalizeForm(form).toJSONString());
    }

    /** 正式提交/审批验证完整方案，并对照冻结执行节点排除办理人与协填身份重叠。 */
    private void validateMeasurePlan(SfRcaReport report, SysWorkflowInstance instance)
    {
        JSONArray rows = array(readForm(report.getFormJson()).getJSONObject("measurePlan"), "measures");
        validateMeasureAssignments(rows);
        hydratePlanDepartments(rows);
        hydrateUserSnapshots(rows, "executorUserId", "executorUserName");
        Set<Long> executionHandlers = new LinkedHashSet<>();
        for (Object value : readNodes(instance.getConfigSnapshot()))
        {
            JSONObject node = (JSONObject) value;
            if (NODE_DUTY_MEASURE.equals(node.getString("nodeCode")))
                executionHandlers.addAll(userIds(array(node, "assignees"), "userId"));
        }
        for (Object value : rows)
        {
            JSONObject row = (JSONObject) value;
            requireText(row.getString("content"), "纠正措施内容不能为空");
            requireTextareaLength(row.getString("content"), "纠正措施内容");
            requirePlanDate(row.getString("planCompleteDate"));
            if (executionHandlers.contains(row.getLong("executorUserId")))
                throw new ServiceException("纠正措施节点办理人不能同时作为措施执行协填人");

        }
    }

    /** 部门按ID去重后一次读取，避免方案行数增加时产生逐行查询。 */
    private void hydratePlanDepartments(JSONArray rows)
    {
        List<Long> ids = userIds(rows, "responsibleDeptId");
        if (ids.isEmpty()) return;
        Map<Long, SysDept> depts = new LinkedHashMap<>();
        for (SysDept dept : deptMapper.selectActiveDeptsByIds(ids)) depts.put(dept.getDeptId(), dept);
        if (!depts.keySet().containsAll(ids)) throw new ServiceException("纠正部门不存在或已停用");
        for (Object value : rows)
        {
            JSONObject row = (JSONObject) value;
            SysDept dept = depts.get(row.getLong("responsibleDeptId"));
            if (dept != null) row.put("responsibleDeptName", dept.getDeptName());
        }
    }

    /** 方案日期采用严格日历校验，不让非法日期带入已审批执行快照。 */
    private void requirePlanDate(String date)
    {
        requireText(date, "计划完成日期不能为空");
        try { LocalDate.parse(date); }
        catch (java.time.format.DateTimeParseException exception) { throw new ServiceException("计划完成日期格式无效"); }
    }

    /** 只在审批真正推进后生成执行快照；不复制客户端状态或完成结果。 */
    private void copyApprovedMeasurePlan(SfRcaReport current)
    {
        JSONObject form = readForm(current.getFormJson());
        JSONArray rows = new JSONArray();
        for (Object value : array(form.getJSONObject("measurePlan"), "measures"))
        {
            JSONObject row = new JSONObject();
            JSONObject source = (JSONObject) value;
            for (String key : List.of("rowId", "responsibleDeptId", "responsibleDeptName", "executorUserId", "executorUserName", "content", "planCompleteDate"))
                row.put(key, source.get(key));
            rows.add(row);
        }
        form.put("combined", new JSONObject().fluentPut("measures", rows).fluentPut("measureInvited", false)
                .fluentPut("invitationVersion", nextInvitationVersion(form.getJSONObject("combined"))));
        form.put("closeVerify", new JSONObject().fluentPut("items", new JSONArray()));
        current.setFormJson(normalizeForm(form).toJSONString());
    }

    /** 执行正文只合并完成依据，邀请前也不能改写已审批方案和行集合。 */
    private void saveCombinedDraftForCoordinator(SfRcaReport current, SfRcaReport incoming)
    {
        if (incoming == null) return;
        JSONObject form = readForm(current.getFormJson());
        JSONObject combined = form.getJSONObject("combined");
        JSONObject submitted = readForm(incoming.getFormJson()).getJSONObject("combined");
        if (Boolean.TRUE.equals(combined.getBoolean("measureInvited"))) mergeAllMeasureExecutionFields(combined, submitted);
        current.setFormJson(normalizeForm(form).toJSONString());
    }

    /** 关闭验证暂存只保存确认清单和意见，不伪造关闭人、关闭日期或流程日志。 */
    private void saveCloseVerifyDraft(SfRcaReport current, SfRcaReport incoming)
    {
        if (incoming == null) return;
        JSONObject currentForm = readForm(current.getFormJson());
        JSONObject submitted = readForm(incoming.getFormJson()).getJSONObject("closeVerify");
        if (submitted == null) return;
        validateCloseVerifyLength(submitted);
        JSONObject close = currentForm.getJSONObject("closeVerify");
        close.put("items", array(submitted, "items"));
        close.put("opinion", trimToNull(submitted.getString("opinion")));
        currentForm.put("closeVerify", close);
        current.setFormJson(normalizeForm(currentForm).toJSONString());
    }

    /** 邀请和提交只使用审批带入的方案；请求正文仅能合并已邀请行的完成依据。 */
    private void saveCombinedForCoordinator(SfRcaReport current, SfRcaReport incoming, String operName,
            boolean markInvited, Long coordinatorUserId)
    {
        JSONObject form = readForm(current.getFormJson());
        JSONObject combined = form.getJSONObject("combined");
        boolean invited = Boolean.TRUE.equals(combined.getBoolean("measureInvited"));
        if (invited && incoming != null)
            mergeAllMeasureExecutionFields(combined, readForm(incoming.getFormJson()).getJSONObject("combined"));
        if (markInvited && !invited)
        {
            for (Object value : array(combined, "measures")) clearMeasureCompletionEvidence((JSONObject) value);
            combined.put("invitationVersion", nextInvitationVersion(combined));
        }
        combined.put("measureInvited", invited || markInvited);
        normalizeMeasureStates(combined);
        if (markInvited) validateCombinedAssignments(combined);
        else validateCombinedRows(combined);
        current.setFormJson(normalizeForm(form).toJSONString());
        reportMapper.updateRcaReport(stampUpdate(current, operName));
    }

    /** 仅合并完成依据，所有已审批字段和行集合由服务端保留。 */
    private void mergeAllMeasureExecutionFields(JSONObject combined, JSONObject submitted)
    {
        Map<String, JSONObject> submittedRows = byRowId(array(submitted, "measures"));
        JSONArray rows = array(combined, "measures");
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            JSONObject source = submittedRows.get(row.getString("rowId"));
            if (source == null) continue;

            requireTextareaLength(source.getString("completionEvidence"), "完成依据");
            row.put("completionEvidence", trimToNull(source.getString("completionEvidence")));
            row.put("completionAttachments", source.getJSONArray("completionAttachments"));
            validateCompletionAttachments(row);
        }
    }

    private void requireCombinedTextLengths(JSONObject combined)
    {
        JSONArray measures = array(combined, "measures");
        for (int i = 0; i < measures.size(); i++)
        {
            JSONObject row = measures.getJSONObject(i);
            requireTextareaLength(row.getString("content"), "纠正措施内容");
            requireTextareaLength(row.getString("completionEvidence"), "完成依据");
            validateCompletionAttachments(row);
        }
    }

    private boolean hasOwnedRow(JSONArray rows, String ownerKey, Long ownerId)
    {
        for (int i = 0; i < rows.size(); i++)
        {
            if (ownerId != null && ownerId.equals(rows.getJSONObject(i).getLong(ownerKey))) return true;
        }
        return false;
    }

    /** 执行人只能按稳定 rowId 更新归属自己的措施执行字段，责任表和任务归属不可改写。 */
    private void mergeMeasureExecution(SfRcaReport current, SfRcaReport incoming, Long userId)
    {
        if (incoming == null) throw new ServiceException("措施执行内容不能为空");
        JSONObject currentForm = readForm(current.getFormJson());
        JSONObject incomingForm = readForm(incoming.getFormJson());
        JSONArray existing = array(currentForm.getJSONObject("combined"), "measures");
        JSONArray submitted = array(incomingForm.getJSONObject("combined"), "measures");
        mergeOwnedRows(existing, submitted, "executorUserId", userId,
                List.of("completionEvidence", "completionAttachments"));
        requireCombinedTextLengths(currentForm.getJSONObject("combined"));
        current.setFormJson(normalizeForm(currentForm).toJSONString());
    }

    /** 正式进入关闭验证时按措施顺序重建清单；整区替换使退回重提不会沿用旧确认结论或签字。 */
    private void rebuildCloseVerifyChecklist(SfRcaReport report)
    {
        JSONObject form = readForm(report.getFormJson());
        JSONArray measures = array(form.getJSONObject("combined"), "measures");
        JSONArray items = new JSONArray();
        for (int i = 0; i < measures.size(); i++)
        {
            JSONObject item = new JSONObject();
            item.put("rowId", "close-" + UUID.randomUUID());
            item.put("item", measures.getJSONObject(i).getString("content"));
            items.add(item);
        }
        form.put("closeVerify", new JSONObject().fluentPut("items", items));
        report.setFormJson(form.toJSONString());
    }

    private void saveCloseVerify(SfRcaReport current, SfRcaReport incoming, String operName,
            Long userId, String operatorDisplayName)
    {
        saveSection(current, incoming, "closeVerify", operName);
        JSONObject form = readForm(current.getFormJson());
        JSONObject close = form.getJSONObject("closeVerify");
        close.put("closerUserId", userId);
        close.put("closerUserName", operatorDisplayName);
        if (close.getDate("closeDate") == null) close.put("closeDate", new Date());
        current.setFormJson(normalizeForm(form).toJSONString());
    }

    /** 在执行节点退出前作废本人协填的未办/已办事实，不触碰真实办理人待办。 */
    private void cancelMeasureFillForReturn(SfRcaReport report, SysWorkflowInstance instance, String operName)
    {
        if (Integer.valueOf(SfRcaStage.DUTY_MEASURE.getCode()).equals(report.getStage()))
            workflowInstanceService.cancelCurrentNodeRcaAssistFillTasks(instance.getInstanceId(), instance.getCurrentNodeIndex(),
                    ACTION_MEASURE_FILL, REMARK_MEASURE_FILL_NOTICE, ADDED_ASSIGNEE_REMARK, "退回重新执行", operName);
    }

    /** 所有反向流转共用失效边界，包含跨节点回退和流程撤回，不把旧邀请带入新轮次。 */
    private void resetInvitationsForReturnedStage(SfRcaReport report, Integer sourceStage)
    {
        Integer target = report.getStage();
        if (sourceStage != null && sourceStage >= SfRcaStage.DUTY_MEASURE.getCode()
                && target != null && target <= SfRcaStage.DUTY_MEASURE.getCode())
            resetMeasureInvitationForRework(report);
        if (requiresAnalysisReinvite(target)) resetAnalysisInvitationForRework(report);
    }

    /** 回到方案或更早节点时清空执行快照；直接重办执行仍保留已审批字段。 */
    private void resetMeasureInvitationForRework(SfRcaReport report)
    {
        JSONObject form = readForm(report.getFormJson());
        JSONObject combined = form.getJSONObject("combined");
        combined.put("invitationVersion", nextInvitationVersion(combined));
        combined.put("measureInvited", false);
        JSONArray measures = array(combined, "measures");
        for (int i = 0; i < measures.size(); i++)
        {
            clearMeasureCompletionEvidence(measures.getJSONObject(i));
            measures.getJSONObject(i).put("status", SfRcaMeasureStatus.NOT_STARTED.getCode());
        }
        if (report.getStage() <= SfRcaStage.MEASURE_PLAN_APPROVAL.getCode())
            combined.put("measures", new JSONArray());
        form.put("closeVerify", new JSONObject().fluentPut("items", new JSONArray()));
        report.setFormJson(normalizeForm(form).toJSONString());
    }

    private void resetAnalysisInvitationForRework(SfRcaReport report)
    {
        projectAnalysisCompletion(report);
        JSONObject form = readForm(report.getFormJson());
        JSONObject analysis = form.getJSONObject(SECTION_ANALYSIS);
        JSONObject batch = RcaAnalysisBatches.active(analysis);
        if (batch != null)
        {
            clearAnalysisInvitationFill(analysis);
            batch.put("status", 0);
        }
        analysis.put("invitationVersion", nextInvitationVersion(analysis));
        analysis.put("analysisInvited", false);
        report.setFormJson(normalizeForm(form).toJSONString());
    }

    static boolean requiresAnalysisReinvite(Integer targetStage)
    {
        return targetStage != null && targetStage <= SfRcaStage.ANALYSIS.getCode();
    }

    private void validateProblem(SfRcaReport report)
    {
        validateMainFields(report);
    }

    private void validateAnalysisRoster(JSONObject analysis)
    {
        JSONArray participants = array(analysis, "participants");
        if (participants.isEmpty()) throw new ServiceException("原因分析人员不能为空");
        requireUniqueRowIds(participants, "原因分析人员");
        LinkedHashSet<Long> analystUserIds = new LinkedHashSet<>();
        for (int i = 0; i < participants.size(); i++)
        {
            JSONObject row = participants.getJSONObject(i);
            Long analystUserId = row.getLong("analystUserId");
            if (analystUserId == null) throw new ServiceException("原因分析人员不能为空");
            if (row.getLong("deptId") == null) throw new ServiceException("原因分析人员部门不能为空");
            requireText(row.getString("deptName"), "原因分析人员部门不能为空");
            if (!analystUserIds.add(analystUserId)) throw new ServiceException("原因分析人员不能重复");
        }
    }

    /**
     * 流程启动后的表单改动追加到流程日志，或签多人编辑时可追溯到人和字段。
     *
     * 发起前草稿只有编制人一人在改，不记；必须在流转动作之前调用，日志才归属到实际编辑的节点。
     */
    private void recordFormChange(JSONObject before, SfRcaReport current, Long userId, String operName, String source)
    {
        if (current.getWorkflowInstanceId() == null) return;
        workflowInstanceService.recordFormSave(current.getWorkflowInstanceId(), userId, operName, source,
                WorkflowFormDiff.diff(before, formChangeView(current), FORM_CHANGE_RULES));
    }

    /** 留痕比对视图：主表可编辑字段 + 表单各分区 + 附件；每次从字符串重新解析，不受后续原地修改影响。 */
    private JSONObject formChangeView(SfRcaReport report)
    {
        JSONObject view = new JSONObject();
        view.put("projectName", report.getProjectName());
        view.put("jobNo", report.getJobNo());
        view.put("componentName", report.getComponentName());
        view.put("productType", report.getProductType());
        view.put("issueCategory", report.getIssueCategory());
        view.put("issueLevel", report.getIssueLevel());
        view.put("workContactNo", report.getWorkContactNo());
        view.put("problemDescription", report.getProblemDescription());
        view.put("processName", report.getProcessName());
        view.put("witnessPointName", report.getWitnessPointName());
        view.put("remark", report.getRemark());
        view.putAll(readForm(report.getFormJson()));
        view.put("attachments", attachmentRows(report.getAttachmentJson()));
        return view;
    }

    /** 兼容数组和 {attachments|evidence: []} 两种历史附件 JSON；无法解析时按原文比较，不阻断保存。 */
    private Object attachmentRows(String attachmentJson)
    {
        if (StringUtils.isEmpty(trim(attachmentJson))) return null;
        try
        {
            Object parsed = JSON.parse(attachmentJson);
            if (parsed instanceof JSONObject object)
                return object.containsKey("attachments") ? object.get("attachments") : object.get("evidence");
            return parsed;
        }
        catch (Exception e)
        {
            return attachmentJson;
        }
    }

    private void appendBusinessEvent(SfRcaReport report, String code, String message, Long userId, String userName)
    {
        JSONObject form = readForm(report.getFormJson());
        JSONArray events = array(form, "businessEvents");
        JSONObject event = new JSONObject();
        event.put("code", code);
        event.put("message", message);
        event.put("operatorUserId", userId);
        event.put("operatorUserName", userName);
        event.put("operateTime", new Date());
        events.add(event);
        report.setFormJson(form.toJSONString());
    }

    private void validateAnalysisResponse(SfRcaReport report, Long userId)
    {
        JSONObject analysis = readForm(report.getFormJson()).getJSONObject(SECTION_ANALYSIS);
        JSONArray participants = array(analysis, "participants");
        boolean found = false;
        for (int i = 0; i < participants.size(); i++)
        {
            JSONObject row = participants.getJSONObject(i);
            if (!userId.equals(row.getLong("analystUserId"))) continue;
            found = true;
            requireText(row.getString("professionalOpinion"), "回复意见不能为空");
            requireTextareaLength(row.getString("professionalOpinion"), "回复意见");
            if (StringUtils.isEmpty(trim(row.getString("fillDate")))) throw new ServiceException("分析填报日期不能为空");
        }
        if (!found) throw new ServiceException("当前用户不在原因分析人员名单中");
    }

    /** 配置协调人在全部动态分析任务和表单意见完成后才允许确认。 */
    private void validateAnalysisCoordinatorConfirmation(SfRcaReport report, SysWorkflowInstance instance,
            List<Long> participantIds)
    {
        JSONObject analysis = readForm(report.getFormJson()).getJSONObject(SECTION_ANALYSIS);
        requireText(analysis.getString("rootCause"), "分析结论不能为空");
        JSONArray participants = effectiveAnalysisInvitationRows(array(analysis, "participants"));
        if (participants.isEmpty()) throw new ServiceException("请先邀请原因分析人员并完成回复");
        for (Object value : participants)
        {
            JSONObject row = (JSONObject) value;
            if (!RcaAnalysisBatches.completed(analysis, row))
                throw new ServiceException("存在未邀请或未完成的分析人员，请完成邀请或删除未邀请人员后提交");
            requireText(row.getString("professionalOpinion"), "所有分析人员回复意见完成后才能确认");
            requireTextareaLength(row.getString("professionalOpinion"), "回复意见");
        }
        requireText(analysis.getString("rootCause"), "分析结论不能为空");
        requireTextareaLength(analysis.getString("directCause"), "直接原因");
        requireTextareaLength(analysis.getString("rootCause"), "分析结论");
    }

    /** 邀请执行人前只校验分派信息，执行内容留给执行人待办填写。 */
    private void validateCombinedAssignments(JSONObject combined)
    {
        JSONArray measures = array(combined, "measures");
        validateMeasureAssignments(measures);
    }

    /** 协调人进入关闭验证前必须确认合并表判定完整、措施全列填写且全部完成。 */
    private void validateCombinedRows(JSONObject combined)
    {
        JSONArray measures = array(combined, "measures");
        validateMeasureAssignments(measures);
        for (int i = 0; i < measures.size(); i++)
        {
            JSONObject row = measures.getJSONObject(i);
            requireText(row.getString("content"), "纠正措施内容不能为空");
            requireTextareaLength(row.getString("content"), "纠正措施内容");
            if (row.getDate("planCompleteDate") == null) throw new ServiceException("计划完成日期不能为空");
            SfRcaMeasureStatus status = SfRcaMeasureStatus.fromCode(requiredInt(row, "status", "措施状态不能为空"));
            if (status != SfRcaMeasureStatus.COMPLETED)
                throw new ServiceException("所有纠正措施完成后才能进入关闭验证");
        }
    }

    /** 单行同时保存判定与执行人分派，发出邀请前必须填写完整。 */
    private void validateMeasureAssignments(JSONArray measures)
    {
        if (measures.isEmpty()) throw new ServiceException("纠正措施表不能为空");
        requireUniqueRowIds(measures, "纠正措施表");
        Set<Long> executorUserIds = new LinkedHashSet<>();
        for (int i = 0; i < measures.size(); i++)
        {
            JSONObject row = measures.getJSONObject(i);
            if (row.getLong("responsibleDeptId") == null) throw new ServiceException("措施纠正部门不能为空");
            Long executorUserId = row.getLong("executorUserId");
            if (executorUserId == null) throw new ServiceException("措施执行人不能为空");
            if (!executorUserIds.add(executorUserId)) throw new ServiceException("措施执行人不能重复");
        }
    }

    private void validateExecutorMeasures(SfRcaReport report, Long userId)
    {
        JSONArray measures = array(readForm(report.getFormJson()).getJSONObject("combined"), "measures");
        boolean found = false;
        for (int i = 0; i < measures.size(); i++)
        {
            JSONObject row = measures.getJSONObject(i);
            if (!userId.equals(row.getLong("executorUserId"))) continue;
            found = true;
            requireText(row.getString("content"), "纠正措施内容不能为空");
            requireTextareaLength(row.getString("content"), "纠正措施内容");
            if (row.getDate("planCompleteDate") == null) throw new ServiceException("计划完成日期不能为空");
            if (!Integer.valueOf(SfRcaMeasureStatus.COMPLETED.getCode()).equals(row.getInteger("status")))
                throw new ServiceException("提交前请填写本人纠正措施的完成依据");
        }
        if (!found) throw new ServiceException("当前用户没有可执行的纠正措施行");
    }

    /** 协调人最终确认前核验邀请事实和所有措施完成；协填待办由确认动作统一归档。 */
    private void validateCoordinatorCompletion(SfRcaReport report, SysWorkflowInstance instance)
    {
        JSONObject combined = readForm(report.getFormJson()).getJSONObject("combined");
        if (!Boolean.TRUE.equals(combined.getBoolean("measureInvited"))) throw new ServiceException("请先邀请纠正措施执行人");
        JSONArray measures = array(combined, "measures");
        for (int i = 0; i < measures.size(); i++)
        {
            if (!Integer.valueOf(SfRcaMeasureStatus.COMPLETED.getCode()).equals(measures.getJSONObject(i).getInteger("status")))
                throw new ServiceException("所有纠正措施完成后才能进入关闭验证");
        }
    }

    private void validateCloseVerify(SfRcaReport report)
    {
        JSONObject close = readForm(report.getFormJson()).getJSONObject("closeVerify");
        JSONArray items = array(close, "items");
        if (items.isEmpty()) throw new ServiceException("关闭验证项目不能为空");
        requireUniqueRowIds(items, "关闭验证表");
        for (int i = 0; i < items.size(); i++)
        {
            JSONObject row = items.getJSONObject(i);
            requireText(row.getString("item"), "验证项目不能为空");
            requireAcceptableCloseResult(requiredInt(row, "result", "验证结果不能为空"));
        }
        requireText(close.getString("opinion"), "关闭验证意见不能为空");
        requireTextareaLength(close.getString("opinion"), "关闭验证意见");
    }

    private void validateCloseVerifyLength(JSONObject close)
    {
        if (close == null) return;
        JSONArray items = array(close, "items");
        for (int i = 0; i < items.size(); i++)
            requireTextareaLength(items.getJSONObject(i).getString("item"), "验证项目");
        requireTextareaLength(close.getString("opinion"), "关闭验证意见");
    }

    private void enrichWorkflowSummary(SfRcaReport report, Long userId, boolean hasDraftSubmitPermission)
    {
        enrichProgress(report);
        report.setCanOperate(false);
        report.setCanTerminate(false);
        report.setCanReject(false);
        report.setCanWithdraw(false);
        report.setCanInviteAnalysis(false);
        report.setCanInviteExecutors(false);
        report.setMeasureExecutor(false);
        report.setPendingExecutorCount(0);
        if (report.getWorkflowInstanceId() == null)
        {
            JSONArray nodes = readEnabledNodesOrTemplate();
            report.setWorkflowNodes(workflowNodes(nodes));
            report.setCanOperate(!isFinished(report) && canStartWorkflow(userId, hasDraftSubmitPermission));
            report.setSubmitButtonText(submitButtonText(nodes, 0));
            return;
        }
        SysWorkflowInstance instance = requireWorkflowInstance(report);
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        report.setWorkflowNodes(workflowNodes(nodes));
        if (isTerminalInstance(instance))
        {
            // 终态只在历史中保留最后节点；列表和详情不再暴露活动办理入口或办理人。
            if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus()))
            {
                report.setStage(SfRcaStage.COMPLETED.getCode());
                report.setStatus(SfRcaStatus.CLOSED.getCode());
            }
            else
            {
                report.setStatus(SfRcaStatus.TERMINATED.getCode());
            }
            enrichProgress(report);
            clearActiveWorkflowProjection(report);
            return;
        }
        report.setCurrentNodeCode(instance.getCurrentNodeCode());
        report.setCurrentNodeName(instance.getCurrentNodeName());
        report.setCurrentNodeType(instance.getCurrentNodeType());
        report.setCurrentAssigneeName(instance.getCurrentAssigneeName());
        report.setStage(stageForInstance(instance, nodes));
        enrichProgress(report);
        boolean canOperate = workflowInstanceService.isCurrentAssignee(FORM_KEY, instance.getInstanceId(), userId);
        boolean executor = hasActiveMeasureFillTask(instance, userId);
        report.setCanOperate(canOperate);
        report.setCanTerminate(isMiddleNode(instance, nodes) && workflowInstanceService.isWorkflowManager(FORM_KEY, userId));
        report.setCanWithdraw(workflowInstanceService.canWithdrawWorkflowInstance(instance.getInstanceId(), userId));
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        JSONObject node = index >= 0 && index < nodes.size() ? nodes.getJSONObject(index) : new JSONObject();
        report.setCanReject(WorkflowNodeActions.canReject(nodes, index));
        report.setSubmitButtonText(submitButtonText(nodes, index));
        report.setSignMode(node.getInteger("signMode"));
        report.setMeasureExecutor(executor);
        JSONObject form = readForm(report.getFormJson());
        boolean analysisInvited = Boolean.TRUE.equals(form.getJSONObject(SECTION_ANALYSIS)
                .getBoolean("analysisInvited"));
        report.setAnalysisInvited(analysisInvited);
        report.setCanInviteAnalysis(canOperate && report.getStage() == SfRcaStage.ANALYSIS.getCode()
                && !executor && !analysisInvited);
        report.setCanInviteExecutors(canOperate && report.getStage() == SfRcaStage.DUTY_MEASURE.getCode() && !executor);
        int pendingExecutors = 0;
        int total = 0;
        int completed = 0;
        boolean pendingAddedExecutor = false;
        for (SysWorkflowTask task : currentRoundAllTasks(instance))
        {
            if (Integer.valueOf(RECORD_TYPE_TASK).equals(task.getRecordType()) && !isAddedExecutorTask(task)
                    && !WorkflowAction.TRANSFER.getCode().equals(task.getActionCode()))
            {
                total++;
                if (!Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(task.getTaskStatus())) completed++;
            }
            if (isMeasureAssistFillTask(task))
            {
                if (Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(task.getTaskStatus())) pendingExecutors++;
                if (Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(task.getTaskStatus())) pendingAddedExecutor = true;
            }
        }
        report.setCompletedAssigneeCount(completed);
        report.setTotalAssigneeCount(total);
        report.setPendingExecutorCount(pendingExecutors);
        report.setMeasureInvited(pendingAddedExecutor || Boolean.TRUE.equals(form.getJSONObject("combined")
                .getBoolean("measureInvited")));
    }

    /** 详情只在响应副本增加 canEdit，不把技术权限字段保存回业务 form_json。 */
    private void enrichRowPermissions(SfRcaReport report, Long userId, boolean hasDraftEditPermission)
    {
        boolean operate = Boolean.TRUE.equals(report.getCanOperate());
        boolean draftEditable = report.getWorkflowInstanceId() == null && hasDraftEditPermission;
        boolean coordinator = operate && report.getStage() == SfRcaStage.DUTY_MEASURE.getCode()
                && !Boolean.TRUE.equals(report.getMeasureExecutor());
        projectAnalysisCompletion(report);
        JSONObject response = readForm(report.getFormJson());
        JSONObject currentBatch = RcaAnalysisBatches.active(response.getJSONObject(SECTION_ANALYSIS));
        boolean analysisInvited = Boolean.TRUE.equals(response.getJSONObject(SECTION_ANALYSIS)
                .getBoolean("analysisInvited"));
        JSONArray participants = array(response.getJSONObject("analysis"), "participants");
        SysWorkflowInstance instance = report.getWorkflowInstanceId() == null ? null : requireWorkflowInstance(report);
        boolean analysisRow = false;
        for (int i = 0; i < participants.size(); i++)
        {
            JSONObject row = participants.getJSONObject(i);
            boolean editable = analysisInvited && currentBatch != null
                    && RcaAnalysisBatches.rowBatch(row) == RcaAnalysisBatches.id(currentBatch) && report.getStage() == SfRcaStage.ANALYSIS.getCode()
                    && userId != null && userId.equals(row.getLong("analystUserId"))
                    && hasActiveAnalysisFillTask(instance, userId, RcaAnalysisBatches.id(currentBatch));
            row.put("canEdit", editable);
            analysisRow |= editable;
        }
        JSONArray measures = array(response.getJSONObject("combined"), "measures");
        boolean executionRow = false;
        for (int i = 0; i < measures.size(); i++)
        {
            JSONObject row = measures.getJSONObject(i);
            boolean editable = Boolean.TRUE.equals(report.getMeasureInvited())
                    && report.getStage() == SfRcaStage.DUTY_MEASURE.getCode()
                    && userId != null && userId.equals(row.getLong("executorUserId"))
                    && hasActiveMeasureFillTask(instance, userId);
            row.put("canEdit", editable);
            executionRow |= editable;
        }
        report.setCanEditProblem((operate || draftEditable)
                && report.getStage() == SfRcaStage.PROBLEM.getCode());
        report.setCanEditAnalysisRoster(operate && report.getStage() == SfRcaStage.ANALYSIS.getCode()
                && !analysisRow && !analysisInvited);
        report.setCanEditAnalysisResponse(analysisRow);
        report.setCanEditAnalysisCause(operate && report.getStage() == SfRcaStage.ANALYSIS.getCode());
        report.setCanEditMeasurePlan(operate && report.getStage() == SfRcaStage.MEASURE_PLAN.getCode());
        report.setCanEditMeasureAssignments(false);
        report.setCanEditMeasureExecution(executionRow);
        report.setCanInviteMeasures(coordinator && !Boolean.TRUE.equals(report.getMeasureInvited()));
        report.setCanInviteAnalysis(operate && report.getStage() == SfRcaStage.ANALYSIS.getCode()
                && !analysisRow && !analysisInvited);
        report.setAnalysisInvited(analysisInvited);
        report.setCanWithdrawAnalysisInvitation(operate && report.getStage() == SfRcaStage.ANALYSIS.getCode()
                && !analysisRow && analysisInvited);
        report.setCanWithdrawMeasureInvitation(coordinator && Boolean.TRUE.equals(report.getMeasureInvited()));
        report.setCanEditCloseVerify(operate && report.getStage() == SfRcaStage.CLOSE_VERIFY.getCode());
        report.setFormJson(response.toJSONString());
    }

    private void applyWorkflow(SfRcaReport report, SysWorkflowInstance instance)
    {
        report.setWorkflowInstanceId(instance.getInstanceId());
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int stage = stageForInstance(instance, nodes);
        report.setStage(stage);
        if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus())
                || stage == SfRcaStage.COMPLETED.getCode())
        {
            report.setStage(SfRcaStage.COMPLETED.getCode());
            report.setStatus(SfRcaStatus.CLOSED.getCode());
        }
        else if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
            report.setStatus(SfRcaStatus.TERMINATED.getCode());
        else report.setStatus(stage <= 0 ? SfRcaStatus.DRAFT.getCode() : SfRcaStatus.PROCESSING.getCode());
    }

    /** 当前阶段只认七节点的明确编码，避免 MEASURE_PLAN 被模糊识别为执行。 */
    private int stageForInstance(SysWorkflowInstance instance, JSONArray nodes)
    {
        if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus()))
            return SfRcaStage.COMPLETED.getCode();
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        if (index < 0 || index >= nodes.size()) throw new ServiceException("意见整改单当前流程节点无效");
        try { return SfRcaStage.valueOf(nodes.getJSONObject(index).getString("nodeCode")).getCode(); }
        catch (IllegalArgumentException | NullPointerException exception) { throw new ServiceException("意见整改单当前流程节点编码无效"); }
    }

    private void normalize(SfRcaReport report)
    {
        report.setReportNo(trimToNull(report.getReportNo()));
        report.setProjectName(trimToNull(report.getProjectName()));
        report.setJobNo(trimToNull(report.getJobNo()));
        report.setComponentName(trimToNull(report.getComponentName()));
        report.setProductType(trimToNull(report.getProductType()));
        report.setWorkContactNo(trimToNull(report.getWorkContactNo()));
        report.setCompilerUserName(trimToNull(report.getCompilerUserName()));
        report.setProblemDescription(trimToNull(report.getProblemDescription()));
        report.setProcessName(trimToNull(report.getProcessName()));
        report.setWitnessPointName(trimToNull(report.getWitnessPointName()));
        JSONObject form = normalizeForm(readForm(report.getFormJson()));
        report.setFormJson(form.toJSONString());
        report.setAttachmentJson(StringUtils.isEmpty(trim(report.getAttachmentJson())) ? "[]" : report.getAttachmentJson());
        if (report.getRemark() != null && report.getRemark().length() > 500)
            throw new ServiceException("备注长度不能超过500个字符");
    }

    private JSONObject normalizeForm(JSONObject form)
    {
        JSONObject result = form == null ? new JSONObject() : form;
        simplifiedValue(result);
        if (result.containsKey("ncNo"))
        {
            Object ncNo = result.get("ncNo");
            if (ncNo != null && !(ncNo instanceof String)) throw new ServiceException("NC编号必须为字符串");
            result.put("ncNo", trimToNull((String) ncNo));
        }
        if (result.getJSONObject("analysis") == null) result.put("analysis", new JSONObject().fluentPut("participants", new JSONArray()));
        if (result.getJSONObject("measurePlan") == null) result.put("measurePlan", new JSONObject().fluentPut("measures", new JSONArray()));
        // 仅保留单表契约；不读取或回填旧责任判定数组。
        JSONObject sourceCombined = result.getJSONObject("combined");
        JSONObject combined = new JSONObject().fluentPut("measures", array(sourceCombined, "measures"));
        combined.put("invitationVersion", sourceCombined == null ? 0L : invitationVersion(sourceCombined));
        combined.put("measureInvited", sourceCombined != null && Boolean.TRUE.equals(sourceCombined.getBoolean("measureInvited")));
        result.put("combined", combined);
        if (result.getJSONObject("closeVerify") == null) result.put("closeVerify", new JSONObject().fluentPut("items", new JSONArray()));
        if (!result.getJSONObject(SECTION_ANALYSIS).containsKey("invitationVersion"))
            result.getJSONObject(SECTION_ANALYSIS).put("invitationVersion", 0L);
        RcaAnalysisBatches.normalize(result.getJSONObject(SECTION_ANALYSIS));
        normalizeMeasureStates(combined);
        return result;
    }

    /** 节点内容版本只用于协调人写入，不对独立协填行使用整节点锁步校验。 */
    private void requireNodeEditVersion(SfRcaReport current, SfRcaReport incoming)
    {
        String expected = incoming == null ? null : incoming.getNodeEditVersion();
        boolean currentCollaborative = isCollaborativeStage(current.getStage());
        boolean openedCollaborative = incoming != null && isCollaborativeStage(incoming.getStage());
        if ((currentCollaborative || openedCollaborative)
                && !matchesNodeEditVersion(current, expected))
            throw new ServiceException("当前节点内容已被其他人员更新，请重新加载后再保存", EDIT_CONFLICT);
    }

    private boolean isCollaborativeStage(Integer stage)
    {
        return Integer.valueOf(SfRcaStage.ANALYSIS.getCode()).equals(stage)
                || Integer.valueOf(SfRcaStage.MEASURE_PLAN.getCode()).equals(stage)
                || Integer.valueOf(SfRcaStage.MEASURE_PLAN_APPROVAL.getCode()).equals(stage)
                || Integer.valueOf(SfRcaStage.DUTY_MEASURE.getCode()).equals(stage);
    }

    /** 节点版本不落库；升级前打开的旧页面须刷新，不接受无密钥摘要作为新版本凭据。 */
    private String nodeEditVersion(SfRcaReport report)
    {
        String snapshot = nodeEditSnapshot(report);
        return snapshot == null ? null : BusinessIntegrity.sign("rca-node-edit-v1", snapshot);
    }

    private boolean matchesNodeEditVersion(SfRcaReport report, String expected)
    {
        String snapshot = nodeEditSnapshot(report);
        return snapshot != null && BusinessIntegrity.verify(expected, "rca-node-edit-v1", snapshot);
    }

    /** 对当前业务快照排序，保留原阶段、轮次和协填分区的并发校验口径。 */
    private String nodeEditSnapshot(SfRcaReport report)
    {
        if (Integer.valueOf(SfRcaStage.ANALYSIS.getCode()).equals(report.getStage())) projectAnalysisCompletion(report);
        if (!isCollaborativeStage(report.getStage())) return null;
        JSONObject form = readForm(report.getFormJson());
        String section = Integer.valueOf(SfRcaStage.ANALYSIS.getCode()).equals(report.getStage())
                ? SECTION_ANALYSIS : (Integer.valueOf(SfRcaStage.MEASURE_PLAN.getCode()).equals(report.getStage())
                    || Integer.valueOf(SfRcaStage.MEASURE_PLAN_APPROVAL.getCode()).equals(report.getStage()) ? "measurePlan" : "combined");
        SysWorkflowInstance instance = report.getWorkflowInstanceId() == null ? null : requireWorkflowInstance(report);
        JSONArray snapshot = new JSONArray();
        snapshot.add(report.getReportId()); snapshot.add(report.getWorkflowInstanceId()); snapshot.add(report.getStage());
        snapshot.add(instance == null ? null : instance.getCurrentNodeIndex());
        snapshot.add(instance == null ? null : instance.getCurrentNodeRound());
        snapshot.add(canonicalEditSnapshot(form.getJSONObject(section)));
        return snapshot.toJSONString();
    }

    /** 响应中的 canEdit 不是业务变更事实；保留数组顺序并递归稳定对象键顺序。 */
    private Object canonicalEditSnapshot(Object value)
    {
        if (value instanceof Map<?, ?> map)
        {
            Map<String, Object> result = new TreeMap<>();
            map.forEach((key, item) -> {
                if (!"canEdit".equals(key)) result.put(String.valueOf(key), canonicalEditSnapshot(item));
            });
            return result;
        }
        if (value instanceof List<?> list) return list.stream().map(this::canonicalEditSnapshot).toList();
        return value;
    }

    private long invitationVersion(JSONObject section)
    {
        Long version = section.getLong("invitationVersion");
        return version == null ? 0L : version;
    }

    /** 一次真实发起、撤回或退回使此前所有填写界面失效；重复邀请不调用此方法。 */
    private long nextInvitationVersion(JSONObject section)
    {
        return Math.addExact(invitationVersion(section), 1L);
    }

    private ServiceException expiredInvitation()
    {
        return new ServiceException("当前邀请已失效，请重新加载后填写", INVITATION_EXPIRED);
    }

    /** 当前权限不能证明请求属于当前批次，必须先核对服务端邀请版本和有效邀请事实。 */
    private void requireInvitationVersion(SfRcaReport current, String sectionKey, Long expected)
    {
        boolean analysis = SECTION_ANALYSIS.equals(sectionKey);
        int stage = analysis ? SfRcaStage.ANALYSIS.getCode() : SfRcaStage.DUTY_MEASURE.getCode();
        JSONObject section = readForm(current.getFormJson()).getJSONObject(sectionKey);
        if (!Integer.valueOf(stage).equals(current.getStage()) || expected == null
                || !Boolean.TRUE.equals(section.getBoolean(analysis ? "analysisInvited" : "measureInvited"))
                || expected.longValue() != invitationVersion(section)) throw expiredInvitation();
    }

    /** 所有读写路径共用状态规则，客户端 status 不参与业务判定，也不保留历史状态例外。 */
    private void normalizeMeasureStates(JSONObject combined)
    {
        boolean invited = Boolean.TRUE.equals(combined.getBoolean("measureInvited"));
        JSONArray rows = array(combined, "measures");
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            requireTextareaLength(row.getString("completionEvidence"), "完成依据");
            row.put("completionEvidence", StringUtils.defaultString(trimToNull(row.getString("completionEvidence"))));
            if (row.getJSONArray("completionAttachments") == null) row.put("completionAttachments", new JSONArray());
            SfRcaMeasureStatus status = !invited ? SfRcaMeasureStatus.NOT_STARTED
                    : hasMeasureCompletionEvidence(row) ? SfRcaMeasureStatus.COMPLETED : SfRcaMeasureStatus.PROCESSING;
            row.put("status", status.getCode());
        }
    }

    /** 文字去空白后非空，或公共上传入口返回的附件引用有效，即具备完成依据。 */
    private boolean hasMeasureCompletionEvidence(JSONObject row)
    {
        if (!StringUtils.isEmpty(trim(row.getString("completionEvidence")))) return true;
        JSONArray attachments = row.getJSONArray("completionAttachments");
        if (attachments == null) return false;
        for (int i = 0; i < attachments.size(); i++)
        {
            JSONObject item = attachments.getJSONObject(i);
            if (item != null && isCompletionAttachmentResource(item.getString("fileName"))) return true;
        }
        return false;
    }

    /** 只接受公共业务附件路径，不把上传中占位、外部 URL 或失败记录计为依据。 */
    private boolean isCompletionAttachmentResource(String resource)
    {
        return resource != null && resource.startsWith("/profile/upload/") && !resource.contains("\\")
                && FileUtils.checkAllowDownload(resource);
    }

    /** 写入时确认附件确已上传且文件位于公共上传目录，避免伪造元数据提前完成措施。 */
    private void validateCompletionAttachments(JSONObject row)
    {
        validateRcaAttachments(row.getJSONArray("completionAttachments"), "完成依据");
    }

    /** 分析与措施附件共用原件路径和文件存在性校验，预览不信任客户端外部 URL。 */
    private void validateRcaAttachments(JSONArray attachments, String label)
    {
        if (attachments == null) return;
        for (int i = 0; i < attachments.size(); i++)
        {
            // 先拒绝非对象，再兼容 Jackson 绑定的 Map；不能仅凭 Java 具体类型判附件无效。
            if (!(attachments.get(i) instanceof Map<?, ?>))
                throw new ServiceException(label + "附件无效，请重新上传");
            JSONObject item = attachments.getJSONObject(i);
            String resource = item.getString("fileName");
            if (!isCompletionAttachmentResource(resource)) throw new ServiceException(label + "附件无效，请重新上传");
            Path profile = Path.of(LiangYuConfig.getProfile()).toAbsolutePath().normalize();
            Path file = Path.of(LiangYuConfig.getProfile() + FileUtils.stripPrefix(resource)).toAbsolutePath().normalize();
            if (!file.startsWith(profile.resolve("upload")) || !Files.isRegularFile(file))
                throw new ServiceException(label + "附件不存在，请重新上传");
            String preview = trimToNull(item.getString("previewFileName"));
            if (preview != null && !isCompletionAttachmentResource(preview))
                throw new ServiceException(label + "附件预览路径无效");
            // 展示和预览始终从服务端资源路径生成，不信任客户端的外部 URL。
            item.put("url", resource);
            attachments.set(i, item);
        }
    }

    /** 撤回和退回重邀均开始新一轮依据填写，仅清理业务引用，不删除已上传文件。 */
    private void clearMeasureCompletionEvidence(JSONObject row)
    {
        row.put("completionEvidence", "");
        row.put("completionAttachments", new JSONArray());
    }

    private JSONObject emptyForm() { return normalizeForm(new JSONObject().fluentPut("simplified", 0)); }

    /** 旧单据缺省走完整流程；拒绝字符串、布尔值、小数和未知编码，避免绕过路径校验。 */
    private int simplifiedValue(JSONObject form)
    {
        Object value = form.get("simplified");
        if (value == null) return 0;
        if (!(value instanceof Number) || !("0".equals(value.toString()) || "1".equals(value.toString())))
            throw new ServiceException("是否简化处理的值不正确");
        return ((Number) value).intValue();
    }

    /** 只合并问题登记白名单字段，省略字段保留原值，保留后端已有表单和业务事件。 */
    private void mergeProblemForm(SfRcaReport current, SfRcaReport incoming)
    {
        validateSimplificationChange(current, incoming);
        if (incoming == null) return;
        JSONObject submitted = readForm(incoming.getFormJson());
        JSONObject form = readForm(current.getFormJson());
        if (submitted.containsKey("simplified")) form.put("simplified", simplifiedValue(submitted));
        if (submitted.containsKey("ncNo")) form.put("ncNo", submitted.getString("ncNo"));
        current.setFormJson(form.toJSONString());
    }

    /** 启动流程后冻结路径，所有正式提交与节点暂存都在字段白名单处理前检查。 */
    private void validateSimplificationChange(SfRcaReport current, SfRcaReport incoming)
    {
        if (incoming == null) return;
        JSONObject submitted = readForm(incoming.getFormJson());
        if (!submitted.containsKey("simplified")) return;
        int requested = simplifiedValue(submitted);
        if ((current.getWorkflowInstanceId() != null || !Integer.valueOf(SfRcaStage.PROBLEM.getCode()).equals(current.getStage()))
                && requested != simplifiedValue(readForm(current.getFormJson())))
            throw new ServiceException("仅未启动流程的问题登记阶段允许修改是否简化处理");
    }

    private JSONObject readForm(String formJson)
    {
        if (StringUtils.isEmpty(trim(formJson))) return emptyForm();
        try
        {
            JSONObject parsed = JSON.parseObject(formJson);
            JSONObject wrapped = parsed == null ? null : parsed.getJSONObject("data");
            return normalizeForm(wrapped == null ? parsed : wrapped);
        }
        catch (ServiceException e) { throw e; }
        catch (Exception e) { throw new ServiceException("意见整改单 表单 JSON 格式不正确"); }
    }

    private void validateMainFields(SfRcaReport report)
    {
        validateDraftMainFields(report);
        validateNcNoForSubmit(readForm(report.getFormJson()));
        requireText(report.getProjectName(), "项目名称不能为空");
        if (report.getIssueCategory() == null) throw new ServiceException("问题归类不能为空");
        if (report.getIssueLevel() == null) throw new ServiceException("问题等级不能为空");
        requireText(report.getProblemDescription(), "问题描述不能为空");
    }

    /** 简化完成必须有 NC 编号；不对草稿及历史完整流程单据追补必填。 */
    private void validateNcNoForSubmit(JSONObject form)
    {
        if (simplifiedValue(form) == 1)
            requireText(form.getString("ncNo"), "简化处理时，NC编号不能为空");
    }

    private void validateDraftMainFields(SfRcaReport report)
    {
        if (report.getProjectName() != null && report.getProjectName().length() > 200)
            throw new ServiceException("项目名称长度不能超过200个字符");
        if (report.getIssueCategory() != null) SfRcaIssueCategory.fromCode(report.getIssueCategory());
        if (report.getIssueLevel() != null) SfRcaIssueLevel.fromCode(report.getIssueLevel());
        requireTextareaLength(report.getProblemDescription(), "问题描述");
    }

    /** 关联 ID 必须对应可见的非草稿联系单；历史手工编号仍按只读快照兼容。 */
    private void resolveWorkContactSnapshot(SfRcaReport report, String operName, Long userId)
    {
        if (report.getWorkContactId() == null)
        {
            report.setWorkContactNo(trimToNull(report.getWorkContactNo()));
            if (report.getWorkContactNo() != null && report.getWorkContactNo().length() > 64)
                throw new ServiceException("关联工作联系单长度不能超过64个字符");
            return;
        }
        SfWorkContact contact = workContactMapper.selectWorkContactById(report.getWorkContactId());
        if (contact == null) throw new ServiceException("关联工作联系单不存在或已删除");
        if (workContactMapper.countVisibleWorkContact(contact.getContactId(), operName, userId,
                SecurityUtils.isAdmin(userId),
                Map.of("visibleWorkflowRecordTypes", WorkflowTaskRecordType.visibleRecordTypes())) < 1)
            throw new ServiceException("无权关联该工作联系单，请取消关联或重新选择");
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), contact.getContactId());
        if (instance == null || (Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus())
                && (instance.getCurrentNodeIndex() == null || instance.getCurrentNodeIndex() <= 0)))
            throw new ServiceException("不能关联草稿状态的工作联系单，请取消关联或重新选择");
        report.setWorkContactNo(contact.getContactNo());
    }

    /** 所有关联 ID 由服务端反查并覆盖快照，客户端名称字段不作为业务事实。 */
    private void resolveReferenceSnapshots(SfRcaReport report)
    {
        resolveReferenceSnapshots(report, null, null, null, null);
    }

    /** 保留未变更的历史产品类型；新增或调整的值必须来自厂内见证计划。 */
    private void validateProductTypeSelection(SfRcaReport report, String previousProductType)
    {
        String selected = trimToNull(report.getProductType());
        if (selected != null && !Objects.equals(selected, trimToNull(previousProductType))
                && reportMapper.countProductType(selected) <= 0)
            throw new ServiceException("产品类型不存在，请从厂内见证计划候选中选择");
    }

    /** 未变更的历史字典 ID 保留数据库快照；只有新选或变更 ID 才要求当前启用和菜单授权。 */
    private void resolveReferenceSnapshots(SfRcaReport report,
            Long previousProcessDictId, String previousProcessName,
            Long previousWitnessPointDictId, String previousWitnessPointName)
    {
        if (report.getSourcePlanId() != null)
        {
            SfInternalWitnessPlan plan = internalWitnessPlanMapper.selectInternalWitnessPlanById(report.getSourcePlanId());
            if (plan == null) throw new ServiceException("来源厂内见证计划不存在或已删除");
            if (!Objects.equals(trimToNull(report.getProjectName()), trimToNull(plan.getProjectName()))
                    || !Objects.equals(trimToNull(report.getJobNo()), trimToNull(plan.getJobNo())))
                throw new ServiceException("来源计划与所选项目、工号不一致，请重新选择工号");
        }
        else if (report.getProjectName() != null && reportMapper.countProjectName(report.getProjectName()) <= 0)
            throw new ServiceException("项目名称不存在，请从项目候选中选择");
        if (report.getProcessDictId() == null) report.setProcessName(null);
        else if (report.getProcessDictId().equals(previousProcessDictId))
            report.setProcessName(previousProcessName);
        else
        {
            SfDictData process = reportMapper.selectEnabledRcaDictData(report.getProcessDictId(), "plan_process");
            if (process == null) throw new ServiceException("工序字典项不存在、未启用或未授权给 意见整改单");
            report.setProcessName(process.getDictLabel());
        }
        if (report.getWitnessPointDictId() == null) report.setWitnessPointName(null);
        else if (report.getWitnessPointDictId().equals(previousWitnessPointDictId))
            report.setWitnessPointName(previousWitnessPointName);
        else
        {
            SfDictData witness = reportMapper.selectEnabledRcaDictData(report.getWitnessPointDictId(), "witness_point");
            if (witness == null) throw new ServiceException("见证点字典项不存在、未启用或未授权给 意见整改单");
            report.setWitnessPointName(witness.getDictLabel());
        }
    }

    private void hydrateUserSnapshots(JSONArray rows, String idKey, String nameKey)
    {
        List<Long> ids = userIds(rows, idKey);
        if (ids.isEmpty()) return;
        List<SysUser> users = userMapper.selectWorkflowAssignees(ids);
        Map<Long, SysUser> byId = new LinkedHashMap<>();
        if (users != null) for (SysUser user : users) byId.put(user.getUserId(), user);
        if (byId.size() != ids.size()) throw new ServiceException("人员包含不存在、停用或已删除的用户");
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            Long id = row.getLong(idKey);
            if (id == null) continue;
            SysUser user = byId.get(id);
            row.put(nameKey, StringUtils.isEmpty(user.getNickName()) ? user.getUserName() : user.getNickName());
        }
    }

    private void mergeOwnedRows(JSONArray existingRows, JSONArray submittedRows, String ownerKey,
            Long ownerId, List<String> editableKeys)
    {
        Map<String, JSONObject> submitted = byRowId(submittedRows);
        boolean found = false;
        for (int i = 0; i < existingRows.size(); i++)
        {
            JSONObject row = existingRows.getJSONObject(i);
            if (!ownerId.equals(row.getLong(ownerKey))) continue;
            found = true;
            JSONObject source = submitted.get(row.getString("rowId"));
            if (source == null) throw new ServiceException("提交内容缺少本人可编辑行");
            for (String key : editableKeys) row.put(key, source.get(key));
        }
        if (!found) throw new ServiceException("当前用户没有可编辑的表格行");
    }

    private Map<String, JSONObject> byRowId(JSONArray rows)
    {
        Map<String, JSONObject> result = new LinkedHashMap<>();
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            String rowId = trimToNull(row.getString("rowId"));
            if (rowId != null) result.put(rowId, row);
        }
        return result;
    }

    private void requireUniqueRowIds(JSONArray rows, String tableName)
    {
        Set<String> ids = new LinkedHashSet<>();
        for (int i = 0; i < rows.size(); i++)
        {
            String rowId = trimToNull(rows.getJSONObject(i).getString("rowId"));
            if (rowId == null) throw new ServiceException(tableName + "行标识不能为空");
            if (!ids.add(rowId)) throw new ServiceException(tableName + "存在重复行标识");
        }
    }

    private List<Long> analysisParticipantIds(JSONObject form)
    {
        List<Long> ids = userIds(array(form.getJSONObject("analysis"), "participants"), "analystUserId");
        if (ids.isEmpty()) throw new ServiceException("原因分析人员不能为空");
        return ids;
    }

    /** 协调人与动态分析人不能复用同一个会签任务，否则双重职责会被用户 ID 去重吞掉。 */
    static void requireNoAnalysisCoordinatorOverlap(JSONObject preview, List<Long> participantIds)
    {
        Set<Long> participants = participantIds == null ? Set.of() : new LinkedHashSet<>(participantIds);
        JSONArray assignees = preview == null ? null : preview.getJSONArray("assignees");
        if (assignees == null || assignees.isEmpty())
            throw new ServiceException("组织原因分析节点未配置可用的监造协调人");
        for (int i = 0; i < assignees.size(); i++)
        {
            Long coordinatorUserId = assignees.getJSONObject(i).getLong("userId");
            if (coordinatorUserId != null && participants.contains(coordinatorUserId))
                throw new ServiceException("原因分析人员不能同时作为组织原因分析节点的监造协调人，请调整人员后提交");
        }
    }

    static void requireNoMeasureCoordinatorOverlap(Long coordinatorUserId, List<Long> executorIds)
    {
        if (coordinatorUserId != null && executorIds != null && executorIds.contains(coordinatorUserId))
        {
            throw new ServiceException("措施协调人不能同时作为措施执行人，请重新选择执行人");
        }
    }

    /** 分析目标只允许配置协调人和表单分析人，拒绝产生无法识别职责的额外待办。 */
    static List<Long> mergeAnalysisTargetAssigneeIds(JSONObject preview, List<Long> participantIds,
            List<Long> requestedAdditionalIds)
    {
        LinkedHashSet<Long> coordinators = new LinkedHashSet<>();
        JSONArray assignees = preview == null ? null : preview.getJSONArray("assignees");
        if (assignees != null) for (int i = 0; i < assignees.size(); i++)
        {
            Long value = assignees.getJSONObject(i).getLong("userId");
            if (value != null) coordinators.add(value);
        }
        LinkedHashSet<Long> targets = new LinkedHashSet<>(participantIds == null ? List.of() : participantIds);
        if (requestedAdditionalIds != null) for (Long value : requestedAdditionalIds)
        {
            if (value == null) continue;
            if (!targets.contains(value) && !coordinators.contains(value))
                throw new ServiceException("组织原因分析的附加办理人必须来自监造协调人或分析人员名单");
            targets.add(value);
        }
        return new ArrayList<>(targets);
    }

    private void rejectAdditionalTargetsForPersonalTask(List<Long> additionalTargetAssigneeIds, String operation)
    {
        if (additionalTargetAssigneeIds != null && !additionalTargetAssigneeIds.isEmpty())
            throw new ServiceException(operation + "不能指定下一节点办理人，请由节点协调人最终确认时选择");
    }

    /** 只检查动态分析人员的未办任务，配置协调人的 hold 任务不计入阻断来源。 */
    static boolean hasPendingAnalysisParticipantTask(List<SysWorkflowTask> tasks, List<Long> participantIds)
    {
        Set<Long> participants = participantIds == null ? Set.of() : new LinkedHashSet<>(participantIds);
        if (tasks == null) return false;
        for (SysWorkflowTask task : tasks)
        {
            if (participants.contains(task.getAssigneeUserId())
                    && Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(task.getTaskStatus())) return true;
        }
        return false;
    }

    /** 仅通过项允许关闭；历史不适用保留回显和暂存，但必须重新确认。 */
    static void requireAcceptableCloseResult(int resultCode)
    {
        SfRcaCloseResult result;
        try
        {
            result = SfRcaCloseResult.fromCode(resultCode);
        }
        catch (IllegalArgumentException exception)
        {
            throw new ServiceException(exception.getMessage());
        }
        if (result == SfRcaCloseResult.NOT_APPLICABLE)
            throw new ServiceException("关闭确认清单存在历史不适用项，请重新选择结果后提交");
        if (result != SfRcaCloseResult.QUALIFIED)
            throw new ServiceException("存在不通过验证项，不能关闭 意见整改单");
    }

    /** 简化处理完成和流程正常办结都属于可删除的正常关闭记录。 */
    static boolean isClosedReportDeletable(Integer status, Long workflowInstanceId, Integer instanceStatus)
    {
        if (!Integer.valueOf(SfRcaStatus.CLOSED.getCode()).equals(status)) return false;
        return workflowInstanceId == null
                || Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instanceStatus);
    }

    private List<Long> userIds(JSONArray rows, String key)
    {
        LinkedHashSet<Long> values = new LinkedHashSet<>();
        if (rows != null) for (int i = 0; i < rows.size(); i++) { Long value = rows.getJSONObject(i).getLong(key); if (value != null) values.add(value); }
        return new ArrayList<>(values);
    }

    private boolean isAddedExecutor(SysWorkflowInstance instance, Long userId)
    {
        for (SysWorkflowTask task : currentRoundAllTasks(instance))
            if (userId != null && userId.equals(task.getAssigneeUserId()) && isMeasureAssistFillTask(task)) return true;
        return false;
    }

    private boolean isAddedExecutorTask(SysWorkflowTask task)
    {
        return task != null && ADDED_ASSIGNEE_REMARK.equals(task.getRemark());
    }

    private boolean isAnalysisAssistFillTask(SysWorkflowTask task)
    {
        return task != null
                && ((Integer.valueOf(RECORD_TYPE_NOTICE).equals(task.getRecordType())
                        && ACTION_ANALYSIS_FILL.equals(trim(task.getActionCode())))
                    || (Integer.valueOf(RECORD_TYPE_TASK).equals(task.getRecordType())
                        && isAnalysisWorkflowTask(task)
                        && (isAddedExecutorTask(task) || ACTION_ANALYSIS_FILL.equals(trim(task.getActionCode()))
                            || "邀请已撤回".equals(trim(task.getRemark())))));
    }

    private boolean isMeasureAssistFillTask(SysWorkflowTask task)
    {
        return task != null
                && ((Integer.valueOf(RECORD_TYPE_NOTICE).equals(task.getRecordType())
                        && ACTION_MEASURE_FILL.equals(trim(task.getActionCode())))
                    || (Integer.valueOf(RECORD_TYPE_TASK).equals(task.getRecordType())
                        && isDutyMeasureWorkflowTask(task)
                        && (isAddedExecutorTask(task) || ACTION_MEASURE_FILL.equals(trim(task.getActionCode()))
                            || "邀请已撤回".equals(trim(task.getRemark())))));
    }

    private boolean isPending(SysWorkflowTask task)
    {
        return task != null && Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(task.getTaskStatus());
    }

    private boolean isActiveAssistFillTask(SysWorkflowTask task)
    {
        return task != null
                && (Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(task.getTaskStatus())
                    || Integer.valueOf(WorkflowTaskStatus.DONE.getCode()).equals(task.getTaskStatus()));
    }

    private boolean hasPendingAnalysisFillTask(SysWorkflowInstance instance, Long userId, long batchId)
    {
        for (SysWorkflowTask task : currentRoundAllTasks(instance))
        {
            if (userId != null && userId.equals(task.getAssigneeUserId())
                    && isPending(task) && isAnalysisAssistFillTask(task) && taskAnalysisBatchId(task) == batchId) return true;
        }
        return false;
    }

    private boolean hasPendingMeasureFillTask(SysWorkflowInstance instance, Long userId)
    {
        for (SysWorkflowTask task : currentRoundAllTasks(instance))
        {
            if (userId != null && userId.equals(task.getAssigneeUserId())
                    && isPending(task) && isMeasureAssistFillTask(task)) return true;
        }
        return false;
    }

    /** 协填人已办后仍可在当前节点回改本人行，但撤回/取消/退回的协填任务不能再授权。 */
    private boolean hasActiveAnalysisFillTask(SysWorkflowInstance instance, Long userId, long batchId)
    {
        for (SysWorkflowTask task : currentRoundAllTasks(instance))
        {
            if (userId != null && userId.equals(task.getAssigneeUserId())
                    && isActiveAssistFillTask(task) && isAnalysisAssistFillTask(task) && taskAnalysisBatchId(task) == batchId) return true;
        }
        return false;
    }

    /** 协填人已办后仍可在当前节点回改本人行，但撤回/取消/退回的协填任务不能再授权。 */
    private boolean hasActiveMeasureFillTask(SysWorkflowInstance instance, Long userId)
    {
        for (SysWorkflowTask task : currentRoundAllTasks(instance))
        {
            if (userId != null && userId.equals(task.getAssigneeUserId())
                    && isActiveAssistFillTask(task) && isMeasureAssistFillTask(task)) return true;
        }
        return false;
    }

    private boolean canAutosaveAnalysis(SfRcaReport report, Long userId)
    {
        return canSaveAnalysisFill(report, userId);
    }

    private boolean canSaveAnalysisFill(SfRcaReport report, Long userId)
    {
        if (report == null || userId == null
                || !Integer.valueOf(SfRcaStage.ANALYSIS.getCode()).equals(report.getStage())
                || report.getWorkflowInstanceId() == null) return false;
        JSONObject analysis = readForm(report.getFormJson()).getJSONObject(SECTION_ANALYSIS);
        if (!Boolean.TRUE.equals(analysis.getBoolean("analysisInvited"))
                || currentAnalysisParticipant(analysis, userId) == null) return false;
        return hasActiveAnalysisFillTask(requireWorkflowInstance(report), userId, activeAnalysisBatchId(analysis));
    }

    private boolean canAutosaveMeasureExecution(SfRcaReport report, Long userId)
    {
        return canSaveMeasureFill(report, userId);
    }

    private boolean canSaveMeasureFill(SfRcaReport report, Long userId)
    {
        if (report == null || userId == null
                || !Integer.valueOf(SfRcaStage.DUTY_MEASURE.getCode()).equals(report.getStage())
                || report.getWorkflowInstanceId() == null) return false;
        JSONObject combined = readForm(report.getFormJson()).getJSONObject("combined");
        if (!Boolean.TRUE.equals(combined.getBoolean("measureInvited"))
                || !hasOwnedRow(array(combined, "measures"), "executorUserId", userId)) return false;
        return hasActiveMeasureFillTask(requireWorkflowInstance(report), userId);
    }

    private void requireNoCurrentAnalysisCoordinatorOverlap(SysWorkflowInstance instance, List<Long> participantIds)
    {
        requireNoCurrentWorkflowHandlerOverlap(instance, participantIds,
                "原因分析人员不能同时作为组织原因分析节点的监造协调人，请调整人员后邀请");
    }

    private void requireNoCurrentMeasureCoordinatorOverlap(SysWorkflowInstance instance, List<Long> executorIds)
    {
        requireNoCurrentWorkflowHandlerOverlap(instance, executorIds,
                "措施协调人不能同时作为措施执行人，请重新选择执行人");
    }

    /**
     * RCA 协填名单不得包含当前节点真实办理人；优先读取冻结快照，防止旧协填 remark 污染办理人权限判断。
     */
    private void requireNoCurrentWorkflowHandlerOverlap(SysWorkflowInstance instance, List<Long> fillUserIds,
            String message)
    {
        Set<Long> fillUsers = new LinkedHashSet<>(fillUserIds == null ? List.of() : fillUserIds);
        if (fillUsers.isEmpty()) return;
        for (Long handlerId : currentNodeWorkflowHandlerIds(instance))
        {
            if (handlerId != null && fillUsers.contains(handlerId)) throw new ServiceException(message);
        }
    }

    private Set<Long> currentNodeWorkflowHandlerIds(SysWorkflowInstance instance)
    {
        LinkedHashSet<Long> handlers = new LinkedHashSet<>();
        JSONObject current = currentWorkflowNode(instance);
        JSONArray assignees = current == null ? null : current.getJSONArray("assignees");
        if (assignees != null) for (int i = 0; i < assignees.size(); i++)
        {
            Long userId = assignees.getJSONObject(i).getLong("userId");
            if (userId != null) handlers.add(userId);
        }
        if (!handlers.isEmpty()) return handlers;
        for (SysWorkflowTask task : currentRoundTasks(instance))
        {
            if (task != null && !isAnalysisAssistFillTask(task) && !isMeasureAssistFillTask(task)
                    && task.getAssigneeUserId() != null) handlers.add(task.getAssigneeUserId());
        }
        return handlers;
    }

    private JSONObject currentWorkflowNode(SysWorkflowInstance instance)
    {
        if (instance == null || instance.getCurrentNodeIndex() == null) return null;
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int index = instance.getCurrentNodeIndex();
        return index >= 0 && index < nodes.size() ? nodes.getJSONObject(index) : null;
    }

    private List<SysWorkflowTask> currentRoundTasks(SysWorkflowInstance instance)
    {
        List<SysWorkflowTask> result = new ArrayList<>();
        for (SysWorkflowTask task : safeTasks(workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId())))
            if (Integer.valueOf(RECORD_TYPE_TASK).equals(task.getRecordType())
                    && instance.getCurrentNodeRound().equals(task.getNodeRound())) result.add(task);
        return result;
    }

    private List<SysWorkflowTask> currentRoundAllTasks(SysWorkflowInstance instance)
    {
        List<SysWorkflowTask> result = new ArrayList<>();
        if (instance == null || instance.getInstanceId() == null || instance.getCurrentNodeRound() == null)
            return result;
        for (SysWorkflowTask task : safeTasks(workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId())))
            if (task != null && instance.getCurrentNodeRound().equals(task.getNodeRound())) result.add(task);
        return result;
    }

    private List<SysWorkflowTask> safeTasks(List<SysWorkflowTask> tasks) { return tasks == null ? List.of() : tasks; }

    private void copyMainFields(SfRcaReport target, SfRcaReport source)
    {
        target.setSourcePlanId(source.getSourcePlanId()); target.setProjectName(source.getProjectName());
        target.setJobNo(source.getJobNo()); target.setComponentName(source.getComponentName()); target.setProductType(source.getProductType());
        target.setIssueCategory(source.getIssueCategory()); target.setIssueLevel(source.getIssueLevel());
        target.setWorkContactId(source.getWorkContactId()); target.setWorkContactNo(source.getWorkContactNo()); target.setProblemDescription(source.getProblemDescription());
        target.setProcessDictId(source.getProcessDictId()); target.setProcessName(source.getProcessName());
        target.setWitnessPointDictId(source.getWitnessPointDictId()); target.setWitnessPointName(source.getWitnessPointName());
    }

    private SfRcaReport stampUpdate(SfRcaReport report, String operName) { report.setUpdateBy(operName); return report; }

    private SfRcaReport fromImportRow(SfRcaReportExportVo row)
    {
        SfRcaReport report = new SfRcaReport();
        report.setReportNo(trimToNull(row.getReportNo())); report.setProjectName(row.getProjectName());
        report.setJobNo(row.getJobNo()); report.setComponentName(row.getComponentName()); report.setProductType(row.getProductType());
        report.setIssueCategory(parseCategory(row.getIssueCategory())); report.setIssueLevel(parseLevel(row.getIssueLevel()));
        report.setCompileDate(row.getCompileDate());
        report.setProblemDescription(row.getProblemDescription()); return report;
    }

    /** 导入已完成全批预校验，写入时只建草稿且不读取/启动流程。 */
    private void insertImportedDraft(SfRcaReport report, String operName, String operatorDisplayName, Long userId)
    {
        report.setCompilerUserId(userId);
        report.setCompilerUserName(first(operatorDisplayName, operName));
        if (report.getCompileDate() == null) report.setCompileDate(new Date());
        if (StringUtils.isEmpty(report.getReportNo())) report.setReportNo(formCodeService.nextCode(FORM_KEY, operName));
        report.setStatus(SfRcaStatus.DRAFT.getCode());
        report.setStage(SfRcaStage.PROBLEM.getCode());
        report.setWorkflowInstanceId(null);
        report.setDelFlag("0");
        report.setCreateBy(operName);
        if (reportMapper.insertRcaReport(report) <= 0) throw new ServiceException("意见整改单草稿未成功写入");
    }

    private int parseCategory(String label) { for (SfRcaIssueCategory value : SfRcaIssueCategory.values()) if (value.getLabel().equals(trim(label))) return value.getCode(); throw new ServiceException("问题归类只能填写：质量、技术、管理、其他"); }
    private int parseLevel(String label) { for (SfRcaIssueLevel value : SfRcaIssueLevel.values()) if (value.getLabel().equals(trim(label))) return value.getCode(); throw new ServiceException("问题等级只能填写：一般、重要"); }
    private String enumLabel(Integer code, boolean category) { if (code == null) return ""; return category ? SfRcaIssueCategory.fromCode(code).getLabel() : SfRcaIssueLevel.fromCode(code).getLabel(); }

    private void normalizeQuery(SfRcaReport report)
    {
        if (report == null) return;
        if (report.getStatus() != null) SfRcaStatus.fromCode(report.getStatus());
        if (report.getStage() != null) SfRcaStage.fromCode(report.getStage());
        if (report.getIssueCategory() != null) SfRcaIssueCategory.fromCode(report.getIssueCategory());
        if (report.getIssueLevel() != null) SfRcaIssueLevel.fromCode(report.getIssueLevel());
        report.setReportNo(trimToNull(report.getReportNo())); report.setProjectName(trimToNull(report.getProjectName()));
        report.setEquipmentKeyword(trimToNull(report.getEquipmentKeyword())); report.setCompilerKeyword(trimToNull(report.getCompilerKeyword()));
        report.setFilter(trimToNull(report.getFilter())); report.getParams().put("filterStatusCodes", SfRcaStatus.matchingCodes(report.getFilter()));
    }

    private void ensureReportNoUnique(SfRcaReport report)
    {
        SfRcaReport existed = reportMapper.selectRcaReportByNo(report.getReportNo());
        if (existed != null && !existed.getReportId().equals(report.getReportId())) throw new ServiceException("意见整改单编号已存在");
    }

    private void requireDeletable(SfRcaReport report, List<Long> draftWorkflowInstanceIds)
    {
        if (Integer.valueOf(SfRcaStatus.DRAFT.getCode()).equals(report.getStatus()))
        {
            if (report.getWorkflowInstanceId() == null) return;
            SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(report.getWorkflowInstanceId());
            if (isRunningFirstNode(instance))
            {
                draftWorkflowInstanceIds.add(report.getWorkflowInstanceId());
                return;
            }
        }
        Integer instanceStatus = null;
        if (report.getWorkflowInstanceId() != null)
        {
            SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(report.getWorkflowInstanceId());
            instanceStatus = instance == null ? null : instance.getInstanceStatus();
        }
        if (isClosedReportDeletable(report.getStatus(), report.getWorkflowInstanceId(), instanceStatus)) return;
        throw new ServiceException("只能删除未发起草稿或已正常关闭的 意见整改单");
    }

    private void deleteDraftWorkflowInstances(List<Long> workflowInstanceIds)
    {
        if (!workflowInstanceIds.isEmpty())
            workflowInstanceService.deleteWorkflowInstanceByIds(workflowInstanceIds.toArray(Long[]::new));
    }

    private boolean isRunningFirstNode(SysWorkflowInstance instance)
    {
        return instance != null
                && Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus())
                && (instance.getCurrentNodeIndex() == null || instance.getCurrentNodeIndex() <= 0);
    }

    private Long[] requireReportIds(Long[] reportIds)
    {
        if (reportIds == null || reportIds.length == 0) throw new ServiceException("请选择要删除的 意见整改单");
        Set<Long> seen = new LinkedHashSet<>();
        for (Long reportId : reportIds) if (reportId != null) seen.add(reportId);
        if (seen.isEmpty()) throw new ServiceException("请选择要删除的 意见整改单");
        return seen.toArray(new Long[0]);
    }

    /** RCA 删除是主业务入口；关联知识库必须在同一事务内软删除，防止留下可见孤儿文档。 */
    private void softDeleteLinkedKnowledgeDocuments(Long[] reportIds, String operName, String operatorDisplayName, Long userId)
    {
        List<SfKnowledgeDocument> documents = knowledgeDocumentMapper.selectKnowledgeDocumentsByRcaReportIds(reportIds);
        if (documents == null || documents.isEmpty()) return;
        Set<Long> documentIds = new LinkedHashSet<>();
        for (SfKnowledgeDocument document : documents)
            if (document.getDocumentId() != null) documentIds.add(document.getDocumentId());
        if (documentIds.isEmpty()) return;
        String displayName = StringUtils.isEmpty(operatorDisplayName) ? operName : operatorDisplayName;
        knowledgeDocumentMapper.softDeleteKnowledgeDocuments(documentIds.toArray(new Long[0]),
                userId, displayName, operName, "意见整改单删除同步软删除");
    }

    private void requireCanOperate(SfRcaReport report, Long userId, String operation, boolean draftPermission)
    {
        if (isFinished(report)) throw new ServiceException("意见整改单 已结束，不能" + operation);
        if (report.getWorkflowInstanceId() == null)
        {
            // 直接调用流程动作时仍需透传缺失/停用配置的真实原因，不能降级成办理人权限错误。
            workflowInstanceService.ensureEnabledWorkflowSnapshot(FORM_KEY, null);
            if (!canStartWorkflow(userId, draftPermission)) throw new ServiceException("当前用户没有办理人权限，不能" + operation);
            return;
        }
        if (!workflowInstanceService.isCurrentAssignee(FORM_KEY, report.getWorkflowInstanceId(), userId))
            throw new ServiceException("当前用户没有办理人权限，不能" + operation);
    }

    private boolean canStartWorkflow(Long userId, boolean draftPermission)
    {
        if (userId == null) return false;
        try
        {
            return workflowInstanceService.hasFirstNodeAssignees(FORM_KEY)
                    ? workflowInstanceService.isFirstNodeAssignee(FORM_KEY, userId) : draftPermission;
        }
        catch (ServiceException ignored)
        {
            return false;
        }
    }

    private boolean isFinished(SfRcaReport report) { return report != null && (Integer.valueOf(SfRcaStatus.CLOSED.getCode()).equals(report.getStatus()) || Integer.valueOf(SfRcaStatus.TERMINATED.getCode()).equals(report.getStatus())); }
    private boolean isTerminalInstance(SysWorkflowInstance instance) { return instance != null && !Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()); }
    private boolean isMiddleNode(SysWorkflowInstance instance, JSONArray nodes) { int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex(); return index > 0 && index < nodes.size() - 1; }

    private void requireExpectedStage(SfRcaReport current, SfRcaReport incoming)
    {
        if (incoming != null && incoming.getStage() != null && !incoming.getStage().equals(current.getStage()))
            throw new ServiceException("当前任务已办理或节点已流转，请刷新后重试");
        validateSimplificationChange(current, incoming);
    }

    private void requireExpectedAnalysisAutosaveStage(SfRcaReport current, SfRcaAnalysisAutosaveRequest request)
    {
        if (request.getStage() != null && !request.getStage().equals(current.getStage()))
            throw new ServiceException("当前任务已办理或节点已流转，请刷新后重试");
        if (!Integer.valueOf(SfRcaStage.ANALYSIS.getCode()).equals(current.getStage()))
            throw new ServiceException("仅组织原因分析节点允许自动保存");
    }

    private void requireExpectedAnalysisFillStage(SfRcaReport current, SfRcaAnalysisFillSaveRequest request)
    {
        if (request.getStage() != null && !request.getStage().equals(current.getStage()))
            throw new ServiceException("当前任务已办理或节点已流转，请刷新后重试");
        if (!Integer.valueOf(SfRcaStage.ANALYSIS.getCode()).equals(current.getStage()))
            throw new ServiceException("仅组织原因分析节点允许协填保存");
    }

    private void requireExpectedMeasureExecutionAutosaveStage(SfRcaReport current,
            SfRcaMeasureExecutionAutosaveRequest request)
    {
        if (request.getStage() != null && !request.getStage().equals(current.getStage()))
            throw new ServiceException("当前任务已办理或节点已流转，请刷新后重试");
        if (!Integer.valueOf(SfRcaStage.DUTY_MEASURE.getCode()).equals(current.getStage()))
            throw new ServiceException("仅纠正措施节点允许自动保存");
    }

    private void requireExpectedMeasureFillStage(SfRcaReport current, SfRcaMeasureFillSaveRequest request)
    {
        if (request.getStage() != null && !request.getStage().equals(current.getStage()))
            throw new ServiceException("当前任务已办理或节点已流转，请刷新后重试");
        if (!Integer.valueOf(SfRcaStage.DUTY_MEASURE.getCode()).equals(current.getStage()))
            throw new ServiceException("仅纠正措施节点允许协填保存");
    }

    private SfRcaReport requireExisting(Long reportId)
    {
        if (reportId == null) throw new ServiceException("意见整改单ID不能为空");
        SfRcaReport report = reportMapper.selectRcaReportById(reportId);
        if (report == null) throw new ServiceException("意见整改单不存在");
        return report;
    }

    private SfRcaReport requireLockedExisting(Long reportId)
    {
        if (reportId == null) throw new ServiceException("意见整改单ID不能为空");
        SfRcaReport report = reportMapper.selectRcaReportByIdForUpdate(reportId);
        if (report == null) throw new ServiceException("意见整改单不存在");
        return report;
    }

    private SysWorkflowInstance requireWorkflowInstance(SfRcaReport report)
    {
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(requireInstanceId(report));
        if (instance == null) throw new ServiceException("流程实例不存在，请重新发起");
        return instance;
    }

    private Long requireInstanceId(SfRcaReport report) { if (report.getWorkflowInstanceId() == null) throw new ServiceException("流程实例不存在，请重新发起"); return report.getWorkflowInstanceId(); }

    /** 未启动草稿没有实例快照时，优先展示启用配置，缺失时降级到后端业务模板。 */
    private JSONArray readEnabledNodesOrTemplate()
    { try { return readNodes(workflowInstanceService.ensureEnabledWorkflowSnapshot(FORM_KEY, null).getConfigSnapshot()); } catch (ServiceException ignored) { return readBusinessTemplateNodes(); } }

    /** 返回配置页与业务页共用的 RCA 默认结构，不携带任何运行权限。 */
    private JSONArray readBusinessTemplateNodes()
    {
        SysWorkflowConfig draft = workflowConfigService.buildWorkflowConfigDraft(BusinessFormKey.RCA.legacyMenuId());
        if (draft == null) throw new ServiceException("意见整改单 业务表单模板不存在");
        return readNodes(draft.getConfigJson());
    }
    private JSONArray readNodes(String snapshot) { JSONObject config = JSON.parseObject(StringUtils.defaultIfEmpty(snapshot, "{}")); JSONArray nodes = config.getJSONArray("nodes"); return nodes == null ? new JSONArray() : nodes; }

    private JSONArray workflowNodes(JSONArray nodes)
    {
        JSONArray result = new JSONArray();
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject source = nodes.getJSONObject(i); JSONObject node = new JSONObject();
            node.put("nodeCode", source.getString("nodeCode")); node.put("name", source.getString("name")); node.put("type", source.get("type"));
            node.put("role", source.getString("role")); node.put("stage", workflowStageForNode(source)); node.put("sectionKeys", source.get("sectionKeys"));
            node.put("actions", source.get("actions")); node.put("allowReject", WorkflowNodeActions.canReject(nodes, i)); node.put("submitButtonText", source.get("submitButtonText"));
            node.put("signMode", source.get("signMode")); node.put("rollbackRule", source.get("rollbackRule")); result.add(node);
        }
        return result;
    }

    private int workflowStageForNode(JSONObject node)
    { SysWorkflowInstance probe = new SysWorkflowInstance(); probe.setCurrentNodeIndex(0); probe.setCurrentNodeCode(node.getString("nodeCode")); probe.setCurrentNodeName(node.getString("name")); JSONArray rows = new JSONArray(); rows.add(node); return stageForInstance(probe, rows); }

    private String submitButtonText(JSONArray nodes, int index)
    {
        if (index < 0 || index >= nodes.size()) return "提交";
        String configured = trim(nodes.getJSONObject(index).getString("submitButtonText"));
        if (!StringUtils.isEmpty(configured)) return configured;
        if (index + 1 >= nodes.size() || WorkflowNodeType.END == WorkflowNodeType.fromValue(nodes.getJSONObject(index + 1).get("type"))) return "提交";
        return "提交至" + nodes.getJSONObject(index + 1).getString("name");
    }

    private JSONObject workflowRound(SysWorkflowTask task) { JSONObject row = new JSONObject(); row.put("nodeRound", task.getNodeRound()); row.put("nodeIndex", task.getNodeIndex()); row.put("nodeCode", task.getNodeCode()); row.put("nodeName", task.getNodeName()); row.put("signMode", task.getSignMode()); row.put("tasks", new JSONArray()); return row; }
    private JSONObject workflowTask(SysWorkflowTask task, JSONArray analysisParticipants, JSONArray measureRows) { JSONObject row = new JSONObject(); row.put("taskId", task.getTaskId()); row.put("invitationBatchId", task.getRcaAnalysisBatchId()); row.put("recordType", task.getRecordType()); row.put("assigneeUserId", task.getAssigneeUserId()); row.put("assigneeUserName", task.getAssigneeUserName()); row.put("taskStatus", task.getTaskStatus()); row.put("actionCode", task.getActionCode()); row.put("opinion", task.getOpinion()); row.put("operateTime", task.getOperateTime()); row.put("remark", workflowTaskRemark(task, analysisParticipants, measureRows)); return row; }

    /** 当前轮协填摘要只展示仍保留在 RCA 表格里的人员，删除出表格的历史任务不再代表当前协填范围。 */
    private boolean shouldShowCurrentRcaAssistTask(SysWorkflowTask task, JSONArray analysisParticipants,
            JSONArray measureRows)
    {
        if (isAnalysisAssistFillTask(task))
        {
            return analysisTaskParticipant(analysisParticipants, task) != null;
        }
        if (isMeasureAssistFillTask(task))
        {
            return measureExecutor(measureRows, task.getAssigneeUserId()) != null;
        }
        return true;
    }

    /** RCA 历史弹窗需要业务角色文案；保留任务表原始 remark，避免影响通用流程的追加办理人判重和权限逻辑。 */
    private String workflowTaskRemark(SysWorkflowTask task, JSONArray analysisParticipants, JSONArray measureRows)
    {
        if (isAnalysisWorkflowTask(task))
        {
            JSONObject participant = analysisTaskParticipant(analysisParticipants, task);
            if (participant == null) return REMARK_NODE_ASSIGNEE;
            return REMARK_ANALYST;
        }
        if (isDutyMeasureWorkflowTask(task))
        {
            if (isMeasureAssistFillTask(task) && measureExecutor(measureRows, task.getAssigneeUserId()) != null)
                return REMARK_MEASURE_EXECUTOR;
            if (StringUtils.isEmpty(trim(task.getRemark())) || isAddedExecutorTask(task)) return REMARK_NODE_ASSIGNEE;
        }
        return task.getRemark();
    }

    private boolean isAnalysisWorkflowTask(SysWorkflowTask task)
    {
        return task != null && (NODE_ANALYSIS.equals(task.getNodeCode()) || NODE_ANALYSIS_NAME.equals(task.getNodeName()));
    }

    private boolean isDutyMeasureWorkflowTask(SysWorkflowTask task)
    {
        return task != null && (NODE_DUTY_MEASURE.equals(task.getNodeCode()) || NODE_DUTY_MEASURE_NAME.equals(task.getNodeName()) || SfRcaStage.DUTY_MEASURE.getLabel().equals(task.getNodeName()));
    }

    private JSONArray activeAnalysisRows(JSONObject analysis)
    {
        JSONObject batch = RcaAnalysisBatches.active(analysis);
        return batch == null ? new JSONArray() : RcaAnalysisBatches.rows(analysis, RcaAnalysisBatches.id(batch));
    }

    private JSONObject currentAnalysisParticipant(JSONObject analysis, Long userId)
    {
        return analysisParticipant(activeAnalysisRows(analysis), userId);
    }

    private JSONObject analysisTaskParticipant(JSONArray rows, SysWorkflowTask task)
    {
        for (Object value : rows)
        {
            JSONObject row = (JSONObject) value;
            if (java.util.Objects.equals(row.getLong("analystUserId"), task.getAssigneeUserId())
                    && RcaAnalysisBatches.rowBatch(row) == taskAnalysisBatchId(task)) return row;
        }
        return null;
    }

    private long taskAnalysisBatchId(SysWorkflowTask task)
    {
        return task.getRcaAnalysisBatchId() == null ? 0L : task.getRcaAnalysisBatchId();
    }

    private void requireAnalysisBatch(JSONObject analysis, Long expected)
    {
        JSONObject batch = RcaAnalysisBatches.active(analysis);
        if (batch == null || (expected == null ? RcaAnalysisBatches.id(batch) != 0L
                : expected.longValue() != RcaAnalysisBatches.id(batch))) throw expiredInvitation();
    }

    private long activeAnalysisBatchId(JSONObject analysis)
    {
        JSONObject batch = RcaAnalysisBatches.active(analysis);
        return batch == null ? -1L : RcaAnalysisBatches.id(batch);
    }

    /** 代填保存也办结对应本人任务；其他批次和真实办理人不在更新范围内。 */
    private void syncAnalysisBatch(SfRcaReport report, String operName)
    {
        JSONObject analysis = readForm(report.getFormJson()).getJSONObject(SECTION_ANALYSIS);
        JSONObject batch = RcaAnalysisBatches.active(analysis);
        if (batch == null) return;
        SysWorkflowInstance instance = requireWorkflowInstance(report);
        List<SysWorkflowTask> tasks = currentRoundAllTasks(instance);
        List<Long> filled = new ArrayList<>();
        for (Object value : activeAnalysisRows(analysis))
        {
            JSONObject row = (JSONObject) value;
            if (isAnalysisAssistFillComplete(row) && tasks.stream().anyMatch(task -> isPending(task)
                    && isAnalysisAssistFillTask(task) && taskAnalysisBatchId(task) == RcaAnalysisBatches.id(batch)
                    && java.util.Objects.equals(task.getAssigneeUserId(), row.getLong("analystUserId"))))
                filled.add(row.getLong("analystUserId"));
        }
        if (!filled.isEmpty())
        {
            workflowInstanceService.updateRcaAnalysisBatchTasks(instance.getInstanceId(), instance.getCurrentNodeIndex(),
                    RcaAnalysisBatches.id(batch), filled, false, operName);
            for (Long userId : filled) notifyAnalysisFillCompleted(report, instance, userId, operName);
        }
        projectAnalysisCompletion(report);
    }

    /** 完成态来自该批任务事实和回复；GET 只投影，写操作在原事务中持久化。 */
    private void projectAnalysisCompletion(SfRcaReport report)
    {
        JSONObject form = readForm(report.getFormJson());
        JSONObject analysis = form.getJSONObject(SECTION_ANALYSIS);
        JSONObject batch = RcaAnalysisBatches.active(analysis);
        if (batch == null || report.getWorkflowInstanceId() == null) return;
        JSONArray rows = activeAnalysisRows(analysis);
        if (rows.isEmpty()) return;
        List<SysWorkflowTask> history = workflowInstanceService.selectWorkflowTaskHistory(report.getWorkflowInstanceId());
        if (history == null) return;
        // 兼容从后续节点退回的旧单：批次 0 可能存在多次流程办理，只认最近一次分析任务。
        int round = history.stream().filter(task -> isAnalysisAssistFillTask(task)
                && taskAnalysisBatchId(task) == RcaAnalysisBatches.id(batch))
                .mapToInt(task -> task.getNodeRound() == null ? -1 : task.getNodeRound()).max().orElse(-1);
        List<SysWorkflowTask> tasks = history.stream()
                .filter(task -> task.getNodeRound() != null && task.getNodeRound() == round).toList();
        Date completedAt = null;
        for (Object value : rows)
        {
            JSONObject row = (JSONObject) value;
            if (!isAnalysisAssistFillComplete(row)) return;
            SysWorkflowTask done = tasks.stream().filter(task -> isAnalysisAssistFillTask(task)
                    && taskAnalysisBatchId(task) == RcaAnalysisBatches.id(batch)
                    && java.util.Objects.equals(task.getAssigneeUserId(), row.getLong("analystUserId"))
                    && Integer.valueOf(WorkflowTaskStatus.DONE.getCode()).equals(task.getTaskStatus())).findFirst().orElse(null);
            if (done == null) return;
            if (done.getOperateTime() != null && (completedAt == null || done.getOperateTime().after(completedAt)))
                completedAt = done.getOperateTime();
        }
        batch.put("status", 2);
        batch.put("completedTime", completedAt);
        analysis.put("analysisInvited", false);
        report.setFormJson(form.toJSONString());
    }

    private JSONObject analysisParticipant(JSONArray rows, Long userId)
    {
        if (rows == null || userId == null) return null;
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            if (userId.equals(row.getLong("analystUserId"))) return row;
        }
        return null;
    }

    private JSONObject measureExecutor(JSONArray rows, Long userId)
    {
        if (rows == null || userId == null) return null;
        for (int i = 0; i < rows.size(); i++)
        {
            JSONObject row = rows.getJSONObject(i);
            if (userId.equals(row.getLong("executorUserId"))) return row;
        }
        return null;
    }

    private JSONArray yesNoOptions() { JSONArray rows = new JSONArray(); rows.add(new JSONObject().fluentPut("label", "否").fluentPut("value", 0).fluentPut("default", true).fluentPut("order", 0)); rows.add(new JSONObject().fluentPut("label", "是").fluentPut("value", 1).fluentPut("default", false).fluentPut("order", 1)); return rows; }
    private String firstSheetName(byte[] workbookBytes) throws Exception { try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(workbookBytes))) { return workbook.getNumberOfSheets() == 0 ? "Sheet1" : workbook.getSheetAt(0).getSheetName(); } }
    private JSONObject importFailureResult(String fileName, int total, JSONArray errors, String errorFileName, String remark) { JSONObject result = new JSONObject(); result.put("fileName", fileName); result.put("total", total); result.put("success", 0); result.put("failedCount", total); result.put("skipped", 0); result.put("failed", true); result.put("errors", errors); result.put("errorCount", errors.size()); result.put("errorRowCount", errors.size()); result.put("errorFileName", errorFileName); result.put("remark", remark); result.put("draftOnly", true); return result; }
    private int optionPageSize(int pageSize) { return Math.min(Math.max(pageSize, 1), 100); }
    private long optionOffset(int pageNum, int pageSize) { return (long) Math.max(pageNum - 1, 0) * optionPageSize(pageSize); }
    private List<SfRcaSourcePlanOptionVo> withOptionMeta(List<SfRcaSourcePlanOptionVo> rows) { if (rows == null) return List.of(); for (SfRcaSourcePlanOptionVo row : rows) row.setMeta(new JSONObject().fluentPut("projectName", row.getProjectName()).fluentPut("jobNo", row.getJobNo()).fluentPut("workContactNo", row.getWorkContactNo())); return rows; }
    private JSONArray array(JSONObject object, String key) { if (object == null) return new JSONArray(); JSONArray rows = object.getJSONArray(key); if (rows == null) { rows = new JSONArray(); object.put(key, rows); } return rows; }
    private int requiredInt(JSONObject row, String key, String message) { Integer value = row.getInteger(key); if (value == null) throw new ServiceException(message); return value; }
    private void enrichListProjection(SfRcaReport report)
    {
        enrichProgress(report);
        if (isFinished(report)) clearActiveWorkflowProjection(report);
    }
    private void clearActiveWorkflowProjection(SfRcaReport report)
    {
        report.setCurrentNodeCode(null);
        report.setCurrentNodeName(null);
        report.setCurrentNodeType(null);
        report.setCurrentAssigneeIds(null);
        report.setCurrentAssigneeName(null);
        report.setCanOperate(false);
        report.setCanTerminate(false);
        report.setCanReject(false);
        report.setCanWithdraw(false);
        report.setCanInviteAnalysis(false);
        report.setCanInviteExecutors(false);
        report.setCanInviteMeasures(false);
        report.setCanWithdrawAnalysisInvitation(false);
        report.setCanWithdrawMeasureInvitation(false);
        report.setSubmitButtonText(null);
    }
    private void enrichProgress(SfRcaReport report) { int stage = report.getStage() == null ? 0 : report.getStage(); report.setProgress(SfRcaStage.fromCode(stage).getProgress()); }
    private void requireText(String value, String message) { if (StringUtils.isEmpty(trim(value))) throw new ServiceException(message); }
    private void requireTextareaLength(String value, String fieldName) { if (value != null && value.length() > TEXTAREA_MAX_LENGTH) throw new ServiceException(fieldName + "长度不能超过500个字符"); }
    private void checkBody(SfRcaReport report) { if (report == null) throw new ServiceException("请求参数不能为空"); }
    private String first(String... values) { if (values != null) for (String value : values) if (!StringUtils.isEmpty(trim(value))) return trim(value); return null; }
    private String trimToNull(String value) { String result = trim(value); return StringUtils.isEmpty(result) ? null : result; }
    private String trim(String value) { return value == null ? null : value.trim(); }
}
