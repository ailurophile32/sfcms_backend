package com.liangyu.system.service.impl;

import com.liangyu.system.utils.WorkflowNodeActions;
import com.liangyu.system.utils.SfStatisticsPeriod;

import com.liangyu.system.mapper.SysUserMapper;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import jakarta.servlet.http.HttpServletResponse;
import javax.xml.parsers.SAXParserFactory;
import org.apache.commons.lang3.StringUtils;
import org.apache.poi.hssf.eventusermodel.HSSFEventFactory;
import org.apache.poi.hssf.eventusermodel.HSSFListener;
import org.apache.poi.hssf.eventusermodel.HSSFRequest;
import org.apache.poi.hssf.record.BoundSheetRecord;
import org.apache.poi.hssf.record.CellValueRecordInterface;
import org.apache.poi.hssf.record.MulBlankRecord;
import org.apache.poi.hssf.record.MulRKRecord;
import org.apache.poi.hssf.record.RowRecord;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.exception.UtilException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.file.FileUtils;
import com.liangyu.common.utils.file.FileUploadUtils;
import com.liangyu.common.utils.file.MimeTypeUtils;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorMark;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ImportSummary;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.system.domain.DeptPostUserCandidate;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfWorkContactAttachmentReceipt;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.vo.WorkContactDeptHeadPreview.UserSummary;
import com.liangyu.system.utils.WorkflowHistoryRoundSupport;
import com.liangyu.system.utils.WorkflowBusinessFormAudit;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.dto.SfWorkContactProcessRequest;
import com.liangyu.system.domain.dto.SfWorkContactTerminateRequest;
import com.liangyu.system.domain.vo.SfStatisticsCategoryCount;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.SfWorkContactCurrentViewExportRequest;
import com.liangyu.system.domain.vo.SfWorkContactExportVo;
import com.liangyu.system.domain.vo.SfWorkContactImportVo;
import com.liangyu.system.domain.vo.WorkContactDeptHeadPreview;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.WorkflowOperatorStrategy;
import com.liangyu.system.enums.SfWorkContactWorkflowStatus;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.WorkflowNodeType;
import com.liangyu.system.enums.WorkflowSignMode;
import com.liangyu.system.enums.WorkflowTaskRecordType;
import com.liangyu.system.enums.WorkflowTaskStatus;
import com.liangyu.system.mapper.SfDqtUploadRecordMapper;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfWorkContactMapper;
import com.liangyu.system.mapper.SfWorkContactAttachmentReceiptMapper;
import com.liangyu.system.mapper.SysDeptMapper;
import com.liangyu.system.mapper.SysWorkflowPostMapper;
import com.liangyu.system.mapper.SysWorkflowTaskMapper;
import com.liangyu.system.service.ISfWorkContactService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.utils.OptionSearchUtils;

/**
 * 工作联系单草稿服务实现。
 *
 * 功能职责：保存或原子导入厂内联系单草稿、发起通用流程，并校验项目、涉及事业部和附件元数据。
 * 输入：信息录入节点字段、Excel 文件和当前登录用户名。
 * 输出：草稿列表、详情、项目候选、保存结果或导入反馈。
 * 约束：流程启动与节点办理严格使用通用流程实例快照，不维护独立业务状态。
 */
@Service
public class SfWorkContactServiceImpl implements ISfWorkContactService
{
    @org.springframework.beans.factory.annotation.Autowired
    private com.liangyu.system.service.impl.SfImportTemplateService importTemplateService;

    /** 导入模板版本，模板表头或结构变化时提升，文件名随之变为 {业务名}导入模板_v{版本}.xlsx。 */
    private static final int IMPORT_TEMPLATE_VERSION = 2;

    /** 项目经理协调节点在工作联系单快照中的序号，办理人遵循通用流程配置。 */
    private static final int PM_NODE_INDEX = 1;

    private static final int FACTORY_SCOPE = 1;
    private static final int SUPPLIER_SCOPE = 0;

    /** 第1节点发起或重提成功后写入 sys_workflow_task 的事业部负责人只读通知动作编码。 */
    static final String DEPT_HEAD_NOTICE_ACTION_CODE = "deptHeadNotice";

    private static final String MINISTER_POST_KEYWORD = "部长";

    private static final int WORKFLOW_TASK_REMARK_MAX_LENGTH = 500;

    private static final String IMPORT_SHEET_NAME = "工作联系单草稿";

    private static final int MAX_RESPONSE_ERRORS = 100;

    private static final int MAX_IMPORT_ROWS = 5000;

    private static final int MAX_IMPORT_COLUMNS = 10;

    private static final int MAX_IMPORT_CELLS = 50100;

    private static final int MAX_HEADER_SCAN_ROWS = 10;

    /*
     * 标准 5000 行、7 列模板的 XLSX 通常只有几十个 ZIP 条目且解压体积远低于以下阈值；
     * 这里保留共享字符串、样式、错误说明 Sheet 的合理余量，同时在 POI 打开前阻断压缩炸弹。
     */
    private static final int MAX_XLSX_ENTRIES = 512;

    private static final long MAX_XLSX_ENTRY_BYTES = 32L * 1024 * 1024;

    private static final long MAX_XLSX_TOTAL_BYTES = 96L * 1024 * 1024;

    private static final int MAX_WORKBOOK_BUSINESS_SHEETS = 30;

    private static final int MAX_WORKBOOK_SHEETS = 33;

    private static final int MAX_WORKBOOK_ROWS_PER_SHEET = 10000;

    private static final int MAX_WORKBOOK_COLUMNS_PER_SHEET = 256;

    private static final int MAX_WORKBOOK_PHYSICAL_CELLS = 100000;

    private static final int MAX_ERROR_VALUE_PREVIEW_LENGTH = 500;

    private static final int MAX_ERROR_MESSAGE_PREVIEW_LENGTH = 2000;

    private static final String PREVIEW_TRUNCATED_SUFFIX = "…（已截断）";

    private static final List<String> IMPORT_HEADER_NAMES = List.of(
        "联系单范围", "项目工号", "项目名称", "问题分类",
        "主题", "涉及事业部", "监造意见");

    private static final Map<String, String> IMPORT_HEADERS = Map.of(
        "联系单范围", "contactScope",
        "项目工号", "jobNo",
        "项目名称", "projectName",
        "问题分类", "problemCategory",
        "主题", "subject",
        "涉及事业部", "involvedDepartments",
        "监造意见", "supervisionOpinion");

    private static final Map<String, Integer> PROBLEM_CATEGORIES = Map.of(
        "质量", 0, "技术", 1, "管理", 2, "其他", 3);

    @Autowired
    private CurrentViewExportColumnTitleResolver currentViewExportColumnTitleResolver;

    @Autowired
    private SysUserMapper auditUserMapper;

    @Autowired
    private SfWorkContactMapper workContactMapper;

    @Autowired
    private SfInternalWitnessPlanMapper internalWitnessPlanMapper;

    @Autowired
    private SfWorkContactAttachmentReceiptMapper attachmentReceiptMapper;

    @Autowired
    private SysDeptMapper deptMapper;

    @Autowired
    private SfWorkContactDraftWriter draftWriter;

    @Autowired
    private SfDqtUploadRecordMapper dqtUploadRecordMapper;

    @Autowired
    private ISysWorkflowInstanceService workflowInstanceService;

    @Autowired(required = false)
    private SysWorkflowPostMapper workflowPostMapper;

    @Autowired(required = false)
    private SysWorkflowTaskMapper workflowTaskMapper;

    /**
     * 组装信息录入页元数据。
     * 输入：无。
     * 输出：问题分类、启用部门候选及当前用户的发起权限。
     * 约束：候选部门来自组织架构且仅保留启用项；
     *       initialCanStart 由后端权威计算：首节点未配置办理人时仅要求已登录，
     *       首节点已配置办理人时严格匹配 isFirstNodeAssignee；
     *       SecurityContext 不可用时（如单元测试场景）退化为 false。
     */
    @Override
    public Map<String, Object> selectWorkContactMeta()
    {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("contactScopeOptions", List.of(option("厂内", FACTORY_SCOPE), option("供方", SUPPLIER_SCOPE)));
        meta.put("problemCategoryOptions", List.of(
                option("质量", 0), option("技术", 1), option("管理", 2), option("其他", 3)));
        meta.put("departmentOptions", selectActiveDepartmentOptions());
        String workflowSnapshot = enabledWorkflowSnapshotOrEmpty();
        meta.put("workflowNodes", workflowNodes(workflowSnapshot));
        boolean hasAssignees = firstNodeHasAssignees(workflowSnapshot);
        meta.put("firstNodeHasAssignees", hasAssignees);
        meta.put("initialCanStart", resolveInitialCanStart(hasAssignees));
        return meta;
    }

    /**
     * 优先回显有效的事业部记忆，未配置或全部失效时按启用部长岗位取候选。
     */
    @Override
    public WorkContactDeptHeadPreview previewDeptHeadNotification(Long deptId)
    {
        WorkContactDeptHeadPreview preview = new WorkContactDeptHeadPreview();
        preview.setDeptId(deptId);
        if (deptId == null || deptId <= 0 || deptMapper == null)
        {
            return preview;
        }
        SysDept dept = deptMapper.selectDeptById(deptId);
        if (dept == null || !"0".equals(dept.getStatus())
                || (dept.getDelFlag() != null && !"0".equals(dept.getDelFlag())))
        {
            return preview;
        }
        preview.setDeptName(dept.getDeptName());
        String memory = workContactMapper == null ? null : workContactMapper.selectDeptHeadMemory(deptId);
        if (memory != null)
        {
            List<UserSummary> users = currentHeads(snapshotIds(memory));
            if (!users.isEmpty())
            {
                preview.setSource("memory");
                preview.setActiveUsers(users.stream().filter(SfWorkContactServiceImpl::isActiveHead).toList());
                preview.setInactiveUsers(users.stream().filter(user -> !isActiveHead(user)).toList());
                return preview;
            }
        }
        if (workflowPostMapper == null)
        {
            return preview;
        }
        List<DeptPostUserCandidate> candidates = workflowPostMapper.selectDeptPostUserCandidates(
                deptId, MINISTER_POST_KEYWORD);
        if (candidates == null || candidates.isEmpty())
        {
            return preview;
        }
        Map<Long, WorkContactDeptHeadPreview.UserSummary> activeUsers = new LinkedHashMap<>();
        Map<Long, WorkContactDeptHeadPreview.UserSummary> inactiveUsers = new LinkedHashMap<>();
        for (DeptPostUserCandidate candidate : candidates)
        {
            if (candidate == null || candidate.getUserId() == null)
            {
                continue;
            }
            WorkContactDeptHeadPreview.UserSummary summary = new WorkContactDeptHeadPreview.UserSummary(
                    candidate.getUserId(),
                    StringUtils.trimToEmpty(candidate.getUserName()),
                    StringUtils.defaultIfBlank(StringUtils.trimToNull(candidate.getNickName()),
                            StringUtils.trimToEmpty(candidate.getUserName())), candidate.getActiveFlag());
            if ("Y".equalsIgnoreCase(StringUtils.trimToEmpty(candidate.getActiveFlag())))
            {
                activeUsers.putIfAbsent(candidate.getUserId(), summary);
            }
            else
            {
                inactiveUsers.putIfAbsent(candidate.getUserId(), summary);
            }
        }
        // 同一用户若意外出现在多个启用岗位，以已激活口径为准避免重复提示。
        activeUsers.keySet().forEach(inactiveUsers::remove);
        preview.setActiveUsers(new ArrayList<>(activeUsers.values()));
        preview.setInactiveUsers(new ArrayList<>(inactiveUsers.values()));
        return preview;
    }

    private static boolean isActiveHead(UserSummary user)
    {
        return user != null && "Y".equalsIgnoreCase(StringUtils.trimToEmpty(user.getActiveFlag()));
    }

    private String headSnapshot(List<UserSummary> users)
    {
        List<UserSummary> snapshot = users.stream()
                .map(user -> new UserSummary(user.getUserId(), user.getUserName(), user.getNickName()))
                .toList();
        return JSON.toJSONString(snapshot);
    }

    private List<UserSummary> parseHeadSnapshots(String json)
    {
        if (StringUtils.isBlank(json))
        {
            return List.of();
        }
        try
        {
            List<UserSummary> parsed = JSON.parseArray(json, UserSummary.class);
            if (parsed == null || parsed.isEmpty())
            {
                return List.of();
            }
            return parsed.stream().filter(user -> user != null && user.getUserId() != null).toList();
        }
        catch (Exception ignored)
        {
            return List.of();
        }
    }

    private List<Long> snapshotIds(String json)
    {
        return parseHeadSnapshots(json).stream().map(UserSummary::getUserId).distinct().toList();
    }

    private List<UserSummary> currentHeads(List<Long> ids)
    {
        if (ids == null || ids.isEmpty() || workContactMapper == null) return List.of();
        List<Long> cleanIds = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (cleanIds.isEmpty()) return List.of();
        List<UserSummary> eligible = workContactMapper.selectEligibleDeptHeads(cleanIds);
        if (eligible == null || eligible.isEmpty()) return List.of();
        Map<Long, UserSummary> users = new HashMap<>();
        eligible.forEach(user -> {
            if (user != null && user.getUserId() != null)
            {
                users.put(user.getUserId(), user);
            }
        });
        return cleanIds.stream().map(users::get).filter(Objects::nonNull).toList();
    }

    private void saveSelectedHeads(SfWorkContact contact, String previous, String operator, Long userId)
    {
        List<Long> submitted = contact.getInvolvedDeptHeadIds();
        contact.setInvolvedDeptHeadJson(previous);
        if (submitted == null) return;
        List<Long> ids = submitted.stream().filter(Objects::nonNull).distinct().toList();
        // 原样保存旧单时保留姓名快照，避免人员停用后阻断其它字段的编辑。
        if (previous != null && ids.equals(snapshotIds(previous)) && !contact.isDeptHeadsManuallyChanged()) return;
        List<UserSummary> users = currentHeads(ids);
        if (users.size() != ids.size())
        {
            throw new ServiceException("涉及事业部负责人包含无效或已停用的内部人员，请重新选择");
        }
        if (!ids.isEmpty() && (contact.getInvolvedDeptIds() == null || contact.getInvolvedDeptIds().isEmpty()))
        {
            throw new ServiceException("请先选择涉及事业部");
        }
        String json = headSnapshot(users);
        contact.setInvolvedDeptHeadJson(json);
        if (!ids.isEmpty() && contact.isDeptHeadsManuallyChanged() && contact.getInvolvedDeptIds().size() == 1)
        {
            workContactMapper.rememberDeptHeads(contact.getInvolvedDeptIds().get(0), json, operator, userId);
        }
    }

    /**
     * 判断当前登录用户是否满足"可发起工作联系单流程"的前置条件。
     * 输入：首节点是否配置了办理人。
     * 输出：true 表示可发起，false 表示不满足条件或 SecurityContext 不可用。
     * 约束：首节点未配置办理人时只要登录即可；已配置时严格匹配 isFirstNodeAssignee。
     */
    private boolean resolveInitialCanStart(boolean hasAssignees)
    {
        Long currentUserId;
        try
        {
            currentUserId = SecurityUtils.getUserId();
        }
        catch (Exception ignored)
        {
            // SecurityContext 不可用时（如单元测试）降级为不可发起。
            return false;
        }
        if (currentUserId == null)
        {
            return false;
        }
        if (!hasAssignees)
        {
            return true;
        }
        try
        {
            return workflowInstanceService.isFirstNodeAssignee(
                    BusinessFormKey.WORK_CONTACT.code(), currentUserId);
        }
        catch (Exception ignored)
        {
            return false;
        }
    }

    /**
     * 查询草稿列表并补充推导字段。
     * 输入：普通搜索条件和当前用户名。
     * 输出：未删除草稿列表。
     * 约束：不从表中读取独立流程状态。
     */
    @Override
    public List<SfWorkContact> selectWorkContactList(SfWorkContact contact, String currentUsername, Long currentUserId)
    {
        contact.setCurrentUsername(currentUsername);
        contact.setCurrentUserId(currentUserId);
        contact.setCurrentUserAdmin(SecurityUtils.isAdmin(currentUserId));
        fillWorkflowQueryParams(contact);
        applyCurrentViewOrder(contact, contact.getOrderByColumn(), contact.getIsAsc());
        List<SfWorkContact> rows = workContactMapper.selectWorkContactList(contact);
        rows.forEach(this::fillListDisplay);
        workflowInstanceService.fillWorkflowListPermissions(BusinessFormKey.WORK_CONTACT.code(), rows, currentUserId,
                SfWorkContact::getWorkflowInstanceId,
                row -> row.getInstanceStatus() != null
                        && !Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(row.getInstanceStatus()),
                SfWorkContact::setCanOperate);
        return rows;
    }

    /**
     * 统计看板按统计年份（上年12月26日至本年12月25日）汇总可见且已发起的联系单。
     * 约束：可见性参数与台账列表同源设置，统计数字不得多于用户在台账能看到的记录。
     */
    @Override
    public List<SfStatisticsCategoryCount> selectSubmitCounts(int year, String currentUsername, Long currentUserId)
    {
        SfWorkContact query = new SfWorkContact();
        query.setCurrentUsername(currentUsername);
        query.setCurrentUserId(currentUserId);
        query.setCurrentUserAdmin(SecurityUtils.isAdmin(currentUserId));
        query.getParams().put("visibleWorkflowRecordTypes", WorkflowTaskRecordType.visibleRecordTypes());
        query.setBeginSubmitDate(java.sql.Date.valueOf(SfStatisticsPeriod.yearBegin(year)));
        query.setEndSubmitDate(java.sql.Date.valueOf(SfStatisticsPeriod.end(year, 12)));
        fillSubmitRangeParams(query);
        return workContactMapper.selectWorkContactSubmitCounts(query);
    }

    /** 月报快照以管理员可见口径计数，保证同一月份由不同编制人刷新得到相同数字。 */
    @Override
    public List<SfStatisticsCategoryCount> selectReportSubmitCounts(int year)
    {
        SfWorkContact query = new SfWorkContact();
        query.setCurrentUserAdmin(true);
        query.getParams().put("visibleWorkflowRecordTypes", WorkflowTaskRecordType.visibleRecordTypes());
        query.setBeginSubmitDate(java.sql.Date.valueOf(SfStatisticsPeriod.yearBegin(year)));
        query.setEndSubmitDate(java.sql.Date.valueOf(SfStatisticsPeriod.end(year, 12)));
        fillSubmitRangeParams(query);
        return workContactMapper.selectWorkContactSubmitCounts(query);
    }

    private void fillWorkflowQueryParams(SfWorkContact contact)
    {
        Map<String, Object> params = contact.getParams();
        params.put("workflowRunningStatus", WorkflowInstanceStatus.RUNNING.getCode());
        params.put("workflowCompletedStatus", WorkflowInstanceStatus.COMPLETED.getCode());
        params.put("workflowTerminatedStatus", WorkflowInstanceStatus.TERMINATED.getCode());
        params.put("workflowCancelledStatus", WorkflowInstanceStatus.CANCELLED.getCode());
        params.put("workflowPendingTaskStatus", WorkflowTaskStatus.PENDING.getCode());
        params.put("workflowTaskRecordType", WorkflowTaskRecordType.TASK.getCode());
        params.put("visibleWorkflowRecordTypes", WorkflowTaskRecordType.visibleRecordTypes());
        params.put("workflowDraftLabel", SfWorkContactWorkflowStatus.DRAFT.getLabel());
        params.put("workflowProcessingLabel", SfWorkContactWorkflowStatus.PROCESSING.getLabel());
        params.put("workflowClosedLabel", SfWorkContactWorkflowStatus.CLOSED.getLabel());
        params.put("workflowTerminatedLabel", SfWorkContactWorkflowStatus.TERMINATED.getLabel());
        List<SfWorkContactWorkflowStatus> filterStatuses =
                SfWorkContactWorkflowStatus.matchingStatuses(contact.getFilter());
        params.put("filterWorkflowDraft", filterStatuses.contains(SfWorkContactWorkflowStatus.DRAFT));
        params.put("filterWorkflowProcessing", filterStatuses.contains(SfWorkContactWorkflowStatus.PROCESSING));
        params.put("filterWorkflowClosed", filterStatuses.contains(SfWorkContactWorkflowStatus.CLOSED));
        params.put("filterWorkflowTerminated", filterStatuses.contains(SfWorkContactWorkflowStatus.TERMINATED));
        String workflowStatus = StringUtils.trimToEmpty(contact.getWorkflowStatus());
        params.put("workflowStatusDraft", SfWorkContactWorkflowStatus.DRAFT.getLabel().equals(workflowStatus));
        params.put("workflowStatusProcessing", SfWorkContactWorkflowStatus.PROCESSING.getLabel().equals(workflowStatus));
        params.put("workflowStatusClosed", SfWorkContactWorkflowStatus.CLOSED.getLabel().equals(workflowStatus));
        params.put("workflowStatusTerminated", SfWorkContactWorkflowStatus.TERMINATED.getLabel().equals(workflowStatus));
        fillSubmitRangeParams(contact);
    }

    /** 发起日期止为“含当天”，SQL 用次日零点做开区间，避免依赖数据库日期函数且不漏当天下午的记录。 */
    private static void fillSubmitRangeParams(SfWorkContact contact)
    {
        if (contact.getEndSubmitDate() != null)
        {
            contact.getParams().put("submitEndExclusive", new java.sql.Date(contact.getEndSubmitDate().getTime())
                    .toLocalDate().plusDays(1));
        }
    }

    /**
     * 导出当前查询条件命中的工作联系单台账。
     * 输入：列表筛选条件和当前用户。
     * 输出：仅包含归档展示字段的 Excel 行。
     * 约束：复用列表查询和流程状态推导，不新增业务状态字段。
     */
    @Override
    public List<SfWorkContactExportVo> selectWorkContactExportList(SfWorkContact contact,
            String currentUsername, Long currentUserId)
    {
        return selectWorkContactList(contact, currentUsername, currentUserId).stream()
                .map(this::toExportRow).toList();
    }

    /**
     * 按工作联系单当前可见列导出全部匹配或所选记录。
     *
     * @param response HTTP响应
     * @param request 当前视图、范围、筛选和排序参数
     * @param currentUsername 当前登录用户名
     * @param currentUserId 当前登录用户ID
     */
    @Override
    public void exportCurrentView(HttpServletResponse response, SfWorkContactCurrentViewExportRequest request,
            String currentUsername, Long currentUserId)
    {
        validateCurrentViewRequest(request);
        List<CurrentViewExcelExporter.Column<SfWorkContact>> columns = resolveCurrentViewColumns(
            request.getView().getColumns(), currentViewRegistry());
        columns = currentViewExportColumnTitleResolver.resolve(
            request.getView().getTableName(), columns);
        List<SfWorkContact> rows = resolveCurrentViewContacts(request, currentUsername, currentUserId);
        if (rows.isEmpty())
        {
            throw badRequest(CurrentViewExportScope.ALL.equals(request.getScope())
                ? "当前筛选条件下没有可导出的工作联系单" : "请选择要导出的工作联系单");
        }
        CurrentViewExcelExporter.export(response, rows, columns, "工作联系单台账", "工作联系单台账.xlsx");
    }

    /** 校验工作联系单当前视图的结构、表格标识、筛选枚举和排序参数。 */
    private void validateCurrentViewRequest(SfWorkContactCurrentViewExportRequest request)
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
        if (request.getView() == null || StringUtils.isBlank(StringUtils.trimToNull(request.getView().getTableName())))
        {
            throw badRequest("当前视图表格标识不能为空");
        }
        if (!"work-contact-internal-contact".equals(request.getView().getTableName().trim()))
        {
            throw badRequest("当前接口不支持表格标识：" + request.getView().getTableName());
        }
        if (request.getView().getColumns() == null || request.getView().getColumns().isEmpty())
        {
            throw badRequest("当前视图至少保留一个可导出业务列");
        }
        if (request.getProblemCategory() != null
                && (request.getProblemCategory() < 0 || request.getProblemCategory() > 3))
        {
            throw badRequest("问题分类筛选值不正确");
        }
        String workflowStatus = StringUtils.trimToNull(request.getWorkflowStatus());
        if (workflowStatus != null && !Set.of(
                SfWorkContactWorkflowStatus.DRAFT.getLabel(),
                SfWorkContactWorkflowStatus.PROCESSING.getLabel(),
                SfWorkContactWorkflowStatus.CLOSED.getLabel(),
                SfWorkContactWorkflowStatus.TERMINATED.getLabel()).contains(workflowStatus))
        {
            throw badRequest("流程状态筛选值不正确");
        }
        if (StringUtils.isBlank(StringUtils.trimToNull(request.getOrderByColumn()))
                && StringUtils.isNotBlank(StringUtils.trimToNull(request.getIsAsc())))
        {
            throw badRequest("排序方向必须与排序字段同时提交");
        }
    }

    /** 按全部或所选范围查询联系单，并保持与页面一致的数据权限和数据库排序。 */
    private List<SfWorkContact> resolveCurrentViewContacts(SfWorkContactCurrentViewExportRequest request,
            String currentUsername, Long currentUserId)
    {
        SfWorkContact query = new SfWorkContact();
        query.getParams().put("exportSummary", Boolean.TRUE);
        List<Long> selectedIds = List.of();
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            selectedIds = normalizeSelectedContactIds(request.getContactIds());
            query.setContactIds(selectedIds.toArray(Long[]::new));
        }
        else
        {
            query.setFilter(StringUtils.trimToNull(request.getFilter()));
            query.setJobNo(StringUtils.trimToNull(request.getJobNo()));
            query.setSubject(StringUtils.trimToNull(request.getSubject()));
            query.setProblemCategory(request.getProblemCategory());
            query.setWorkflowStatus(StringUtils.trimToNull(request.getWorkflowStatus()));
            query.setCurrentNode(StringUtils.trimToNull(request.getCurrentNode()));
            query.setCreateBy(StringUtils.trimToNull(request.getCreateBy()));
        }
        query.setOrderByColumn(StringUtils.trimToNull(request.getOrderByColumn()));
        query.setIsAsc(StringUtils.trimToNull(request.getIsAsc()));

        List<SfWorkContact> rows = selectWorkContactList(query, currentUsername, currentUserId);
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            Set<Long> foundIds = new HashSet<>();
            for (SfWorkContact contact : rows)
            {
                if (contact != null && contact.getContactId() != null)
                {
                    foundIds.add(contact.getContactId());
                }
            }
            for (Long contactId : selectedIds)
            {
                if (!foundIds.contains(contactId))
                {
                    throw badRequest("工作联系单ID " + contactId + " 不存在或不可导出");
                }
            }
        }
        return rows;
    }

    /** 校验列表排序并写入 Mapper 固定白名单参数，避免前端字段进入原始 SQL。 */
    private void applyCurrentViewOrder(SfWorkContact query, String orderByColumn, String isAsc)
    {
        String requestedColumn = StringUtils.trimToNull(orderByColumn);
        if (requestedColumn == null)
        {
            return;
        }
        String normalizedColumn = switch (requestedColumn)
        {
            case "contactNo", "subject", "contactScope", "jobNo", "projectName", "problemCategory",
                    "currentNode", "workflowStatus", "createBy", "createTime",
                    "supervisionOpinion", "currentAssigneeName", "updateTime", "remark",
                    "updateBy" -> requestedColumn;
            default -> throw badRequest("当前列表不支持排序字段：" + orderByColumn);
        };

        String direction = StringUtils.trimToNull(isAsc);
        boolean descending = "descending".equalsIgnoreCase(direction) || "desc".equalsIgnoreCase(direction);
        if (direction != null && !descending && !"ascending".equalsIgnoreCase(direction)
                && !"asc".equalsIgnoreCase(direction))
        {
            throw badRequest("当前列表不支持排序方向：" + isAsc);
        }
        query.getParams().put("exportOrderByColumn", normalizedColumn);
        query.getParams().put("exportDescending", descending);
    }

    /** 校验并规范化所选工作联系单ID，禁止空值、非正数和重复值。 */
    private List<Long> normalizeSelectedContactIds(List<Long> contactIds)
    {
        if (contactIds == null || contactIds.isEmpty())
        {
            throw badRequest("请选择要导出的工作联系单");
        }
        LinkedHashSet<Long> normalized = new LinkedHashSet<>();
        for (Long contactId : contactIds)
        {
            if (contactId == null || contactId <= 0)
            {
                throw badRequest("工作联系单ID必须为正整数");
            }
            if (!normalized.add(contactId))
            {
                throw badRequest("工作联系单ID存在重复值：" + contactId);
            }
        }
        return new ArrayList<>(normalized);
    }

    /** 注册工作联系单当前列表允许导出的十个业务列及页面显示值。 */
    private Map<String, CurrentViewExcelExporter.Column<SfWorkContact>> currentViewRegistry()
    {
        Map<String, CurrentViewExcelExporter.Column<SfWorkContact>> registry = new LinkedHashMap<>();
        registry.put("contactNo", registeredColumn("contactNo", "联系单编号", 180, SfWorkContact::getContactNo));
        registry.put("subject", registeredColumn("subject", "主题", 260, SfWorkContact::getSubject));
        registry.put("contactScope", registeredColumn("contactScope", "联系单范围", 110,
            contact -> Objects.equals(contact.getContactScope(), FACTORY_SCOPE) ? "厂内" : "供方"));
        registry.put("jobNo", registeredColumn("jobNo", "项目工号", 150, SfWorkContact::getJobNo));
        registry.put("projectName", registeredColumn("projectName", "项目名称", 180,
            SfWorkContact::getProjectName));
        registry.put("problemCategory", registeredColumn("problemCategory", "问题分类", 110,
            contact -> problemCategoryName(contact.getProblemCategory())));
        registry.put("currentNode", registeredColumn("currentNode", "当前节点", 130,
            SfWorkContact::getCurrentNode));
        registry.put("workflowStatus", registeredColumn("workflowStatus", "状态", 100,
            SfWorkContact::getWorkflowStatus));
        registry.put("createBy", registeredColumn("createBy", "发起人", 110, SfWorkContact::getCreateBy));
        registry.put("createTime", registeredColumn("createTime", "发起时间", 180,
            contact -> formatCurrentViewDate(contact.getCreateTime())));
        registry.put("supervisionOpinion", registeredColumn("supervisionOpinion", "监造意见", 240,
            SfWorkContact::getSupervisionOpinion));
        registry.put("currentAssigneeName", registeredColumn("currentAssigneeName", "当前办理人", 140,
            SfWorkContact::getCurrentAssigneeName));
        registry.put("updateTime", registeredColumn("updateTime", "更新时间", 180,
            contact -> formatCurrentViewDate(contact.getUpdateTime())));
        registry.put("remark", registeredColumn("remark", "备注", 240, SfWorkContact::getRemark));
        CurrentViewAuditColumns.register("work-contact-internal-contact", registry, auditUserMapper);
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
            if (requestColumn == null || StringUtils.isBlank(StringUtils.trimToNull(requestColumn.getColumnKey())))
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

    /** 将发起时间转换为页面当前列表沿用的格式。 */
    private String formatCurrentViewDate(Date value)
    {
        return value == null ? "-" : DateUtils.parseDateToStr("yyyy-MM-dd HH:mm:ss", value);
    }

    /** 创建统一的HTTP 400导出参数异常。 */
    private ServiceException badRequest(String message)
    {
        return new ServiceException(message, HttpStatus.BAD_REQUEST);
    }
    /**
     * 查询草稿详情并判断当前用户是否可编辑。
     * 输入：联系单主键和当前用户名。
     * 输出：草稿详情。
     * 约束：已删除或不存在数据抛出业务异常。
     */
    @Override
    public SfWorkContact selectWorkContactById(Long contactId, String currentUsername, Long currentUserId)
    {
        SfWorkContact contact = workContactMapper.selectWorkContactById(contactId);
        if (contact == null)
        {
            throw new ServiceException("工作联系单不存在或已删除");
        }
        assertVisible(contactId, currentUsername, currentUserId);
        fillWorkflowDisplay(contact, currentUsername, currentUserId);
        if (contact.getInvolvedDeptHeadJson() != null)
        {
            List<UserSummary> saved = parseHeadSnapshots(contact.getInvolvedDeptHeadJson());
            List<Long> ids = saved.stream().map(UserSummary::getUserId).distinct().toList();
            Map<Long, String> active = new HashMap<>();
            currentHeads(ids).forEach(user -> active.put(user.getUserId(), user.getActiveFlag()));
            saved.forEach(user -> user.setActiveFlag(active.getOrDefault(user.getUserId(), "N")));
            contact.setInvolvedDeptHeads(saved);
            contact.setInvolvedDeptHeadIds(ids);
        }
        return contact;
    }

    /**
     * 查询只读流程日志和任务历史。
     * 输入：联系单主键。
     * 输出：按节点轮次分组的任务投影和通用流程日志。
     * 约束：草稿不创建虚拟流程记录；任务仅返回历史展示所需字段。
     */
    @Override
    // 历史聚合在本次查询内复用实例读取，保留任务、日志、沟通记录的原有校验。
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public JSONObject selectWorkflowHistory(Long contactId, String currentUsername, Long currentUserId)
    {
        SfWorkContact contact = workContactMapper.selectWorkContactById(contactId);
        if (contact == null)
        {
            throw new ServiceException("工作联系单不存在或已删除");
        }
        assertVisible(contactId, currentUsername, currentUserId);
        JSONObject result = new JSONObject();
        JSONArray rounds = new JSONArray();
        result.put("rounds", rounds);
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), contactId);
        if (instance == null)
        {
            return result;
        }
        result.put("instanceStartTime", instance.getCreateTime());
        result.put("instanceEndTime", isEndedInstance(instance) ? instance.getUpdateTime() : null);
        result.put("logs", workflowInstanceService.selectWorkflowLogsByInstanceId(instance.getInstanceId()));
        result.put("messages", workflowInstanceService.selectWorkflowMessagesByInstanceId(instance.getInstanceId(), null));
        Map<Integer, JSONObject> grouped = new LinkedHashMap<>();
        List<SysWorkflowTask> tasks = workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId());
        if (tasks != null)
        {
            for (SysWorkflowTask task : tasks)
            {
                Integer round = task.getNodeRound();
                JSONObject group = grouped.computeIfAbsent(round, key -> workflowHistoryRound(task));
                group.getJSONArray("tasks").add(workflowHistoryTask(task));
            }
        }
        WorkflowHistoryRoundSupport.applySignModes(grouped.values(), instance, tasks);
        rounds.addAll(grouped.values());
        return result;
    }

    /**
     * 新增草稿。
     * 输入：草稿表单和当前操作人。
     * 输出：数据库受影响行数。
     * 约束：拒绝客户端携带既有主键，保存时生成 GZLX 编号。
     */
    @Override
    @Transactional
    public int addDraft(SfWorkContact contact, String operName)
    {
        return addDraft(contact, operName, null);
    }

    @Override
    @Transactional
    public int addDraft(SfWorkContact contact, String operName, Long currentUserId)
    {
        if (contact == null)
        {
            throw new ServiceException("工作联系单不能为空");
        }
        if (contact.getContactId() != null)
        {
            throw new ServiceException("新增草稿不能携带联系单ID");
        }
        normalizeDraftForSave(contact, operName, currentUserId);
        saveSelectedHeads(contact, null, operName, currentUserId);
        return draftWriter.insertDraft(contact, operName);
    }

    /**
     * 修改草稿。
     * 输入：携带主键的草稿表单和当前操作人。
     * 输出：数据库受影响行数。
     * 约束：仅创建人可修改，且客户端必须提交读取详情时的版本号。
     */
    @Override
    @Transactional
    public int updateDraft(SfWorkContact contact, String operName)
    {
        return updateDraft(contact, operName, null);
    }

    @Override
    @Transactional
    public int updateDraft(SfWorkContact contact, String operName, Long currentUserId)
    {
        if (contact == null || contact.getContactId() == null)
        {
            throw new ServiceException("修改草稿必须提供联系单ID");
        }
        SfWorkContact existing = requireDraftForUpdate(
                contact.getContactId(), contact.getRevision(), operName, currentUserId);
        normalizeDraftForSave(contact, operName, currentUserId);
        saveSelectedHeads(contact, existing.getInvolvedDeptHeadJson(), operName, currentUserId);
        contact.setContactNo(existing.getContactNo());
        contact.setCreateBy(existing.getCreateBy());
        contact.setUpdateBy(operName);
        contact.setRevision(existing.getRevision() + 1);
        return workContactMapper.updateWorkContact(contact);
    }

    /**
     * 软删除当前创建人的未发起草稿或已结束的工作联系单。
     * 输入：联系单主键和操作人。
     * 输出：软删除影响行数。
     * 约束：只改业务单据和来源关系的删除标记；保留流程审计，且不回退电气通上传记录状态。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int removeDraft(Long contactId, String operName)
    {
        return removeDraft(contactId, operName, null);
    }

    @Override
    public int removeDraft(Long contactId, String operName, Long currentUserId)
    {
        return removeDraftByIds(new Long[] { contactId }, operName, currentUserId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int removeDraftByIds(Long[] contactIds, String operName)
    {
        return removeDraftByIds(contactIds, operName, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int removeDraftByIds(Long[] contactIds, String operName, Long currentUserId)
    {
        if (contactIds == null || contactIds.length == 0)
        {
            throw new ServiceException("请选择要删除的工作联系单");
        }
        List<SfWorkContact> contacts = new ArrayList<>();
        List<Long> draftWorkflowInstanceIds = new ArrayList<>();
        Set<Long> uniqueIds = new LinkedHashSet<>();
        for (Long contactId : contactIds)
        {
            if (contactId == null)
            {
                throw new ServiceException("工作联系单ID不能为空，不能删除");
            }
            if (uniqueIds.add(contactId))
            {
                contacts.add(requireDeletableContact(contactId, operName, currentUserId, draftWorkflowInstanceIds));
            }
        }

        deleteDraftWorkflowInstances(draftWorkflowInstanceIds);
        int count = 0;
        for (SfWorkContact existing : contacts)
        {
            Long contactId = existing.getContactId();
            List<Long> createdUploadIds = dqtUploadRecordMapper.selectCreatedUploadIdsByContactIdForUpdate(contactId);
            if (!createdUploadIds.isEmpty()
                    && dqtUploadRecordMapper.softDeleteCreatedContactSources(contactId, operName)
                            != createdUploadIds.size())
            {
                throw new ServiceException(workContactDeleteLabel(existing) + "电气通来源关系更新失败，请重试");
            }
            existing.setUpdateBy(operName);
            existing.setRevision((existing.getRevision() == null ? 0 : existing.getRevision()) + 1);
            if (workContactMapper.softDeleteWorkContact(existing) != 1)
            {
                throw new ServiceException(workContactDeleteLabel(existing) + "删除失败，请刷新后重试");
            }
            count++;
        }
        return count;
    }

    private SfWorkContact requireDeletableContact(Long contactId, String operName, Long currentUserId,
            List<Long> draftWorkflowInstanceIds)
    {
        SfWorkContact existing = workContactMapper.selectWorkContactByIdForUpdate(contactId);
        if (existing == null)
        {
            throw new ServiceException("工作联系单【ID=" + contactId + "】不存在或已删除，不能删除");
        }
        String label = workContactDeleteLabel(existing);
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), contactId);
        if (instance == null)
        {
            if (!isCreator(existing, operName, currentUserId))
            {
                throw new ServiceException(label + "仅创建人可以删除草稿");
            }
            return existing;
        }
        if (isRunningFirstNode(instance))
        {
            draftWorkflowInstanceIds.add(instance.getInstanceId());
            return existing;
        }
        Integer status = instance.getInstanceStatus();
        if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(status)
                || Integer.valueOf(WorkflowInstanceStatus.TERMINATED.getCode()).equals(status))
        {
            return existing;
        }
        if (status == null)
        {
            throw new ServiceException(label + "流程状态缺失，不能删除");
        }
        if (Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(status))
        {
            throw new ServiceException(label + "流程仍在运行，不能删除");
        }
        if (Integer.valueOf(WorkflowInstanceStatus.REJECTED.getCode()).equals(status))
        {
            throw new ServiceException(label + "流程处于退回处理中，不能删除");
        }
        if (Integer.valueOf(WorkflowInstanceStatus.CANCELLED.getCode()).equals(status))
        {
            throw new ServiceException(label + "流程已撤回或被系统取消，不能删除");
        }
        throw new ServiceException(label + "流程状态未知（" + status + "），不能删除");
    }

    private void deleteDraftWorkflowInstances(List<Long> workflowInstanceIds)
    {
        if (!workflowInstanceIds.isEmpty())
        {
            workflowInstanceService.deleteWorkflowInstanceByIds(workflowInstanceIds.toArray(Long[]::new));
        }
    }

    private String workContactDeleteLabel(SfWorkContact contact)
    {
        String number = StringUtils.defaultIfBlank(contact.getContactNo(), "ID=" + contact.getContactId());
        return "工作联系单【" + number + "】";
    }

    /**
     * 发起草稿并立即完成信息录入节点。
     * 输入：草稿主键、读取详情时的预期版本、当前用户名和用户ID。
     * 输出：已进入项目经理协调节点的通用流程实例。
     * 约束：锁定草稿并核对版本后，来源权限、首节点办理人、实例、快照校验和推进动作处于同一事务，任一步失败均不保留实例。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysWorkflowInstance startWorkflow(Long contactId, Integer expectedRevision,
            String operName, Long currentUserId, boolean hasDraftSubmitPermission, boolean hasDqtHandlePermission,
            List<Long> additionalTargetAssigneeIds)
    {
        SfWorkContact contact = requireDraftForUpdate(contactId, expectedRevision, operName, currentUserId);
        // 库内只存部门快照 JSON；先还原 ID，否则规范化会把未回填的 ID 列表当作“未选择”清空快照。
        contact.setInvolvedDeptIds(readDepartmentIds(contact.getInvolvedDeptJson()));
        requireStartPermission(contact, operName, currentUserId, hasDraftSubmitPermission, hasDqtHandlePermission);
        normalizeAndValidateDraftForSubmission(contact, operName, currentUserId);
        SysWorkflowInstance instance = workflowInstanceService.startWorkflowInstance(
                BusinessFormKey.WORK_CONTACT.code(), contactId, contact.getContactNo(), operName);
        requireWorkContactSnapshot(instance.getConfigSnapshot());
        SysWorkflowInstance advanced = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(), 0, "submit",
                currentUserId, operName, null, operName, additionalTargetAssigneeIds);
        notifyInvolvedDepartmentHeads(contact, instance, advanced, instance.getCurrentNodeRound(),
                instance.getCurrentNodeCode(), instance.getCurrentNodeName());
        return advanced;
    }

    /** 草稿预览与正式发起共用创建人、来源权限和首节点资格，预览不得生成流程数据。 */
    private void requireStartPermission(SfWorkContact contact, String operName, Long currentUserId,
            boolean hasDraftSubmitPermission, boolean hasDqtHandlePermission)
    {
        if (!isCreator(contact, operName, currentUserId))
        {
            throw new ServiceException("仅创建人可以发起草稿");
        }
        boolean dqtCreatedSource = dqtUploadRecordMapper.countCreatedContactSource(contact.getContactId()) > 0;
        if (currentUserId == null || (dqtCreatedSource ? !hasDqtHandlePermission : !hasDraftSubmitPermission))
        {
            throw new ServiceException("当前用户没有发起工作联系单流程权限");
        }
        if (workflowInstanceService.hasFirstNodeAssignees(BusinessFormKey.WORK_CONTACT.code())
                && !workflowInstanceService.isFirstNodeAssignee(BusinessFormKey.WORK_CONTACT.code(), currentUserId))
        {
            throw new ServiceException("当前用户不是流程快照中的信息录入节点办理人");
        }
    }

    /**
     * 办理项目经理协调或业务部门处理节点。
     * 输入：联系单主键、详情版本、当前节点序号、办理意见和可选业务回复附件。
     * 输出：推进后的通用流程实例。
     * 约束：仅允许快照中的第2、3业务节点，办理人与动作均不采信客户端。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysWorkflowInstance processCurrentNode(Long contactId, SfWorkContactProcessRequest request,
            String operName, Long currentUserId)
    {
        if (request == null)
        {
            throw new ServiceException("办理请求不能为空");
        }
        SfWorkContact contact = requireRunningContactForUpdate(
                contactId, request.getExpectedRevision());
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), contactId);
        int nodeIndex = requireProcessableNode(instance, request.getExpectedNodeIndex());
        String action = processAction(nodeIndex);
        requireSnapshotAction(instance.getConfigSnapshot(), nodeIndex, action);
        requireCurrentAssignee(instance, currentUserId);
        String opinion = nodeIndex == 0 ? "信息录入重新提交" : requireOpinion(request.getOpinion(), "办理意见");
        if (nodeIndex == 1 && StringUtils.isNotBlank(request.getBusinessReplyAttachmentJson()))
        {
            throw new ServiceException("项目经理协调节点不能提交业务回复附件");
        }
        if (nodeIndex == PM_NODE_INDEX && (request.getAdditionalTargetAssigneeIds() == null
                || request.getAdditionalTargetAssigneeIds().stream().noneMatch(Objects::nonNull)))
        {
            // 业务部门处理人由项目经理逐单追加指定，节点默认人员仍保留，见 appendAdditionalTargetAssignees。
            throw new ServiceException("请指定业务部门处理节点的办理人");
        }
        JSONObject before = WorkflowBusinessFormAudit.capture(contact);
        Integer submittedRound = instance.getCurrentNodeRound();
        String submittedNodeCode = instance.getCurrentNodeCode();
        String submittedNodeName = instance.getCurrentNodeName();
        String personalAttachmentJson = null;
        if (nodeIndex == 0)
        {
            mergeInformationEntry(contact, request.getInformation());
            normalizeAndValidateDraftForSubmission(contact, operName, currentUserId);
            saveSelectedHeads(contact, contact.getInvolvedDeptHeadJson(), operName, currentUserId);
            contact.setRevision(contact.getRevision() + 1);
            contact.setUpdateBy(operName);
            if (workContactMapper.updateWorkContact(contact) != 1)
            {
                throw new ServiceException("工作联系单信息录入保存失败，请刷新后重试");
            }
        }
        else
        {
            if (nodeIndex == 2)
            {
                // 个人附件必须全部通过本人上传回执校验，不能借用单据累计附件绕过归属检查。
                personalAttachmentJson = normalizeAttachmentJson(request.getBusinessReplyAttachmentJson(),
                        operName, "业务回复附件", Map.of(), currentUserId);
                contact.setBusinessReplyAttachmentJson(normalizeAttachmentJson(
                        personalAttachmentJson, operName, "业务回复附件",
                        attachmentSnapshotsByFileName(contact.getBusinessReplyAttachmentJson(), "业务回复附件"),
                        currentUserId));
            }
            saveProcessingRevision(contact, operName);
        }
        // 两个固定 UPDATE 已成功写入 contact 中的业务字段；必须在推进前归入本次填报轮次。
        workflowInstanceService.recordFormSave(instance.getInstanceId(), currentUserId, operName, "提交",
                WorkflowBusinessFormAudit.diff(BusinessFormKey.WORK_CONTACT, before,
                        WorkflowBusinessFormAudit.capture(contact)));
        if (nodeIndex == 2)
        {
            return workflowInstanceService.advanceWorkflowInstanceWithAttachments(instance.getInstanceId(), nodeIndex,
                    action, currentUserId, operName, opinion, operName,
                    request.getAdditionalTargetAssigneeIds(), personalAttachmentJson);
        }
        SysWorkflowInstance advanced = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(), nodeIndex, action,
                currentUserId, operName, opinion, operName, request.getAdditionalTargetAssigneeIds());
        if (nodeIndex == 0)
        {
            notifyInvolvedDepartmentHeads(contact, instance, advanced, submittedRound,
                    submittedNodeCode, submittedNodeName);
        }
        return advanced;
    }

    @Override
    public JSONObject previewWorkContactSubmit(Long contactId, String operName, Long currentUserId,
            boolean hasDraftSubmitPermission, boolean hasDqtHandlePermission)
    {
        SfWorkContact contact = workContactMapper.selectWorkContactById(contactId);
        if (contact == null)
        {
            throw new ServiceException("工作联系单不存在或已删除");
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), contactId);
        if (instance == null)
        {
            requireStartPermission(contact, operName, currentUserId, hasDraftSubmitPermission, hasDqtHandlePermission);
        }
        else
        {
            int nodeIndex = requireProcessableNode(instance, instance.getCurrentNodeIndex());
            requireSnapshotAction(instance.getConfigSnapshot(), nodeIndex, processAction(nodeIndex));
            requireCurrentAssignee(instance, currentUserId);
        }
        return workflowInstanceService.previewSubmit(BusinessFormKey.WORK_CONTACT.code(), contactId, currentUserId);
    }

    /**
     * 将当前节点退回冻结快照中的上一节点。
     * 输入：联系单版本、当前节点和退回意见。
     * 输出：已创建上一节点待办的流程实例。
     * 约束：退回动作、目标节点与办理人均由实例快照和当前待办决定。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysWorkflowInstance rejectCurrentNode(Long contactId, SfWorkContactProcessRequest request,
            String operName, Long currentUserId)
    {
        if (request == null)
        {
            throw new ServiceException("退回请求不能为空");
        }
        SfWorkContact contact = requireRunningContactForUpdate(
                contactId, request.getExpectedRevision());
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), contactId);
        int nodeIndex = requireProcessableNode(instance, request.getExpectedNodeIndex());
        if (nodeIndex <= 0)
        {
            throw new ServiceException("当前节点不能退回");
        }
        requireSnapshotAction(instance.getConfigSnapshot(), nodeIndex, "reject");
        requireCurrentAssignee(instance, currentUserId);
        String opinion = requireOpinion(request.getOpinion(), "退回意见");
        saveProcessingRevision(contact, operName);
        return workflowInstanceService.rollbackWorkflowInstance(instance.getInstanceId(), nodeIndex,
                nodeIndex - 1, "reject", currentUserId, operName, opinion, operName);
    }

    /** 回退按当前节点 rollbackRule 校验目标范围，业务层不解析目标办理人。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysWorkflowInstance rollbackCurrentNode(Long contactId, SfWorkContactProcessRequest request,
            String operName, Long currentUserId)
    {
        if (request == null)
        {
            throw new ServiceException("回退请求不能为空");
        }
        SfWorkContact contact = requireRunningContactForUpdate(
                contactId, request.getExpectedRevision());
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), contactId);
        int nodeIndex = requireProcessableNode(instance, request.getExpectedNodeIndex());
        requireSnapshotAction(instance.getConfigSnapshot(), nodeIndex, "rollback");
        requireCurrentAssignee(instance, currentUserId);
        String opinion = requireOpinion(request.getOpinion(), "回退原因");
        saveProcessingRevision(contact, operName);
        return workflowInstanceService.rollbackWorkflowInstance(instance.getInstanceId(), nodeIndex,
                request.getRollbackTargetNodeCode(), currentUserId, operName, opinion, operName);
    }

    /** 撤回按上一节点实际提交日志判权，当前节点只用作并发校验。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysWorkflowInstance withdrawCurrentNode(Long contactId, SfWorkContactProcessRequest request,
            String operName, Long currentUserId)
    {
        if (request == null)
        {
            throw new ServiceException("撤回请求不能为空");
        }
        SfWorkContact contact = requireRunningContactForUpdate(
                contactId, request.getExpectedRevision());
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), contactId);
        requireProcessableNode(instance, request.getExpectedNodeIndex());
        saveProcessingRevision(contact, operName);
        return workflowInstanceService.withdrawWorkflowInstance(instance.getInstanceId(),
                currentUserId, operName, operName);
    }

    /**
     * 终止运行中的工作联系单流程。
     * 输入：联系单版本及管理员填写的终止原因。
     * 输出：已终止且已取消当前待办的流程实例。
     * 约束：权限由通用流程按当前配置的流程管理员校验，业务表只递增版本不维护状态。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysWorkflowInstance terminateWorkflow(Long contactId, SfWorkContactTerminateRequest request,
            String operName, Long currentUserId)
    {
        if (request == null)
        {
            throw new ServiceException("终止请求不能为空");
        }
        SfWorkContact contact = requireRunningContactForUpdate(
                contactId, request.getExpectedRevision());
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), contactId);
        if (instance == null)
        {
            throw new ServiceException("工作联系单尚未发起流程");
        }
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能终止");
        }
        if (!isMiddleWorkflowNode(instance))
        {
            throw new ServiceException("首节点或尾节点不能终止流程");
        }
        String reason = requireOpinion(request.getReason(), "终止原因");
        saveProcessingRevision(contact, operName);
        return workflowInstanceService.terminateWorkflowInstance(instance.getInstanceId(), currentUserId,
                operName, reason, operName);
    }

    /**
     * 获取厂内见证计划的项目候选。
     * 输入：工号或项目名称过滤词。
     * 输出：去重项目工号和项目名称。
     * 约束：仅返回未删除、未撤回计划。
     */
    @Override
    public List<SfWorkContact> selectInternalProjectOptions(String filter)
    {
        return workContactMapper.selectInternalProjectOptions(
                StringUtils.trimToNull(OptionSearchUtils.normalizeFilter(filter)));
    }

    /**
     * 获取厂内见证计划的项目远程候选。
     * 输入：兼容过滤词、远程搜索词、当前选中值和分页参数。
     * 输出：最多 20 条去重项目工号和项目名称，当前选中项优先补回。
     * 约束：仅排除已删除计划，执行完毕的项目仍可用于工作联系单。
     */
    @Override
    public List<SfWorkContact> selectInternalProjectOptions(String filter, String keyword, String selectedValue,
            Integer pageNum, Integer pageSize)
    {
        String normalized = OptionSearchUtils.normalizeKeyword(StringUtils.defaultIfBlank(keyword, filter));
        return workContactMapper.selectInternalProjectOptionPage(StringUtils.trimToNull(normalized),
                StringUtils.trimToNull(selectedValue), OptionSearchUtils.pageOffset(pageNum, pageSize),
                OptionSearchUtils.normalizePageSize(pageSize));
    }

    /** 按联系单范围选择厂内或供方项目候选。 */
    @Override
    public List<SfWorkContact> selectProjectOptions(Integer contactScope, String filter, String keyword,
            String selectedValue, Integer pageNum, Integer pageSize)
    {
        if (contactScope == null || Objects.equals(contactScope, FACTORY_SCOPE))
        {
            return selectInternalProjectOptions(filter, keyword, selectedValue, pageNum, pageSize);
        }
        if (!Objects.equals(contactScope, SUPPLIER_SCOPE))
        {
            throw new ServiceException("联系单范围只能为厂内或供方");
        }
        String normalized = OptionSearchUtils.normalizeKeyword(StringUtils.defaultIfBlank(keyword, filter));
        return workContactMapper.selectSupplierProjectOptionPage(StringUtils.trimToNull(normalized),
                StringUtils.trimToNull(selectedValue), OptionSearchUtils.pageOffset(pageNum, pageSize),
                OptionSearchUtils.normalizePageSize(pageSize));
    }

    /** 返回指定工号下未删除计划的最小单选快照；未选工号时不查询，允许已执行完毕计划。 */
    @Override
    public List<SfInternalWitnessPlan> selectInternalPlanOptions(String jobNo, String keyword, Long selectedValue,
            Integer pageNum, Integer pageSize)
    {
        String normalizedJobNo = StringUtils.trimToNull(jobNo);
        if (normalizedJobNo == null)
        {
            return List.of();
        }
        return workContactMapper.selectInternalPlanOptionPage(normalizedJobNo,
                StringUtils.trimToNull(OptionSearchUtils.normalizeKeyword(keyword)), selectedValue,
                OptionSearchUtils.pageOffset(pageNum, pageSize), OptionSearchUtils.normalizePageSize(pageSize));
    }

    /**
     * 上传工作联系单附件并创建归属回执。
     * 输入：文件、当前用户名和用户 ID。
     * 输出：仅包含服务器文件信息与回执 ID的附件快照。
     * 约束：回执保留真实上传人；反馈附件可跨用户使用，业务回复附件仍核对办理人。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> uploadAttachment(MultipartFile file, String operName, Long userId)
    {
        if (file == null || file.isEmpty() || userId == null || StringUtils.isBlank(operName))
        {
            throw new ServiceException("附件上传参数不合法");
        }
        try
        {
            FileUploadUtils.UploadedFile uploadedFile = FileUploadUtils
                    .uploadOriginalNameWithPreview(LiangYuConfig.getUploadPath(), file, MimeTypeUtils.DEFAULT_ALLOWED_EXTENSION);
            String fileName = uploadedFile.getFileName();
            SfWorkContactAttachmentReceipt receipt = new SfWorkContactAttachmentReceipt();
            receipt.setFileName(fileName);
            receipt.setOriginalName(StringUtils.defaultIfBlank(file.getOriginalFilename(), "附件"));
            receipt.setFileSize(file.getSize());
            receipt.setUploaderUserId(userId);
            receipt.setUploaderName(operName);
            receipt.setDelFlag("0");
            receipt.setCreateBy(operName);
            if (attachmentReceiptMapper.insertReceipt(receipt) != 1)
            {
                throw new ServiceException("附件回执保存失败");
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("receiptId", receipt.getReceiptId());
            result.put("name", receipt.getOriginalName());
            result.put("originalFilename", receipt.getOriginalName());
            result.put("fileName", receipt.getFileName());
            result.put("previewFileName", uploadedFile.getPreviewFileName());
            result.put("url", receipt.getFileName());
            result.put("size", receipt.getFileSize());
            result.put("uploadBy", receipt.getUploaderName());
            result.put("uploadTime", DateUtils.parseDateToStr(DateUtils.YYYY_MM_DD_HH_MM_SS, new Date()));
            return result;
        }
        catch (ServiceException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            throw new ServiceException("附件上传失败：" + e.getMessage());
        }
    }

    /**
     * 原子导入厂内工作联系单草稿。
     * 输入：标准模板 Excel 和当前操作人。
     * 输出：整批统计、结构化错误及错误标注文件。
     * 约束：全部行校验完成后才生成编号并写库，任一字段错误时零写入。
     */
    @Override
    public Map<String, Object> importDrafts(MultipartFile file, String operName)
    {
        String fileName = file == null ? "" : StringUtils.defaultIfBlank(file.getOriginalFilename(), "unknown.xlsx");
        byte[] workbookBytes;
        try
        {
            validateImportFile(file);
            workbookBytes = file.getBytes();
            validateImportBytes(workbookBytes);
            validateImportArchive(workbookBytes);
            validateXlsxWorksheetXml(workbookBytes);
        }
        catch (ImportResourceLimitException e)
        {
            return failedImportResult(fileName, null, 0, 1, List.of(fileError(e.getMessage())), List.of(),
                e.getMessage());
        }
        catch (ServiceException e)
        {
            return failedImportResult(fileName, null, 0, 1, List.of(fileError(e.getMessage())), List.of(),
                e.getMessage());
        }
        catch (IOException e)
        {
            return failedImportResult(fileName, null, 0, 1, List.of(fileError("导入失败：文件读取失败")),
                List.of(), "导入失败：文件读取失败");
        }

        ImportParseResult parsed;
        try
        {
            parsed = parseImportFile(workbookBytes);
        }
        catch (ImportResourceLimitException e)
        {
            return failedImportResult(fileName, null, 0, 1, List.of(fileError(e.getMessage())),
                List.of(), e.getMessage());
        }
        catch (ServiceException e)
        {
            return failedImportResult(fileName, workbookBytes, 0, 1, List.of(fileError(e.getMessage())),
                List.of(), e.getMessage());
        }
        if (parsed.totalRows == 0)
        {
            return failedImportResult(fileName, workbookBytes, 0, 1,
                List.of(fileError("工作联系单草稿没有可导入数据")), List.of(),
                "工作联系单草稿没有可导入数据");
        }
        if (parsed.errorCount > 0)
        {
            return failedImportResult(fileName, workbookBytes, parsed.totalRows, parsed.errorCount,
                parsed.responseErrors, parsed.errorMarks,
                "数据校验失败，未导入任何数据；请下载错误文件修改后重新上传");
        }

        draftWriter.insertDrafts(parsed.validRows, operName);
        return successfulImportResult(fileName, parsed.validRows.size());
    }

    /**
     * 输出一期草稿导入模板。
     * 输入：HTTP 响应。
     * 输出：固定七列的工作联系单草稿模板。
     * 约束：模板不包含联系单编号、附件和审计字段，项目名称仅用于同工号多候选消歧。
     */
    @Override
    public void writeImportTemplate(HttpServletResponse response) throws IOException
    {
        new ExcelUtil<>(SfWorkContactImportVo.class).importTemplateExcel(response, IMPORT_SHEET_NAME, "工作联系单", IMPORT_TEMPLATE_VERSION,
            workbook -> importTemplateService.decorate(workbook, "contact"));
    }

    private void validateImportFile(MultipartFile file)
    {
        if (file == null || file.isEmpty())
        {
            throw new ServiceException("导入失败：请选择工作联系单 Excel 文件");
        }
        String fileName = StringUtils.defaultString(file.getOriginalFilename()).toLowerCase();
        if (!fileName.endsWith(".xlsx") && !fileName.endsWith(".xls"))
        {
            throw new ServiceException("导入失败：仅支持 .xlsx 或 .xls 文件");
        }
        if (file.getSize() > FileUploadUtils.DEFAULT_MAX_SIZE)
        {
            throw new ServiceException("导入失败：文件不能超过10MB");
        }
    }

    private void validateImportBytes(byte[] workbookBytes)
    {
        if (workbookBytes.length > FileUploadUtils.DEFAULT_MAX_SIZE)
        {
            throw new ServiceException("导入失败：文件不能超过10MB");
        }
    }

    /**
     * 在 POI 打开 XLSX 前流式检查 ZIP 解压边界。
     * 输入：原始字节。
     * 输出：无。
     * 约束：按实际 ZIP 魔数识别 OOXML，不能依赖可伪造的扩展名；真实 OLE2 XLS 不进入 ZIP 预检。
     */
    private void validateImportArchive(byte[] workbookBytes)
    {
        if (hasOle2Magic(workbookBytes))
        {
            validateLegacyWorkbookRecords(workbookBytes);
            return;
        }
        if (!hasZipMagic(workbookBytes))
        {
            return;
        }
        int entryCount = 0;
        long totalExpandedBytes = 0;
        byte[] buffer = new byte[8192];
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(workbookBytes)))
        {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null)
            {
                entryCount++;
                if (entryCount > MAX_XLSX_ENTRIES)
                {
                    throw new ImportResourceLimitException("导入失败：XLSX内部文件数量不能超过512个");
                }
                long entryExpandedBytes = 0;
                int read;
                while ((read = zip.read(buffer)) != -1)
                {
                    entryExpandedBytes += read;
                    totalExpandedBytes += read;
                    if (entryExpandedBytes > MAX_XLSX_ENTRY_BYTES)
                    {
                        throw new ImportResourceLimitException("导入失败：XLSX内部文件解压后不能超过32MB");
                    }
                    if (totalExpandedBytes > MAX_XLSX_TOTAL_BYTES)
                    {
                        throw new ImportResourceLimitException("导入失败：XLSX解压后总大小不能超过96MB");
                    }
                }
                zip.closeEntry();
            }
        }
        catch (ImportResourceLimitException e)
        {
            throw e;
        }
        catch (IOException e)
        {
            throw new ImportResourceLimitException("导入失败：XLSX压缩包无法安全读取");
        }
    }

    /**
     * 在 WorkbookFactory 物化 XLSX 前流式统计每个工作表 XML 的坐标和物理单元格。
     * 输入：已通过 ZIP 解压体积预检的 XLSX 原始字节。
     * 输出：无。
     * 约束：只消费 ZIP 条目流，禁止构造 Workbook、Sheet、Row 或 Cell；Sheet 数量、行、列和物理单元格总数与后续工作簿边界一致。
     */
    private void validateXlsxWorksheetXml(byte[] workbookBytes)
    {
        if (!hasZipMagic(workbookBytes))
        {
            return;
        }
        Set<String> worksheetParts = resolveWorksheetParts(workbookBytes);
        XlsxWorksheetResourceCounter counter = new XlsxWorksheetResourceCounter();
        Set<String> scannedParts = new LinkedHashSet<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(workbookBytes)))
        {
            SAXParserFactory parserFactory = secureSaxParserFactory();
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null)
            {
                if (worksheetParts.contains(entry.getName()))
                {
                    counter.startWorksheet();
                    scannedParts.add(entry.getName());
                    try
                    {
                        parserFactory.newSAXParser().parse(new NonClosingInputStream(zip), counter);
                    }
                    catch (SAXException e)
                    {
                        if (counter.limitException != null)
                        {
                            throw counter.limitException;
                        }
                        throw new ImportResourceLimitException("导入失败：XLSX工作表内容无法安全读取", e);
                    }
                }
                zip.closeEntry();
            }
            if (!scannedParts.containsAll(worksheetParts))
            {
                throw new ImportResourceLimitException("导入失败：XLSX工作表关系指向的文件不存在");
            }
        }
        catch (ImportResourceLimitException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            throw new ImportResourceLimitException("导入失败：XLSX工作表内容无法安全读取", e);
        }
    }

    private SAXParserFactory secureSaxParserFactory() throws Exception
    {
        SAXParserFactory factory = SAXParserFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        return factory;
    }

    /**
     * 依据 OOXML 工作簿关系定位真实 worksheet OPC Part，避免依赖固定 ZIP 目录。
     * 输入：XLSX 原始字节。
     * 输出：与 workbook.xml 中 sheet 节点一一对应的内部 worksheet Part 名称。
     * 约束：关系 Target 必须是相对 xl/workbook.xml 的安全内部路径。
     */
    private Set<String> resolveWorksheetParts(byte[] workbookBytes)
    {
        XlsxWorkbookRelationshipResolver resolver = new XlsxWorkbookRelationshipResolver();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(workbookBytes)))
        {
            SAXParserFactory parserFactory = secureSaxParserFactory();
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null)
            {
                if ("xl/workbook.xml".equals(entry.getName()))
                {
                    parserFactory.newSAXParser().parse(new NonClosingInputStream(zip), resolver.workbookHandler());
                }
                else if ("xl/_rels/workbook.xml.rels".equals(entry.getName()))
                {
                    parserFactory.newSAXParser().parse(new NonClosingInputStream(zip), resolver.relationshipHandler());
                }
                zip.closeEntry();
            }
            return resolver.worksheetParts();
        }
        catch (ImportResourceLimitException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            throw new ImportResourceLimitException("导入失败：XLSX工作簿关系无法安全读取", e);
        }
    }

    private void validateLegacyWorkbookRecords(byte[] workbookBytes)
    {
        LegacyWorkbookResourceListener listener = new LegacyWorkbookResourceListener();
        HSSFRequest request = new HSSFRequest();
        request.addListenerForAllRecords(listener);
        try (POIFSFileSystem fileSystem = new POIFSFileSystem(new ByteArrayInputStream(workbookBytes)))
        {
            new HSSFEventFactory().processWorkbookEvents(request, fileSystem);
            listener.validateSheetCounts();
        }
        catch (ImportResourceLimitException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            throw new ImportResourceLimitException("导入失败：XLS内容无法安全读取", e);
        }
    }

    private boolean hasZipMagic(byte[] workbookBytes)
    {
        return workbookBytes.length >= 4
            && workbookBytes[0] == 'P'
            && workbookBytes[1] == 'K'
            && workbookBytes[2] == 0x03
            && workbookBytes[3] == 0x04;
    }

    private boolean hasOle2Magic(byte[] workbookBytes)
    {
        byte[] magic = {
            (byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0,
            (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1
        };
        if (workbookBytes.length < magic.length)
        {
            return false;
        }
        for (int index = 0; index < magic.length; index++)
        {
            if (workbookBytes[index] != magic[index])
            {
                return false;
            }
        }
        return true;
    }

    /**
     * 解析固定单 Sheet 模板并收集所有可定位字段错误。
     * 输入：原始工作簿字节。
     * 输出：有效草稿、错误坐标和总业务行数。
     * 约束：项目名称只读取有效厂内见证计划，部门只读取启用组织。
     */
    private ImportParseResult parseImportFile(byte[] workbookBytes)
    {
        ImportParseResult result = new ImportParseResult();
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(workbookBytes)))
        {
            validateWorkbookBounds(workbook);
            Sheet sheet = workbook.getSheet(IMPORT_SHEET_NAME);
            if (sheet == null)
            {
                throw new ServiceException("导入失败：缺少工作表“" + IMPORT_SHEET_NAME + "”，请使用标准模板");
            }
            validateImportBounds(sheet);
            ImportHeader header = findImportHeader(sheet);
            if (header == null)
            {
                throw new ServiceException("导入失败：表头必须包含" + String.join("、", IMPORT_HEADER_NAMES));
            }
            validateColumnsOutsideTemplate(sheet, header);
            Map<String, List<String>> projectsByJobNo = loadInternalProjectsByJobNo();
            Map<String, List<SysDept>> departmentsByName = loadActiveDepartmentsByName();
            for (int rowIndex = header.rowIndex + 1; rowIndex <= sheet.getLastRowNum(); rowIndex++)
            {
                Row row = sheet.getRow(rowIndex);
                if (row == null || isImportRowBlank(row, header))
                {
                    continue;
                }
                result.totalRows++;
                if (result.totalRows > MAX_IMPORT_ROWS)
                {
                    throw new ServiceException("导入失败：业务数据不能超过5000行");
                }
                ImportRowResult rowResult = parseImportRow(row, header, projectsByJobNo, departmentsByName);
                if (!rowResult.errors.isEmpty())
                {
                    result.errorCount += rowResult.errors.size();
                    for (CellError error : rowResult.errors)
                    {
                        String standardName = columnName(error.columnKey());
                        String columnName = new DataFormatter().formatCellValue(sheet.getRow(header.rowIndex)
                            .getCell(header.columns.get(error.columnKey())));
                        String reason = columnName.equals(standardName) ? error.message()
                            : columnName + "（统一名称：" + standardName + "）：" + error.message();
                        String originalValue = readText(row, header.columns.get(error.columnKey()));
                        // 响应只保留可读数量；错误文件仍标注全部字段，汇总数也不受截断影响。
                        if (result.responseErrors.size() < MAX_RESPONSE_ERRORS)
                        {
                            result.responseErrors.add(importError(sheet.getSheetName(), rowIndex + 1,
                                error.columnKey(), header.columns.get(error.columnKey()) + 1, columnName,
                                originalValue, reason, rowResult.contact.getJobNo()));
                        }
                        result.errorMarks.add(new ErrorMark(sheet.getSheetName(), rowIndex,
                            header.columns.get(error.columnKey()), header.rowIndex, header.lastColumnIndex,
                            buildErrorExplanation(columnName, originalValue, reason)));
                    }
                }
                else
                {
                    result.validRows.add(rowResult.contact);
                }
            }
            return result;
        }
        catch (ServiceException e)
        {
            throw e;
        }
        catch (ImportResourceLimitException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            if (isPoiResourceLimit(e))
            {
                throw new ImportResourceLimitException(
                    "导入失败：Excel压缩内容触发资源安全限制", e);
            }
            throw new ServiceException("导入失败：文件格式不支持或内容无法解析，请使用标准模板");
        }
    }

    /**
     * 识别 POI 在打开 OOXML 时抛出的资源安全异常。
     * 输入：WorkbookFactory 或其下游包装的异常链。
     * 输出：是否命中 POI ZIP 炸弹、单条目上限或字节数组上限。
     * 约束：仅识别明确的 POI 资源限制信号，普通文件损坏仍按模板解析失败处理。
     */
    private boolean isPoiResourceLimit(Throwable error)
    {
        Deque<Throwable> pending = new ArrayDeque<>();
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        pending.add(error);
        while (!pending.isEmpty())
        {
            Throwable current = pending.removeFirst();
            if (!visited.add(current))
            {
                continue;
            }
            String message = StringUtils.defaultString(current.getMessage()).toLowerCase(Locale.ROOT);
            if (message.contains("zip bomb detected")
                || message.contains("zipsecurefile.setmaxentrysize")
                || message.contains("zipsecurefile.setmininflateratio")
                || message.contains("ioutils.setbytearraymaxoverride")
                || message.contains("tried to allocate an array of length"))
            {
                return true;
            }
            if (current.getCause() != null)
            {
                pending.addLast(current.getCause());
            }
            Collections.addAll(pending, current.getSuppressed());
        }
        return false;
    }

    /**
     * POI 打开后检查整份工作簿，而非只检查目标 Sheet。
     * 输入：已打开工作簿。
     * 输出：无。
     * 约束：限制隐藏 Sheet 和非目标 Sheet 的稀疏维度及全工作簿物理单元格总量。
     */
    private void validateWorkbookBounds(Workbook workbook)
    {
        int businessSheetCount = 0;
        int managedSystemSheetCount = 0;
        for (Sheet sheet : workbook)
        {
            if (ExcelImportErrorFileUtils.isManagedSystemSheetName(sheet.getSheetName()))
            {
                managedSystemSheetCount++;
            }
            else
            {
                businessSheetCount++;
            }
        }
        if (workbook.getNumberOfSheets() > MAX_WORKBOOK_SHEETS
            || businessSheetCount > MAX_WORKBOOK_BUSINESS_SHEETS
            || managedSystemSheetCount > MAX_WORKBOOK_SHEETS - MAX_WORKBOOK_BUSINESS_SHEETS)
        {
            throw new ImportResourceLimitException(
                "导入失败：工作簿最多包含30个业务工作表和3个系统工作表");
        }
        int totalPhysicalCells = 0;
        for (Sheet sheet : workbook)
        {
            if (sheet.getLastRowNum() >= MAX_WORKBOOK_ROWS_PER_SHEET)
            {
                throw new ImportResourceLimitException("导入失败：工作簿单个工作表行数不能超过10000行");
            }
            for (Row row : sheet)
            {
                if (row.getLastCellNum() > MAX_WORKBOOK_COLUMNS_PER_SHEET)
                {
                    throw new ImportResourceLimitException("导入失败：工作簿单个工作表列数不能超过256列");
                }
                totalPhysicalCells += row.getPhysicalNumberOfCells();
                if (totalPhysicalCells > MAX_WORKBOOK_PHYSICAL_CELLS)
                {
                    throw new ImportResourceLimitException("导入失败：工作簿单元格数量不能超过100000个");
                }
            }
        }
    }

    /**
     * 在读取业务单元格前限制工作表维度和物理单元格总量。
     * 输入：目标工作表。
     * 输出：无。
     * 约束：拒绝通过稀疏行列放大 POI 遍历或样式处理成本的文件。
     */
    private void validateImportBounds(Sheet sheet)
    {
        if (sheet.getLastRowNum() >= MAX_IMPORT_ROWS + MAX_HEADER_SCAN_ROWS)
        {
            throw new ServiceException("导入失败：业务数据不能超过5000行");
        }
        int physicalCellCount = 0;
        for (Row row : sheet)
        {
            if (row.getLastCellNum() > MAX_IMPORT_COLUMNS)
            {
                throw new ServiceException("导入失败：工作表使用列不能超过10列");
            }
            physicalCellCount += row.getPhysicalNumberOfCells();
            if (physicalCellCount > MAX_IMPORT_CELLS)
            {
                throw new ServiceException("导入失败：工作表单元格数量超过50100个");
            }
        }
    }

    /**
     * 限制模板字段后的附加列。
     * 输入：工作表及已识别表头。
     * 输出：无。
     * 约束：仅允许错误文件重导时保留紧邻模板的“错误说明”列。
     */
    private void validateColumnsOutsideTemplate(Sheet sheet, ImportHeader header)
    {
        int templateLastColumn = header.lastColumnIndex;
        Row headerRow = sheet.getRow(header.rowIndex);
        int allowedErrorColumn = -1;
        if (headerRow != null && headerRow.getLastCellNum() > templateLastColumn + 1
            && "错误说明".equals(readText(headerRow, templateLastColumn + 1)))
        {
            allowedErrorColumn = templateLastColumn + 1;
        }
        for (Row row : sheet)
        {
            int lastColumn = row.getLastCellNum() - 1;
            for (int columnIndex = templateLastColumn + 1; columnIndex <= lastColumn; columnIndex++)
            {
                if (columnIndex != allowedErrorColumn && StringUtils.isNotBlank(readText(row, columnIndex)))
                {
                    throw new ServiceException("导入失败：模板外仅允许保留系统生成的“错误说明”列");
                }
            }
        }
    }

    /**
     * 按模板字段口径解析一行并一次收集所有可修正错误。
     * 输入：Excel 行、表头坐标以及项目和部门索引。
     * 输出：已带出项目名称的草稿，或按具体列归集的错误。
     * 约束：不在此方法写库或生成联系单编号。
     */
    private ImportRowResult parseImportRow(Row row, ImportHeader header,
        Map<String, List<String>> projectsByJobNo, Map<String, List<SysDept>> departmentsByName)
    {
        ImportRowResult result = new ImportRowResult();
        SfWorkContact contact = result.contact;
        String scope = readText(row, header.columns.get("contactScope"));
        String jobNo = readText(row, header.columns.get("jobNo"));
        String importedProjectName = readText(row, header.columns.get("projectName"));
        String category = readText(row, header.columns.get("problemCategory"));
        String subject = readText(row, header.columns.get("subject"));
        String departments = readText(row, header.columns.get("involvedDepartments"));
        String opinion = readText(row, header.columns.get("supervisionOpinion"));

        if (StringUtils.isBlank(scope))
        {
            result.addError("contactScope", "联系单范围不能为空");
        }
        else if ("厂内".equals(scope))
        {
            contact.setContactScope(FACTORY_SCOPE);
        }
        else
        {
            result.addError("contactScope", "当前导入仅支持厂内工作联系单草稿");
        }

        contact.setJobNo(jobNo);
        if (StringUtils.isBlank(jobNo))
        {
            result.addError("jobNo", "项目工号不能为空");
        }
        else if (jobNo.length() > 100)
        {
            result.addError("jobNo", "项目工号长度不能超过100个字符");
        }
        else
        {
            List<String> projectNames = projectsByJobNo.getOrDefault(jobNo, List.of());
            if (projectNames.isEmpty())
            {
                result.addError("jobNo", "项目工号不在有效厂内见证计划中");
            }
            else if (projectNames.size() == 1)
            {
                String matchedProjectName = projectNames.get(0);
                if (StringUtils.isNotBlank(importedProjectName)
                    && !matchedProjectName.equals(importedProjectName))
                {
                    result.addError("projectName", "项目名称必须精确匹配该工号的有效厂内见证计划候选");
                }
                else
                {
                    contact.setProjectName(matchedProjectName);
                }
            }
            else if (StringUtils.isBlank(importedProjectName))
            {
                result.addError("projectName", "同一项目工号存在多个项目名称，请填写项目名称进行精确匹配");
            }
            else if (!projectNames.contains(importedProjectName))
            {
                result.addError("projectName", "项目名称必须精确匹配该工号的有效厂内见证计划候选");
            }
            else
            {
                contact.setProjectName(projectNames.stream()
                    .filter(importedProjectName::equals)
                    .findFirst()
                    .orElseThrow());
            }
        }

        Integer categoryCode = PROBLEM_CATEGORIES.get(category);
        if (categoryCode == null)
        {
            result.addError("problemCategory", "问题分类只能为质量、技术、管理或其他");
        }
        contact.setProblemCategory(categoryCode);

        contact.setSubject(StringUtils.defaultIfBlank(subject,
            StringUtils.isBlank(jobNo) ? "" : "关于【" + jobNo + "】的工作联系单"));
        if (contact.getSubject().length() > 255)
        {
            result.addError("subject", "主题长度不能超过255个字符");
        }

        applyImportedDepartments(contact, departments, departmentsByName, result);
        contact.setSupervisionOpinion(opinion);
        if (StringUtils.isBlank(opinion))
        {
            result.addError("supervisionOpinion", "监造意见不能为空");
        }
        else if (opinion.length() > 4000)
        {
            result.addError("supervisionOpinion", "监造意见长度不能超过4000个字符");
        }
        contact.setFeedbackAttachmentJson("[]");
        return result;
    }

    /**
     * 将中文顿号分隔的部门名称转换为 ID 和名称快照。
     * 输入：原始部门文本与启用部门索引。
     * 输出：草稿部门快照，或定位到“涉及事业部”列的错误。
     * 约束：同名部门无法唯一识别时拒绝导入，避免绑定错误组织。
     */
    private void applyImportedDepartments(SfWorkContact contact, String text,
        Map<String, List<SysDept>> departmentsByName, ImportRowResult result)
    {
        if (StringUtils.isBlank(text))
        {
            contact.setInvolvedDeptIds(List.of());
            contact.setInvolvedDeptJson("[]");
            return;
        }
        Set<String> names = new LinkedHashSet<>();
        for (String rawName : text.split("、"))
        {
            String name = StringUtils.trimToEmpty(rawName);
            if (StringUtils.isNotBlank(name))
            {
                names.add(name);
            }
        }
        List<Long> ids = new ArrayList<>();
        List<Map<String, Object>> snapshots = new ArrayList<>();
        for (String name : names)
        {
            List<SysDept> matches = departmentsByName.getOrDefault(name, List.of());
            if (matches.isEmpty())
            {
                result.addError("involvedDepartments", "涉及事业部“" + name + "”不存在或已停用");
                continue;
            }
            if (matches.size() > 1)
            {
                result.addError("involvedDepartments", "涉及事业部“" + name + "”无法唯一识别");
                continue;
            }
            SysDept department = matches.get(0);
            ids.add(department.getDeptId());
            Map<String, Object> snapshot = new LinkedHashMap<>();
            snapshot.put("deptId", department.getDeptId());
            snapshot.put("deptName", department.getDeptName());
            snapshots.add(snapshot);
        }
        contact.setInvolvedDeptIds(ids);
        contact.setInvolvedDeptJson(JSON.toJSONString(snapshots));
    }

    private Map<String, List<String>> loadInternalProjectsByJobNo()
    {
        Map<String, List<String>> projects = new LinkedHashMap<>();
        List<SfWorkContact> options = workContactMapper.selectInternalProjectOptions(null);
        if (options == null)
        {
            return projects;
        }
        for (SfWorkContact option : options)
        {
            String jobNo = StringUtils.trimToEmpty(option.getJobNo());
            String projectName = StringUtils.trimToEmpty(option.getProjectName());
            if (StringUtils.isBlank(jobNo) || StringUtils.isBlank(projectName))
            {
                continue;
            }
            List<String> names = projects.computeIfAbsent(jobNo, ignored -> new ArrayList<>());
            if (!names.contains(projectName))
            {
                names.add(projectName);
            }
        }
        return projects;
    }

    private Map<String, List<SysDept>> loadActiveDepartmentsByName()
    {
        Map<String, List<SysDept>> departments = new LinkedHashMap<>();
        for (SysDept department : selectActiveDepartments())
        {
            String name = StringUtils.trimToEmpty(department.getDeptName());
            if (StringUtils.isNotBlank(name))
            {
                departments.computeIfAbsent(name, ignored -> new ArrayList<>()).add(department);
            }
        }
        return departments;
    }

    private ImportHeader findImportHeader(Sheet sheet)
    {
        DataFormatter formatter = new DataFormatter();
        Set<String> expectedKeys = Set.copyOf(IMPORT_HEADERS.values());
        for (int rowIndex = 0;
            rowIndex <= Math.min(sheet.getLastRowNum(), MAX_HEADER_SCAN_ROWS - 1);
            rowIndex++)
        {
            Row row = sheet.getRow(rowIndex);
            if (row == null)
            {
                continue;
            }
            ImportHeader header = new ImportHeader(rowIndex);
            for (int columnIndex = 0; columnIndex < row.getLastCellNum(); columnIndex++)
            {
                String name = normalizeHeader(formatter.formatCellValue(row.getCell(columnIndex)));
                String key = IMPORT_HEADERS.get("工号".equals(name) ? "项目工号" : name);
                if (key != null)
                {
                    if (header.columns.putIfAbsent(key, columnIndex) != null)
                    {
                        throw new ServiceException("导入表头重复：" + name);
                    }
                }
            }
            if (header.columns.keySet().containsAll(expectedKeys))
            {
                return header;
            }
        }
        return null;
    }

    private boolean isImportRowBlank(Row row, ImportHeader header)
    {
        return header.columns.values().stream().allMatch(column -> StringUtils.isBlank(readText(row, column)));
    }

    private String readText(Row row, Integer columnIndex)
    {
        if (row == null || columnIndex == null || row.getCell(columnIndex) == null)
        {
            return "";
        }
        return StringUtils.trimToEmpty(new DataFormatter().formatCellValue(row.getCell(columnIndex)));
    }

    private String normalizeHeader(String text)
    {
        return StringUtils.defaultString(text).replaceAll("\\s+", "");
    }


    private String columnName(String columnKey)
    {
        return IMPORT_HEADERS.entrySet().stream()
            .filter(entry -> entry.getValue().equals(columnKey))
            .map(Map.Entry::getKey)
            .findFirst()
            .orElse(columnKey);
    }

    private String buildErrorExplanation(String columnName, String originalValue, String reason)
    {
        String previewValue = previewText(originalValue, MAX_ERROR_VALUE_PREVIEW_LENGTH);
        String value = StringUtils.isBlank(previewValue) ? "当前值为空" : "值“" + previewValue + "”";
        return previewText(columnName + "：" + value + "，" + reason, MAX_ERROR_MESSAGE_PREVIEW_LENGTH);
    }

    private Map<String, Object> importError(String sheetName, int rowNumber, String columnKey,
        int columnIndex, String columnName, String originalValue, String message, String jobNo)
    {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("sheetName", sheetName);
        error.put("rowNumber", rowNumber);
        error.put("columnIndex", columnIndex);
        error.put("columnKey", columnKey);
        error.put("columnName", columnName);
        error.put("originalValue", previewText(originalValue, MAX_ERROR_VALUE_PREVIEW_LENGTH));
        String previewMessage = previewText(message, MAX_ERROR_MESSAGE_PREVIEW_LENGTH);
        error.put("message", previewMessage);
        error.put("reason", previewMessage);
        error.put("jobNo", previewText(jobNo, MAX_ERROR_VALUE_PREVIEW_LENGTH));
        return error;
    }

    private String previewText(String text, int maxLength)
    {
        String value = StringUtils.defaultString(text);
        if (value.length() <= maxLength)
        {
            return value;
        }
        return value.substring(0, maxLength - PREVIEW_TRUNCATED_SUFFIX.length())
            + PREVIEW_TRUNCATED_SUFFIX;
    }

    private Map<String, Object> fileError(String message)
    {
        return importError("", 0, "", 0, "", "", message, null);
    }

    private Map<String, Object> successfulImportResult(String fileName, int total)
    {
        Map<String, Object> result = importResult(fileName, total, total, 0, 0, false, "success", "导入成功");
        result.put("created", total);
        result.put("updated", 0);
        result.put("draftStatusLabel", "草稿");
        result.put("errorCount", 0);
        result.put("errors", List.of());
        return result;
    }

    /**
     * 生成原子失败结果并基于原工作簿制作错误标注文件。
     * 输入：整批统计、可展示错误和全部错误坐标。
     * 输出：success=0、skipped=0、failedCount=total 的统一结果。
     * 约束：错误文件生成失败不能掩盖原始业务错误。
     */
    private Map<String, Object> failedImportResult(String fileName, byte[] workbookBytes, int total,
        int errorCount, List<Map<String, Object>> errors, List<ErrorMark> marks, String message)
    {
        Map<String, Object> result = importResult(fileName, total, 0, total, 0, true, "failed", message);
        result.put("created", 0);
        result.put("updated", 0);
        result.put("errorCount", errorCount);
        result.put("errors", errors);
        @SuppressWarnings("unchecked")
        Map<String, Object> currentResult = (Map<String, Object>) result.get("currentResult");
        currentResult.put("errorCount", errorCount);
        long errorRowCount = marks == null ? 0 : marks.stream().filter(mark -> mark.rowIndex() >= 0)
            .map(mark -> mark.sheetName() + ":" + mark.rowIndex()).distinct().count();
        result.put("errorRowCount", errorRowCount);
        currentResult.put("errorRowCount", errorRowCount);
        currentResult.put("errors", errors);
        result.put("errorWorkbookMode", "unavailable");
        currentResult.put("errorWorkbookMode", "unavailable");
        if (workbookBytes != null && workbookBytes.length > 0)
        {
            try
            {
                String errorWorkbookMode = marks != null && !marks.isEmpty() ? "row_marked" : "file_summary";
                result.put("errorFileName", ExcelImportErrorFileUtils.markAndSave(workbookBytes, fileName, marks,
                    new ImportSummary(total, 0, total, 0, null, message,
                        expectedImportTemplate(), importCorrectionSuggestion())));
                result.put("errorWorkbookMode", errorWorkbookMode);
                currentResult.put("errorWorkbookMode", errorWorkbookMode);
            }
            catch (UtilException e)
            {
                String failureMessage = message + "；" + e.getMessage();
                result.put("message", failureMessage);
                result.put("remark", failureMessage);
                currentResult.put("message", failureMessage);
            }
        }
        return result;
    }

    private String expectedImportTemplate()
    {
        return "工作表“" + IMPORT_SHEET_NAME + "”，表头依次为："
            + String.join("、", IMPORT_HEADER_NAMES);
    }

    private String importCorrectionSuggestion()
    {
        return "请下载并使用标准模板，保留工作表名称和表头；按错误说明修正后重新上传。";
    }

    private Map<String, Object> importResult(String fileName, int total, int success, int failedCount,
        int skipped, boolean failed, String status, String message)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("fileName", fileName);
        result.put("total", total);
        result.put("success", success);
        result.put("failedCount", failedCount);
        result.put("skipped", skipped);
        result.put("failed", failed);
        result.put("status", status);
        result.put("statusLabel", failed ? "失败" : "成功");
        result.put("message", message);
        result.put("remark", message);
        Map<String, Object> currentResult = new LinkedHashMap<>();
        currentResult.put("total", total);
        currentResult.put("success", success);
        currentResult.put("failedCount", failedCount);
        currentResult.put("skipped", skipped);
        currentResult.put("failed", failed);
        currentResult.put("status", status);
        currentResult.put("statusLabel", failed ? "失败" : "成功");
        currentResult.put("message", message);
        result.put("currentResult", currentResult);
        return result;
    }

    /**
     * 锁定并校验待编辑草稿。
     * 输入：联系单主键、客户端读取详情时的版本号和当前操作人。
     * 输出：数据库中的草稿记录。
     * 约束：先锁行并严格比较版本，再检查是否已有流程实例；仅创建人可以继续编辑。
     */
    private SfWorkContact requireDraftForUpdate(Long contactId, Integer expectedRevision, String operName,
            Long currentUserId)
    {
        SfWorkContact existing = workContactMapper.selectWorkContactByIdForUpdate(contactId);
        if (existing == null)
        {
            throw new ServiceException("工作联系单不存在或已删除");
        }
        if (!isCreator(existing, operName, currentUserId))
        {
            throw new ServiceException("仅创建人可以编辑草稿");
        }
        if (expectedRevision == null || !Objects.equals(existing.getRevision(), expectedRevision))
        {
            throw new ServiceException("工作联系单已被更新，请刷新后重试");
        }
        if (workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), contactId) != null)
        {
            throw new ServiceException("工作联系单已发起流程，信息录入内容不可修改");
        }
        return existing;
    }

    /**
     * 锁定运行中联系单并校验客户端版本。
     * 输入：联系单主键和详情版本。
     * 输出：锁定的联系单。
     * 约束：流程存在性和当前节点随后从通用流程实例读取。
     */
    private SfWorkContact requireRunningContactForUpdate(Long contactId, Integer expectedRevision)
    {
        SfWorkContact existing = workContactMapper.selectWorkContactByIdForUpdate(contactId);
        if (existing == null)
        {
            throw new ServiceException("工作联系单不存在或已删除");
        }
        if (expectedRevision == null || !Objects.equals(existing.getRevision(), expectedRevision))
        {
            throw new ServiceException("工作联系单已被更新，请刷新后重试");
        }
        return existing;
    }

    /**
     * 校验当前实例仍处于本话题允许办理的节点。
     * 输入：流程实例和客户端读取到的节点序号。
     * 输出：已确认的当前节点序号。
     * 约束：只允许项目经理协调和业务部门处理，不提前办理审核节点。
     */
    private int requireProcessableNode(SysWorkflowInstance instance, Integer expectedNodeIndex)
    {
        if (instance == null)
        {
            throw new ServiceException("工作联系单尚未发起流程");
        }
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能继续办理");
        }
        if (expectedNodeIndex == null || !Objects.equals(instance.getCurrentNodeIndex(), expectedNodeIndex))
        {
            throw new ServiceException("当前任务已办理或节点已流转，请刷新后重试");
        }
        if (expectedNodeIndex < 0 || expectedNodeIndex > 3)
        {
            throw new ServiceException("当前节点不属于工作联系单四节点流程");
        }
        requireWorkContactSnapshot(instance.getConfigSnapshot());
        return expectedNodeIndex;
    }

    /** 服务端办理动作统一使用 submit，避免审批节点产生隐藏动作。 */
    private String processAction(int nodeIndex)
    {
        return "submit";
    }

    /** 校验当前用户确实持有实例当前轮次的待办。 */
    private void requireCurrentAssignee(SysWorkflowInstance instance, Long currentUserId)
    {
        boolean canOperate = workflowInstanceService.isCurrentAssignee(
                BusinessFormKey.WORK_CONTACT.code(), instance.getInstanceId(), currentUserId);
        if (!currentNodeHasAssignees(instance) && !canOperate)
        {
            throw new ServiceException("当前流程节点未配置办理人，不能提交");
        }
        if (!canOperate)
        {
            throw new ServiceException("当前用户不是" + instance.getCurrentNodeName() + "节点办理人");
        }
    }

    /** 统一校验办理、退回和终止意见，防止空意见或超长内容进入流程审计记录。 */
    private String requireOpinion(String value, String fieldName)
    {
        String opinion = StringUtils.trimToEmpty(value);
        if (StringUtils.isBlank(opinion))
        {
            throw new ServiceException(fieldName + "不能为空");
        }
        if (opinion.length() > 1000)
        {
            throw new ServiceException(fieldName + "不能超过1000字");
        }
        return opinion;
    }

    /**
     * 合并退回信息录入节点后允许再次维护的基础字段。
     * 约束：只复制信息录入分块字段，联系单编号、创建人、流程实例和业务回复附件均不接受客户端覆盖。
     */
    private void mergeInformationEntry(SfWorkContact target, SfWorkContact source)
    {
        if (source == null)
        {
            throw new ServiceException("退回信息录入后必须提交基础信息");
        }
        target.setContactScope(source.getContactScope());
        target.setJobNo(source.getJobNo());
        target.setProjectName(source.getProjectName());
        target.setSubject(source.getSubject());
        target.setProblemCategory(source.getProblemCategory());
        target.setInvolvedDeptIds(source.getInvolvedDeptIds());
        target.setInvolvedDeptHeadIds(source.getInvolvedDeptHeadIds());
        target.setDeptHeadsManuallyChanged(source.isDeptHeadsManuallyChanged());
        target.setSupervisionOpinion(source.getSupervisionOpinion());
        target.setFeedbackAttachmentJson(source.getFeedbackAttachmentJson());
        target.setRemark(source.getRemark());
    }

    /** 保存流程办理导致的版本变更，不写入独立联系单状态或办理意见。 */
    private void saveProcessingRevision(SfWorkContact contact, String operName)
    {
        contact.setRevision(contact.getRevision() + 1);
        contact.setUpdateBy(operName);
        if (workContactMapper.updateWorkContactProcessing(contact) != 1)
        {
            throw new ServiceException("工作联系单办理保存失败，请刷新后重试");
        }
    }

    /**
     * 校验服务端固定动作存在于冻结快照。
     * 输入：实例快照、当前节点和服务端动作。
     * 输出：无。
     * 约束：不回退到当前启用配置，也不接收客户端动作。
     */
    private void requireSnapshotAction(String configSnapshot, int nodeIndex, String action)
    {
        JSONArray nodes = readNodes(configSnapshot);
        JSONArray actions = nodes.getJSONObject(nodeIndex).getJSONArray("actions");
        if (actions == null || !actions.contains(action))
        {
            throw new ServiceException("工作联系单流程快照中的" + nodes.getJSONObject(nodeIndex).getString("name")
                    + "节点未配置" + action + "动作");
        }
    }

    /**
     * 规范化草稿保存字段。
     * 输入：待保存草稿。
     * 输出：已清理的草稿字段和部门、附件快照。
     * 约束：业务必填项允许为空，但已填写的项目、部门和附件仍必须有效。
     */
    private void normalizeDraftForSave(SfWorkContact contact, String operName, Long currentUserId)
    {
        normalizeDraftTextFields(contact);
        validateDraftTextLengths(contact);
        validateDraftCommonFields(contact);
        validateInternalPlanRelation(contact);
        if (StringUtils.isNotBlank(contact.getJobNo()) && StringUtils.isNotBlank(contact.getProjectName()))
        {
            validateActiveProject(contact);
        }
        normalizeAndValidateDepartments(contact);
        normalizeAndValidateAttachments(contact);
    }

    /**
     * 规范化并校验可发起或重新提交的信息录入字段。
     * 输入：待发起或节点重新提交的工作联系单。
     * 输出：已清理并通过完整业务校验的字段和附件快照。
     * 约束：所有业务必填项和有效项目均必须存在，避免绕过前端直接发起不完整草稿。
     */
    private void normalizeAndValidateDraftForSubmission(SfWorkContact contact, String operName, Long currentUserId)
    {
        validateDraftForSubmission(contact);
        normalizeAndValidateDepartments(contact);
        // 事业部仍是提交必填业务字段，仅移除它与流程办理人的关联。
        if (contact.getInvolvedDeptIds() == null || contact.getInvolvedDeptIds().isEmpty())
        {
            throw new ServiceException("请选择涉及事业部后再提交");
        }
        normalizeAndValidateAttachments(contact);
    }

    /**
     * 校验草稿能否发起或重新提交。
     * 输入：已保存的草稿或已规范化的信息录入字段。
     * 输出：无返回值。
     * 约束：仅在流程入口和信息录入重新提交时要求所有业务必填项完整。
     */
    private void validateDraftForSubmission(SfWorkContact contact)
    {
        normalizeDraftTextFields(contact);
        validateDraftTextLengths(contact);
        validateDraftCommonFields(contact);
        if (StringUtils.isBlank(contact.getSubject()))
        {
            throw new ServiceException("主题不能为空");
        }
        if (StringUtils.isBlank(contact.getSupervisionOpinion()))
        {
            throw new ServiceException("监造意见不能为空");
        }
        if (StringUtils.isBlank(contact.getJobNo()) || StringUtils.isBlank(contact.getProjectName()))
        {
            throw new ServiceException(Objects.equals(contact.getContactScope(), SUPPLIER_SCOPE)
                    ? "请选择供方见证计划项目工号" : "请选择厂内见证计划项目工号");
        }
        validateInternalPlanRelation(contact);
        validateActiveProject(contact);
    }

    /**
     * 清理可持久化的文本字段。
     * 输入：待保存、发起或重新提交的工作联系单。
     * 输出：字段中的空白字符被统一处理为空字符串。
     * 约束：空字符串满足草稿表非空列，业务必填判断由发起和重新提交路径执行。
     */
    private void normalizeDraftTextFields(SfWorkContact contact)
    {
        contact.setJobNo(StringUtils.trimToEmpty(contact.getJobNo()));
        contact.setProjectName(StringUtils.trimToEmpty(contact.getProjectName()));
        contact.setSubject(StringUtils.trimToEmpty(contact.getSubject()));
        contact.setSupervisionOpinion(StringUtils.trimToEmpty(contact.getSupervisionOpinion()));
    }

    /**
     * 校验草稿文本字段的存储长度。
     * 输入：已完成文本规范化的工作联系单。
     * 输出：无返回值。
     * 约束：保存草稿放宽必填校验时，仍保持原接口的长度边界，避免越过数据库列限制。
     */
    private void validateDraftTextLengths(SfWorkContact contact)
    {
        validateDraftTextLength(contact.getJobNo(), 100, "项目工号");
        validateDraftTextLength(contact.getProjectName(), 200, "项目名称");
        validateDraftTextLength(contact.getSubject(), 255, "主题");
        validateDraftTextLength(contact.getSupervisionOpinion(), 4000, "监造意见");
    }

    /**
     * 校验单个草稿文本字段长度。
     * 输入：字段值、最大长度和业务字段名称。
     * 输出：无返回值。
     * 约束：字段为空时允许保存草稿，超过既有列长度时拒绝持久化。
     */
    private void validateDraftTextLength(String value, int maxLength, String fieldName)
    {
        if (value.length() > maxLength)
        {
            throw new ServiceException(fieldName + "长度不能超过" + maxLength + "个字符");
        }
    }

    /**
     * 校验草稿保存、发起和重新提交共用的枚举约束。
     * 输入：已完成文本规范化的工作联系单。
     * 输出：无返回值。
     * 约束：范围仅允许厂内、供方，其他枚举约束不变。
     */
    private void validateDraftCommonFields(SfWorkContact contact)
    {
        if (!Objects.equals(contact.getContactScope(), FACTORY_SCOPE)
                && !Objects.equals(contact.getContactScope(), SUPPLIER_SCOPE))
        {
            throw new ServiceException("联系单范围只能为厂内或供方");
        }
        if (contact.getProblemCategory() == null || contact.getProblemCategory() < 0 || contact.getProblemCategory() > 3)
        {
            throw new ServiceException("问题分类只能为质量、技术、管理或其他");
        }
    }

    /**
     * 按联系单范围重新校验项目快照仍有有效来源。
     * 输入：工作联系单中的范围、项目工号和项目名称。
     * 输出：无返回值。
     * 约束：保存和发起共用同一校验，发起时不会信任草稿保存时的历史结果。
     */
    private void validateActiveProject(SfWorkContact contact)
    {
        boolean supplier = Objects.equals(contact.getContactScope(), SUPPLIER_SCOPE);
        int count = supplier
                ? workContactMapper.countActiveSupplierProject(contact.getJobNo(), contact.getProjectName())
                : workContactMapper.countActiveInternalProject(contact.getJobNo(), contact.getProjectName());
        if (StringUtils.isBlank(contact.getJobNo()) || StringUtils.isBlank(contact.getProjectName()) || count < 1)
        {
            throw new ServiceException(supplier ? "所选项目工号不在有效供方见证计划中"
                    : "所选项目工号不在有效厂内见证计划中");
        }
    }

    /**
     * 校验可选厂内计划关联。
     * 供方范围统一清空；厂内范围只比较计划实时工号与联系单工号，不比较项目名称。
     */
    private void validateInternalPlanRelation(SfWorkContact contact)
    {
        if (!Objects.equals(contact.getContactScope(), FACTORY_SCOPE))
        {
            contact.setInternalPlanId(null);
            return;
        }
        if (contact.getInternalPlanId() == null)
        {
            return;
        }
        SfInternalWitnessPlan plan = internalWitnessPlanMapper.selectInternalWitnessPlanById(contact.getInternalPlanId());
        if (plan == null)
        {
            throw new ServiceException("所选厂内见证计划不存在或已删除，请重新选择");
        }
        if (!Objects.equals(StringUtils.trimToEmpty(plan.getJobNo()), StringUtils.trimToEmpty(contact.getJobNo())))
        {
            throw new ServiceException("所选厂内见证计划工号与项目工号不一致，请重新选择");
        }
    }

    /**
     * 校验部门多选并生成名称快照。
     * 输入：前端提交的部门 ID 列表。
     * 输出：JSON 快照和去重后的部门 ID。
     * 约束：所有部门必须存在且处于启用状态。
     */
    private void normalizeAndValidateDepartments(SfWorkContact contact)
    {
        List<Long> deptIds = contact.getInvolvedDeptIds() == null ? List.of()
                : contact.getInvolvedDeptIds().stream().filter(Objects::nonNull).distinct().toList();
        if (deptIds.isEmpty())
        {
            contact.setInvolvedDeptIds(List.of());
            contact.setInvolvedDeptJson("[]");
            return;
        }
        Map<Long, SysDept> activeDepartments = selectActiveDepartments().stream()
                .collect(Collectors.toMap(SysDept::getDeptId, item -> item));
        List<Map<String, Object>> snapshots = new ArrayList<>();
        for (Long deptId : deptIds)
        {
            SysDept department = activeDepartments.get(deptId);
            if (department == null)
            {
                throw new ServiceException("涉及事业部包含不存在或已停用的部门");
            }
            Map<String, Object> snapshot = new LinkedHashMap<>();
            snapshot.put("deptId", department.getDeptId());
            snapshot.put("deptName", department.getDeptName());
            snapshots.add(snapshot);
        }
        contact.setInvolvedDeptIds(deptIds);
        contact.setInvolvedDeptJson(JSON.toJSONString(snapshots));
    }

    /**
     * 校验反馈附件元数据。
     * 输入：附件 JSON。
     * 输出：规范化后的附件 JSON。
     * 约束：允许任意上传人；文件必须位于上传目录，审计信息只取回执或已存快照。
     */
    private void normalizeAndValidateAttachments(SfWorkContact contact)
    {
        Map<String, JSONObject> attachments = attachmentSnapshotsByFileName(
                contact.getFeedbackAttachmentJson(), "反馈附件");
        SfWorkContact stored = contact.getContactId() == null ? null
                : workContactMapper.selectWorkContactById(contact.getContactId());
        Map<String, JSONObject> snapshots = stored == null ? Map.of()
                : attachmentSnapshotsByFileName(stored.getFeedbackAttachmentJson(), "反馈附件");
        List<Map<String, Object>> normalizedAttachments = new ArrayList<>();
        for (Map.Entry<String, JSONObject> entry : attachments.entrySet())
        {
            String fileName = entry.getKey();
            Path filePath = resolveAttachmentFile(fileName, "反馈附件");
            SfWorkContactAttachmentReceipt receipt = attachmentReceiptMapper.selectReceiptByFileName(fileName);
            if (receipt != null && !"0".equals(receipt.getDelFlag()))
            {
                throw new ServiceException("反馈附件已失效，请重新上传");
            }
            JSONObject snapshot = snapshots.get(fileName);
            Map<String, Object> normalized = new LinkedHashMap<>();
            if (receipt != null)
            {
                normalized.put("receiptId", receipt.getReceiptId());
                normalized.put("name", receipt.getOriginalName());
                normalized.put("uploadBy", receipt.getUploaderName());
                normalized.put("uploadTime", DateUtils.parseDateToStr(
                        DateUtils.YYYY_MM_DD_HH_MM_SS, receipt.getCreateTime()));
            }
            else
            {
                // 旧上传接口没有回执；保留数据库中的审计信息，不把本次保存人冒充为上传人。
                normalized.put("name", snapshot == null
                        ? StringUtils.defaultIfBlank(entry.getValue().getString("name"), filePath.getFileName().toString())
                        : snapshot.getString("name"));
                normalized.put("uploadBy", snapshot == null ? "" : snapshot.getString("uploadBy"));
                normalized.put("uploadTime", snapshot == null ? readAttachmentTime(filePath, "反馈附件")
                        : snapshot.getString("uploadTime"));
            }
            normalized.put("fileName", fileName);
            normalized.put("size", readAttachmentSize(filePath, "反馈附件"));
            String previewFileName = FileUploadUtils.buildPdfPreviewFileName(fileName);
            if (StringUtils.isNotBlank(previewFileName))
            {
                normalized.put("previewFileName", previewFileName);
            }
            normalizedAttachments.add(normalized);
        }
        contact.setFeedbackAttachmentJson(JSON.toJSONString(normalizedAttachments));
    }

    /**
     * 校验并生成附件服务器快照。
     * 输入：附件 JSON、操作人和业务字段名。
     * 输出：仅包含可信服务器文件信息的 JSON。
     * 约束：业务回复附件保持当前办理人的上传回执校验。
     */
    private String normalizeAttachmentJson(String value, String operName, String attachmentLabel)
    {
        return normalizeAttachmentJson(value, operName, attachmentLabel, Map.of(), null);
    }

    /**
     * 校验附件引用并保留同一已存文件的原始快照。
     * 输入：本次附件 JSON、当前操作人、字段名及已存附件快照。
     * 输出：仅包含可信服务器文件信息的 JSON。
     * 约束：既有附件不可由本次办理删除或改写，客户端仅能追加新的服务器文件引用。
     */
    private String normalizeAttachmentJson(String value, String operName, String attachmentLabel,
            Map<String, JSONObject> existingAttachments)
    {
        return normalizeAttachmentJson(value, operName, attachmentLabel, existingAttachments, null);
    }

    private String normalizeAttachmentJson(String value, String operName, String attachmentLabel,
            Map<String, JSONObject> existingAttachments, Long currentUserId)
    {
        String attachmentJson = StringUtils.trimToEmpty(value);
        List<Map<String, Object>> normalizedAttachments = new ArrayList<>();
        Set<String> knownFileNames = new LinkedHashSet<>();
        existingAttachments.forEach((fileName, attachment) ->
        {
            knownFileNames.add(fileName);
            normalizedAttachments.add(new LinkedHashMap<>(attachment));
        });
        if (StringUtils.isBlank(attachmentJson))
        {
            return JSON.toJSONString(normalizedAttachments);
        }
        JSONArray attachments;
        try
        {
            attachments = JSON.parseArray(attachmentJson);
        }
        catch (Exception e)
        {
            throw new ServiceException(attachmentLabel + "数据格式不正确");
        }
        if (attachments == null)
        {
            throw new ServiceException(attachmentLabel + "数据格式不正确");
        }
        for (Object item : attachments)
        {
            JSONObject attachment = JSON.parseObject(JSON.toJSONString(item));
            String fileName = attachment == null ? null : attachment.getString("fileName");
            if (StringUtils.isBlank(fileName))
            {
                throw new ServiceException(attachmentLabel + "信息不合法");
            }
            if (knownFileNames.contains(fileName))
            {
                continue;
            }
            Long receiptId = attachment == null ? null : attachment.getLong("receiptId");
            if (receiptId == null || currentUserId == null)
            {
                throw new ServiceException(attachmentLabel + "必须使用当前用户上传的附件");
            }
            SfWorkContactAttachmentReceipt receipt = attachmentReceiptMapper
                    .selectOwnedReceipt(receiptId, currentUserId);
            if (receipt == null)
            {
                throw new ServiceException(attachmentLabel + "不属于当前用户或已失效");
            }
            Map<String, Object> normalizedAttachment = new LinkedHashMap<>();
            normalizedAttachment.put("receiptId", receipt.getReceiptId());
            normalizedAttachment.put("name", receipt.getOriginalName());
            normalizedAttachment.put("fileName", receipt.getFileName());
            String previewFileName = FileUploadUtils.buildPdfPreviewFileName(receipt.getFileName());
            if (StringUtils.isNotBlank(previewFileName))
            {
                normalizedAttachment.put("previewFileName", previewFileName);
            }
            normalizedAttachment.put("url", receipt.getFileName());
            normalizedAttachment.put("size", receipt.getFileSize());
            normalizedAttachment.put("uploadBy", receipt.getUploaderName());
            normalizedAttachment.put("uploadTime", DateUtils.parseDateToStr(
                    DateUtils.YYYY_MM_DD_HH_MM_SS, receipt.getCreateTime()));
            normalizedAttachments.add(normalizedAttachment);
            knownFileNames.add(receipt.getFileName());
        }
        return JSON.toJSONString(normalizedAttachments);
    }

    /**
     * 以服务端持久化的文件引用为键读取附件快照。
     * 输入：已存附件 JSON 和字段名。
     * 输出：可复用的附件快照映射。
     * 约束：历史数据格式异常时拒绝办理，避免以不完整快照覆盖可追溯信息。
     */
    private Map<String, JSONObject> attachmentSnapshotsByFileName(String value, String attachmentLabel)
    {
        if (StringUtils.isBlank(value))
        {
            return Map.of();
        }
        JSONArray attachments;
        try
        {
            attachments = JSON.parseArray(value);
        }
        catch (Exception e)
        {
            throw new ServiceException(attachmentLabel + "历史数据格式不正确");
        }
        if (attachments == null)
        {
            throw new ServiceException(attachmentLabel + "历史数据格式不正确");
        }
        Map<String, JSONObject> snapshots = new LinkedHashMap<>();
        for (Object item : attachments)
        {
            JSONObject attachment = JSON.parseObject(JSON.toJSONString(item));
            String fileName = attachment == null ? null : attachment.getString("fileName");
            if (StringUtils.isBlank(fileName))
            {
                throw new ServiceException(attachmentLabel + "历史数据格式不正确");
            }
            snapshots.putIfAbsent(fileName, attachment);
        }
        return snapshots;
    }

    /**
     * 根据服务器文件引用解析反馈附件，拒绝越界路径和不存在的文件。
     *
     * @param fileName 系统上传接口返回的服务器文件引用
     * @return 已确认位于上传目录内的普通文件路径
     */
    private Path resolveAttachmentFile(String fileName, String attachmentLabel)
    {
        String relativePath = StringUtils.defaultString(FileUtils.stripPrefix(fileName)).replace('\\', '/');
        while (relativePath.startsWith("/"))
        {
            relativePath = relativePath.substring(1);
        }
        Path profileRoot = Paths.get(LiangYuConfig.getProfile()).toAbsolutePath().normalize();
        Path uploadRoot = Paths.get(LiangYuConfig.getUploadPath()).toAbsolutePath().normalize();
        Path filePath = profileRoot.resolve(relativePath.replace("/", File.separator)).normalize();
        if (!filePath.startsWith(uploadRoot))
        {
            throw new ServiceException(attachmentLabel + "服务器文件不存在或路径非法");
        }
        try
        {
            Path realUploadRoot = uploadRoot.toRealPath();
            Path realFilePath = filePath.toRealPath();
            if (!realFilePath.startsWith(realUploadRoot)
                || !Files.isRegularFile(realFilePath, LinkOption.NOFOLLOW_LINKS))
            {
                throw new ServiceException(attachmentLabel + "服务器文件不存在或路径非法");
            }
            return realFilePath;
        }
        catch (IOException e)
        {
            throw new ServiceException(attachmentLabel + "服务器文件不存在或路径非法");
        }
    }

    /**
     * 读取服务器附件真实大小，避免持久化客户端可伪造的数值。
     *
     * @param filePath 已校验的服务器附件路径
     * @return 附件字节数
     */
    private long readAttachmentSize(Path filePath, String attachmentLabel)
    {
        try
        {
            return Files.size(filePath);
        }
        catch (IOException e)
        {
            throw new ServiceException(attachmentLabel + "服务器文件无法读取");
        }
    }

    /**
     * 读取服务器附件最后修改时间，作为附件快照的可追溯上传时间。
     *
     * @param filePath 已校验的服务器附件路径
     * @return 格式化后的服务器文件时间
     */
    private String readAttachmentTime(Path filePath, String attachmentLabel)
    {
        try
        {
            Date modifiedTime = new Date(Files.getLastModifiedTime(filePath).toMillis());
            return DateUtils.parseDateToStr(DateUtils.YYYY_MM_DD_HH_MM_SS, modifiedTime);
        }
        catch (IOException e)
        {
            throw new ServiceException(attachmentLabel + "服务器文件无法读取");
        }
    }

    /**
     * 将启用部门转换为前端选项。
     * 输入：组织架构部门。
     * 输出：标签和值组成的选项列表。
     * 约束：不包含停用部门。
     */
    private List<Map<String, Object>> selectActiveDepartmentOptions()
    {
        return selectActiveDepartments().stream().map(item -> option(item.getDeptName(), item.getDeptId())).toList();
    }

    /**
     * 查询组织架构中的启用部门。
     * 输入：无。
     * 输出：启用部门列表。
     * 约束：状态非 0 的部门不得参与选择和校验。
     */
    private List<SysDept> selectActiveDepartments()
    {
        return deptMapper.selectDeptList(new SysDept()).stream()
                .filter(item -> "0".equals(item.getStatus())).toList();
    }

    /**
     * 设置草稿列表和详情的推导展示字段。
     * 输入：草稿记录和当前用户名。
     * 输出：当前节点、流程状态和编辑权限。
     * 约束：一期固定推导为“信息录入 / 草稿”。
     */
    private void fillListDisplay(SfWorkContact contact)
    {
        contact.setInvolvedDeptIds(readDepartmentIds(contact.getInvolvedDeptJson()));
        if (contact.getWorkflowInstanceId() == null)
        {
            contact.setCurrentNode("信息录入");
            contact.setWorkflowStatus("草稿");
            contact.setCanOperate(false);
        }
    }

    /**
     * 按业务主键读取流程实例并组装详情权限。
     * 输入：联系单、当前用户名和用户ID。
     * 输出：流程节点快照、当前节点、展示状态及可编辑性。
     * 约束：草稿使用当前已发布快照预览，已发起单据只使用实例冻结快照。
     */
    private void fillWorkflowDisplay(SfWorkContact contact, String currentUsername, Long currentUserId)
    {
        contact.setInvolvedDeptIds(readDepartmentIds(contact.getInvolvedDeptJson()));
        contact.setBusinessReplyAttachmentJson(withUploaderNickNames(contact.getBusinessReplyAttachmentJson()));
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), contact.getContactId());
        if (instance == null)
        {
            contact.setCurrentNode("信息录入");
            contact.setWorkflowStatus("草稿");
            boolean isCreator = isCreator(contact, currentUsername, currentUserId);
            String workflowSnapshot = enabledWorkflowSnapshotOrEmpty();
            contact.setCanEdit(isCreator);
            contact.setCanOperate(false);
            contact.setDqtCreatedSource(dqtUploadRecordMapper.countCreatedContactSource(contact.getContactId()) > 0);
            contact.setCanStart(isCreator && (!firstNodeHasAssignees(workflowSnapshot)
                    || workflowInstanceService.isFirstNodeAssignee(BusinessFormKey.WORK_CONTACT.code(), currentUserId)));
            contact.setCanTerminate(false);
            contact.setCanWithdraw(false);
            contact.setWorkflowTaskHistory(List.of());
            contact.setDeptHeadNotices(List.of());
            contact.setWorkflowNodes(workflowNodes(workflowSnapshot));
            return;
        }
        contact.setWorkflowInstanceId(instance.getInstanceId());
        contact.setCurrentNodeIndex(instance.getCurrentNodeIndex());
        contact.setCurrentNodeCode(instance.getCurrentNodeCode());
        contact.setCurrentNodeType(instance.getCurrentNodeType());
        contact.setCurrentNode(instance.getCurrentNodeName());
        contact.setCurrentAssigneeName(instance.getCurrentAssigneeName());
        contact.setInstanceStatus(instance.getInstanceStatus());
        contact.setWorkflowStatus(workflowStatus(instance));
        contact.setWorkflowNodes(workflowNodes(instance.getConfigSnapshot()));
        List<SysWorkflowTask> taskHistory = workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId());
        contact.setWorkflowTaskHistory(taskHistory);
        contact.setDeptHeadNotices(extractDeptHeadNotices(taskHistory));
        boolean canOperate = Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus())
                && workflowInstanceService.isCurrentAssignee(
                        BusinessFormKey.WORK_CONTACT.code(), instance.getInstanceId(), currentUserId);
        contact.setCanOperate(canOperate);
        contact.setCanEdit(canOperate);
        contact.setCanStart(false);
        contact.setCanTerminate(isMiddleWorkflowNode(instance)
                && workflowInstanceService.isWorkflowManager(BusinessFormKey.WORK_CONTACT.code(), currentUserId));
        contact.setCanWithdraw(workflowInstanceService.canWithdrawWorkflowInstance(
                instance.getInstanceId(), currentUserId));
    }

    /**
     * 第1节点成功提交后，为涉及事业部的已激活正部长写入只读通知任务（触发站内与异步邮件通知）。
     * 已收到本工作联系单该通知的人员按 userId 幂等跳过，退回重提更换事业部时仅向新负责人补发；无人或未激活不阻断提交。
     */
    private void notifyInvolvedDepartmentHeads(SfWorkContact contact, SysWorkflowInstance beforeAdvance,
            SysWorkflowInstance afterAdvance, Integer submittedRound, String submittedNodeCode,
            String submittedNodeName)
    {
        if (contact == null || workflowPostMapper == null || workflowTaskMapper == null)
        {
            return;
        }
        Long instanceId = afterAdvance != null && afterAdvance.getInstanceId() != null
                ? afterAdvance.getInstanceId()
                : (beforeAdvance == null ? null : beforeAdvance.getInstanceId());
        if (instanceId == null)
        {
            return;
        }
        Map<Long, UserSummary> recipients = new LinkedHashMap<>();
        List<UserSummary> selected;
        if (contact.getInvolvedDeptHeadJson() == null)
        {
            List<Long> deptIds = contact.getInvolvedDeptIds();
            if (deptIds == null || deptIds.isEmpty())
            {
                deptIds = readDepartmentIds(contact.getInvolvedDeptJson());
            }
            Map<Long, UserSummary> defaults = new LinkedHashMap<>();
            for (Long deptId : deptIds)
            {
                WorkContactDeptHeadPreview preview = previewDeptHeadNotification(deptId);
                if (preview != null)
                {
                    if (preview.getActiveUsers() != null)
                    {
                        preview.getActiveUsers().forEach(user -> defaults.putIfAbsent(user.getUserId(), user));
                    }
                    if (preview.getInactiveUsers() != null)
                    {
                        preview.getInactiveUsers().forEach(user -> defaults.putIfAbsent(user.getUserId(), user));
                    }
                }
            }
            selected = new ArrayList<>(defaults.values());
            contact.setInvolvedDeptHeadJson(headSnapshot(selected));
            workContactMapper.updateDeptHeadSnapshot(contact);
        }
        else
        {
            selected = currentHeads(snapshotIds(contact.getInvolvedDeptHeadJson()));
        }
        selected.stream().filter(SfWorkContactServiceImpl::isActiveHead)
                .forEach(user -> recipients.put(user.getUserId(), user));
        if (recipients.isEmpty())
        {
            return;
        }
        List<SysWorkflowTask> existingNotices = workflowTaskMapper.selectWorkflowNoticesByAction(
                instanceId, WorkflowTaskRecordType.CC_NOTICE.getCode(), DEPT_HEAD_NOTICE_ACTION_CODE);
        Set<Long> notifiedUserIds = new HashSet<>();
        if (existingNotices != null)
        {
            for (SysWorkflowTask existing : existingNotices)
            {
                if (existing != null && existing.getAssigneeUserId() != null)
                {
                    notifiedUserIds.add(existing.getAssigneeUserId());
                }
            }
        }
        int round = submittedRound != null && submittedRound > 0 ? submittedRound : 1;
        String nodeCode = StringUtils.defaultIfBlank(submittedNodeCode, "stage1_info");
        String nodeName = StringUtils.defaultIfBlank(submittedNodeName, "信息录入");
        String subjectRemark = truncateRemark(contact.getSubject());
        List<SysWorkflowTask> tasks = new ArrayList<>();
        for (WorkContactDeptHeadPreview.UserSummary recipient : recipients.values())
        {
            if (!notifiedUserIds.add(recipient.getUserId()))
            {
                continue;
            }
            SysWorkflowTask task = new SysWorkflowTask();
            task.setInstanceId(instanceId);
            task.setRecordType(WorkflowTaskRecordType.CC_NOTICE.getCode());
            task.setNodeRound(round);
            task.setNodeIndex(0);
            task.setNodeCode(nodeCode);
            task.setNodeName(nodeName);
            task.setSignMode(WorkflowSignMode.OR_SIGN.getCode());
            task.setAssigneeUserId(recipient.getUserId());
            task.setAssigneeUserName(StringUtils.defaultIfBlank(recipient.getNickName(),
                    StringUtils.defaultIfBlank(recipient.getUserName(), String.valueOf(recipient.getUserId()))));
            task.setTaskStatus(WorkflowTaskStatus.PENDING.getCode());
            task.setActionCode(DEPT_HEAD_NOTICE_ACTION_CODE);
            task.setFormKey(BusinessFormKey.WORK_CONTACT.code());
            task.setNotifyStatus(1);
            task.setNoticeEnabled(1);
            task.setRemark(subjectRemark);
            task.setDelFlag("0");
            tasks.add(task);
        }
        if (!tasks.isEmpty())
        {
            workflowTaskMapper.insertWorkflowTasks(tasks);
        }
    }

    /** 从任务历史提取已发出的事业部负责人通知快照，按稳定用户 ID 去重供详情只读态展示。 */
    private List<WorkContactDeptHeadPreview.UserSummary> extractDeptHeadNotices(List<SysWorkflowTask> taskHistory)
    {
        if (taskHistory == null || taskHistory.isEmpty())
        {
            return List.of();
        }
        Map<Long, WorkContactDeptHeadPreview.UserSummary> notices = new LinkedHashMap<>();
        for (SysWorkflowTask task : taskHistory)
        {
            if (task == null || task.getAssigneeUserId() == null)
            {
                continue;
            }
            if (!Integer.valueOf(WorkflowTaskRecordType.CC_NOTICE.getCode()).equals(task.getRecordType())
                    || !DEPT_HEAD_NOTICE_ACTION_CODE.equals(task.getActionCode()))
            {
                continue;
            }
            String displayName = StringUtils.defaultIfBlank(StringUtils.trimToNull(task.getAssigneeUserName()),
                    String.valueOf(task.getAssigneeUserId()));
            notices.putIfAbsent(task.getAssigneeUserId(),
                    new WorkContactDeptHeadPreview.UserSummary(task.getAssigneeUserId(), "", displayName));
        }
        return new ArrayList<>(notices.values());
    }

    private String truncateRemark(String text)
    {
        String value = StringUtils.trimToEmpty(text);
        if (value.length() <= WORKFLOW_TASK_REMARK_MAX_LENGTH)
        {
            return value;
        }
        return value.substring(0, WORKFLOW_TASK_REMARK_MAX_LENGTH);
    }

    /** 用户ID优先；仅为未迁移存量数据保留账号比较。 */
    private boolean isCreator(SfWorkContact contact, String currentUsername, Long currentUserId)
    {
        if (contact.getCreateUserId() != null || currentUserId != null)
        {
            return Objects.equals(contact.getCreateUserId(), currentUserId);
        }
        return Objects.equals(contact.getCreateBy(), currentUsername);
    }

    /** 详情、流程历史和后续单记录读取入口共用的行级权限断言。 */
    private void assertVisible(Long contactId, String currentUsername, Long currentUserId)
    {
        if (workContactMapper.countVisibleWorkContact(contactId, currentUsername, currentUserId,
                SecurityUtils.isAdmin(currentUserId),
                Map.of("visibleWorkflowRecordTypes", WorkflowTaskRecordType.visibleRecordTypes())) < 1)
        {
            throw new ServiceException("无权查看该工作联系单");
        }
    }

    /**
     * 校验实例快照仍映射四个固定业务分块。
     * 输入：实例冻结的配置 JSON。
     * 输出：无返回值。
     * 约束：兼容历史四业务节点快照和末尾带唯一结束节点的当前快照，不能移除或改序业务分块。
     */
    private void requireWorkContactSnapshot(String configSnapshot)
    {
        JSONArray businessNodes = workContactBusinessNodes(readNodes(configSnapshot));
        String[] sections = { "stage1_info", "stage2_pm", "stage3_biz", "stage4_audit" };
        if (businessNodes.size() != sections.length)
        {
            throw new ServiceException("工作联系单流程配置必须恰好包含四个业务节点");
        }
        for (int i = 0; i < sections.length; i++)
        {
            JSONArray sectionKeys = businessNodes.getJSONObject(i).getJSONArray("sectionKeys");
            if (sectionKeys == null || sectionKeys.size() != 1
                    || !Objects.equals(sectionKeys.getString(0), sections[i]))
            {
                throw new ServiceException("工作联系单流程第" + (i + 1)
                        + "节点只能映射「" + sections[i] + "」业务分块");
            }
        }
        JSONObject firstNode = businessNodes.getJSONObject(0);
        Integer signMode = firstNode.getInteger("signMode");
        if (signMode != null && signMode != WorkflowSignMode.OR_SIGN.getCode())
        {
            throw new ServiceException("工作联系单流程首节点必须使用系统默认、或签或单人办理");
        }
        JSONArray actions = firstNode.getJSONArray("actions");
        if (actions == null || !actions.contains("submit"))
        {
            throw new ServiceException("工作联系单流程首节点必须配置提交动作");
        }
    }

    /**
     * 提取工作联系单业务节点并校验结束节点位置。
     * 输入：实例快照中的完整节点数组。
     * 输出：保持原顺序的非结束业务节点数组。
     * 约束：不改写冻结快照；结束节点可省略，存在时只能唯一且位于末尾。
     */
    private JSONArray workContactBusinessNodes(JSONArray nodes)
    {
        JSONArray businessNodes = new JSONArray();
        boolean endNodeSeen = false;
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (!isEndWorkflowNode(node))
            {
                businessNodes.add(node);
                continue;
            }
            if (endNodeSeen || i != nodes.size() - 1)
            {
                throw new ServiceException("工作联系单流程结束节点只能配置一个且必须位于最后");
            }
            endNodeSeen = true;
        }
        return businessNodes;
    }

    /**
     * 按统一节点类型编码识别流程结束节点。
     * 输入：流程快照节点。
     * 输出：节点类型是否为 END。
     * 约束：未知类型按非结束节点处理，后续业务节点契约继续负责拦截。
     */
    private boolean isEndWorkflowNode(JSONObject node)
    {
        try
        {
            return node != null && WorkflowNodeType.END == WorkflowNodeType.fromValue(node.get("type"));
        }
        catch (IllegalArgumentException e)
        {
            return false;
        }
    }

    /** 将实例状态映射为联系单展示状态，不写入业务表。 */
    private String workflowStatus(SysWorkflowInstance instance)
    {
        Integer status = instance == null ? null : instance.getInstanceStatus();
        if (isRunningFirstNode(instance))
        {
            return SfWorkContactWorkflowStatus.DRAFT.getLabel();
        }
        if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(status))
        {
            return SfWorkContactWorkflowStatus.CLOSED.getLabel();
        }
        if (Integer.valueOf(WorkflowInstanceStatus.TERMINATED.getCode()).equals(status)
                || Integer.valueOf(WorkflowInstanceStatus.CANCELLED.getCode()).equals(status))
        {
            return SfWorkContactWorkflowStatus.TERMINATED.getLabel();
        }
        return SfWorkContactWorkflowStatus.PROCESSING.getLabel();
    }

    private boolean isRunningFirstNode(SysWorkflowInstance instance)
    {
        return instance != null
                && Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus())
                && (instance.getCurrentNodeIndex() == null || instance.getCurrentNodeIndex() <= 0);
    }

    /** 将工作联系单列表行转换为稳定的归档导出行。 */
    private SfWorkContactExportVo toExportRow(SfWorkContact contact)
    {
        SfWorkContactExportVo row = new SfWorkContactExportVo();
        row.setContactNo(contact.getContactNo());
        row.setSubject(contact.getSubject());
        row.setContactScope(Objects.equals(contact.getContactScope(), FACTORY_SCOPE) ? "厂内" : "供方");
        row.setJobNo(contact.getJobNo());
        row.setProjectName(contact.getProjectName());
        row.setProblemCategory(problemCategoryName(contact.getProblemCategory()));
        row.setCurrentNode(contact.getCurrentNode());
        row.setWorkflowStatus(contact.getWorkflowStatus());
        row.setCreateBy(contact.getCreateBy());
        row.setCreateTime(contact.getCreateTime());
        return row;
    }

    /** 映射问题分类编码为页面和导出统一使用的中文名称。 */
    private String problemCategoryName(Integer category)
    {
        if (category == null)
        {
            return "";
        }
        return switch (category)
        {
            case 0 -> "质量";
            case 1 -> "技术";
            case 2 -> "管理";
            default -> "其他";
        };
    }

    /** 判断流程实例是否已进入终态，以决定流程日志展示结束时间。 */
    private boolean isEndedInstance(SysWorkflowInstance instance)
    {
        return Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus())
                || Integer.valueOf(WorkflowInstanceStatus.TERMINATED.getCode()).equals(instance.getInstanceStatus())
                || Integer.valueOf(WorkflowInstanceStatus.CANCELLED.getCode()).equals(instance.getInstanceStatus());
    }

    /** 生成流程日志弹窗使用的节点轮次投影。 */
    private JSONObject workflowHistoryRound(SysWorkflowTask task)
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

    /** 生成流程日志弹窗使用的任务投影，避免向页面透出内部持久化字段。 */
    private JSONObject workflowHistoryTask(SysWorkflowTask task)
    {
        JSONObject item = new JSONObject();
        item.put("taskId", task.getTaskId());
        item.put("recordType", task.getRecordType());
        item.put("assigneeUserId", task.getAssigneeUserId());
        item.put("assigneeUserName", task.getAssigneeUserName());
        item.put("assigneeRoleId", task.getAssigneeRoleId());
        item.put("assigneeRoleName", task.getAssigneeRoleName());
        item.put("taskStatus", task.getTaskStatus());
        item.put("actionCode", task.getActionCode());
        item.put("opinion", task.getOpinion());
        item.put("toNodeCode", task.getToNodeCode());
        item.put("toNodeName", task.getToNodeName());
        item.put("operateTime", task.getOperateTime());
        item.put("remark", task.getRemark());
        return item;
    }

    /** 从配置或实例快照读取流程节点。 */
    private JSONArray readNodes(String configSnapshot)
    {
        JSONObject root = JSON.parseObject(StringUtils.defaultIfBlank(configSnapshot, "{}"));
        JSONArray nodes = root == null ? null : root.getJSONArray("nodes");
        return nodes == null ? new JSONArray() : nodes;
    }

    private boolean firstNodeHasAssignees(String configSnapshot)
    {
        JSONArray nodes = readNodes(configSnapshot);
        return !nodes.isEmpty() && nodeHasAssignees(nodes.getJSONObject(0));
    }

    private boolean currentNodeHasAssignees(SysWorkflowInstance instance)
    {
        // 已启动流程的后续节点缺办理人时，业务层先给出明确配置错误。
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        return index < 0 || index >= nodes.size() || nodeHasAssignees(nodes.getJSONObject(index));
    }

    private boolean nodeHasAssignees(JSONObject node)
    {
        // 所有人虽不保存具体名单，仍须校验菜单流程按钮资格，不能视作无限制发起。
        if (node != null && node.get("operatorStrategy") != null
                && WorkflowOperatorStrategy.fromValue(node.get("operatorStrategy")) == WorkflowOperatorStrategy.ALL) return true;
        JSONArray assignees = node == null ? null : node.getJSONArray("assignees");
        return assignees != null && !assignees.isEmpty();
    }

    /**
     * 生成前端流程节点视图。
     * 输入：配置或实例中的节点快照。
     * 输出：仅包含节点展示和业务分块映射的数据。
     * 约束：不向业务页面暴露办理人规则原始配置。
     */
    private JSONArray workflowNodes(String configSnapshot)
    {
        JSONArray nodes = readNodes(configSnapshot);
        JSONArray result = new JSONArray();
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject source = nodes.getJSONObject(i);
            JSONObject node = new JSONObject();
            node.put("nodeCode", StringUtils.defaultIfBlank(
                    StringUtils.upperCase(source.getString("nodeCode")), "NODE_" + (i + 1)));
            node.put("name", StringUtils.trimToEmpty(source.getString("name")));
            node.put("type", source.get("type"));
            node.put("role", StringUtils.trimToEmpty(source.getString("role")));
            node.put("sectionKeys", source.getJSONArray("sectionKeys"));
            node.put("actions", source.getJSONArray("actions"));
            node.put("allowReject", WorkflowNodeActions.canReject(nodes, i));
            node.put("submitButtonText", StringUtils.trimToEmpty(source.getString("submitButtonText")));
            node.put("rollbackRule", source.get("rollbackRule"));
            node.put("stage", i + 1);
            result.add(node);
        }
        return result;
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

    private String enabledWorkflowSnapshotOrEmpty()
    {
        try
        {
            return workflowInstanceService.ensureEnabledWorkflowSnapshot(
                    BusinessFormKey.WORK_CONTACT.code(), null).getConfigSnapshot();
        }
        catch (ServiceException ignored)
        {
            // 查询停用流程时保留业务数据，流程节点按空配置展示。
            return "{}";
        }
    }

    /**
     * 为详情展示补充附件实际上传人昵称。
     * 输入：持久化的附件快照 JSON，uploadBy 为上传人账号。
     * 输出：每个附件追加 uploadByName（昵称为空回退账号）的 JSON，仅用于响应，不回写数据库。
     * 约束：快照格式异常时原样返回，不阻断查看；办理时附件以库内快照为准，客户端回传的该字段不会被采信。
     */
    private String withUploaderNickNames(String attachmentJson)
    {
        if (StringUtils.isBlank(attachmentJson))
        {
            return attachmentJson;
        }
        JSONArray attachments;
        try
        {
            attachments = JSON.parseArray(attachmentJson);
        }
        catch (Exception e)
        {
            return attachmentJson;
        }
        if (attachments == null || attachments.isEmpty())
        {
            return attachmentJson;
        }
        Map<String, String> nickNames = new HashMap<>();
        for (int i = 0; i < attachments.size(); i++)
        {
            JSONObject attachment = attachments.getJSONObject(i);
            String uploadBy = attachment == null ? "" : StringUtils.trimToEmpty(attachment.getString("uploadBy"));
            if (StringUtils.isBlank(uploadBy))
            {
                continue;
            }
            attachment.put("uploadByName", nickNames.computeIfAbsent(uploadBy, account ->
            {
                SysUser user = auditUserMapper.selectUserByUserName(account);
                return user == null ? account : StringUtils.defaultIfBlank(user.getNickName(), account);
            }));
        }
        return attachments.toJSONString();
    }

    /**
     * 从部门快照 JSON 恢复多选部门 ID。
     * 输入：持久化的部门快照。
     * 输出：部门 ID 列表。
     * 约束：历史快照格式异常时仅返回空列表，不阻断查看。
     */
    private List<Long> readDepartmentIds(String involvedDeptJson)
    {
        if (StringUtils.isBlank(involvedDeptJson))
        {
            return List.of();
        }
        try
        {
            return JSON.parseArray(involvedDeptJson).stream()
                    .map(item -> JSON.parseObject(JSON.toJSONString(item)).getLong("deptId"))
                    .filter(Objects::nonNull).toList();
        }
        catch (Exception e)
        {
            return List.of();
        }
    }

    /**
     * 创建前端下拉选项。
     * 输入：显示文本和值。
     * 输出：包含 label 和 value 的映射。
     * 约束：保持插入顺序，便于接口序列化稳定。
     */
    private Map<String, Object> option(String label, Object value)
    {
        Map<String, Object> option = new LinkedHashMap<>();
        option.put("label", label);
        option.put("value", value);
        return option;
    }

    /**
     * 导入表头坐标。
     * 约束：行列索引均使用 POI 零基坐标。
     */
    private static class ImportHeader
    {
        private final int rowIndex;

        private final int lastColumnIndex;

        private final Map<String, Integer> columns = new LinkedHashMap<>();

        private ImportHeader(int rowIndex)
        {
            this.rowIndex = rowIndex;
            this.lastColumnIndex = IMPORT_HEADER_NAMES.size() - 1;
        }
    }

    /**
     * 整份导入文件的内存校验结果。
     * 约束：只有 errorCount 为零时 validRows 才允许进入写库阶段。
     */
    private static class ImportParseResult
    {
        private int totalRows;

        private int errorCount;

        private final List<SfWorkContact> validRows = new ArrayList<>();

        private final List<Map<String, Object>> responseErrors = new ArrayList<>();

        private final List<ErrorMark> errorMarks = new ArrayList<>();
    }

    /**
     * 单行草稿解析结果。
     * 约束：同一字段同一原因只记录一次。
     */
    private static class ImportRowResult
    {
        private final SfWorkContact contact = new SfWorkContact();

        private final List<CellError> errors = new ArrayList<>();

        private void addError(String columnKey, String message)
        {
            CellError error = new CellError(columnKey, message);
            if (!errors.contains(error))
            {
                errors.add(error);
            }
        }
    }

    private record CellError(String columnKey, String message)
    {
    }

    /**
     * 导入文件资源边界异常。
     * 约束：调用方识别该异常后不得把原始文件交给错误文件生成器再次打开。
     */
    private static class ImportResourceLimitException extends RuntimeException
    {
        private static final long serialVersionUID = 1L;

        private ImportResourceLimitException(String message)
        {
            super(message);
        }

        private ImportResourceLimitException(String message, Throwable cause)
        {
            super(message, cause);
        }
    }

    /**
     * HSSF 事件流资源计数器。
     * 约束：只读取记录头和坐标，不创建 Workbook、Sheet、Row 或 Cell 对象。
     */
    /** 让 SAX 解析器结束当前 ZIP 条目时不关闭复用的 ZipInputStream。 */
    private static class NonClosingInputStream extends FilterInputStream
    {
        private NonClosingInputStream(InputStream input)
        {
            super(input);
        }

        @Override
        public void close()
        {
            // ZIP 条目由外层统一关闭，避免 SAX 关闭整个压缩流。
        }
    }

    /**
     * XLSX workbook.xml 与 workbook.rels 的流式关系解析器。
     * 约束：只接受内部 worksheet 关系，关系目标必须是相对 xl/workbook.xml 的规范 OPC Part 路径。
     */
    private static class XlsxWorkbookRelationshipResolver
    {
        private static final String WORKSHEET_RELATIONSHIP =
            "http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet";

        private static final String STRICT_WORKSHEET_RELATIONSHIP =
            "http://purl.oclc.org/ooxml/officeDocument/relationships/worksheet";

        private static final String OFFICE_DOCUMENT_RELATIONSHIPS_NAMESPACE =
            "http://schemas.openxmlformats.org/officeDocument/2006/relationships";

        private static final String STRICT_OFFICE_DOCUMENT_RELATIONSHIPS_NAMESPACE =
            "http://purl.oclc.org/ooxml/officeDocument/relationships";

        private final List<String> worksheetRelationshipIds = new ArrayList<>();

        private final Map<String, String> worksheetTargetsByRelationshipId = new LinkedHashMap<>();

        private boolean workbookRead;

        private boolean relationshipsRead;

        private int worksheetRelationshipCount;

        private DefaultHandler workbookHandler()
        {
            return new DefaultHandler()
            {
                @Override
                public void startDocument()
                {
                    workbookRead = true;
                }

                @Override
                public void startElement(String uri, String localName, String qName, Attributes attributes)
                {
                    if (!"sheet".equals(elementName(localName, qName)))
                    {
                        return;
                    }
                    String relationshipId = relationshipIdAttributeValue(attributes);
                    if (StringUtils.isBlank(relationshipId))
                    {
                        throw new ImportResourceLimitException("导入失败：XLSX工作表关系不合法");
                    }
                    worksheetRelationshipIds.add(relationshipId);
                    if (worksheetRelationshipIds.size() > MAX_WORKBOOK_SHEETS)
                    {
                        throw new ImportResourceLimitException("导入失败：XLSX工作表数量不能超过33个");
                    }
                }
            };
        }

        private DefaultHandler relationshipHandler()
        {
            return new DefaultHandler()
            {
                @Override
                public void startDocument()
                {
                    relationshipsRead = true;
                }

                @Override
                public void startElement(String uri, String localName, String qName, Attributes attributes)
                {
                    if (!"Relationship".equals(elementName(localName, qName)))
                    {
                        return;
                    }
                    String type = unqualifiedAttributeValue(attributes, "Type");
                    if (!WORKSHEET_RELATIONSHIP.equals(type) && !STRICT_WORKSHEET_RELATIONSHIP.equals(type))
                    {
                        return;
                    }
                    worksheetRelationshipCount++;
                    if (worksheetRelationshipCount > MAX_WORKBOOK_SHEETS)
                    {
                        throw new ImportResourceLimitException("导入失败：XLSX工作表数量不能超过33个");
                    }
                    String relationshipId = unqualifiedAttributeValue(attributes, "Id");
                    String target = unqualifiedAttributeValue(attributes, "Target");
                    String targetMode = unqualifiedAttributeValue(attributes, "TargetMode");
                    if (StringUtils.isBlank(relationshipId) || "External".equalsIgnoreCase(targetMode))
                    {
                        throw new ImportResourceLimitException("导入失败：XLSX工作表关系不合法");
                    }
                    String targetPart = worksheetTargetPart(target);
                    if (worksheetTargetsByRelationshipId.putIfAbsent(relationshipId, targetPart) != null)
                    {
                        throw new ImportResourceLimitException("导入失败：XLSX工作表关系重复");
                    }
                }
            };
        }

        private Set<String> worksheetParts()
        {
            if (!workbookRead || !relationshipsRead)
            {
                throw new ImportResourceLimitException("导入失败：XLSX工作簿关系文件缺失");
            }
            Set<String> worksheetParts = new LinkedHashSet<>();
            for (String relationshipId : worksheetRelationshipIds)
            {
                String target = worksheetTargetsByRelationshipId.get(relationshipId);
                if (target == null)
                {
                    throw new ImportResourceLimitException("导入失败：XLSX工作表关系不合法");
                }
                worksheetParts.add(target);
            }
            worksheetParts.addAll(worksheetTargetsByRelationshipId.values());
            return worksheetParts;
        }

        private static String worksheetTargetPart(String target)
        {
            if (StringUtils.isBlank(target) || target.startsWith("/") || target.contains("\\")
                || target.contains("..") || target.contains("//") || target.contains(":")
                || target.contains("?") || target.contains("#"))
            {
                throw new ImportResourceLimitException("导入失败：XLSX工作表关系目标不合法");
            }
            return "xl/" + target;
        }

        private static String relationshipIdAttributeValue(Attributes attributes)
        {
            for (int index = 0; index < attributes.getLength(); index++)
            {
                String namespace = attributes.getURI(index);
                if ((OFFICE_DOCUMENT_RELATIONSHIPS_NAMESPACE.equals(namespace)
                    || STRICT_OFFICE_DOCUMENT_RELATIONSHIPS_NAMESPACE.equals(namespace))
                    && "id".equals(attributes.getLocalName(index)))
                {
                    return attributes.getValue(index);
                }
            }
            return null;
        }

        private static String unqualifiedAttributeValue(Attributes attributes, String expectedName)
        {
            for (int index = 0; index < attributes.getLength(); index++)
            {
                if (StringUtils.isBlank(attributes.getURI(index)) && expectedName.equals(attributes.getQName(index)))
                {
                    return attributes.getValue(index);
                }
            }
            return null;
        }

        private static String elementName(String localName, String qName)
        {
            if (StringUtils.isNotBlank(localName))
            {
                return localName;
            }
            int prefixIndex = qName == null ? -1 : qName.lastIndexOf(':');
            return prefixIndex >= 0 ? qName.substring(prefixIndex + 1) : qName;
        }
    }

    /**
     * XLSX 工作表 XML 的 SAX 资源计数器。
     * 约束：仅根据 row/c 坐标和 c 元素计数，不缓存单元格内容，超过任一既有边界即中止解析。
     */
    private static class XlsxWorksheetResourceCounter extends DefaultHandler
    {
        private int worksheetCount;

        private int physicalCellCount;

        private int physicalRowCount;

        private int currentRowNumber;

        private int implicitRowNumber;

        private int nextImplicitColumnNumber;

        private ImportResourceLimitException limitException;

        private void startWorksheet()
        {
            worksheetCount++;
            if (worksheetCount > MAX_WORKBOOK_SHEETS)
            {
                throw new ImportResourceLimitException("导入失败：XLSX工作表数量不能超过33个");
            }
            currentRowNumber = 0;
            implicitRowNumber = 0;
            nextImplicitColumnNumber = 1;
            physicalRowCount = 0;
            limitException = null;
        }

        @Override
        public void startElement(String uri, String localName, String qName, Attributes attributes)
            throws SAXException
        {
            String elementName = localElementName(localName, qName);
            if ("row".equals(elementName))
            {
                physicalRowCount++;
                if (physicalRowCount > MAX_WORKBOOK_ROWS_PER_SHEET)
                {
                    fail(new ImportResourceLimitException("导入失败：工作簿单个工作表行数不能超过10000行"));
                }
                currentRowNumber = positiveCoordinate(attributes.getValue("r"), implicitRowNumber + 1);
                implicitRowNumber = currentRowNumber;
                nextImplicitColumnNumber = 1;
                validateRow(currentRowNumber);
                return;
            }
            if (!"c".equals(elementName))
            {
                return;
            }
            String reference = attributes.getValue("r");
            int rowNumber = cellRowNumber(reference, currentRowNumber == 0 ? implicitRowNumber + 1 : currentRowNumber);
            int columnNumber = cellColumnNumber(reference, nextImplicitColumnNumber);
            validateRow(rowNumber);
            validateColumn(columnNumber);
            currentRowNumber = rowNumber;
            implicitRowNumber = Math.max(implicitRowNumber, rowNumber);
            nextImplicitColumnNumber = columnNumber + 1;
            physicalCellCount++;
            if (physicalCellCount > MAX_WORKBOOK_PHYSICAL_CELLS)
            {
                fail(new ImportResourceLimitException("导入失败：工作簿单元格总数不能超过100000个"));
            }
        }

        private int cellRowNumber(String reference, int fallback) throws SAXException
        {
            if (StringUtils.isBlank(reference))
            {
                return fallback;
            }
            int digitIndex = 0;
            while (digitIndex < reference.length() && Character.isLetter(reference.charAt(digitIndex)))
            {
                digitIndex++;
            }
            return positiveCoordinate(reference.substring(digitIndex), fallback);
        }

        private int cellColumnNumber(String reference, int fallback) throws SAXException
        {
            if (StringUtils.isBlank(reference))
            {
                return fallback;
            }
            int columnNumber = 0;
            int index = 0;
            while (index < reference.length() && Character.isLetter(reference.charAt(index)))
            {
                char letter = Character.toUpperCase(reference.charAt(index));
                columnNumber = columnNumber * 26 + letter - 'A' + 1;
                if (columnNumber > MAX_WORKBOOK_COLUMNS_PER_SHEET)
                {
                    return columnNumber;
                }
                index++;
            }
            if (index == 0)
            {
                fail(new ImportResourceLimitException("导入失败：XLSX单元格坐标不合法"));
            }
            return columnNumber;
        }

        private int positiveCoordinate(String value, int fallback) throws SAXException
        {
            if (StringUtils.isBlank(value))
            {
                return fallback;
            }
            try
            {
                int coordinate = Integer.parseInt(value);
                if (coordinate <= 0)
                {
                    fail(new ImportResourceLimitException("导入失败：XLSX单元格坐标不合法"));
                }
                return coordinate;
            }
            catch (NumberFormatException e)
            {
                fail(new ImportResourceLimitException("导入失败：XLSX单元格坐标不合法"));
                return fallback;
            }
        }

        private void validateRow(int rowNumber) throws SAXException
        {
            if (rowNumber > MAX_WORKBOOK_ROWS_PER_SHEET)
            {
                fail(new ImportResourceLimitException("导入失败：工作簿单个工作表行数不能超过10000行"));
            }
        }

        private void validateColumn(int columnNumber) throws SAXException
        {
            if (columnNumber > MAX_WORKBOOK_COLUMNS_PER_SHEET)
            {
                fail(new ImportResourceLimitException("导入失败：工作簿单个工作表列数不能超过256列"));
            }
        }

        private void fail(ImportResourceLimitException exception) throws SAXException
        {
            limitException = exception;
            throw new SAXException(exception.getMessage());
        }

        private String localElementName(String localName, String qName)
        {
            if (StringUtils.isNotBlank(localName))
            {
                return localName;
            }
            int prefixIndex = qName == null ? -1 : qName.lastIndexOf(':');
            return prefixIndex >= 0 ? qName.substring(prefixIndex + 1) : qName;
        }
    }

    private static class LegacyWorkbookResourceListener implements HSSFListener
    {
        private int sheetCount;

        private int businessSheetCount;

        private int managedSystemSheetCount;

        private int physicalCellCount;

        @Override
        public void processRecord(org.apache.poi.hssf.record.Record record)
        {
            if (record instanceof BoundSheetRecord sheet)
            {
                sheetCount++;
                if (ExcelImportErrorFileUtils.isManagedSystemSheetName(sheet.getSheetname()))
                {
                    managedSystemSheetCount++;
                }
                else
                {
                    businessSheetCount++;
                }
                validateSheetCounts();
            }
            else if (record instanceof RowRecord row)
            {
                validateCoordinate(row.getRowNumber(), row.getLastCol() - 1);
            }
            else if (record instanceof CellValueRecordInterface cell)
            {
                validateCoordinate(cell.getRow(), Short.toUnsignedInt(cell.getColumn()));
                addPhysicalCells(1);
            }
            else if (record instanceof MulBlankRecord cells)
            {
                validateCoordinate(cells.getRow(), cells.getLastColumn());
                addPhysicalCells(cells.getNumColumns());
            }
            else if (record instanceof MulRKRecord cells)
            {
                validateCoordinate(cells.getRow(), Short.toUnsignedInt(cells.getLastColumn()));
                addPhysicalCells(cells.getNumColumns());
            }
        }

        private void validateSheetCounts()
        {
            if (sheetCount > MAX_WORKBOOK_SHEETS
                || businessSheetCount > MAX_WORKBOOK_BUSINESS_SHEETS
                || managedSystemSheetCount > MAX_WORKBOOK_SHEETS - MAX_WORKBOOK_BUSINESS_SHEETS)
            {
                throw new ImportResourceLimitException(
                    "导入失败：工作簿最多包含30个业务工作表和3个系统工作表");
            }
        }

        private void validateCoordinate(int rowIndex, int columnIndex)
        {
            if (rowIndex >= MAX_WORKBOOK_ROWS_PER_SHEET)
            {
                throw new ImportResourceLimitException("导入失败：工作簿单个工作表行数不能超过10000行");
            }
            if (columnIndex >= MAX_WORKBOOK_COLUMNS_PER_SHEET)
            {
                throw new ImportResourceLimitException("导入失败：工作簿单个工作表列数不能超过256列");
            }
        }

        private void addPhysicalCells(int count)
        {
            physicalCellCount += count;
            if (physicalCellCount > MAX_WORKBOOK_PHYSICAL_CELLS)
            {
                throw new ImportResourceLimitException("导入失败：工作簿单元格总数不能超过100000个");
            }
        }
    }
}
