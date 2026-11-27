package com.liangyu.system.service.impl;

import com.liangyu.system.enums.WorkflowMessageHandleStatus;
import com.liangyu.common.core.domain.model.LoginUser;

import com.liangyu.system.utils.WorkflowNodeActions;
import com.liangyu.system.utils.WitnessNoticeSupplementSupport;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONException;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.constant.Constants;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.domain.SysWorkflowConfigSnapshot;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowLog;
import com.liangyu.system.domain.SysWorkflowMessage;
import com.liangyu.system.domain.SysWorkflowMessageRecipient;
import com.liangyu.system.domain.SysNotificationRule;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.vo.WorkflowFormFieldChange;
import com.liangyu.system.domain.WorkflowPostUser;
import com.liangyu.system.utils.WorkflowFormDiff;
import com.liangyu.system.enums.WorkflowConfigStatus;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.WorkflowSignMode;
import com.liangyu.system.enums.WorkflowNodeType;
import com.liangyu.system.enums.WorkflowOperatorStrategy;
import com.liangyu.system.enums.WorkflowLogEventType;
import com.liangyu.system.enums.WorkflowCcTiming;
import com.liangyu.system.enums.WorkflowLogResultType;
import com.liangyu.system.enums.WorkflowTaskStatus;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.SfRcaStage;
import com.liangyu.system.enums.QualityMonitorReleaseStage;
import com.liangyu.system.enums.SfInternalWitnessPlanStatus;
import com.liangyu.system.enums.SfWitnessNoticeStatus;
import com.liangyu.system.enums.SysBusinessNotificationStatus;
import com.liangyu.system.enums.SysNotificationRuleCode;
import com.liangyu.system.mapper.SysNotificationMapper;
import com.liangyu.system.mapper.SysDeptMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.enums.WorkflowTaskRecordType;
import com.liangyu.system.mapper.SysWorkflowConfigSnapshotMapper;
import com.liangyu.system.mapper.SysWorkflowConfigMapper;
import com.liangyu.system.mapper.SysWorkflowInstanceMapper;
import com.liangyu.system.mapper.SysWorkflowLogMapper;
import com.liangyu.system.mapper.SysWorkflowMessageMapper;
import com.liangyu.system.mapper.SysWorkflowPostMapper;
import com.liangyu.system.mapper.SysWorkflowTaskMapper;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.service.ISysWorkflowConfigService;
import com.liangyu.system.service.ISysMenuService;
import com.liangyu.system.service.IWorkflowDynamicPermissionService;
import java.time.LocalDateTime;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 通用流程运行实现；实例、任务和审计日志始终在同一事务中变更。
 * 运行时只读取实例冻结快照，并通过实例行锁防止同一节点重复办理。
 */
@Service
public class SysWorkflowInstanceServiceImpl implements ISysWorkflowInstanceService
{
    private static final Logger LOGGER = LoggerFactory.getLogger(SysWorkflowInstanceServiceImpl.class);

    @Autowired
    private QualityReleaseOwnerPolicy qualityReleaseOwnerPolicy;

    @Autowired(required = false)
    private SysWorkflowPostMapper workflowPostMapper;

    private static final String OWNER_TASK_REMARK = "台账负责人自动分配";

    private static final String STATUS_ENABLED = WorkflowConfigStatus.ENABLED.getCode();
    private static final String DEL_FLAG_NORMAL = "0";
    private static final int RECORD_TYPE_TASK = WorkflowTaskRecordType.TASK.getCode();
    private static final int RECORD_TYPE_CC_NOTICE = WorkflowTaskRecordType.CC_NOTICE.getCode();
    private static final int READ_STATUS_UNREAD = 0;
    private static final int READ_STATUS_READ = 1;
    private static final int NOTIFY_STATUS_ACTIVE = 1;
    private static final ZoneId SYSTEM_ZONE = ZoneId.systemDefault();
    private static final Pattern AUTOMATIC_VERSION_PATTERN = Pattern.compile("[0-9]{2}\\.(0[1-9]|1[0-2])\\.[1-9][0-9]*");
    // 版本年月独立于服务器时区，避免月底在不同部署环境生成不同版本。
    private final Clock workflowVersionClock = Clock.system(ZoneId.of("Asia/Shanghai"));

    @Autowired
    private ObjectProvider<ISysWorkflowConfigService> workflowConfigServiceProvider;

    @Autowired
    private ObjectProvider<ISysWorkflowInstanceService> transactionalWorkflowService;
    private static final String OPERATOR_STRATEGY_ALL = WorkflowOperatorStrategy.ALL.key();
    private static final String OPERATOR_STRATEGY_INITIATOR = WorkflowOperatorStrategy.INITIATOR.key();
    private static final String OPERATOR_STRATEGY_INITIATOR_DEPARTMENT_ASSIGNEE = WorkflowOperatorStrategy.INITIATOR_DEPARTMENT_ASSIGNEE.key();
    private static final String OPERATOR_STRATEGY_PREVIOUS_NODE_SPECIFIED = WorkflowOperatorStrategy.PREVIOUS_NODE_SPECIFIED.key();
    private static final String OPERATOR_STRATEGY_POST = WorkflowOperatorStrategy.POST.key();
    private static final String WORKFLOW_ACTION_SUBMIT = "submit";
    private static final String WORKFLOW_ACTION_REJECT = "reject";
    private static final String WORKFLOW_ACTION_ROLLBACK = "rollback";
    private static final String WORKFLOW_ACTION_COMMUNICATE = "communicate";
    private static final String WORKFLOW_ACTION_WITHDRAW = "withdraw";
    private static final String WORKFLOW_ACTION_TRANSFER = "transfer";
    private static final String WORKFLOW_ACTION_GENERATE_NOTICE = "generateNotice";
    private static final String WORKFLOW_ACTION_TERMINATE = "terminate";
    private static final String WORKFLOW_ACTION_PLACEMENT_MORE = "more";
    private static final String WORKFLOW_ACTION_PLACEMENT_PRIMARY = "primary";
    private static final String WORKFLOW_ACTION_VARIANT_DEFAULT = "default";
    private static final String WORKFLOW_ACTION_VARIANT_PRIMARY = "primary";
    private static final String WORKFLOW_ACTION_VARIANT_DANGER = "danger";
    private static final String WORKFLOW_ACTION_SCENE_LIST_MORE = "listMore";
    private static final String CURRENT_NODE_ADDED_ASSIGNEE_REMARK = "当前节点追加办理人";
    private static final String RCA_ACTION_ANALYSIS_FILL = "analysisFill";
    private static final String RCA_ACTION_MEASURE_FILL = "measureFill";
    private static final String RCA_INVITATION_WITHDRAWN_REMARK = "邀请已撤回";
    private static final String ROLLBACK_RANGE_ALL_PREVIOUS = "allPrevious";
    private static final String ROLLBACK_RANGE_PREVIOUS = "previous";
    private static final String ROLLBACK_RANGE_SPECIFIED = "specified";
    private static final String ROLLBACK_RESUBMIT_DIRECT_CURRENT = "directCurrent";

    /** 调用内流程事实；completeTasks 区分完整任务与仅本人待办，写操作仍走原行锁和实时校验。 */
    private record WorkflowReadSnapshot(Set<Long> ids, Map<Long, SysWorkflowInstance> instances,
            Map<Long, List<SysWorkflowTask>> tasks, Map<Long, List<SysWorkflowLog>> logs,
            Map<Integer, Long> managers, boolean completeTasks, JSONObject start) { }

    private final ThreadLocal<WorkflowReadSnapshot> workflowReadSnapshot = new ThreadLocal<>();

    /** 只保存本次已锁定批次的变更；不跨事务复用，所有事件仍由原办理逻辑生成。 */
    private static class WorkflowWriteBatch
    {
        final Map<Long, SysWorkflowInstance> instances = new LinkedHashMap<>();
        final Map<Long, SysWorkflowTask> tasks = new LinkedHashMap<>();
        final List<SysWorkflowTask> insertedTasks = new ArrayList<>();
        final List<SysWorkflowLog> logs = new ArrayList<>();
        final Set<Long> archiveInstances = new LinkedHashSet<>();
        final Map<Long, SysUser> operators = new LinkedHashMap<>();
        final Map<Long, SysUser> messageUsers = new LinkedHashMap<>();
        final Map<Integer, Map<Long, Boolean>> messageMenuPermissions = new LinkedHashMap<>();
        final Map<List<Long>, List<SysUser>> assigneeUsers = new LinkedHashMap<>();
        final Map<Long, List<SysWorkflowTask>> ccHistory = new LinkedHashMap<>();
        boolean runtimeContextLoaded;
        Long managerUserId;
        int advanceDays;
    }

    private final ThreadLocal<WorkflowWriteBatch> workflowWriteBatch = new ThreadLocal<>();

    @Autowired
    private org.apache.ibatis.session.SqlSessionFactory sqlSessionFactory;

    @Autowired
    private javax.sql.DataSource dataSource;

    @Autowired
    private com.liangyu.system.mapper.SysWorkflowTransitionMapper workflowTransitionMapper;

    /** 只预热序列化元数据，避免首个提交请求承担动态编码器初始化，不提前查询业务单据。 */
    @jakarta.annotation.PostConstruct
    public void initializeBatchSerialization()
    {
        com.liangyu.system.utils.BatchWriteJson.initialize();
        // 只建立字段解码元数据，避免首个详情承担动态读取器生成；不读取或保留业务记录。
        JSON.parseObject("{}", SysWorkflowInstance.class, com.alibaba.fastjson2.JSONReader.Feature.SupportSmartMatch);
        JSON.parseObject("{}", SysWorkflowTask.class, com.alibaba.fastjson2.JSONReader.Feature.SupportSmartMatch);
        JSON.parseObject("{}", SysWorkflowLog.class, com.alibaba.fastjson2.JSONReader.Feature.SupportSmartMatch);
        JSON.parseObject("{}", com.liangyu.system.domain.SfDictData.class,
                com.alibaba.fastjson2.JSONReader.Feature.SupportSmartMatch);
        // 仅准备稳定的 SQL 结构，建立 MyBatis 绑定与 Druid 解析缓存；不执行 SQL、不读取业务数据。
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("rows", List.of());
        params.put("planIds", List.of(0L, 0L, 0L, 0L, 0L, 0L));
        params.put("closedNotificationStatuses", com.liangyu.system.enums.SysBusinessNotificationStatus.closedCodes());
        params.put("openNotificationStatuses", com.liangyu.system.enums.SysBusinessNotificationStatus.openCodes());
        params.put("internalAdvancePlanStatuses", List.of(com.liangyu.system.enums.SfInternalWitnessPlanStatus.NOTICE_READY.getCode()));
        params.put("updateBy", "startup");
        params.put("instanceIds", List.of(0L));
        params.put("userIds", List.of(0L));
        params.put("sourcePlanIds", List.of(0L));
        params.put("workAreaType", "work_area");
        params.put("planProcessType", "plan_process");
        params.put("witnessPointType", "witness_point");
        params.put("formKey", BusinessFormKey.INTERNAL_WITNESS_PLAN.code());
        params.put("menuId", com.liangyu.system.service.BusinessFormMenuService.resolve(BusinessFormKey.INTERNAL_WITNESS_PLAN));
        params.put("userId", 0L);
        params.put("tasks", List.of(new SysWorkflowTask()));
        params.put("instances", List.of(new SysWorkflowInstance()));
        params.put("insertedTasks", List.of(new SysWorkflowTask()));
        params.put("logs", List.of(new SysWorkflowLog()));
        try (java.sql.Connection connection = dataSource.getConnection())
        {
            for (String statement : List.of("SfWitnessNoticeMapper.updateWitnessNotices",
                    "SysWorkflowInstanceMapper.updateWorkflowInstances", "SysWorkflowTaskMapper.updateWorkflowTasks",
                    "SysWorkflowLogMapper.insertWorkflowLogs", "SfWitnessNoticeMapper.reconcileInternalPlanNotices",
                    "SysNotificationMapper.syncInternalPlanNotifications", "SysWorkflowInstanceMapper.selectWorkflowReadContext",
                    "SysWorkflowTransitionMapper.applyChanges", "SfInternalWitnessPlanMapper.selectDetailReadContext",
                    "SfInternalWitnessPlanMapper.selectListReadContext"))
            {
                String sql = sqlSessionFactory.getConfiguration().getMappedStatement("com.liangyu.system.mapper." + statement)
                        .getBoundSql(params).getSql();
                try (java.sql.PreparedStatement ignored = connection.prepareStatement(sql)) { }
            }
            // 首次列表还会绑定分页主查询及独立计数；只准备 SQL，不执行或预读业务记录。
            for (String statement : List.of("selectInternalWitnessPlanList", "selectInternalWitnessPlanList_COUNT"))
            {
                String sql = sqlSessionFactory.getConfiguration().getMappedStatement(
                        "com.liangyu.system.mapper.SfInternalWitnessPlanMapper." + statement)
                        .getBoundSql(new com.liangyu.system.domain.SfInternalWitnessPlan()).getSql();
                try (java.sql.PreparedStatement ignored = connection.prepareStatement(sql)) { }
            }
        }
        catch (java.sql.SQLException error) { throw new IllegalStateException("批量 SQL 初始化失败", error); }
    }

    /** 退出上下文时释放序列化与 OGNL 反射元数据，避免热重启保留旧业务类；不涉及业务结果。 */
    @jakarta.annotation.PreDestroy
    public void releaseSerializationMetadata()
    {
        ClassLoader owner = SysWorkflowInstanceServiceImpl.class.getClassLoader();
        com.alibaba.fastjson2.JSONFactory.getDefaultObjectReaderProvider().cleanup(owner);
        com.alibaba.fastjson2.JSONFactory.getDefaultObjectWriterProvider().cleanup(owner);
        org.apache.ibatis.ognl.OgnlRuntime.clearAdditionalCache();
    }

    @Autowired
    private com.liangyu.system.mapper.SfWitnessNoticeMapper witnessBatchMapper;

    @Autowired
    private com.liangyu.system.mapper.SfWorkAreaStaffMapper workAreaStaffMapper;

    @Autowired
    private com.liangyu.system.mapper.SfSupervisionAgreementMapper witnessAgreementMapper;

    private final SysWorkflowConfigMapper workflowConfigMapper;

    private final SysWorkflowInstanceMapper workflowInstanceMapper;

    private final SysWorkflowConfigSnapshotMapper workflowConfigSnapshotMapper;

    private final SysUserMapper userMapper;

    private final SysDeptMapper deptMapper;

    private final SysWorkflowTaskMapper workflowTaskMapper;

    private final SysNotificationMapper notificationMapper;

    private final SysWorkflowLogMapper workflowLogMapper;

    private final SysWorkflowMessageMapper workflowMessageMapper;

    @Autowired
    private ISysMenuService menuService;

    // 动态查看权限会反查实例服务；按需获取，避免构造时形成循环依赖。
    @Autowired
    private ObjectProvider<IWorkflowDynamicPermissionService> dynamicPermissionService;

    @Autowired
    public SysWorkflowInstanceServiceImpl(SysWorkflowConfigMapper workflowConfigMapper,
            SysWorkflowInstanceMapper workflowInstanceMapper, SysWorkflowConfigSnapshotMapper workflowConfigSnapshotMapper,
            SysUserMapper userMapper, SysDeptMapper deptMapper, SysWorkflowTaskMapper workflowTaskMapper, SysWorkflowLogMapper workflowLogMapper,
            SysNotificationMapper notificationMapper, SysWorkflowMessageMapper workflowMessageMapper)
    {
        this.workflowConfigMapper = workflowConfigMapper;
        this.workflowInstanceMapper = workflowInstanceMapper;
        this.workflowConfigSnapshotMapper = workflowConfigSnapshotMapper;
        this.userMapper = userMapper;
        this.deptMapper = deptMapper;
        this.workflowTaskMapper = workflowTaskMapper;
        this.notificationMapper = notificationMapper;
        this.workflowLogMapper = workflowLogMapper;
        this.workflowMessageMapper = workflowMessageMapper;
    }

    @Override
    public List<SysWorkflowInstance> selectWorkflowInstanceList(SysWorkflowInstance workflowInstance)
    {
        normalizeQuery(workflowInstance);
        return workflowInstanceMapper.selectWorkflowInstanceList(workflowInstance);
    }

    @Override
    public SysWorkflowInstance selectWorkflowInstanceById(Long instanceId)
    {
        WorkflowReadSnapshot snapshot = workflowReadSnapshot.get();
        if (snapshot != null && snapshot.ids().contains(instanceId)) return snapshot.instances().get(instanceId);
        return workflowInstanceMapper.selectWorkflowInstanceById(instanceId);
    }

    @Override
    public <T> T withWorkflowReadSnapshot(List<Long> instanceIds, java.util.function.Supplier<T> read)
    {
        List<Long> ids = instanceIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) return read.get();
        return withWorkflowReadSnapshot(ids, workflowInstanceMapper.selectWorkflowReadContext(ids), read);
    }

    @Override
    public <T> T withWorkflowReadSnapshot(List<Long> instanceIds, String contextJson,
            java.util.function.Supplier<T> read)
    {
        List<Long> ids = instanceIds.stream().filter(Objects::nonNull).distinct().toList();
        if (contextJson == null) return read.get();
        // 数据来自当前 SQL 快照；JSON 只承载查询结果，字段与原 Mapper 保持同源。
        JSONObject context = JSON.parseObject(contextJson);
        Map<Long, SysWorkflowInstance> instances = new LinkedHashMap<>();
        for (SysWorkflowInstance instance : JSON.parseArray(context.getJSONArray("instances").toJSONString(),
                SysWorkflowInstance.class, com.alibaba.fastjson2.JSONReader.Feature.SupportSmartMatch))
            instances.put(instance.getInstanceId(), instance);
        Map<Long, List<SysWorkflowTask>> tasks = new LinkedHashMap<>();
        for (SysWorkflowTask task : JSON.parseArray(context.getJSONArray("tasks").toJSONString(),
                SysWorkflowTask.class, com.alibaba.fastjson2.JSONReader.Feature.SupportSmartMatch))
            tasks.computeIfAbsent(task.getInstanceId(), key -> new ArrayList<>()).add(task);
        Map<Long, List<SysWorkflowLog>> logs = new LinkedHashMap<>();
        for (SysWorkflowLog log : JSON.parseArray(context.getJSONArray("logs").toJSONString(),
                SysWorkflowLog.class, com.alibaba.fastjson2.JSONReader.Feature.SupportSmartMatch))
            logs.computeIfAbsent(log.getInstanceId(), key -> new ArrayList<>()).add(log);
        Map<Integer, Long> managers = new LinkedHashMap<>();
        for (Object value : context.getJSONArray("managers"))
        {
            JSONObject manager = (JSONObject) value;
            managers.put(manager.getInteger("formKey"), manager.getLong("userId"));
        }
        WorkflowReadSnapshot previous = workflowReadSnapshot.get();
        workflowReadSnapshot.set(new WorkflowReadSnapshot(new LinkedHashSet<>(ids), instances, tasks, logs, managers,
                true, context.getJSONObject("start")));
        try { return read.get(); }
        finally
        {
            if (previous == null) workflowReadSnapshot.remove();
            else workflowReadSnapshot.set(previous);
        }
    }

    /** 复用既有事务内写入上下文，不替代业务权限校验；草稿首次启动保留原创建路径。 */
    @Override
    public <T> T withLockedWorkflowInstance(Integer formKey, Long instanceId, Long userId,
            java.util.function.Supplier<T> write)
    {
        if (instanceId == null || !org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
            return write.get();
        SysWorkflowInstance instance = requireLocked(instanceId);
        if (!Objects.equals(requireFormKey(formKey), normalizeInstanceFormKey(instance)))
            throw new ServiceException("流程实例不属于当前表单");
        if (workflowWriteBatch.get() != null) return write.get();
        // 重启会替换冻结事实；继续使用原有路径，不能复用旧实例的待办快照。
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
            return write.get();
        return writeLockedWorkflowChanges(Map.of(instanceId, instance), userId, write);
    }

    @Override
    public <T> T withWorkflowWriteBatch(List<Long> instanceIds, java.util.function.Supplier<T> write)
    {
        return withWorkflowWriteBatch(instanceIds, null, write);
    }

    @Override
    public <T> T withWorkflowWriteBatch(List<Long> instanceIds, Long userId, java.util.function.Supplier<T> write)
    {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
                || !com.liangyu.system.utils.WitnessNoticeBatchContext.active() || workflowWriteBatch.get() != null)
            throw new IllegalStateException("整批流程写入必须位于已锁定通知批次的独立事务上下文内");
        return withLockedFormWorkflowBatch(BusinessFormKey.WITNESS_NOTICE, instanceIds, userId, write);
    }

    /** 厂内计划仅在业务整批锁定后共用现有集中写入；不替代逐单节点、人员和动作校验。 */
    @Override
    public <T> T withInternalWitnessPlanWriteBatch(List<Long> instanceIds, Long userId,
            java.util.function.Supplier<T> write)
    {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
                || !com.liangyu.system.utils.WitnessNoticeBatchContext.active() || workflowWriteBatch.get() != null)
            throw new IllegalStateException("厂内计划整批写入必须位于已锁定业务批次的事务上下文内");
        return withLockedFormWorkflowBatch(BusinessFormKey.INTERNAL_WITNESS_PLAN, instanceIds, userId, write);
    }

    /** 两个业务入口保留各自的上下文门禁，仅共用按表单复核后的实例锁定和集中写入。 */
    private <T> T withLockedFormWorkflowBatch(BusinessFormKey form, List<Long> instanceIds, Long userId,
            java.util.function.Supplier<T> write)
    {
        List<Long> ids = instanceIds.stream().filter(Objects::nonNull).distinct().sorted().toList();
        // 首次启动仍沿用原创建路径；已有实例的普通推进、会签和办结使用相同锁定事实。
        if (ids.isEmpty()) return write.get();
        Map<Long, SysWorkflowInstance> instances = new LinkedHashMap<>();
        for (SysWorkflowInstance instance : workflowInstanceMapper.selectWorkflowInstancesByIdsForUpdate(ids))
        {
            if (form.isWitnessNotice() ? !BusinessFormKey.isWitnessNotice(instance.getFormKey())
                    : !form.code().equals(instance.getFormKey()))
                throw new ServiceException(form.isWitnessNotice()
                        ? "整批通知的流程实例与业务表单不匹配" : "厂内计划批次的流程实例与业务表单不匹配");
            instances.put(instance.getInstanceId(), instance);
        }
        if (instances.size() != ids.size()) throw new ServiceException("流程实例不存在");
        // 历史取消实例的重启仍执行原创建/重启路径，不把新实例写入收进旧实例的上下文。
        if (form == BusinessFormKey.INTERNAL_WITNESS_PLAN && instances.values().stream()
                .anyMatch(instance -> !Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus())))
            return write.get();
        return writeLockedWorkflowChanges(instances, userId, write);
    }

    /** 已持有实例行锁时复用现有集中写入逻辑；回调仍执行原节点、任务和办理人复验。 */
    private <T> T writeLockedWorkflowChanges(Map<Long, SysWorkflowInstance> instances, Long userId,
            java.util.function.Supplier<T> write)
    {
        List<Long> ids = new ArrayList<>(instances.keySet());
        Map<Long, List<SysWorkflowTask>> tasks = new LinkedHashMap<>();
        for (SysWorkflowTask task : workflowTaskMapper.selectWorkflowTasksByInstanceIdsForUpdate(ids))
            tasks.computeIfAbsent(task.getInstanceId(), key -> new ArrayList<>()).add(task);
        WorkflowReadSnapshot previous = workflowReadSnapshot.get();
        WorkflowWriteBatch changes = new WorkflowWriteBatch();
        if (userId != null)
        {
            String encoded = workflowInstanceMapper.selectSubmitRuntimeContext(
                    normalizeInstanceFormKey(instances.values().iterator().next()), userId);
            if (encoded != null)
            {
                JSONObject context = JSON.parseObject(encoded);
                SysUser operator = new SysUser();
                operator.setUserId(context.getLong("userId")); operator.setUserName(context.getString("userName"));
                operator.setNickName(context.getString("nickName")); operator.setStatus(context.getString("status"));
                operator.setActiveFlag(context.getString("activeFlag")); operator.setDelFlag(context.getString("delFlag"));
                changes.operators.put(userId, operator);
                changes.managerUserId = context.getLong("managerUserId");
                changes.advanceDays = context.getIntValue("advanceDays");
                changes.runtimeContextLoaded = true;
            }
        }
        Map<Long, List<SysWorkflowLog>> historyLogs = new LinkedHashMap<>();
        List<Long> ccIds = instances.values().stream().filter(instance -> hasConfiguredCc(readNodes(instance.getConfigSnapshot()), null))
                .map(SysWorkflowInstance::getInstanceId).toList();
        if (!ccIds.isEmpty())
            for (SysWorkflowTask task : workflowTaskMapper.selectCcNotificationHistoryByInstanceIds(ccIds, RECORD_TYPE_CC_NOTICE))
                changes.ccHistory.computeIfAbsent(task.getInstanceId(), key -> new ArrayList<>()).add(task);
        // 撤回和历史办理人判定也依赖推进日志，不能仅在配置办结抄送时加载。
        for (SysWorkflowLog log : workflowLogMapper.selectWorkflowLogsByInstanceIds(ids))
            historyLogs.computeIfAbsent(log.getInstanceId(), key -> new ArrayList<>()).add(log);
        workflowReadSnapshot.set(new WorkflowReadSnapshot(new LinkedHashSet<>(ids), instances, tasks, historyLogs, Map.of(), true, null));
        workflowWriteBatch.set(changes);
        try
        {
            T result = write.get();
            flushWorkflowWriteBatch();
            return result;
        }
        finally
        {
            workflowWriteBatch.remove();
            if (previous == null) workflowReadSnapshot.remove();
            else workflowReadSnapshot.set(previous);
        }
    }

    @Override
    public void flushWorkflowWriteBatch()
    {
        WorkflowWriteBatch changes = workflowWriteBatch.get();
        if (changes == null || !org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("只能在当前整批事务中刷新流程变更");
        if (changes.tasks.isEmpty() && changes.instances.isEmpty() && changes.insertedTasks.isEmpty()
                && changes.logs.isEmpty() && changes.archiveInstances.isEmpty()) return;
        // 既有任务和新待办属于不同主键；同一语句写入，业务事务仍在全部校验后一次提交。
        if (!changes.tasks.isEmpty() || !changes.instances.isEmpty() || !changes.insertedTasks.isEmpty()
                || !changes.logs.isEmpty())
            workflowTransitionMapper.applyChanges(new ArrayList<>(changes.tasks.values()),
                    new ArrayList<>(changes.instances.values()), new ArrayList<>(changes.insertedTasks),
                    new ArrayList<>(changes.logs));
        if (!changes.archiveInstances.isEmpty())
            workflowMessageMapper.archivePendingRecipientsByInstanceIds(new ArrayList<>(changes.archiveInstances));
        changes.tasks.clear(); changes.instances.clear(); changes.insertedTasks.clear();
        changes.logs.clear(); changes.archiveInstances.clear();
        WorkflowReadSnapshot snapshot = workflowReadSnapshot.get();
        List<Long> withdrawIds = snapshot.instances().values().stream().filter(instance -> {
            int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
            JSONArray nodes = readNodes(instance.getConfigSnapshot());
            return Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus())
                    && index > 0 && index < nodes.size() && instance.getCurrentNodeRound() != null
                    && instance.getCurrentNodeRound() > 1 && hasAction(nodes.getJSONObject(index), WORKFLOW_ACTION_WITHDRAW);
        }).map(SysWorkflowInstance::getInstanceId).toList();
        // 响应中的撤回资格读取刚落库的真实日志 ID，不用尚未分配主键的内存日志伪造历史。
        if (!withdrawIds.isEmpty())
        {
            withdrawIds.forEach(id -> snapshot.logs().remove(id));
            for (SysWorkflowLog log : workflowLogMapper.selectWorkflowLogsByInstanceIds(withdrawIds))
                snapshot.logs().computeIfAbsent(log.getInstanceId(), key -> new ArrayList<>()).add(log);
        }
    }

    /** 已持有行锁时合并重复更新；批量上下文之外继续立即写库。 */
    private int persistWorkflowInstance(SysWorkflowInstance instance)
    {
        WorkflowWriteBatch changes = workflowWriteBatch.get();
        if (changes == null) return workflowInstanceMapper.updateWorkflowInstance(instance);
        changes.instances.put(instance.getInstanceId(), instance);
        return 1;
    }

    /** 任务在内存中立即变为真实办理结果，供本事务会签判断使用，提交前集中持久化。 */
    private int persistWorkflowTask(SysWorkflowTask task)
    {
        WorkflowWriteBatch changes = workflowWriteBatch.get();
        if (changes == null) return workflowTaskMapper.updateWorkflowTask(task);
        task.setOperateTime(new Date());
        changes.tasks.put(task.getTaskId(), task);
        return 1;
    }

    /** 新任务同时进入本次事实视图；不提前返回成功，不异步创建待办。 */
    private int insertWorkflowTasks(List<SysWorkflowTask> tasks)
    {
        WorkflowWriteBatch changes = workflowWriteBatch.get();
        if (changes == null) return workflowTaskMapper.insertWorkflowTasks(tasks);
        changes.insertedTasks.addAll(tasks);
        WorkflowReadSnapshot snapshot = workflowReadSnapshot.get();
        for (SysWorkflowTask task : tasks)
        {
            snapshot.tasks().computeIfAbsent(task.getInstanceId(), key -> new ArrayList<>()).add(task);
            if (Integer.valueOf(RECORD_TYPE_CC_NOTICE).equals(task.getRecordType()) && "cc".equals(task.getActionCode()))
                changes.ccHistory.computeIfAbsent(task.getInstanceId(), key -> new ArrayList<>()).add(task);
        }
        return tasks.size();
    }

    /** 同批相同追加人员只查一次启用身份；仅限已持锁的本次事务，不能缓存到后续请求。 */
    private List<SysUser> selectWorkflowAssigneeUsers(List<Long> userIds)
    {
        WorkflowWriteBatch changes = workflowWriteBatch.get();
        return changes == null ? userMapper.selectWorkflowAssignees(userIds)
                : changes.assigneeUsers.computeIfAbsent(List.copyOf(userIds), userMapper::selectWorkflowAssignees);
    }

    /** 仅复用本次持锁事务读取的身份，跨请求仍读取当前用户状态及角色。 */
    private SysUser selectOperationUser(Long userId)
    {
        WorkflowWriteBatch changes = workflowWriteBatch.get();
        // 审计用 operator 摘要不含角色，不能用于菜单授权；消息身份必须首次读取完整当前角色。
        return changes == null ? userMapper.selectUserById(userId)
                : changes.messageUsers.computeIfAbsent(userId, userMapper::selectUserById);
    }

    /** 转办比较本轮所有办理记录，包含已办和新建任务，不能只比较待办。 */
    private List<SysWorkflowTask> selectCurrentRoundTasks(SysWorkflowInstance instance)
    {
        return selectCurrentRoundTasks(instance, RECORD_TYPE_TASK);
    }

    /** 完整轮次筛选与 Mapper 一致，协填通知仍保持独立记录类型，不成为流程办理人。 */
    private List<SysWorkflowTask> selectCurrentRoundTasks(SysWorkflowInstance instance, int recordType)
    {
        WorkflowReadSnapshot snapshot = workflowReadSnapshot.get();
        return snapshot != null && snapshot.ids().contains(instance.getInstanceId())
                ? snapshot.tasks().getOrDefault(instance.getInstanceId(), List.of()).stream()
                        .filter(task -> Objects.equals(task.getNodeRound(), instance.getCurrentNodeRound())
                                && Integer.valueOf(recordType).equals(task.getRecordType())).toList()
                : workflowTaskMapper.selectWorkflowTasksByRound(instance.getInstanceId(),
                        instance.getCurrentNodeRound(), recordType);
    }

    @Override
    public SysWorkflowInstance selectWorkflowInstanceByBusiness(Long formType, Long businessId)
    {
        return selectWorkflowInstanceByBusiness(requireFormKey(formType), businessId);
    }

    @Override
    public SysWorkflowInstance selectWorkflowInstanceByBusiness(Integer formKey, Long businessId)
    {
        formKey = requireFormKey(formKey);
        if (businessId == null)
        {
            throw new ServiceException("关联表单和业务ID不能为空");
        }
        WorkflowReadSnapshot snapshot = workflowReadSnapshot.get();
        if (snapshot != null)
        {
            // 同一批次的实例已按主键读取；仍同时校验表单和业务 ID，不能误用其它单据的实例。
            for (SysWorkflowInstance instance : snapshot.instances().values())
                if (formKey.equals(instance.getFormKey()) && businessId.equals(instance.getBusinessId()))
                    return instance;
        }
        return workflowInstanceMapper.selectWorkflowInstanceByBusiness(formKey, businessId);
    }

    @Override
    @Transactional
    public SysWorkflowConfigSnapshot publishWorkflowConfigSnapshot(SysWorkflowConfig config, String createBy)
    {
        // 只信任调用方的 ID；等待行锁后重新读取，不能发布并发请求锁前读到的旧配置。
        if (config == null || config.getConfigId() == null
                || workflowConfigMapper.selectWorkflowConfigIdForUpdate(config.getConfigId()) == null)
        {
            throw new ServiceException("流程配置不存在");
        }
        config = workflowConfigMapper.selectWorkflowConfigById(config.getConfigId());
        if (config == null)
        {
            throw new ServiceException("流程配置不存在");
        }
        ISysWorkflowConfigService configService = workflowConfigServiceProvider.getObject();
        configService.prepareWorkflowConfigForPublish(config);
        requireQualityReleaseNodeContract(config.getFormKey(), config.getConfigJson());
        if (BusinessFormKey.RCA.code().equals(config.getFormKey())) SfRcaStage.requireWorkflowNodes(readNodes(config.getConfigJson()));
        String fingerprint = configService.workflowRuntimeFingerprint(config);
        SysWorkflowConfigSnapshot latest = workflowConfigSnapshotMapper
                .selectLatestWorkflowConfigSnapshotByConfigId(config.getConfigId());
        if (latest != null)
        {
            SysWorkflowConfig historical = new SysWorkflowConfig();
            historical.setFormKey(latest.getFormKey());
            historical.setFormType(latest.getFormType());
            historical.setManagerUserId(latest.getManagerUserId());
            historical.setConfigJson(latest.getConfigSnapshot());
            boolean unchanged;
            try
            {
                unchanged = !isCnncQualityPlanChangeSnapshotStale(config.getFormKey(), latest)
                        && fingerprint.equals(configService.workflowRuntimeFingerprint(historical));
            }
            catch (ServiceException | JSONException | IllegalArgumentException e)
            {
                // 旧快照若已不支持当前运行契约，应发布有效的新配置，不能阻断后续修复。
                unchanged = false;
            }
            // 旧手工版本即使内容不变，也自动生成一次新规则版本；原历史快照保留供实例追溯。
            if (unchanged && AUTOMATIC_VERSION_PATTERN.matcher(StringUtils.defaultString(latest.getVersion())).matches())
            {
                // 已使用自动编号的配置继续沿用发布事实，重复发布不升版。
                if (!Objects.equals(config.getVersion(), latest.getVersion())
                        || !Objects.equals(config.getConfigFingerprint(), latest.getConfigFingerprint()))
                {
                    config.setVersion(latest.getVersion());
                    config.setConfigFingerprint(latest.getConfigFingerprint());
                    config.setUpdateBy(createBy);
                    workflowConfigMapper.updateWorkflowConfigPublishInfo(config);
                }
                return latest;
            }
        }
        String monthPrefix = LocalDate.now(workflowVersionClock)
                .format(DateTimeFormatter.ofPattern("yy.MM.", Locale.ROOT));
        String version = monthPrefix + workflowConfigSnapshotMapper.selectNextMonthlyVersionSequence(
                config.getConfigId(), "^" + monthPrefix.replace(".", "[.]") + "([1-9][0-9]*)$");
        if (version.length() > 32)
        {
            throw new ServiceException("流程版本序号超出支持范围");
        }
        // 发布时把办理人和抄送人解析为用户快照，后续组织调整不影响已启动实例。
        String snapshot = freezeAssigneeSnapshot(config.getConfigJson());
        config.setVersion(version);
        config.setConfigFingerprint(version + ":" + fingerprint);
        config.setUpdateBy(createBy);
        workflowConfigMapper.updateWorkflowConfigPublishInfo(config);
        SysWorkflowConfigSnapshot published = new SysWorkflowConfigSnapshot();
        published.setConfigId(config.getConfigId());
        published.setFlowCode(config.getFlowCode());
        published.setFlowName(config.getFlowName());
        published.setFormKey(requireFormKey(config.getFormKey(), config.getFormType()));
        published.setFormType(config.getFormType());
        published.setVersion(version);
        published.setManagerUserId(config.getManagerUserId());
        published.setManagerUserName(config.getManagerUserName());
        published.setConfigFingerprint(config.getConfigFingerprint());
        published.setConfigSnapshot(snapshot);
        published.setDelFlag(DEL_FLAG_NORMAL);
        published.setCreateBy(createBy);
        published.setRemark(config.getRemark());
        workflowConfigSnapshotMapper.insertWorkflowConfigSnapshot(published);
        return published;
    }

    @Override
    @Transactional
    public SysWorkflowConfigSnapshot ensureEnabledWorkflowSnapshot(Integer formKey, String createBy)
    {
        formKey = requireFormKey(formKey);
        JSONObject start = currentStartReadContext(formKey, null);
        SysWorkflowConfig config = start == null ? workflowConfigMapper.selectEnabledWorkflowConfigByFormKey(formKey, null)
                : JSON.parseObject(start.getString("config"), SysWorkflowConfig.class,
                        com.alibaba.fastjson2.JSONReader.Feature.SupportSmartMatch);
        if (config == null || !STATUS_ENABLED.equals(config.getStatus()))
        {
            throw new ServiceException("请先配置并启用对应业务流程");
        }
        if (BusinessFormKey.isWitnessNotice(formKey))
            com.liangyu.system.utils.WitnessNoticeWorkflowContract.requireNodes(readNodes(config.getConfigJson()));
        requireQualityReleaseNodeContract(formKey, config.getConfigJson());
        if (BusinessFormKey.RCA.code().equals(formKey)) SfRcaStage.requireWorkflowNodes(readNodes(config.getConfigJson()));
        if (isCnncQualityPlanChange(formKey))
        {
            config.setConfigJson(removeCnncPrepareNode(config.getConfigJson()));
        }
        SysWorkflowConfigSnapshot published = start == null
                ? workflowConfigSnapshotMapper.selectLatestWorkflowConfigSnapshotByFormKey(formKey)
                : JSON.parseObject(start.getString("snapshot"), SysWorkflowConfigSnapshot.class,
                        com.alibaba.fastjson2.JSONReader.Feature.SupportSmartMatch);
        if (BusinessFormKey.RCA.code().equals(formKey) && published != null)
            SfRcaStage.requireWorkflowNodes(readNodes(published.getConfigSnapshot()));
        // 中核变更只认当前固定五节点；配置改动后启动前自动刷新发布快照。
        if (isCnncQualityPlanChange(formKey) && !isExpectedCnncQualityPlanChangeNodes(config.getConfigJson()))
        {
            throw new ServiceException("中核质量计划变更流程必须重新保存并发布为五节点配置");
        }
        // 自动编号是发布规则，旧编号本身不构成配置变化，不能因读取而强制升版。
        boolean configChanged = published == null || published.getConfigId() == null
                || !published.getConfigId().equals(config.getConfigId())
                || (config.getConfigFingerprint() != null
                        && !config.getConfigFingerprint().equals(published.getConfigFingerprint()))
                || isCnncQualityPlanChangeSnapshotStale(formKey, published)
                || BusinessFormKey.QUALITY_RELEASE.code().equals(formKey)
                        && !config.getVersion().equals(published.getVersion());
        // 运行时查询也可能在本类内部调用本方法；经代理进入发布事务，行锁必须覆盖主记录与快照写入。
        SysWorkflowConfigSnapshot effective = configChanged
                ? transactionalWorkflowService.getObject().publishWorkflowConfigSnapshot(config, createBy) : published;
        if (BusinessFormKey.isWitnessNotice(formKey))
            com.liangyu.system.utils.WitnessNoticeWorkflowContract.requireNodes(readNodes(effective.getConfigSnapshot()));
        return effective;
    }

    /** 直接发布和自动发布同样只接收十节点契约，不把旧配置转换为运行时兼容流程。 */
    private void requireQualityReleaseNodeContract(Integer formKey, String configJson)
    {
        if (!BusinessFormKey.QUALITY_RELEASE.code().equals(formKey)) return;
        JSONArray nodes = readNodes(configJson);
        QualityMonitorReleaseStage[] stages = QualityMonitorReleaseStage.values();
        if (nodes.size() != stages.length)
            throw new ServiceException("质量监装放行流程必须重新保存并发布为十节点配置");
        for (int i = 0; i < stages.length; i++)
        {
            int expectedType = i == 9 ? WorkflowNodeType.END.getCode()
                    : i == 4 || i == 8 ? WorkflowNodeType.APPROVAL.getCode() : WorkflowNodeType.FILL.getCode();
            if (!stages[i].getNodeCode().equals(nodeCode(nodes.getJSONObject(i), i))
                    || !Integer.valueOf(expectedType).equals(nodes.getJSONObject(i).getInteger("type")))
                throw new ServiceException("质量监装放行流程节点顺序或类型不正确，请重新配置并发布");
        }
    }

    private boolean isCnncQualityPlanChangeSnapshotStale(Integer formKey, SysWorkflowConfigSnapshot published)
    {
        return isCnncQualityPlanChange(formKey)
                && (published == null || !isExpectedCnncQualityPlanChangeNodes(published.getConfigSnapshot()));
    }

    private boolean isCnncQualityPlanChange(Integer formKey)
    {
        return BusinessFormKey.CNNC_QUALITY_PLAN_CHANGE.code().equals(formKey);
    }

    private String removeCnncPrepareNode(String configJson)
    {
        JSONObject config = JSON.parseObject(StringUtils.defaultIfEmpty(configJson, "{}"));
        JSONArray sections = config.getJSONArray("sections");
        if (sections != null)
        {
            JSONArray values = new JSONArray();
            for (int i = 0; i < sections.size(); i++)
            {
                JSONObject section = sections.getJSONObject(i);
                if (!"supplier_prepare".equals(trim(section.getString("key"))))
                {
                    values.add(section);
                }
            }
            config.put("sections", values);
        }
        JSONArray nodes = config.getJSONArray("nodes");
        if (nodes != null)
        {
            JSONArray values = new JSONArray();
            for (int i = 0; i < nodes.size(); i++)
            {
                JSONObject node = nodes.getJSONObject(i);
                String nodeCode = nodeCode(node, i);
                if ("SUPPLIER_PREPARE".equals(nodeCode))
                {
                    continue;
                }
                if ("CHANGE_DRAFT".equals(nodeCode))
                {
                    node.put("submitButtonText", "提交至审核确认");
                }
                values.add(node);
            }
            config.put("nodes", values);
        }
        return JSON.toJSONString(config);
    }

    private boolean isExpectedCnncQualityPlanChangeNodes(String configJson)
    {
        JSONArray nodes = readNodes(configJson);
        String[] expected = { "CHANGE_DRAFT", "SUPPLIER_REVIEW", "SUPPLIER_APPROVAL",
                "SUPERVISION_CONFIRM", "COMPLETED" };
        if (nodes.size() != expected.length)
        {
            return false;
        }
        for (int i = 0; i < expected.length; i++)
        {
            if (!expected[i].equals(nodeCode(nodes.getJSONObject(i), i)))
            {
                return false;
            }
        }
        return true;
    }

    @Override
    @Transactional
    public boolean isCurrentAssignee(Integer formKey, Long instanceId, Long userId)
    {
        if (userId == null)
        {
            return false;
        }
        formKey = requireFormKey(formKey);
        if (instanceId == null)
        {
            return isFirstNodeAssignee(formKey, userId);
        }
        SysWorkflowInstance instance = requireExisting(instanceId);
        if (!formKey.equals(normalizeInstanceFormKey(instance)))
        {
            return false;
        }
        if (selectPendingTask(instance, userId) != null) return true;
        JSONObject current = currentSnapshotNode(instance);
        return Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus())
                && isAllNode(current) && isStarterSubmitWithoutTask(instance, WORKFLOW_ACTION_SUBMIT)
                && isFirstNodeStarter(formKey, current, userId);
    }

    /** 列表按有效待办计算办理资格；首次未提交的首节点按发起资格计算。 */
    @Override
    @Transactional
    public <T> void fillWorkflowListPermissions(Integer formKey, List<T> rows, Long userId,
            Function<T, Long> instanceId, Predicate<T> blocked, BiConsumer<T, Boolean> setCanOperate)
    {
        if (rows == null || rows.isEmpty()) return;
        Map<Long, Boolean> permissions = new LinkedHashMap<>();
        List<Long> ids = rows.stream().filter(row -> !blocked.test(row)).map(instanceId)
                .filter(Objects::nonNull).distinct().toList();
        WorkflowReadSnapshot previous = workflowReadSnapshot.get();
        Map<Long, SysWorkflowInstance> instances = new LinkedHashMap<>();
        Map<Long, List<SysWorkflowTask>> tasks = new LinkedHashMap<>();
        if (userId != null && !ids.isEmpty())
        {
            // 仅完整的请求内事实可复用；另一用户的列表待办视图不能代替完整任务集合。
            if (previous != null && previous.completeTasks() && previous.ids().containsAll(ids))
            {
                instances.putAll(previous.instances());
                tasks.putAll(previous.tasks());
            }
            else
            {
                for (SysWorkflowInstance item : workflowInstanceMapper.selectWorkflowInstancesByIds(ids))
                    instances.put(item.getInstanceId(), item);
                for (SysWorkflowTask task : workflowTaskMapper.selectUserPendingTasksByInstanceIds(ids, userId,
                        RECORD_TYPE_TASK, WorkflowTaskStatus.PENDING.getCode(), NOTIFY_STATUS_ACTIVE))
                    tasks.computeIfAbsent(task.getInstanceId(), key -> new ArrayList<>()).add(task);
            }
        }
        // 此视图仅用于本页办理资格；不读取撤回日志、他人待办或整段历史，结束后立即清理。
        workflowReadSnapshot.set(new WorkflowReadSnapshot(new LinkedHashSet<>(ids), instances, tasks, new LinkedHashMap<>(),
                Map.of(), false, previous == null ? null : previous.start()));
        try
        {
            for (T row : rows)
            {
                boolean allowed = userId != null && !blocked.test(row)
                        && permissions.computeIfAbsent(instanceId.apply(row),
                                id -> canOperateWorkflowListInstance(formKey, id, userId));
                setCanOperate.accept(row, allowed);
            }
        }
        finally
        {
            if (previous == null) workflowReadSnapshot.remove();
            else workflowReadSnapshot.set(previous);
        }
    }

    /** 转办、追加办理以当前轮真实待办授权；配置缺失或实例异常时关闭入口，草稿仅认首节点资格。 */
    private boolean canOperateWorkflowListInstance(Integer formKey, Long instanceId, Long userId)
    {
        try
        {
            if (instanceId == null) return isFirstNodeAssignee(formKey, userId);
            SysWorkflowInstance instance = selectWorkflowInstanceById(instanceId);
            if (instance == null || !Objects.equals(requireFormKey(formKey), normalizeInstanceFormKey(instance))
                    || !Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus())
                    || instance.getCurrentNodeIndex() == null || instance.getCurrentNodeRound() == null)
                return false;
            JSONObject node = currentSnapshotNode(instance);
            if (node == null || !(Integer.valueOf(WorkflowNodeType.FILL.getCode()).equals(node.getInteger("type"))
                    || Integer.valueOf(WorkflowNodeType.APPROVAL.getCode()).equals(node.getInteger("type"))))
                return false;
            SysWorkflowTask task = selectPendingTask(instance, userId);
            if (task != null) return Objects.equals(instance.getCurrentNodeIndex(), task.getNodeIndex())
                    && StringUtils.equalsIgnoreCase(trim(instance.getCurrentNodeCode()), trim(task.getNodeCode()));
            if (!isAllNode(node) || !Integer.valueOf(0).equals(instance.getCurrentNodeIndex())
                    || !Integer.valueOf(1).equals(instance.getCurrentNodeRound())) return false;
            // 列表快照仅含本人的待办，首次发起必须额外排除他人的有效办理任务。
            List<SysWorkflowTask> pending = workflowTaskMapper.selectPendingWorkflowTasks(instanceId,
                    instance.getCurrentNodeRound(), RECORD_TYPE_TASK, WorkflowTaskStatus.PENDING.getCode());
            return (pending == null || pending.stream().noneMatch(item -> !isRcaAssistFillTask(instance, item)))
                    && isFirstNodeStarter(formKey, node, userId);
        }
        catch (ServiceException | JSONException | IllegalArgumentException ignored)
        {
            return false;
        }
    }

    @Override
    @Transactional
    public boolean isWorkflowAssignee(Integer formKey, Long userId)
    {
        if (userId == null)
        {
            return false;
        }
        JSONArray nodes = readEnabledSnapshotNodes(formKey);
        JSONObject firstNode = firstNonEndNode(nodes);
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (node == firstNode ? isFirstNodeStarter(formKey, node, userId)
                    : isConfiguredNodeAssignee(formKey, node, userId))
            {
                return true;
            }
        }
        return false;
    }

    @Override
    @Transactional
    public boolean isWorkflowCcRecipient(Integer formKey, Long userId)
    {
        if (userId == null)
        {
            return false;
        }
        JSONArray nodes = readEnabledSnapshotNodes(formKey);
        for (int i = 0; i < nodes.size(); i++)
        {
            if (containsAssignee(nodes.getJSONObject(i).getJSONArray("ccAssignees"), userId))
            {
                return true;
            }
        }
        return false;
    }

    @Override
    @Transactional
    public boolean isFirstNodeAssignee(Integer formKey, Long userId)
    {
        if (userId == null)
        {
            return false;
        }
        JSONArray nodes = readEnabledSnapshotNodes(formKey);
        JSONObject firstNode = firstNonEndNode(nodes);
        return isFirstNodeStarter(formKey, firstNode, userId);
    }

    @Override
    @Transactional
    public boolean hasFirstNodeAssignees(Integer formKey)
    {
        JSONObject firstNode = firstNonEndNode(readEnabledSnapshotNodes(formKey));
        // “所有人”明确使用新增授权，空名单也不能回退到编辑或其它动作权限。
        return firstNode != null && (isAllNode(firstNode) || hasAssignees(firstNode));
    }

    /** 旧快照可能没有策略字段，继续按其明确名单判权，不推断为所有人。 */
    private boolean isAllNode(JSONObject node)
    {
        return node != null && node.get("operatorStrategy") != null
                && OPERATOR_STRATEGY_ALL.equals(operatorStrategy(node));
    }

    /** 首节点“所有人”只认对应菜单新增授权；其它策略继续按配置名单判断。 */
    private boolean isFirstNodeStarter(Integer formKey, JSONObject firstNode, Long userId)
    {
        if (firstNode == null || userId == null || isEndNode(firstNode)) return false;
        if (!isAllNode(firstNode)) return isConfiguredNodeAssignee(formKey, firstNode, userId);
        BusinessFormKey form = BusinessFormKey.fromCode(formKey);
        JSONObject start = currentStartReadContext(formKey, userId);
        return form != null && com.liangyu.system.service.BusinessFormMenuService.resolve(form) != null
                && (start == null ? userMapper.hasWorkflowStartAddPermission(com.liangyu.system.service.BusinessFormMenuService.resolve(form), userId)
                        : start.getBooleanValue("hasAddPermission"));
    }

    /** 仅复用同一请求、同一表单与用户的实时发起事实，不影响其它调用方的查询路径。 */
    private JSONObject currentStartReadContext(Integer formKey, Long userId)
    {
        WorkflowReadSnapshot snapshot = workflowReadSnapshot.get();
        JSONObject start = snapshot == null ? null : snapshot.start();
        return start != null && Objects.equals(formKey, start.getInteger("formKey"))
                && (userId == null || Objects.equals(userId, start.getLong("userId"))) ? start : null;
    }

    private String startDisabledReason(JSONObject firstNode)
    {
        return isAllNode(firstNode) ? "当前用户没有对应业务菜单的新增权限，不能发起流程"
                : "当前用户没有办理人权限，不能提交";
    }

    /** 历史非首节点“所有人”的选人规则；首次发起独立使用 isFirstNodeStarter。 */
    private boolean isConfiguredNodeAssignee(Integer formKey, JSONObject node, Long userId)
    {
        if (node == null || userId == null || isEndNode(node)) return false;
        if (!isAllNode(node))
            return containsAssignee(node.getJSONArray("assignees"), userId);
        BusinessFormKey form = BusinessFormKey.fromCode(formKey);
        if (form == null || com.liangyu.system.service.BusinessFormMenuService.resolve(form) == null) return false;
        List<SysUser> users = userMapper.selectWorkflowActionAssignees(com.liangyu.system.service.BusinessFormMenuService.resolve(form),
                workflowMenuActionKeys(form, node));
        return users != null && users.stream().anyMatch(user -> userId.equals(user.getUserId()));
    }

    /** 流程统一提交动作兼容既有业务菜单编码；按正文区块限定别名，防止首节点权限扩散到后续节点。 */
    private List<String> workflowMenuActionKeys(BusinessFormKey form, JSONObject node)
    {
        List<String> actions = toStringList(node.getJSONArray("actions"));
        if (!actions.contains(WORKFLOW_ACTION_SUBMIT)) return actions;
        JSONArray sections = node.getJSONArray("sectionKeys");
        if (sections == null) return actions;
        if (form == BusinessFormKey.INTERNAL_WITNESS_PLAN)
        {
            if (sections.contains("plan_basic")) actions.add("issue");
            else if (sections.contains("area_confirm")) actions.add("confirm");
        }
        else if (form == BusinessFormKey.WORK_CONTACT && sections.contains("stage1_info"))
        {
            actions.add("start");
        }
        return actions;
    }

    /** 判断用户是否为当前启用流程配置的流程管理员。 */
    @Override
    public boolean isWorkflowManager(Integer formKey, Long userId)
    {
        if (userId == null)
        {
            return false;
        }
        formKey = requireFormKey(formKey);
        WorkflowReadSnapshot snapshot = workflowReadSnapshot.get();
        if (snapshot != null && snapshot.managers().containsKey(formKey))
            return userId.equals(snapshot.managers().get(formKey));
        WorkflowWriteBatch changes = workflowWriteBatch.get();
        if (changes != null && changes.runtimeContextLoaded && BusinessFormKey.isWitnessNotice(formKey))
            return userId.equals(changes.managerUserId);
        SysWorkflowConfig config = workflowConfigMapper.selectEnabledWorkflowConfigByFormKey(formKey, null);
        return config != null && userId.equals(config.getManagerUserId());
    }

    private JSONArray readEnabledSnapshotNodes(Integer formKey)
    {
        formKey = requireFormKey(formKey);
        try
        {
            return readNodes(ensureEnabledWorkflowSnapshot(formKey, null).getConfigSnapshot());
        }
        catch (ServiceException ignored)
        {
            // 查询权限在流程停用时降级为空；创建和推进实例仍由 ensureEnabledWorkflowSnapshot 阻断。
            return new JSONArray();
        }
    }

    private JSONObject firstNonEndNode(JSONArray nodes)
    {
        if (nodes == null) return null;
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (!isEndNode(node)) return node;
        }
        return null;
    }

    private boolean hasAssignees(JSONObject node)
    {
        JSONArray assignees = node == null ? null : node.getJSONArray("assignees");
        return assignees != null && !assignees.isEmpty();
    }

    private boolean containsAssignee(JSONArray assignees, Long userId)
    {
        if (assignees == null) return false;
        for (int i = 0; i < assignees.size(); i++)
        {
            JSONObject assignee = assignees.getJSONObject(i);
            if (userId.equals(assignee.getLong("userId")))
            {
                return true;
            }
        }
        return false;
    }

    private LinkedHashSet<Long> normalizePositiveIds(List<Long> userIds)
    {
        LinkedHashSet<Long> values = new LinkedHashSet<>();
        if (userIds == null)
        {
            return values;
        }
        for (Long userId : userIds)
        {
            if (userId != null && userId > 0)
            {
                values.add(userId);
            }
        }
        return values;
    }

    @Override
    @Transactional
    public SysWorkflowInstance startWorkflowInstance(Long formType, Long businessId, String businessNo, String createBy)
    {
        return startWorkflowInstance(requireFormKey(formType), businessId, businessNo, createBy);
    }

    @Override
    @Transactional
    public SysWorkflowInstance startWorkflowInstance(Integer formKey, Long businessId, String businessNo, String createBy)
    {
        return startWorkflowInstance(formKey, businessId, businessNo, createBy, Map.of());
    }

    @Override
    @Transactional
    public SysWorkflowInstance startWorkflowInstance(Integer formKey, Long businessId, String businessNo, String createBy,
            Map<Integer, List<Long>> nodeAssigneeOverrides)
    {
        // 实例、首节点任务和发起日志必须同时成功或同时回滚。
        formKey = requireFormKey(formKey);
        if (businessId == null)
        {
            throw new ServiceException("关联表单和业务ID不能为空");
        }
        if (workflowInstanceMapper.selectWorkflowInstanceByBusiness(formKey, businessId) != null)
        {
            throw new ServiceException("该业务单据已存在流程实例");
        }
        SysWorkflowConfigSnapshot published = ensureEnabledWorkflowSnapshot(formKey, createBy);
        JSONObject configSnapshot = JSON.parseObject(published.getConfigSnapshot());
        JSONArray nodes = configSnapshot.getJSONArray("nodes");
        if (nodes == null || nodes.isEmpty())
        {
            throw new ServiceException("Workflow config has no nodes");
        }
        initializeQualityReleaseOwners(formKey, businessId, configSnapshot, true);
        initializeWitnessNoticeOwners(formKey, businessId, configSnapshot);
        initializeInternalAttendanceAssignees(formKey, nodes);
        requireExplicitSignModes(nodes);
        resolvePostCcAssignees(nodes);
        resolveInitiatorAssignees(nodes, createBy);
        applyNodeAssigneeOverrides(nodes, nodeAssigneeOverrides);
        SysWorkflowInstance instance = new SysWorkflowInstance();
        instance.setConfigId(published.getConfigId());
        instance.setFlowCode(published.getFlowCode());
        instance.setFlowName(published.getFlowName());
        instance.setFormKey(formKey);
        instance.setFormType(published.getFormType());
        instance.setVersion(published.getVersion());
        instance.setBusinessId(businessId);
        instance.setBusinessNo(trim(businessNo));
        instance.setConfigSnapshot(configSnapshot.toJSONString());
        instance.setInstanceStatus(WorkflowInstanceStatus.RUNNING.getCode());
        instance.setDelFlag(DEL_FLAG_NORMAL);
        instance.setCreateBy(createBy);
        applyNode(instance, nodes, 0);
        workflowInstanceMapper.insertWorkflowInstance(instance);
        insertLog(instance, null, WorkflowLogEventType.START, WorkflowLogResultType.ADVANCED,
                0, null, createBy, createBy + "发起流程", null);
        createCcNotificationTasks(instance, nodes.getJSONObject(0), 0, instance.getCurrentNodeRound(),
                WorkflowCcTiming.NODE_ENTERED);
        return instance;
    }

    @Override
    @Transactional
    public SysWorkflowInstance restartWorkflowInstance(Integer formKey, Long businessId, String businessNo, String createBy,
            Map<Integer, List<Long>> nodeAssigneeOverrides)
    {
        formKey = requireFormKey(formKey);
        if (businessId == null)
        {
            throw new ServiceException("关联表单和业务ID不能为空");
        }
        SysWorkflowInstance existed = workflowInstanceMapper.selectWorkflowInstanceByBusiness(formKey, businessId);
        if (existed == null)
        {
            return startWorkflowInstance(formKey, businessId, businessNo, createBy, nodeAssigneeOverrides);
        }
        SysWorkflowInstance instance = requireLocked(existed.getInstanceId());
        if (!Integer.valueOf(WorkflowInstanceStatus.CANCELLED.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("只有已取消的流程实例才能重新下达");
        }
        SysWorkflowConfigSnapshot published = ensureEnabledWorkflowSnapshot(formKey, createBy);
        JSONObject configSnapshot = JSON.parseObject(published.getConfigSnapshot());
        JSONArray nodes = configSnapshot.getJSONArray("nodes");
        if (nodes == null || nodes.isEmpty())
        {
            throw new ServiceException("Workflow config has no nodes");
        }
        requireExplicitSignModes(nodes);
        resolvePostCcAssignees(nodes);
        resolveInitiatorAssignees(nodes, createBy);
        applyNodeAssigneeOverrides(nodes, nodeAssigneeOverrides);
        instance.setConfigId(published.getConfigId());
        instance.setFlowCode(published.getFlowCode());
        instance.setFlowName(published.getFlowName());
        instance.setFormType(published.getFormType());
        instance.setVersion(published.getVersion());
        instance.setBusinessNo(trim(businessNo));
        instance.setConfigSnapshot(configSnapshot.toJSONString());
        instance.setCurrentAction(null);
        instance.setRollbackContextJson(null);
        instance.setInstanceStatus(WorkflowInstanceStatus.RUNNING.getCode());
        instance.setRemark(trim(createBy));
        instance.setUpdateBy(createBy);
        applyNode(instance, nodes, 0);
        persistWorkflowInstance(instance);
        insertLog(instance, null, WorkflowLogEventType.START, WorkflowLogResultType.ADVANCED,
                0, null, createBy, createBy + "重新发起流程", null);
        createCcNotificationTasks(instance, nodes.getJSONObject(0), 0, instance.getCurrentNodeRound(),
                WorkflowCcTiming.NODE_ENTERED);
        return instance;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void initializeWitnessProjectManagerInvitation(Long instanceId, Long operatorUserId, String updateBy)
    {
        rememberWitnessProjectManager(instanceId, null, "", operatorUserId, updateBy);
        SysWorkflowInstance instance = requireLocked(instanceId);
        JSONObject snapshot = JSON.parseObject(instance.getConfigSnapshot());
        JSONObject manager = snapshot.getJSONObject("witnessProjectManager");
        manager.put("mode", WitnessNoticeSupplementSupport.MANUAL);
        manager.put("invited", false);
        manager.put("invitationVersion", 0);
        instance.setConfigSnapshot(snapshot.toJSONString());
        persistWorkflowInstance(instance);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateWitnessProjectManagerInvitation(Long instanceId, Integer expectedNodeRound, Integer invitationVersion,
            String action, Long managerUserId, String managerUserName, Long operatorUserId, String updateBy)
    {
        SysWorkflowInstance instance = requireLocked(instanceId);
        JSONObject manager = WitnessNoticeSupplementSupport.invitation(instance);
        if (!BusinessFormKey.isWitnessNotice(instance.getFormKey()) || !WitnessNoticeSupplementSupport.isManual(instance)
                || !WitnessNoticeSupplementSupport.isActive(instance)
                || !Objects.equals(expectedNodeRound, instance.getCurrentNodeRound())
                || invitationVersion == null || invitationVersion != manager.getIntValue("invitationVersion"))
            throw new ServiceException("项目经理邀请已变化，请刷新后重试");
        boolean invited = WitnessNoticeSupplementSupport.isInvited(instance);
        if ("submit".equals(action))
        {
            if (!invited || !WitnessNoticeSupplementSupport.containsUser(instance, operatorUserId))
                throw new ServiceException("当前用户没有有效的项目经理协填邀请");
            SysWorkflowTask owned = safeTasks(selectCurrentRoundTasks(instance, RECORD_TYPE_CC_NOTICE)).stream()
                    .filter(task -> WitnessNoticeSupplementSupport.TASK_ACTION.equals(task.getActionCode())
                            && Objects.equals(task.getAssigneeUserId(), operatorUserId)
                            && (Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(task.getTaskStatus())
                                || Integer.valueOf(WorkflowTaskStatus.DONE.getCode()).equals(task.getTaskStatus())))
                    .findFirst().orElseThrow(() -> new ServiceException("项目经理协填待办已失效"));
            if (Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(owned.getTaskStatus()))
            {
                owned.setTaskStatus(WorkflowTaskStatus.DONE.getCode());
                owned.setOperateTime(new Date());
                owned.setUpdateBy(updateBy);
                persistWorkflowTask(owned);
            }
            return;
        }
        requirePendingTask(instance, operatorUserId);
        if ("invite".equals(action))
        {
            if (invited) throw new ServiceException("请先撤回当前邀请再重新选择项目经理");
            if (managerUserId == null || selectWorkflowAssigneeUsers(List.of(managerUserId)).size() != 1)
                throw new ServiceException("请选择有效的项目经理");
            manager.put("userId", managerUserId);
            manager.put("userName", managerUserName);
            manager.put("invited", true);
            manager.put("nodeRound", instance.getCurrentNodeRound());
        }
        else if ("withdraw".equals(action))
        {
            if (!invited) throw new ServiceException("当前没有可撤回的项目经理邀请");
            for (SysWorkflowTask task : safeTasks(selectCurrentRoundTasks(instance, RECORD_TYPE_CC_NOTICE)))
                if (WitnessNoticeSupplementSupport.TASK_ACTION.equals(task.getActionCode())
                        && (Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(task.getTaskStatus())
                            || Integer.valueOf(WorkflowTaskStatus.DONE.getCode()).equals(task.getTaskStatus())))
                    cancelTask(task, "项目经理邀请已撤回", updateBy);
            manager.put("invited", false);
        }
        else throw new ServiceException("不支持的项目经理邀请操作");
        manager.put("invitationVersion", manager.getIntValue("invitationVersion") + 1);
        JSONObject snapshot = JSON.parseObject(instance.getConfigSnapshot());
        snapshot.put("witnessProjectManager", manager);
        instance.setConfigSnapshot(snapshot.toJSONString());
        instance.setUpdateBy(updateBy);
        persistWorkflowInstance(instance);
        if ("invite".equals(action)) createWitnessSupplementTasks(instance);
    }

    /** 与节点1保存及推进共用实例行锁和批量写上下文，显式空选择覆盖旧人选。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void rememberWitnessProjectManager(Long instanceId, Long managerUserId, String managerUserName,
            Long operatorUserId, String updateBy)
    {
        SysWorkflowInstance instance = requireLocked(instanceId);
        JSONObject snapshot = JSON.parseObject(instance.getConfigSnapshot());
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        JSONObject current = nodes.getJSONObject(index);
        if (!BusinessFormKey.isWitnessNotice(instance.getFormKey())
                || !Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus())
                || current.getJSONArray("sectionKeys") == null
                || !current.getJSONArray("sectionKeys").contains("notice_entry"))
            throw new ServiceException("只有见证通知节点1可指定项目经理");
        if (isStarterSubmitWithoutTask(instance, WORKFLOW_ACTION_SUBMIT))
        {
            if (isAllNode(current) && !isFirstNodeStarter(instance.getFormKey(), current, operatorUserId))
                throw new ServiceException(startDisabledReason(current));
        }
        else requirePendingTask(instance, operatorUserId);
        JSONObject manager = new JSONObject();
        manager.put("userId", managerUserId);
        manager.put("userName", managerUserName);
        snapshot.put("witnessProjectManager", manager);
        instance.setConfigSnapshot(snapshot.toJSONString());
        instance.setUpdateBy(updateBy);
        persistWorkflowInstance(instance);
    }

    @Override
    @Transactional
    public SysWorkflowInstance advanceWorkflowInstance(Long instanceId, int expectedNodeIndex, String action, Long operatorUserId,
            String operator, String opinion, String updateBy)
    {
        return advanceWorkflowInstance(instanceId, expectedNodeIndex, action, operatorUserId, operator, opinion, updateBy, null);
    }

    @Override
    @Transactional
    public SysWorkflowInstance advanceWorkflowInstance(Long instanceId, int expectedNodeIndex, String action, Long operatorUserId,
            String operator, String opinion, String updateBy, List<Long> additionalTargetAssigneeIds)
    {
        return advanceWorkflowInstance(instanceId, expectedNodeIndex, action, operatorUserId,
                operator, opinion, updateBy, additionalTargetAssigneeIds, null);
    }

    @Override
    @Transactional
    public SysWorkflowInstance advanceWorkflowInstance(Long instanceId, int expectedNodeIndex, String action, Long operatorUserId,
            String operator, String opinion, String updateBy, List<Long> additionalTargetAssigneeIds,
            Integer directEndNodeIndex)
    {
        return doAdvanceWorkflowInstance(instanceId, expectedNodeIndex, action, operatorUserId, operator, opinion,
                updateBy, additionalTargetAssigneeIds, directEndNodeIndex, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysWorkflowInstance advanceWorkflowInstanceWithAttachments(Long instanceId, int expectedNodeIndex,
            String action, Long operatorUserId, String operator, String opinion, String updateBy,
            List<Long> additionalTargetAssigneeIds, String attachmentJson)
    {
        return doAdvanceWorkflowInstance(instanceId, expectedNodeIndex, action, operatorUserId, operator, opinion,
                updateBy, additionalTargetAssigneeIds, null, attachmentJson);
    }

    /** 推进主流程的唯一实现；目标办理人由冻结配置及本次已校验的选人共同确定。 */
    private SysWorkflowInstance doAdvanceWorkflowInstance(Long instanceId, int expectedNodeIndex, String action,
            Long operatorUserId, String operator, String opinion, String updateBy,
            List<Long> additionalTargetAssigneeIds, Integer directEndNodeIndex,
            String attachmentJson)
    {
        // 行锁与 expectedNodeIndex 双重拦截重复提交；任务状态决定操作者是否仍可办理。
        SysWorkflowInstance instance = requireLocked(instanceId);
        requireExpectedNode(instance, expectedNodeIndex);
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能继续办理");
        }
        action = trim(action);
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        JSONObject current = nodes.getJSONObject(instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex());
        if (StringUtils.isEmpty(action))
        {
            throw new ServiceException("流程动作不能为空");
        }
        if (!hasAction(current, action))
        {
            throw new ServiceException("当前节点不允许执行该动作");
        }
        boolean starterSubmitWithoutTask = isStarterSubmitWithoutTask(instance, action);
        // 首次提交复验实时新增授权；已有待办仍按冻结任务办理。
        if (starterSubmitWithoutTask && isAllNode(current)
                && !isFirstNodeStarter(instance.getFormKey(), current, operatorUserId))
            throw new ServiceException(startDisabledReason(current));
        SysWorkflowTask task = starterSubmitWithoutTask ? null : requirePendingTask(instance, operatorUserId);
        WorkflowSignMode signMode = WorkflowSignMode.fromCode(current.getInteger("signMode"), current.getString("name"));
        List<SysWorkflowTask> cancelledTasks = starterSubmitWithoutTask || (task != null && signMode == WorkflowSignMode.OR_SIGN)
                ? selectEffectivePendingWorkflowTasks(instance) : List.of();
        JSONArray selectedTargetAssignees = new JSONArray();
        if (starterSubmitWithoutTask || signMode != WorkflowSignMode.ALL_SIGN
                || selectEffectivePendingWorkflowTasks(instance).size() <= 1)
        {
            int currentIndex = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
            int targetIndex = directEndNodeIndex == null
                    ? nextNodeIndexForAdvance(instance, activeRollbackContext(instance), currentIndex)
                    : requireQualityReleaseDirectEnd(instance, nodes, currentIndex, directEndNodeIndex);
            if (targetIndex < nodes.size() && nodes.getJSONObject(targetIndex).containsKey("witnessAlternateUserIds")
                    && additionalTargetAssigneeIds != null && !additionalTargetAssigneeIds.isEmpty())
                throw new ServiceException("客户出席节点办理人由协议A及节点预设人员确定，不能临时追加");
            if (targetIndex < nodes.size() && !isEndNode(nodes.getJSONObject(targetIndex))
                    && (isManualAssigneeNode(nodes.getJSONObject(targetIndex))
                        || (additionalTargetAssigneeIds != null && !additionalTargetAssigneeIds.isEmpty())))
            {
                // 回显只提供默认选择；手选和追加人员均须在任务写入前重新校验当前有效性。
                selectedTargetAssignees = resolveManualTargetAssignees(
                        nodes.getJSONObject(targetIndex), additionalTargetAssigneeIds);
            }
        }
        String normalizedOpinion = normalizeOpinion(opinion);
        SysWorkflowTask logTask = task == null ? transientTask(instance) : task;
        if (task != null)
        {
            task.setTaskStatus(WorkflowTaskStatus.DONE.getCode());
            task.setActionCode(action);
            task.setOpinion(normalizedOpinion);
            if (attachmentJson != null) task.setAttachmentJson(attachmentJson);
            task.setUpdateBy(updateBy);
            persistWorkflowTask(task);
        }
        instance.setCurrentAction(action);
        instance.setRemark(trim(operator));
        instance.setUpdateBy(updateBy);
        if (task != null && signMode == WorkflowSignMode.ALL_SIGN
                && !selectEffectivePendingWorkflowTasks(instance).isEmpty())
        {
            // 会签未全部完成时只更新本人的任务和当前待办摘要，不推进实例节点。
            refreshAssigneeSummary(instance);
            persistWorkflowInstance(instance);
            insertLog(instance, task, WorkflowLogEventType.fromAction(action), WorkflowLogResultType.HANDLED,
                    0, operatorUserId, operator, WorkflowLogEventType.fromAction(action).getLabel(), normalizedOpinion);
            return instance;
        }
        if (starterSubmitWithoutTask)
        {
            cancelPendingWorkflowTasks(instanceId, instance.getCurrentNodeRound(), null,
                    WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(), "首节点已提交", updateBy);
            // 首节点进入时的抄送仍应可读，但原有协填等通知按旧规则关闭。
            cancelPendingWorkflowNotices(instanceId, instance.getCurrentNodeRound(),
                    WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(),
                    "首节点已提交", updateBy, true);
        }
        if (task != null && signMode == WorkflowSignMode.OR_SIGN)
        {
            // 或签由一人完成即流转，同轮其他待办取消但必须保留历史和审计日志。
            cancelPendingWorkflowTasks(instanceId, instance.getCurrentNodeRound(), task.getTaskId(),
                    WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(),
                    "节点已由" + operator + "办理", updateBy);
        }
        int currentNodeIndex = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        JSONObject rollbackContext = activeRollbackContext(instance);
        int nextIndex = directEndNodeIndex == null
                ? nextNodeIndexForAdvance(instance, rollbackContext, currentNodeIndex)
                : requireQualityReleaseDirectEnd(instance, nodes, currentNodeIndex, directEndNodeIndex);
        boolean consumeRollbackContext = rollbackContext != null
                && currentNodeIndex == rollbackContext.getIntValue("toNodeIndex");
        finishWitnessSupplementTasks(instance, updateBy);
        if (nextIndex >= nodes.size() || isEndNode(nodes.getJSONObject(nextIndex)))
        {
            if (additionalTargetAssigneeIds != null && !additionalTargetAssigneeIds.isEmpty())
            {
                throw new ServiceException("流程办结节点无需指定办理人");
            }
            createCcNotificationTasks(instance, current, currentNodeIndex, instance.getCurrentNodeRound(),
                    WorkflowCcTiming.NODE_COMPLETED);
            if (nextIndex < nodes.size())
            {
                applyNode(instance, nodes, nextIndex);
                setTaskTarget(logTask, instance);
                updateTaskTarget(instance, task);
            }
            instance.setInstanceStatus(WorkflowInstanceStatus.COMPLETED.getCode());
            archiveCommunicationTodos(instance.getInstanceId());
            if (consumeRollbackContext)
            {
                instance.setRollbackContextJson(null);
            }
            persistWorkflowInstance(instance);
            insertLog(instance, logTask, WorkflowLogEventType.fromAction(action), WorkflowLogResultType.ADVANCED,
                    0, operatorUserId, operator, WorkflowLogEventType.fromAction(action).getLabel(), normalizedOpinion);
            insertCancelledLogs(instance, logTask, cancelledTasks, operator);
            insertLog(instance, null, WorkflowLogEventType.SYSTEM_COMPLETE, WorkflowLogResultType.COMPLETED,
                    1, null, "系统", "流程自动办结", null);
            createFlowFinishedCcNotifications(instance, nodes);
            return instance;
        }
        JSONObject nextNode = nodes.getJSONObject(nextIndex);
        prepareNodeEntryAssignees(instance, nextNode, nextIndex, shouldUseHistoricalAllAssignees(rollbackContext, currentNodeIndex, nextNode));
        if (isManualAssigneeNode(nextNode))
        {
            // 恢复的默认值也必须由本次请求显式提交，不能在后端静默沿用旧名单。
            nextNode.put("assignees", selectedTargetAssignees);
        }
        else
        {
            selectedTargetAssignees = appendAdditionalTargetAssignees(nextNode, selectedTargetAssignees);
        }
        createCcNotificationTasks(instance, current, currentNodeIndex, instance.getCurrentNodeRound(),
                WorkflowCcTiming.NODE_COMPLETED);
        applyNode(instance, nodes, nextIndex);
        rememberSubmitAssignees(instance, nodeCode(nextNode, nextIndex), selectedTargetAssignees);
        if (consumeRollbackContext)
        {
            instance.setRollbackContextJson(null);
        }
        setTaskTarget(logTask, instance);
        updateTaskTarget(instance, task);
        persistWorkflowInstance(instance);
        createNodeTasks(instance, nextNode);
        createCcNotificationTasks(instance, nextNode, nextIndex, instance.getCurrentNodeRound(),
                WorkflowCcTiming.NODE_ENTERED);
        insertLog(instance, logTask, WorkflowLogEventType.fromAction(action), WorkflowLogResultType.ADVANCED,
                0, operatorUserId, operator, WorkflowLogEventType.fromAction(action).getLabel(), normalizedOpinion);
        insertCancelledLogs(instance, logTask, cancelledTasks, operator);
        return instance;
    }

    /**
     * 在实例行锁内为当前会签轮次追加真实用户任务。
     *
     * 邀请人的原任务必须保持待办，后续由所有追加执行人分别办理，最后仍由邀请人提交并触发节点推进。
     */
    @Override
    @Transactional
    public SysWorkflowInstance appendCurrentNodeAssignees(Long instanceId, int expectedNodeIndex, List<Long> userIds,
            Long operatorUserId, String updateBy)
    {
        SysWorkflowInstance instance = requireLocked(instanceId);
        requireExpectedNode(instance, expectedNodeIndex);
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能追加办理人");
        }
        SysWorkflowTask inviterTask = requirePendingTask(instance, operatorUserId);
        if (CURRENT_NODE_ADDED_ASSIGNEE_REMARK.equals(inviterTask.getRemark()))
        {
            throw new ServiceException("追加执行人无权继续邀请办理人");
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        JSONObject current = nodes.getJSONObject(instance.getCurrentNodeIndex());
        if (WorkflowSignMode.fromCode(current.getInteger("signMode"), current.getString("name")) != WorkflowSignMode.ALL_SIGN)
        {
            throw new ServiceException("只有会签节点允许追加当前办理人");
        }
        LinkedHashSet<Long> requested = new LinkedHashSet<>();
        if (userIds != null)
        {
            for (Long userId : userIds)
            {
                if (userId != null && userId > 0)
                {
                    requested.add(userId);
                }
            }
        }
        if (requested.isEmpty())
        {
            throw new ServiceException("追加办理人不能为空");
        }
        List<SysWorkflowTask> roundTasks = workflowTaskMapper.selectWorkflowTasksByRound(
                instanceId, instance.getCurrentNodeRound(), RECORD_TYPE_TASK);
        Map<Long, SysWorkflowTask> reusableTasks = new LinkedHashMap<>();
        if (roundTasks != null)
        {
            for (SysWorkflowTask task : roundTasks)
            {
                if (task == null || task.getAssigneeUserId() == null)
                {
                    continue;
                }
                if (Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(task.getTaskStatus()))
                {
                    requested.remove(task.getAssigneeUserId());
                    continue;
                }
                if (Integer.valueOf(WorkflowTaskStatus.CANCELLED.getCode()).equals(task.getTaskStatus())
                        && CURRENT_NODE_ADDED_ASSIGNEE_REMARK.equals(trim(task.getRemark())))
                {
                    reusableTasks.putIfAbsent(task.getAssigneeUserId(), task);
                }
            }
        }
        if (requested.isEmpty())
        {
            return instance;
        }
        List<SysUser> users = selectWorkflowAssigneeUsers(new ArrayList<>(requested));
        if (users == null || users.size() != requested.size())
        {
            throw new ServiceException("追加办理人包含不存在、停用或已删除的用户");
        }
        WorkflowTaskDeadline deadline = resolveTaskDeadline(current, new Date());
        List<SysWorkflowTask> tasks = new ArrayList<>();
        boolean changed = false;
        for (SysUser user : users)
        {
            SysWorkflowTask reusableTask = reusableTasks.get(user.getUserId());
            if (reusableTask != null)
            {
                reactivateCurrentNodeTask(reusableTask, instance, user, WorkflowSignMode.ALL_SIGN.getCode(),
                        null, CURRENT_NODE_ADDED_ASSIGNEE_REMARK, deadline, updateBy);
                workflowTaskMapper.reactivateWorkflowTask(reusableTask);
                changed = true;
                continue;
            }
            SysWorkflowTask task = new SysWorkflowTask();
            task.setInstanceId(instanceId);
            task.setRecordType(RECORD_TYPE_TASK);
            task.setNodeRound(instance.getCurrentNodeRound());
            task.setNodeIndex(instance.getCurrentNodeIndex());
            task.setNodeCode(instance.getCurrentNodeCode());
            task.setNodeName(instance.getCurrentNodeName());
            task.setSignMode(WorkflowSignMode.ALL_SIGN.getCode());
            task.setAssigneeUserId(user.getUserId());
            task.setAssigneeUserName(StringUtils.isEmpty(user.getNickName()) ? user.getUserName() : user.getNickName());
            task.setTaskStatus(WorkflowTaskStatus.PENDING.getCode());
            task.setFormKey(instance.getFormKey());
            applyTaskDeadline(task, deadline);
            task.setRemark(CURRENT_NODE_ADDED_ASSIGNEE_REMARK);
            task.setDelFlag(DEL_FLAG_NORMAL);
            tasks.add(task);
        }
        if (!tasks.isEmpty())
        {
            insertWorkflowTasks(tasks);
            changed = true;
        }
        if (changed)
        {
            refreshAssigneeSummary(instance);
            instance.setUpdateBy(updateBy);
            persistWorkflowInstance(instance);
        }
        return instance;
    }

    /** 业务层已验证协填权限；通知接收人仅从锁定的当前节点真实办理任务中取得。 */
    @Override
    @Transactional
    public List<SysWorkflowTask> selectCurrentRcaAnalysisHandlers(Long instanceId, int expectedNodeIndex)
    {
        SysWorkflowInstance instance = requireLocked(instanceId);
        requireExpectedNode(instance, expectedNodeIndex);
        if (!BusinessFormKey.RCA.code().equals(instance.getFormKey())
                || !"ANALYSIS".equalsIgnoreCase(instance.getCurrentNodeCode())
                || !Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
            throw new ServiceException("意见整改单 原因分析节点已变化，请刷新后重试");
        return selectEffectivePendingWorkflowTasks(instance);
    }

    /** 措施完成消息仅通知当前轮真实办理人；节点已流转、退回重进或实例结束时拒绝旧保存请求。 */
    @Override
    @Transactional
    public List<SysWorkflowTask> selectCurrentRcaMeasureHandlers(Long instanceId, int expectedNodeIndex, int expectedNodeRound)
    {
        SysWorkflowInstance instance = requireLocked(instanceId);
        requireExpectedNode(instance, expectedNodeIndex);
        if (!BusinessFormKey.RCA.code().equals(instance.getFormKey())
                || !"DUTY_MEASURE".equalsIgnoreCase(instance.getCurrentNodeCode())
                || !Integer.valueOf(expectedNodeRound).equals(instance.getCurrentNodeRound())
                || !Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
            throw new ServiceException("意见整改单 纠正措施节点已变化，请刷新后重试");
        return selectEffectivePendingWorkflowTasks(instance);
    }

    /**
     * Adds current-round non-handler task records; RCA assist-fill records appear in user todo/done lists but never
     * satisfy handler checks used by submit, reject, communicate, transfer, rollback, withdraw or terminate.
     */
    @Override
    @Transactional
    public SysWorkflowInstance appendCurrentNodeNotices(Long instanceId, int expectedNodeIndex, List<Long> userIds,
            String actionCode, String remark, Long operatorUserId, String updateBy)
    {
        return appendNodeNotices(instanceId, expectedNodeIndex, userIds, actionCode, remark, 0L, operatorUserId, updateBy);
    }

    @Override
    @Transactional
    public SysWorkflowInstance appendRcaAnalysisBatchNotices(Long instanceId, int expectedNodeIndex, List<Long> userIds,
            long batchId, Long operatorUserId, String updateBy)
    {
        return appendNodeNotices(instanceId, expectedNodeIndex, userIds, "analysisFill", "原因分析协填通知",
                batchId, operatorUserId, updateBy);
    }

    private SysWorkflowInstance appendNodeNotices(Long instanceId, int expectedNodeIndex, List<Long> userIds,
            String actionCode, String remark, long batchId, Long operatorUserId, String updateBy)
    {
        SysWorkflowInstance instance = requireLocked(instanceId);
        requireExpectedNode(instance, expectedNodeIndex);
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能追加通知");
        }
        requirePendingTask(instance, operatorUserId);
        LinkedHashSet<Long> requested = normalizePositiveIds(userIds);
        if (requested.isEmpty())
        {
            throw new ServiceException("通知人员不能为空");
        }
        boolean rcaAssistNotice = isRcaAssistNotice(instance, actionCode);
        List<SysWorkflowTask> existing = new ArrayList<>(safeTasks(selectCurrentRoundTasks(instance, RECORD_TYPE_CC_NOTICE)));
        if (rcaAssistNotice)
        {
            existing.addAll(safeTasks(selectCurrentRoundTasks(instance, RECORD_TYPE_TASK)));
        }
        Map<Long, SysWorkflowTask> reusableTasks = new LinkedHashMap<>();
        if (existing != null)
        {
            for (SysWorkflowTask task : existing)
            {
                if (task == null || task.getAssigneeUserId() == null)
                {
                    continue;
                }
                if (rcaAssistNotice && isCurrentNodeSnapshotAssignee(instance, task))
                {
                    if (requested.contains(task.getAssigneeUserId()))
                    {
                        throw new ServiceException("意见整改单协填人员不能包含当前节点办理人");
                    }
                    continue;
                }
                if ("analysisFill".equals(actionCode) && batchId != analysisTaskBatchId(task)) continue;
                if (Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(task.getTaskStatus())
                        && (!rcaAssistNotice || isRcaAssistFillTask(task, actionCode, remark)))
                {
                    requested.remove(task.getAssigneeUserId());
                    continue;
                }
                if ((rcaAssistNotice && isRecoverableRcaAssistFillTask(task, actionCode, remark))
                        || (!rcaAssistNotice
                            && Integer.valueOf(WorkflowTaskStatus.CANCELLED.getCode()).equals(task.getTaskStatus())
                            && StringUtils.equals(trim(task.getActionCode()), trim(actionCode))))
                {
                    reusableTasks.putIfAbsent(task.getAssigneeUserId(), task);
                }
            }
        }
        if (requested.isEmpty())
        {
            return instance;
        }
        List<SysUser> users = selectWorkflowAssigneeUsers(new ArrayList<>(requested));
        if (users == null || users.size() != requested.size())
        {
            throw new ServiceException("通知人员包含不存在、停用或已删除的用户");
        }
        WorkflowTaskDeadline notificationDeadline = rcaAssistNotice
                ? resolveRcaAssistFillDeadline(actionCode, new Date()) : emptyTaskDeadline(new Date());
        List<SysWorkflowTask> tasks = new ArrayList<>();
        for (SysUser user : users)
        {
            SysWorkflowTask reusableTask = reusableTasks.get(user.getUserId());
            if (reusableTask != null)
            {
                reusableTask.setRecordType(RECORD_TYPE_CC_NOTICE);
                reactivateCurrentNodeTask(reusableTask, instance, user, WorkflowSignMode.OR_SIGN.getCode(),
                        trim(actionCode), trim(remark), notificationDeadline, updateBy);
                workflowTaskMapper.reactivateWorkflowTask(reusableTask);
                continue;
            }
            SysWorkflowTask task = new SysWorkflowTask();
            task.setInstanceId(instanceId);
            task.setRecordType(RECORD_TYPE_CC_NOTICE);
            task.setNodeRound(instance.getCurrentNodeRound());
            task.setRcaAnalysisBatchId(batchId);
            task.setNodeIndex(instance.getCurrentNodeIndex());
            task.setNodeCode(instance.getCurrentNodeCode());
            task.setNodeName(instance.getCurrentNodeName());
            task.setSignMode(WorkflowSignMode.OR_SIGN.getCode());
            task.setAssigneeUserId(user.getUserId());
            task.setAssigneeUserName(userDisplayName(user));
            task.setTaskStatus(WorkflowTaskStatus.PENDING.getCode());
            task.setActionCode(trim(actionCode));
            task.setFormKey(instance.getFormKey());
            applyTaskDeadline(task, notificationDeadline);
            task.setRemark(trim(remark));
            task.setDelFlag(DEL_FLAG_NORMAL);
            tasks.add(task);
        }
        if (!tasks.isEmpty())
        {
            insertWorkflowTasks(tasks);
        }
        return instance;
    }

    private long analysisTaskBatchId(SysWorkflowTask task)
    {
        return task.getRcaAnalysisBatchId() == null ? 0L : task.getRcaAnalysisBatchId();
    }

    @Override
    @Transactional
    public int updateRcaAnalysisBatchTasks(Long instanceId, int expectedNodeIndex, long batchId, List<Long> userIds,
            boolean cancel, String updateBy)
    {
        SysWorkflowInstance instance = requireLocked(instanceId);
        requireExpectedNode(instance, expectedNodeIndex);
        if (!BusinessFormKey.RCA.code().equals(instance.getFormKey())
                || !Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
            throw new ServiceException("分析邀请已失效，请刷新后重试");
        Set<Long> users = new LinkedHashSet<>(userIds);
        List<SysWorkflowTask> tasks = new ArrayList<>(safeTasks(selectCurrentRoundTasks(instance, RECORD_TYPE_CC_NOTICE)));
        tasks.addAll(safeTasks(selectCurrentRoundTasks(instance, RECORD_TYPE_TASK)));
        int count = 0;
        for (SysWorkflowTask task : tasks)
        {
            if (isCurrentNodeSnapshotAssignee(instance, task) || analysisTaskBatchId(task) != batchId
                    || !users.contains(task.getAssigneeUserId())
                    || !isActiveRcaAssistFillTask(task, "analysisFill", "原因分析协填通知", CURRENT_NODE_ADDED_ASSIGNEE_REMARK)) continue;
            if (cancel) count += cancelTask(task, "邀请已撤回", updateBy);
            else if (Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(task.getTaskStatus()))
            {
                task.setTaskStatus(WorkflowTaskStatus.DONE.getCode());
                task.setActionCode("analysisFill");
                task.setOperateTime(new Date());
                task.setUpdateBy(updateBy);
                count += persistWorkflowTask(task);
            }
        }
        return count;
    }

    /**
     * RCA 撤回重邀复用当前轮唯一槽位，避免同一用户再次 insert 撞任务唯一键。
     */
    private void reactivateCurrentNodeTask(SysWorkflowTask task, SysWorkflowInstance instance, SysUser user,
            Integer signMode, String actionCode, String remark, WorkflowTaskDeadline deadline, String updateBy)
    {
        task.setNodeIndex(instance.getCurrentNodeIndex());
        task.setNodeCode(instance.getCurrentNodeCode());
        task.setNodeName(instance.getCurrentNodeName());
        task.setSignMode(signMode);
        task.setAssigneeUserName(userDisplayName(user));
        task.setTaskStatus(WorkflowTaskStatus.PENDING.getCode());
        task.setActionCode(actionCode);
        task.setOpinion(null);
        task.setToNodeCode(null);
        task.setToNodeName(null);
        task.setReadStatus(READ_STATUS_UNREAD);
        task.setReadTime(null);
        task.setOperateTime(null);
        task.setFormKey(instance.getFormKey());
        applyTaskDeadline(task, deadline == null ? emptyTaskDeadline(new Date()) : deadline);
        task.setRemark(remark);
        task.setDelFlag(DEL_FLAG_NORMAL);
        task.setUpdateBy(updateBy);
    }

    /** Cancels current-round notification tasks that exactly match the RCA invitation marker. */
    @Override
    @Transactional
    public int cancelCurrentNodeNotices(Long instanceId, int expectedNodeIndex, String actionCode, String remark,
            String cancelRemark, String updateBy)
    {
        SysWorkflowInstance instance = requireLocked(instanceId);
        requireExpectedNode(instance, expectedNodeIndex);
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能撤回邀请");
        }
        List<SysWorkflowTask> tasks = workflowTaskMapper.selectPendingWorkflowTasks(
                instanceId, instance.getCurrentNodeRound(), RECORD_TYPE_CC_NOTICE,
                WorkflowTaskStatus.PENDING.getCode());
        int count = 0;
        if (tasks != null)
        {
            for (SysWorkflowTask task : tasks)
            {
                if (task == null
                        || !StringUtils.equals(trim(actionCode), trim(task.getActionCode()))
                        || !StringUtils.equals(trim(remark), trim(task.getRemark())))
                {
                    continue;
                }
                count += cancelTask(task, cancelRemark, updateBy);
            }
        }
        return count;
    }

    /**
     * RCA 撤回邀请要让未办和已办协填任务都退出当前有效办理范围，重新邀请时再按当前表格人员恢复。
     */
    @Override
    @Transactional
    public int cancelCurrentNodeRcaAssistFillTasks(Long instanceId, int expectedNodeIndex, String actionCode,
            String noticeRemark, String legacyRemark, String cancelRemark, String updateBy)
    {
        SysWorkflowInstance instance = requireLocked(instanceId);
        requireExpectedNode(instance, expectedNodeIndex);
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能撤回邀请");
        }
        List<SysWorkflowTask> tasks = new ArrayList<>(safeTasks(workflowTaskMapper.selectWorkflowTasksByRound(
                instanceId, instance.getCurrentNodeRound(), RECORD_TYPE_CC_NOTICE)));
        tasks.addAll(safeTasks(workflowTaskMapper.selectWorkflowTasksByRound(
                instanceId, instance.getCurrentNodeRound(), RECORD_TYPE_TASK)));
        int count = 0;
        boolean legacyChanged = false;
        for (SysWorkflowTask task : tasks)
        {
            if (task == null || isCurrentNodeSnapshotAssignee(instance, task)
                    || !isActiveRcaAssistFillTask(task, actionCode, noticeRemark, legacyRemark))
            {
                continue;
            }
            count += cancelTask(task, cancelRemark, updateBy);
            legacyChanged |= Integer.valueOf(RECORD_TYPE_TASK).equals(task.getRecordType());
        }
        if (legacyChanged)
        {
            refreshAssigneeSummary(instance);
            instance.setUpdateBy(updateBy);
            persistWorkflowInstance(instance);
        }
        return count;
    }

    /** Cancels only dynamically added pending assignee tasks and refreshes the visible current assignee summary. */
    @Override
    @Transactional
    public int cancelCurrentNodeAddedAssigneeTasks(Long instanceId, int expectedNodeIndex,
            String cancelRemark, String updateBy)
    {
        SysWorkflowInstance instance = requireLocked(instanceId);
        requireExpectedNode(instance, expectedNodeIndex);
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能撤回邀请");
        }
        List<SysWorkflowTask> tasks = workflowTaskMapper.selectPendingWorkflowTasks(
                instanceId, instance.getCurrentNodeRound(), RECORD_TYPE_TASK,
                WorkflowTaskStatus.PENDING.getCode());
        int count = 0;
        if (tasks != null)
        {
            for (SysWorkflowTask task : tasks)
            {
                if (task == null || !CURRENT_NODE_ADDED_ASSIGNEE_REMARK.equals(task.getRemark())) continue;
                count += cancelTask(task, cancelRemark, updateBy);
            }
        }
        if (count > 0)
        {
            refreshAssigneeSummary(instance);
            instance.setUpdateBy(updateBy);
            persistWorkflowInstance(instance);
        }
        return count;
    }

    private int cancelTask(SysWorkflowTask task, String cancelRemark, String updateBy)
    {
        task.setTaskStatus(WorkflowTaskStatus.CANCELLED.getCode());
        task.setOperateTime(new Date());
        task.setRemark(trim(cancelRemark));
        task.setUpdateBy(updateBy);
        return persistWorkflowTask(task);
    }

    /** RCA analysis participants are fill collaborators; legacy pending tasks are archived before coordinator confirm. */
    @Override
    @Transactional
    public int finishRcaAnalysisParticipantTasks(Long instanceId, Integer nodeRound, List<Long> participantIds,
            String updateBy)
    {
        return finishRcaAssistFillTasks(instanceId, nodeRound, participantIds,
                "analysisFill", "原因分析协填通知", CURRENT_NODE_ADDED_ASSIGNEE_REMARK, updateBy);
    }

    @Override
    @Transactional
    public int finishRcaAssistFillTasks(Long instanceId, Integer nodeRound, List<Long> userIds,
            String actionCode, String noticeRemark, String legacyRemark, String updateBy)
    {
        LinkedHashSet<Long> requested = normalizePositiveIds(userIds);
        if (instanceId == null || nodeRound == null || requested.isEmpty())
        {
            return 0;
        }
        return workflowTaskMapper.finishRcaAssistFillTasks(instanceId, nodeRound, new ArrayList<>(requested),
                trim(actionCode), trim(noticeRemark), trim(legacyRemark),
                WorkflowTaskStatus.DONE.getCode(), WorkflowTaskStatus.PENDING.getCode(), updateBy,
                RECORD_TYPE_TASK, RECORD_TYPE_CC_NOTICE);
    }

    private int cancelPendingWorkflowTasks(Long instanceId, Integer nodeRound, Long excludeTaskId,
            Integer taskStatus, Integer pendingStatus, String remark, String updateBy)
    {
        if (workflowWriteBatch.get() != null)
            return cancelBatchTasks(instanceId, nodeRound, excludeTaskId, taskStatus, pendingStatus,
                    remark, updateBy, RECORD_TYPE_TASK, false);
        return workflowTaskMapper.cancelPendingWorkflowTasks(instanceId, nodeRound, excludeTaskId, taskStatus,
                pendingStatus, remark, updateBy, RECORD_TYPE_TASK);
    }

    private int cancelPendingWorkflowNotices(Long instanceId, Integer nodeRound, Integer taskStatus,
            Integer pendingStatus, String remark, String updateBy)
    {
        return cancelPendingWorkflowNotices(instanceId, nodeRound, taskStatus, pendingStatus, remark, updateBy, false);
    }

    /** 首节点提交仅关闭其它通知，进入节点时的抄送仍保留；反向流转沿用原取消规则。 */
    private int cancelPendingWorkflowNotices(Long instanceId, Integer nodeRound, Integer taskStatus,
            Integer pendingStatus, String remark, String updateBy, boolean preserveCc)
    {
        if (workflowWriteBatch.get() != null)
            return cancelBatchTasks(instanceId, nodeRound, null, taskStatus, pendingStatus,
                    remark, updateBy, RECORD_TYPE_CC_NOTICE, preserveCc);
        return workflowTaskMapper.cancelPendingWorkflowNotices(instanceId, nodeRound, taskStatus, pendingStatus,
                remark, updateBy, RECORD_TYPE_CC_NOTICE, preserveCc);
    }

    /** 与原取消 SQL 同口径，只修改当前轮对应类型任务；保留其他轮次和需要保留的抄送。 */
    private int cancelBatchTasks(Long instanceId, Integer nodeRound, Long excludeTaskId, Integer taskStatus,
            Integer pendingStatus, String remark, String updateBy, int recordType, boolean preserveCc)
    {
        int count = 0;
        for (SysWorkflowTask task : workflowReadSnapshot.get().tasks().getOrDefault(instanceId, List.of()))
        {
            if (!Objects.equals(nodeRound, task.getNodeRound()) || !Objects.equals(recordType, task.getRecordType())
                    || !Objects.equals(pendingStatus, task.getTaskStatus())
                    || (excludeTaskId != null && excludeTaskId.equals(task.getTaskId()))
                    || "deptHeadNotice".equals(task.getActionCode())
                    || (preserveCc && "cc".equals(task.getActionCode()))) continue;
            task.setTaskStatus(taskStatus);
            task.setRemark(remark);
            task.setUpdateBy(updateBy);
            persistWorkflowTask(task);
            count++;
        }
        return count;
    }

    private boolean isRcaAssistNotice(SysWorkflowInstance instance, String actionCode)
    {
        return instance != null && BusinessFormKey.RCA.code().equals(instance.getFormKey())
                && (RCA_ACTION_ANALYSIS_FILL.equals(trim(actionCode))
                    || RCA_ACTION_MEASURE_FILL.equals(trim(actionCode)));
    }

    private boolean isRecoverableRcaAssistFillTask(SysWorkflowTask task, String actionCode, String noticeRemark)
    {
        return isRcaAssistFillTask(task, actionCode, noticeRemark)
                && (Integer.valueOf(WorkflowTaskStatus.CANCELLED.getCode()).equals(task.getTaskStatus())
                    || Integer.valueOf(WorkflowTaskStatus.DONE.getCode()).equals(task.getTaskStatus()));
    }

    private boolean isActiveRcaAssistFillTask(SysWorkflowTask task, String actionCode, String noticeRemark,
            String legacyRemark)
    {
        return isRcaAssistFillTask(task, actionCode, noticeRemark, legacyRemark)
                && (Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(task.getTaskStatus())
                    || Integer.valueOf(WorkflowTaskStatus.DONE.getCode()).equals(task.getTaskStatus()));
    }

    private boolean isRcaAssistFillTask(SysWorkflowTask task, String actionCode, String noticeRemark)
    {
        return isRcaAssistFillTask(task, actionCode, noticeRemark, CURRENT_NODE_ADDED_ASSIGNEE_REMARK);
    }

    private boolean isRcaAssistFillTask(SysWorkflowTask task, String actionCode, String noticeRemark,
            String legacyRemark)
    {
        if (task == null)
        {
            return false;
        }
        if (Integer.valueOf(RECORD_TYPE_CC_NOTICE).equals(task.getRecordType()))
        {
            return StringUtils.equals(trim(actionCode), trim(task.getActionCode()));
        }
        if (!Integer.valueOf(RECORD_TYPE_TASK).equals(task.getRecordType()))
        {
            return false;
        }
        String nodeCode = trim(task.getNodeCode());
        boolean nodeMatchesAction = RCA_ACTION_ANALYSIS_FILL.equals(trim(actionCode))
                ? "ANALYSIS".equalsIgnoreCase(nodeCode)
                : "DUTY_MEASURE".equalsIgnoreCase(nodeCode);
        return nodeMatchesAction
                && (StringUtils.equals(trim(legacyRemark), trim(task.getRemark()))
                    || StringUtils.equals(trim(actionCode), trim(task.getActionCode()))
                    || StringUtils.equals(RCA_INVITATION_WITHDRAWN_REMARK, trim(task.getRemark())));
    }

    private List<SysWorkflowTask> safeTasks(List<SysWorkflowTask> tasks)
    {
        return tasks == null ? List.of() : tasks;
    }

    /** 转办创建同轮新待办并关闭原任务，保留原办理人和转办意见的审计事实。 */
    @Override
    @Transactional
    public SysWorkflowInstance transferCurrentWorkflowTask(Long instanceId, int expectedNodeIndex, Long targetUserId,
            Long operatorUserId, String operator, String opinion, String updateBy)
    {
        SysWorkflowInstance instance = requireLocked(instanceId);
        requireExpectedNode(instance, expectedNodeIndex);
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
            throw new ServiceException("流程实例已结束，不能转办");
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        JSONObject current = nodes.getJSONObject(instance.getCurrentNodeIndex());
        if (!hasAction(current, WORKFLOW_ACTION_TRANSFER)) throw new ServiceException("当前节点不允许转办");
        if (targetUserId == null) throw new ServiceException("请选择转办目标用户");
        if (targetUserId.equals(operatorUserId)) throw new ServiceException("不能转办给本人");
        SysWorkflowTask source = requirePendingTask(instance, operatorUserId);
        if (isRcaDynamicPersonalTask(instance, source))
            throw new ServiceException("意见整改单 动态分析人或措施执行人必须本人填报，不能转办");
        for (SysWorkflowTask task : selectCurrentRoundTasks(instance))
        {
            if (targetUserId.equals(task.getAssigneeUserId()))
                throw new ServiceException("目标用户已参与当前节点本轮办理，不能重复转办");
        }
        List<SysUser> users = selectWorkflowAssigneeUsers(List.of(targetUserId));
        if (users == null || users.size() != 1) throw new ServiceException("转办目标用户不存在、停用或已删除");
        SysUser target = users.get(0);
        String sourceDisplayName = transferDisplayName(selectOperationUser(operatorUserId), operatorUserId);
        String targetDisplayName = transferDisplayName(target, targetUserId);
        String normalizedOpinion = normalizeOpinion(opinion);
        source.setTaskStatus(WorkflowTaskStatus.DONE.getCode());
        source.setActionCode(WORKFLOW_ACTION_TRANSFER);
        source.setOpinion(normalizedOpinion);
        source.setUpdateBy(updateBy);
        persistWorkflowTask(source);

        SysWorkflowTask transferred = new SysWorkflowTask();
        transferred.setInstanceId(instanceId);
        transferred.setRecordType(RECORD_TYPE_TASK);
        transferred.setNodeRound(instance.getCurrentNodeRound());
        transferred.setNodeIndex(instance.getCurrentNodeIndex());
        transferred.setNodeCode(instance.getCurrentNodeCode());
        transferred.setNodeName(instance.getCurrentNodeName());
        transferred.setSignMode(source.getSignMode());
        transferred.setAssigneeUserId(targetUserId);
        transferred.setAssigneeUserName(targetDisplayName);
        transferred.setAssigneeRoleId(source.getAssigneeRoleId());
        transferred.setAssigneeRoleName(source.getAssigneeRoleName());
        transferred.setTaskStatus(WorkflowTaskStatus.PENDING.getCode());
        transferred.setFormKey(instance.getFormKey());
        // 转办仅更换办理人，不重置节点时限；新接收人的提醒阶段重新计算。
        transferred.setDueTime(source.getDueTime());
        transferred.setDueSoonTime(source.getDueSoonTime());
        transferred.setDeadlineRemindStage(0);
        transferred.setRemark("由" + sourceDisplayName + "转办");
        transferred.setDelFlag(DEL_FLAG_NORMAL);
        insertWorkflowTasks(List.of(transferred));

        instance.setCurrentAction(WORKFLOW_ACTION_TRANSFER);
        instance.setRemark(trim(operator));
        instance.setUpdateBy(updateBy);
        refreshAssigneeSummary(instance);
        persistWorkflowInstance(instance);
        JSONObject transferDetail = new JSONObject();
        transferDetail.put("targetUserId", targetUserId);
        transferDetail.put("targetUserName", targetDisplayName);
        insertLog(instance, source, WorkflowLogEventType.fromAction(WORKFLOW_ACTION_TRANSFER),
                WorkflowLogResultType.HANDLED, 0, operatorUserId, operator, "转办至" + targetDisplayName,
                normalizedOpinion, transferDetail.toJSONString());
        return instance;
    }

    /** 预填页只能读配置；配置变化时在内存中解析，不能触发自动发布。 */
    @Override
    public JSONObject prepareUnstartedWorkflow(Integer formKey, Long userId, boolean hasDraftSubmitPermission)
    {
        formKey = requireFormKey(formKey);
        SysWorkflowConfig config = workflowConfigMapper.selectEnabledWorkflowConfigByFormKey(formKey, null);
        if (config == null || !STATUS_ENABLED.equals(config.getStatus()))
        {
            throw new ServiceException("请先配置并启用对应业务流程");
        }
        SysWorkflowConfigSnapshot published = workflowConfigSnapshotMapper.selectLatestWorkflowConfigSnapshotByFormKey(formKey);
        boolean sameConfig = published != null && Objects.equals(config.getConfigId(), published.getConfigId())
                && (config.getConfigFingerprint() == null
                    || Objects.equals(config.getConfigFingerprint(), published.getConfigFingerprint()));
        JSONArray nodes = readNodes(sameConfig ? published.getConfigSnapshot() : freezeAssigneeSnapshot(config.getConfigJson()));
        JSONObject first = firstNonEndNode(nodes);
        if (first == null) throw new ServiceException("流程配置未包含可办理节点");
        boolean configured = isAllNode(first) || hasAssignees(first);
        boolean assignee = isFirstNodeStarter(formKey, first, userId);
        boolean allowed = userId != null && (configured ? assignee : hasDraftSubmitPermission);
        JSONArray actions = new JSONArray();
        appendSubmitRuntimeAction(actions, first, null, false, allowed);
        for (int i = 0; i < actions.size(); i++)
        {
            actions.getJSONObject(i).put("enabled", allowed);
            actions.getJSONObject(i).put("disabledReason", allowed ? "" : startDisabledReason(first));
        }
        JSONObject runtime = new JSONObject();
        runtime.put("formKey", formKey);
        runtime.put("actions", actions);
        JSONObject result = new JSONObject();
        result.put("nodes", nodes);
        result.put("canOperate", assignee);
        result.put("canSubmit", allowed);
        result.put("firstNodeHasAssignees", configured);
        result.put("runtimeActions", runtime);
        return result;
    }

    /** 使用与预填按钮相同的首节点权限，下一节点解析继续复用通用预览。 */
    @Override
    public JSONObject previewStartSubmit(Integer formKey, Long userId, boolean hasDraftSubmitPermission)
    {
        JSONObject context = prepareUnstartedWorkflow(formKey, userId, hasDraftSubmitPermission);
        if (!context.getBooleanValue("canSubmit"))
            throw new ServiceException(startDisabledReason(firstNonEndNode(context.getJSONArray("nodes"))));
        JSONArray nodes = context.getJSONArray("nodes");
        resolveInitiatorAssignees(nodes, userId);
        if (!hasAction(nodes.getJSONObject(0), WORKFLOW_ACTION_SUBMIT))
            throw new ServiceException("当前节点不允许执行该动作");
        return previewAdvanceTarget(nodes, 0, formKey, null);
    }

    @Override
    public JSONObject previewWitnessNoticeStartSubmit(String jobNo, Long userId)
    {
        Integer formKey = com.liangyu.system.utils.SupplierBusinessScope.supplier() ? 8 : 4;
        JSONObject context = prepareUnstartedWorkflow(formKey, userId, true);
        if (!context.getBooleanValue("canSubmit"))
            throw new ServiceException(startDisabledReason(firstNonEndNode(context.getJSONArray("nodes"))));
        if (formKey == 4) initializeWitnessNoticeOwners(jobNo, context);
        JSONArray nodes = context.getJSONArray("nodes");
        resolveInitiatorAssignees(nodes, userId);
        if (!hasAction(nodes.getJSONObject(0), WORKFLOW_ACTION_SUBMIT))
            throw new ServiceException("当前节点不允许执行该动作");
        return previewAdvanceTarget(nodes, 0, formKey, null);
    }

    @Override
    public JSONObject previewSubmit(Integer formKey, Long businessId, Long userId)
    {
        return previewSubmit(formKey, businessId, userId, null);
    }

    @Override
    public JSONObject previewSubmit(Integer formKey, Long businessId, Long userId, Integer directEndNodeIndex)
    {
        formKey = requireFormKey(formKey);
        if (businessId == null)
        {
            throw new ServiceException("关联表单和业务ID不能为空");
        }
        SysWorkflowInstance instance = selectWorkflowInstanceByBusiness(formKey, businessId);
        if (instance == null)
        {
            JSONArray nodes = readNodes(ensureEnabledWorkflowSnapshot(formKey, null).getConfigSnapshot());
            JSONObject current = nodes.getJSONObject(0);
            // 直接请求草稿预览也必须校验所有人资格，不能只依赖业务页或预填接口拦截。
            if (isAllNode(current) && !isFirstNodeStarter(formKey, current, userId))
                throw new ServiceException(startDisabledReason(current));
            JSONObject draft = new JSONObject();
            draft.put("nodes", nodes);
            initializeQualityReleaseOwners(formKey, businessId, draft, false);
            initializeWitnessNoticeOwners(formKey, businessId, draft);
            resolveInitiatorAssignees(nodes, userId);
            if (!hasAction(current, "submit"))
            {
                throw new ServiceException("当前节点不允许执行该动作");
            }
            return previewAdvanceTarget(nodes, 0, formKey, businessId);
        }
        if (!formKey.equals(normalizeInstanceFormKey(instance)))
        {
            throw new ServiceException("流程实例与业务表单不匹配");
        }
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能继续办理");
        }
        int currentIndex = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        JSONObject current = nodes.getJSONObject(currentIndex);
        if (!hasAction(current, "submit"))
        {
            throw new ServiceException("当前节点不允许执行该动作");
        }
        SysWorkflowTask task = isStarterSubmitWithoutTask(instance, "submit")
                && (!isAllNode(current)
                    || isFirstNodeStarter(formKey, current, userId))
                ? null : requirePendingTask(instance, userId);
        WorkflowSignMode signMode = WorkflowSignMode.fromCode(current.getInteger("signMode"), current.getString("name"));
        if (task != null && signMode == WorkflowSignMode.ALL_SIGN)
        {
            List<SysWorkflowTask> pending = selectEffectivePendingWorkflowTasks(instance);
            if (pending.size() > 1)
            {
                return previewStayOnCurrentNode(current, currentIndex, pending, userId);
            }
        }
        return previewAdvanceTarget(instance, nodes, currentIndex, directEndNodeIndex);
    }

    @Override
    public JSONObject selectWorkflowRuntimeActions(Integer formKey, Long businessId, Long instanceId,
            String scene, Long userId)
    {
        formKey = requireFormKey(formKey);
        SysWorkflowInstance instance = resolveRuntimeActionInstance(formKey, businessId, instanceId);
        JSONArray nodes = instance == null
                ? readNodes(ensureEnabledWorkflowSnapshot(formKey, null).getConfigSnapshot())
                : readNodes(instance.getConfigSnapshot());
        int currentIndex = runtimeCurrentNodeIndex(instance, nodes);
        JSONObject current = nodes.getJSONObject(currentIndex);
        boolean listMore = WORKFLOW_ACTION_SCENE_LIST_MORE.equals(trim(scene));
        boolean running = instance != null
                && Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus());
        SysWorkflowTask pendingTask = running ? selectPendingTask(instance, userId) : null;
        boolean pendingAssignee = pendingTask != null;
        // 沟通只要求已有菜单查看权限，不授予办理人身份，也不影响其它流程动作。
        boolean canCommunicate = running && canViewWorkflowMenu(formKey,
                userId == null ? null : workflowUserById(userId));
        boolean starterSubmit = running && isStarterSubmitWithoutTask(instance, WORKFLOW_ACTION_SUBMIT)
                && (!isAllNode(current)
                    || isFirstNodeStarter(formKey, current, userId));
        // 草稿的所有人节点使用实时新增授权，其它策略保留原业务层提交校验。
        boolean draftAssignee = instance == null && (!isAllNode(current)
                || isFirstNodeStarter(formKey, current, userId));

        JSONObject result = new JSONObject();
        result.put("formKey", formKey);
        result.put("businessId", instance == null ? businessId : instance.getBusinessId());
        result.put("instanceId", instance == null ? instanceId : instance.getInstanceId());
        result.put("scene", StringUtils.defaultIfEmpty(trim(scene), "detail"));
        result.put("currentNodeIndex", currentIndex);
        result.put("currentNodeCode", nodeCode(current, currentIndex));
        result.put("currentNodeName", current.getString("name"));

        JSONArray actions = new JSONArray();
        if (!shouldSuppressDraftSubmit(formKey, instance))
        {
            appendSubmitRuntimeAction(actions, current, instance, listMore, pendingAssignee || starterSubmit || draftAssignee);
            if (isAllNode(current) && !pendingAssignee && !starterSubmit && !draftAssignee
                    && (instance == null || running && isStarterSubmitWithoutTask(instance, WORKFLOW_ACTION_SUBMIT)))
            {
                for (Object value : actions)
                    if (value instanceof JSONObject action && WORKFLOW_ACTION_SUBMIT.equals(action.getString("code")))
                        action.put("disabledReason", startDisabledReason(current));
            }
        }
        appendCommunicateRuntimeAction(actions, current, instance != null, running, canCommunicate);
        if (WorkflowNodeActions.canReject(nodes, currentIndex))
        {
            appendPendingRuntimeAction(actions, current, WORKFLOW_ACTION_REJECT,
                    workflowActionLabel(WORKFLOW_ACTION_REJECT), running, pendingAssignee,
                    WORKFLOW_ACTION_VARIANT_DANGER);
        }
        appendRollbackRuntimeAction(actions, nodes, current, currentIndex, running, pendingAssignee);
        appendCompletedQualityReleaseRollbackAction(actions, instance, nodes, formKey, userId);
        appendWithdrawRuntimeAction(actions, current, instance, userId, running);
        appendPendingRuntimeAction(actions, current, WORKFLOW_ACTION_GENERATE_NOTICE, "建通知单",
                running, pendingAssignee, WORKFLOW_ACTION_VARIANT_DEFAULT);
        appendTransferRuntimeAction(actions, current, instance, pendingTask, running);
        appendTerminateRuntimeAction(actions, current, currentIndex, formKey, userId, running);
        result.put("actions", actions);
        return result;
    }

    private SysWorkflowInstance resolveRuntimeActionInstance(Integer formKey, Long businessId, Long instanceId)
    {
        SysWorkflowInstance instance = null;
        if (instanceId != null)
        {
            instance = selectWorkflowInstanceById(instanceId);
            if (instance == null)
            {
                throw new ServiceException("流程实例不存在");
            }
        }
        else if (businessId != null)
        {
            instance = workflowInstanceMapper.selectWorkflowInstanceByBusiness(formKey, businessId);
        }
        if (instance != null && !formKey.equals(normalizeInstanceFormKey(instance)))
        {
            throw new ServiceException("流程实例与业务表单不匹配");
        }
        return instance;
    }

    private int runtimeCurrentNodeIndex(SysWorkflowInstance instance, JSONArray nodes)
    {
        int currentIndex = instance == null || instance.getCurrentNodeIndex() == null
                ? 0 : instance.getCurrentNodeIndex();
        if (currentIndex < 0 || currentIndex >= nodes.size())
        {
            throw new ServiceException("流程实例当前节点不正确");
        }
        return currentIndex;
    }

    private SysWorkflowTask selectRawPendingTask(SysWorkflowInstance instance, Long userId)
    {
        WorkflowReadSnapshot snapshot = workflowReadSnapshot.get();
        if (snapshot != null && instance != null && snapshot.ids().contains(instance.getInstanceId()))
        {
            // 对齐原 SQL：只认当前轮真实待办；notify_status 为空仍视为有效，协填隔离留给原调用方。
            if (userId == null) return null;
            return snapshot.tasks().getOrDefault(instance.getInstanceId(), List.of()).stream()
                    .filter(task -> Objects.equals(task.getNodeRound(), instance.getCurrentNodeRound())
                            && Objects.equals(task.getAssigneeUserId(), userId)
                            && Integer.valueOf(RECORD_TYPE_TASK).equals(task.getRecordType())
                            && Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(task.getTaskStatus())
                            && (task.getNotifyStatus() == null || Integer.valueOf(NOTIFY_STATUS_ACTIVE).equals(task.getNotifyStatus())))
                    .findFirst().orElse(null);
        }
        return userId == null || instance == null ? null : workflowTaskMapper.selectPendingWorkflowTask(
                instance.getInstanceId(), instance.getCurrentNodeRound(), userId, RECORD_TYPE_TASK,
                WorkflowTaskStatus.PENDING.getCode(), NOTIFY_STATUS_ACTIVE);
    }

    private SysWorkflowTask selectPendingTask(SysWorkflowInstance instance, Long userId)
    {
        SysWorkflowTask task = selectRawPendingTask(instance, userId);
        return isRcaAssistFillTask(instance, task) ? null : task;
    }

    private List<SysWorkflowTask> selectEffectivePendingWorkflowTasks(SysWorkflowInstance instance)
    {
        // 流程办理判断只看真实办理任务；RCA 协填任务保留为待办/审计数据但不参与会签和节点推进。
        if (instance == null || instance.getInstanceId() == null || instance.getCurrentNodeRound() == null)
        {
            return List.of();
        }
        WorkflowReadSnapshot snapshot = workflowReadSnapshot.get();
        // 会签待办复用整批任务，筛选与原查询一致；通知有效性仍由当前用户待办判权单独处理。
        List<SysWorkflowTask> tasks = snapshot != null && snapshot.ids().contains(instance.getInstanceId())
                ? snapshot.tasks().getOrDefault(instance.getInstanceId(), List.of()).stream()
                        .filter(task -> Objects.equals(task.getNodeRound(), instance.getCurrentNodeRound())
                                && Integer.valueOf(RECORD_TYPE_TASK).equals(task.getRecordType())
                                && Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(task.getTaskStatus()))
                        .toList()
                : workflowTaskMapper.selectPendingWorkflowTasks(instance.getInstanceId(),
                        instance.getCurrentNodeRound(), RECORD_TYPE_TASK, WorkflowTaskStatus.PENDING.getCode());
        if (tasks == null || tasks.isEmpty())
        {
            return List.of();
        }
        List<SysWorkflowTask> effective = new ArrayList<>();
        for (SysWorkflowTask task : tasks)
        {
            if (!isRcaAssistFillTask(instance, task))
            {
                effective.add(task);
            }
        }
        return effective;
    }

    private void appendSubmitRuntimeAction(JSONArray actions, JSONObject current, SysWorkflowInstance instance,
            boolean listMore, boolean canHandle)
    {
        if (!hasAction(current, WORKFLOW_ACTION_SUBMIT))
        {
            return;
        }
        boolean running = instance != null
                && Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus());
        boolean draft = instance == null;
        String reason = draft || running ? (canHandle ? "" : "当前用户不是该节点办理人") : "流程实例已结束";
        appendRuntimeAction(actions, WORKFLOW_ACTION_SUBMIT,
                StringUtils.defaultIfEmpty(trim(current.getString("submitButtonText")), workflowActionLabel(WORKFLOW_ACTION_SUBMIT)),
                (draft || running) && canHandle, reason,
                listMore ? WORKFLOW_ACTION_PLACEMENT_MORE : WORKFLOW_ACTION_PLACEMENT_PRIMARY,
                WORKFLOW_ACTION_VARIANT_PRIMARY, null);
    }

    private void appendPendingRuntimeAction(JSONArray actions, JSONObject current, String action, String label,
            boolean running, boolean pendingAssignee, String variant)
    {
        if (!hasAction(current, action))
        {
            return;
        }
        appendRuntimeAction(actions, action, label, running && pendingAssignee,
                running ? (pendingAssignee ? "" : "当前用户不是该节点办理人") : "请先发起流程后再操作",
                WORKFLOW_ACTION_PLACEMENT_MORE, variant, null);
    }

    private void appendCommunicateRuntimeAction(JSONArray actions, JSONObject current, boolean hasInstance, boolean running,
            boolean canCommunicate)
    {
        if (!hasAction(current, WORKFLOW_ACTION_COMMUNICATE))
        {
            return;
        }
        // 草稿未创建实例与实例终态都不可沟通，但提示要分别说明真实阻断原因。
        appendRuntimeAction(actions, WORKFLOW_ACTION_COMMUNICATE, workflowActionLabel(WORKFLOW_ACTION_COMMUNICATE),
                running && canCommunicate,
                running ? (canCommunicate ? "" : "当前用户没有该流程所在菜单的查看权限")
                        : hasInstance ? "流程实例已结束，不能继续沟通" : "请先发起流程后再沟通",
                WORKFLOW_ACTION_PLACEMENT_MORE, WORKFLOW_ACTION_VARIANT_DEFAULT, null);
    }

    private void appendRollbackRuntimeAction(JSONArray actions, JSONArray nodes, JSONObject current, int currentIndex,
            boolean running, boolean pendingAssignee)
    {
        if (!hasAction(current, WORKFLOW_ACTION_ROLLBACK))
        {
            return;
        }
        JSONArray targets = new JSONArray();
        String reason = "";
        try
        {
            targets = rollbackRuntimeTargets(nodes, currentIndex);
            if (targets.isEmpty())
            {
                reason = "当前节点无可回退目标";
            }
        }
        catch (ServiceException e)
        {
            reason = e.getMessage();
        }
        boolean enabled = running && pendingAssignee && StringUtils.isEmpty(reason);
        if (!running)
        {
            reason = "请先发起流程后再操作";
        }
        else if (!pendingAssignee)
        {
            reason = "当前用户不是该节点办理人";
        }
        appendRuntimeAction(actions, WORKFLOW_ACTION_ROLLBACK, workflowActionLabel(WORKFLOW_ACTION_ROLLBACK),
                enabled, reason, WORKFLOW_ACTION_PLACEMENT_MORE, WORKFLOW_ACTION_VARIANT_DANGER, targets);
    }

    private JSONArray rollbackRuntimeTargets(JSONArray nodes, int currentIndex)
    {
        JSONObject current = nodes.getJSONObject(currentIndex);
        JSONObject rule = rollbackRule(current);
        String range = StringUtils.defaultIfEmpty(trim(rule.getString("range")), ROLLBACK_RANGE_ALL_PREVIOUS);
        List<Integer> previous = previousNonEndNodeIndexes(nodes, currentIndex);
        if (previous.isEmpty())
        {
            return new JSONArray();
        }
        if (ROLLBACK_RANGE_PREVIOUS.equals(range))
        {
            return runtimeTargetOptions(nodes, List.of(previous.get(previous.size() - 1)));
        }
        if (ROLLBACK_RANGE_SPECIFIED.equals(range))
        {
            int target = findPreviousNodeIndexByCode(nodes, currentIndex, trim(rule.getString("targetNodeCode")));
            return target < 0 ? new JSONArray() : runtimeTargetOptions(nodes, List.of(target));
        }
        if (ROLLBACK_RANGE_ALL_PREVIOUS.equals(range))
        {
            return runtimeTargetOptions(nodes, previous);
        }
        throw new ServiceException("当前节点回退范围配置不合法");
    }

    private JSONArray runtimeTargetOptions(JSONArray nodes, List<Integer> indexes)
    {
        JSONArray values = new JSONArray();
        for (Integer index : indexes)
        {
            JSONObject node = nodes.getJSONObject(index);
            JSONObject item = new JSONObject();
            item.put("nodeIndex", index);
            item.put("nodeCode", nodeCode(node, index));
            item.put("nodeName", node.getString("name"));
            item.put("label", node.getString("name"));
            item.put("value", nodeCode(node, index));
            values.add(item);
        }
        return values;
    }

    /** 完成节点没有待办，只有流程管理员可以重新打开最后实际执行的办理节点。 */
    private void appendCompletedQualityReleaseRollbackAction(JSONArray actions, SysWorkflowInstance instance,
            JSONArray nodes, Integer formKey, Long userId)
    {
        if (instance == null || !BusinessFormKey.QUALITY_RELEASE.code().equals(formKey)
                || !Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus())
                || !isWorkflowManager(formKey, userId))
        {
            return;
        }
        int target = completedQualityReleaseReturnIndex(instance, nodes);
        appendRuntimeAction(actions, WORKFLOW_ACTION_ROLLBACK, workflowActionLabel(WORKFLOW_ACTION_ROLLBACK),
                true, "", WORKFLOW_ACTION_PLACEMENT_MORE, WORKFLOW_ACTION_VARIANT_DANGER,
                runtimeTargetOptions(nodes, List.of(target)));
    }

    private void appendWithdrawRuntimeAction(JSONArray actions, JSONObject current,
            SysWorkflowInstance instance, Long userId, boolean running)
    {
        // 撤回按钮是否展示看当前节点配置；是否可点仍看上一节点实际提交人。
        if (!hasAction(current, WORKFLOW_ACTION_WITHDRAW))
        {
            return;
        }
        boolean enabled = running && canWithdrawWorkflowInstance(instance, userId);
        appendRuntimeAction(actions, WORKFLOW_ACTION_WITHDRAW, workflowActionLabel(WORKFLOW_ACTION_WITHDRAW),
                enabled, enabled ? "" : "仅上一节点实际提交人可撤回",
                WORKFLOW_ACTION_PLACEMENT_MORE, WORKFLOW_ACTION_VARIANT_DEFAULT, null);
    }

    private void appendTransferRuntimeAction(JSONArray actions, JSONObject current, SysWorkflowInstance instance,
            SysWorkflowTask pendingTask, boolean running)
    {
        if (!hasAction(current, WORKFLOW_ACTION_TRANSFER))
        {
            return;
        }
        boolean dynamicPersonalTask = isRcaDynamicPersonalTask(instance, pendingTask);
        boolean enabled = running && pendingTask != null && !dynamicPersonalTask;
        String reason = "";
        if (!running)
        {
            reason = "请先发起流程后再操作";
        }
        else if (pendingTask == null)
        {
            reason = "当前用户不是该节点办理人";
        }
        else if (dynamicPersonalTask)
        {
            reason = "意见整改单 动态分析人或措施执行人必须本人填报，不能转办";
        }
        appendRuntimeAction(actions, WORKFLOW_ACTION_TRANSFER, workflowActionLabel(WORKFLOW_ACTION_TRANSFER),
                enabled, reason,
                WORKFLOW_ACTION_PLACEMENT_MORE, WORKFLOW_ACTION_VARIANT_DEFAULT, null);
    }

    static boolean shouldSuppressDraftSubmit(Integer formKey, SysWorkflowInstance instance)
    {
        return instance == null && BusinessFormKey.RCA.code().equals(formKey);
    }

    static boolean isRcaDynamicPersonalTask(SysWorkflowInstance instance, SysWorkflowTask task)
    {
        if (instance == null || task == null || !BusinessFormKey.RCA.code().equals(instance.getFormKey()))
        {
            return false;
        }
        boolean dynamicAnalysisParticipant = "ANALYSIS".equalsIgnoreCase(instance.getCurrentNodeCode())
                && task.getAssigneeRoleId() == null && StringUtils.isEmpty(task.getAssigneeRoleName());
        return dynamicAnalysisParticipant || CURRENT_NODE_ADDED_ASSIGNEE_REMARK.equals(task.getRemark());
    }

    private void appendTerminateRuntimeAction(JSONArray actions, JSONObject current, int currentIndex,
            Integer formKey, Long userId, boolean running)
    {
        boolean manager = running && currentIndex > 0 && !isEndNode(current) && isWorkflowManager(formKey, userId);
        if (!manager)
        {
            return;
        }
        appendRuntimeAction(actions, WORKFLOW_ACTION_TERMINATE, "终止流程", true, "",
                WORKFLOW_ACTION_PLACEMENT_MORE, WORKFLOW_ACTION_VARIANT_DANGER, null);
    }

    private void appendRuntimeAction(JSONArray actions, String code, String label, boolean enabled,
            String disabledReason, String placement, String variant, JSONArray targetOptions)
    {
        JSONObject item = new JSONObject();
        item.put("code", code);
        item.put("label", label);
        item.put("visible", true);
        item.put("enabled", enabled);
        item.put("disabledReason", enabled ? "" : StringUtils.defaultIfEmpty(trim(disabledReason), "当前状态不可操作"));
        item.put("placement", placement);
        item.put("variant", variant);
        if (targetOptions != null)
        {
            item.put("targetOptions", targetOptions);
        }
        actions.add(item);
    }

    private JSONObject previewAdvanceTarget(JSONArray nodes, int currentIndex, Integer formKey, Long businessId)
    {
        JSONObject current = nodes.getJSONObject(currentIndex);
        int targetIndex = currentIndex + 1;
        JSONObject preview = previewBase(current, currentIndex, false);
        if (targetIndex >= nodes.size())
        {
            preview.put("completed", true);
            preview.put("targetNodeName", "流程办结");
            preview.put("assignees", new JSONArray());
            return preview;
        }
        JSONObject target = nodes.getJSONObject(targetIndex);
        preview.put("targetNodeCode", nodeCode(target, targetIndex));
        preview.put("targetNodeName", target.getString("name"));
        preview.put("completed", isEndNode(target));
        if (target.containsKey("ownerNoticeUserId")) addOwnerNotificationPreview(preview, target);
        if (isManualAssigneeNode(target))
        {
            preview.put("requireManualAssignee", true);
            preview.put("assignees", new JSONArray());
            preview.put("emptyReason", "请选择指定办理人后再提交");
            return preview;
        }
        resolveNodeEntryAssignees(target, formKey, businessId);
        JSONArray assignees = isEndNode(target) ? new JSONArray() : previewAssignees(target);
        preview.put("assignees", assignees);
        if (!isEndNode(target) && assignees.isEmpty())
        {
            preview.put("emptyReason", "流程节点「" + target.getString("name") + "」未解析到可用办理人");
        }
        return preview;
    }

    private JSONObject previewAdvanceTarget(SysWorkflowInstance instance, JSONArray nodes, int currentIndex,
            Integer directEndNodeIndex)
    {
        JSONObject rollbackContext = activeRollbackContext(instance);
        int targetIndex = directEndNodeIndex == null
                ? nextNodeIndexForAdvance(instance, rollbackContext, currentIndex)
                : requireQualityReleaseDirectEnd(instance, nodes, currentIndex, directEndNodeIndex);
        JSONObject current = nodes.getJSONObject(currentIndex);
        JSONObject preview = previewBase(current, currentIndex, false);
        if (targetIndex >= nodes.size())
        {
            preview.put("completed", true);
            preview.put("targetNodeName", "流程办结");
            preview.put("assignees", new JSONArray());
            return preview;
        }
        JSONObject target = nodes.getJSONObject(targetIndex);
        preview.put("targetNodeCode", nodeCode(target, targetIndex));
        preview.put("targetNodeName", target.getString("name"));
        preview.put("completed", isEndNode(target));
        if (!isEndNode(target))
        {
            applyQualityReleaseOwnerNode(instance, target, true);
            preview.put("selectedAssignees", previewSavedSubmitAssignees(instance, nodeCode(target, targetIndex)));
            if (target.containsKey("ownerNoticeUserId")) addOwnerNotificationPreview(preview, target);
        }
        if (isManualAssigneeNode(target))
        {
            preview.put("requireManualAssignee", true);
            preview.put("assignees", new JSONArray());
            preview.put("emptyReason", "请选择指定办理人后再提交");
            return preview;
        }
        if (!isEndNode(target))
        {
            prepareNodeEntryAssignees(instance, target, targetIndex,
                    shouldUseHistoricalAllAssignees(rollbackContext, currentIndex, target));
        }
        JSONArray assignees = isEndNode(target) ? new JSONArray() : previewAssignees(target);
        if (Boolean.TRUE.equals(target.getBoolean("internalAttendanceAssigneeSource")))
        {
            preview.put("assigneeSourceLabel", target.getString("assigneeSourceLabel"));
            preview.put("userOptionsScope", "witnessNotice");
        }
        preview.put("assignees", assignees);
        if (!isEndNode(target) && assignees.isEmpty())
        {
            preview.put("emptyReason", "流程节点「" + target.getString("name") + "」未解析到可用办理人");
        }
        return preview;
    }

    private JSONObject previewStayOnCurrentNode(JSONObject current, int currentIndex, List<SysWorkflowTask> pending,
            Long userId)
    {
        JSONObject preview = previewBase(current, currentIndex, true);
        preview.put("targetNodeCode", nodeCode(current, currentIndex));
        preview.put("targetNodeName", current.getString("name"));
        preview.put("completed", false);
        JSONArray assignees = new JSONArray();
        for (SysWorkflowTask task : pending)
        {
            if (userId != null && userId.equals(task.getAssigneeUserId()))
            {
                continue;
            }
            JSONObject item = new JSONObject();
            item.put("userId", task.getAssigneeUserId());
            item.put("userName", task.getAssigneeUserName());
            item.put("roleId", task.getAssigneeRoleId());
            item.put("roleName", task.getAssigneeRoleName());
            assignees.add(item);
        }
        preview.put("assignees", assignees);
        return preview;
    }

    private JSONObject previewBase(JSONObject current, int currentIndex, boolean stayOnCurrentNode)
    {
        JSONObject preview = new JSONObject();
        preview.put("currentNodeCode", nodeCode(current, currentIndex));
        preview.put("currentNodeName", current.getString("name"));
        preview.put("stayOnCurrentNode", stayOnCurrentNode);
        preview.put("completed", false);
        preview.put("emptyReason", "");
        preview.put("requireManualAssignee", false);
        preview.put("selectedAssignees", new JSONArray());
        return preview;
    }

    private JSONArray previewAssignees(JSONObject node)
    {
        return previewAssignees(node.getJSONArray("assignees"));
    }

    /** 将运行人员转换成预览和选人记忆使用的最小显示快照。 */
    private JSONArray previewAssignees(JSONArray assignees)
    {
        JSONArray values = new JSONArray();
        if (assignees == null)
        {
            return values;
        }
        for (int i = 0; i < assignees.size(); i++)
        {
            JSONObject source = assignees.getJSONObject(i);
            JSONObject item = new JSONObject();
            item.put("userId", source.getLong("userId"));
            item.put("userName", StringUtils.isEmpty(source.getString("nickName"))
                    ? source.getString("userName") : source.getString("nickName"));
            item.put("roleId", source.getLong("roleId"));
            item.put("roleName", source.getString("roleName"));
            values.add(item);
        }
        return values;
    }

    /** 仅在成功推进的事务内覆盖目标节点的选择；空数组也要落库，防止清空后旧人选复活。 */
    private void rememberSubmitAssignees(SysWorkflowInstance instance, String targetNodeCode, JSONArray assignees)
    {
        JSONObject snapshot = JSON.parseObject(instance.getConfigSnapshot());
        JSONObject selections = snapshot.getJSONObject("submitAssigneeSelections");
        if (selections == null)
        {
            selections = new JSONObject();
            snapshot.put("submitAssigneeSelections", selections);
        }
        JSONArray remembered = previewAssignees(assignees);
        for (int i = 0; i < remembered.size(); i++)
        {
            remembered.getJSONObject(i).put("roleName", assignees.getJSONObject(i).getString("selectionRoleName"));
        }
        selections.put(targetNodeCode, remembered);
        instance.setConfigSnapshot(snapshot.toJSONString());
    }

    /** 按实例与真实流转目标恢复选择；实时批量校验，失效人员仍保留快照供用户移除。 */
    private JSONArray previewSavedSubmitAssignees(SysWorkflowInstance instance, String targetNodeCode)
    {
        JSONObject selections = JSON.parseObject(instance.getConfigSnapshot()).getJSONObject("submitAssigneeSelections");
        JSONArray saved = selections == null ? null : selections.getJSONArray(targetNodeCode);
        if (saved == null || saved.isEmpty()) return new JSONArray();
        List<Long> ids = saved.stream().map(item -> ((JSONObject) item).getLong("userId"))
                .filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) return new JSONArray();
        Map<Long, SysUser> current = new LinkedHashMap<>();
        List<SysUser> users = selectWorkflowAssigneeUsers(ids);
        if (users != null) users.forEach(user -> current.put(user.getUserId(), user));
        JSONArray result = new JSONArray();
        for (int i = 0; i < saved.size(); i++)
        {
            JSONObject item = JSON.parseObject(saved.getJSONObject(i).toJSONString());
            SysUser user = current.get(item.getLong("userId"));
            if (user == null)
            {
                item.put("unavailableReason", "人员不存在、已停用或已删除，请移除或重新选择");
            }
            else
            {
                item.put("userName", StringUtils.isEmpty(user.getNickName()) ? user.getUserName() : user.getNickName());
                item.put("roleName", user.getRoleName());
            }
            result.add(item);
        }
        return result;
    }

    @Override
    @Transactional
    public SysWorkflowInstance rollbackWorkflowInstance(Long instanceId, int expectedNodeIndex, int targetNodeIndex, String action,
            Long operatorUserId, String operator, String opinion, String updateBy)
    {
        // 历史 reject 契约保留为驳回上一节点，新的跨节点回退走 rollback 专用入口。
        String normalizedOpinion = normalizeOpinion(opinion);
        if (StringUtils.isEmpty(normalizedOpinion))
        {
            throw new ServiceException("驳回意见不能为空");
        }
        SysWorkflowInstance instance = requireLocked(instanceId);
        if (workflowWriteBatch.get() == null
                && org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
        {
            String requestedAction = action;
            return writeLockedWorkflowChanges(Map.of(instanceId, instance), operatorUserId,
                    () -> rollbackWorkflowInstance(instanceId, expectedNodeIndex, targetNodeIndex, requestedAction,
                            operatorUserId, operator, opinion, updateBy));
        }
        requireExpectedNode(instance, expectedNodeIndex);
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能驳回");
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        action = trim(action);
        int currentNodeIndex = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        // 驳回只使用冻结动作和真实节点位置；历史快照误配首节点也不能绕过此边界。
        if (!WORKFLOW_ACTION_REJECT.equals(action) || !WorkflowNodeActions.canReject(nodes, currentNodeIndex))
        {
            throw new ServiceException("当前节点不允许执行该驳回动作");
        }
        if (targetNodeIndex != currentNodeIndex - 1)
        {
            throw new ServiceException("只能驳回上一节点");
        }
        if (targetNodeIndex < 0 || targetNodeIndex >= nodes.size() || isEndNode(nodes.getJSONObject(targetNodeIndex)))
        {
            throw new ServiceException("驳回节点不正确");
        }
        SysWorkflowTask task = requirePendingTask(instance, operatorUserId);
        List<SysWorkflowTask> cancelledTasks = selectEffectivePendingWorkflowTasks(instance);
        task.setTaskStatus(WorkflowTaskStatus.REJECTED.getCode());
        task.setActionCode(action);
        task.setOpinion(normalizedOpinion);
        task.setUpdateBy(updateBy);
        persistWorkflowTask(task);
        cancelPendingWorkflowTasks(instanceId, instance.getCurrentNodeRound(), task.getTaskId(),
                WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(), "节点已退回", updateBy);
        cancelPendingWorkflowNotices(instanceId, instance.getCurrentNodeRound(),
                WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(), "节点已退回", updateBy);
        instance.setCurrentAction(action);
        instance.setRemark(trim(operator));
        instance.setUpdateBy(updateBy);
        instance.setRollbackContextJson(null);
        JSONObject targetNode = nodes.getJSONObject(targetNodeIndex);
        prepareNodeEntryAssignees(instance, targetNode, targetNodeIndex,
                OPERATOR_STRATEGY_ALL.equals(operatorStrategy(targetNode)) || isManualAssigneeNode(targetNode));
        applyNode(instance, nodes, targetNodeIndex);
        task.setToNodeCode(instance.getCurrentNodeCode());
        task.setToNodeName(instance.getCurrentNodeName());
        persistWorkflowTask(task);
        updateCancelledTaskTarget(instance, task);
        persistWorkflowInstance(instance);
        createNodeTasks(instance, targetNode, true);
        createCcNotificationTasks(instance, targetNode, targetNodeIndex, instance.getCurrentNodeRound(),
                WorkflowCcTiming.NODE_ENTERED);
        insertLog(instance, task, WorkflowLogEventType.fromAction(action), WorkflowLogResultType.REJECTED,
                0, operatorUserId, operator, WorkflowLogEventType.fromAction(action).getLabel(), normalizedOpinion);
        insertCancelledLogs(instance, task, cancelledTasks, operator);
        return instance;
    }

    @Override
    @Transactional
    public SysWorkflowInstance rollbackWorkflowInstance(Long instanceId, int expectedNodeIndex, String targetNodeCode,
            Long operatorUserId, String operator, String opinion, String updateBy)
    {
        // 回退允许跨历史节点，但目标、重新提交方式和所有人待办来源均只信任实例快照。
        String normalizedOpinion = normalizeOpinion(opinion);
        if (StringUtils.isEmpty(normalizedOpinion))
        {
            throw new ServiceException("回退原因不能为空");
        }
        SysWorkflowInstance instance = requireLocked(instanceId);
        if (workflowWriteBatch.get() == null
                && org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
        {
            return writeLockedWorkflowChanges(Map.of(instanceId, instance), operatorUserId,
                    () -> rollbackWorkflowInstance(instanceId, expectedNodeIndex, targetNodeCode,
                            operatorUserId, operator, opinion, updateBy));
        }
        requireExpectedNode(instance, expectedNodeIndex);
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能回退");
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int currentNodeIndex = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        JSONObject current = nodes.getJSONObject(currentNodeIndex);
        if (!hasAction(current, WORKFLOW_ACTION_ROLLBACK))
        {
            throw new ServiceException("当前节点不允许执行回退");
        }
        SysWorkflowTask task = requirePendingTask(instance, operatorUserId);
        int targetNodeIndex = resolveRollbackTargetIndex(nodes, currentNodeIndex, targetNodeCode);
        JSONObject targetNode = nodes.getJSONObject(targetNodeIndex);
        prepareNodeEntryAssignees(instance, targetNode, targetNodeIndex, OPERATOR_STRATEGY_ALL.equals(operatorStrategy(targetNode)) || isManualAssigneeNode(targetNode));
        List<SysWorkflowTask> cancelledTasks = selectEffectivePendingWorkflowTasks(instance);
        JSONObject context = buildRollbackContext(instance, current, currentNodeIndex, targetNode, targetNodeIndex,
                task, operatorUserId, operator);
        task.setTaskStatus(WorkflowTaskStatus.REJECTED.getCode());
        task.setActionCode(WORKFLOW_ACTION_ROLLBACK);
        task.setOpinion(normalizedOpinion);
        task.setUpdateBy(updateBy);
        persistWorkflowTask(task);
        cancelPendingWorkflowTasks(instanceId, instance.getCurrentNodeRound(), task.getTaskId(),
                WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(), "节点已回退", updateBy);
        cancelPendingWorkflowNotices(instanceId, instance.getCurrentNodeRound(),
                WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(), "节点已回退", updateBy);
        instance.setCurrentAction(WORKFLOW_ACTION_ROLLBACK);
        instance.setRemark(trim(operator));
        instance.setUpdateBy(updateBy);
        instance.setRollbackContextJson(context.toJSONString());
        applyNode(instance, nodes, targetNodeIndex);
        task.setToNodeCode(instance.getCurrentNodeCode());
        task.setToNodeName(instance.getCurrentNodeName());
        persistWorkflowTask(task);
        updateCancelledTaskTarget(instance, task);
        persistWorkflowInstance(instance);
        createNodeTasks(instance, targetNode);
        createCcNotificationTasks(instance, targetNode, targetNodeIndex, instance.getCurrentNodeRound(),
                WorkflowCcTiming.NODE_ENTERED);
        insertLog(instance, task, WorkflowLogEventType.ROLLBACK, WorkflowLogResultType.ROLLED_BACK,
                0, operatorUserId, operator, WorkflowLogEventType.ROLLBACK.getLabel(), normalizedOpinion);
        insertCancelledLogs(instance, task, cancelledTasks, operator);
        return instance;
    }

    /** 从办结日志恢复本业务的实际上一节点，并为其开启新的办理轮次。 */
    @Override
    @Transactional
    public SysWorkflowInstance reopenCompletedQualityRelease(Long instanceId, Long operatorUserId, String operator,
            String opinion, String updateBy)
    {
        String normalizedOpinion = normalizeOpinion(opinion);
        if (StringUtils.isEmpty(normalizedOpinion))
        {
            throw new ServiceException("回退原因不能为空");
        }
        SysWorkflowInstance instance = requireLocked(instanceId);
        if (!BusinessFormKey.QUALITY_RELEASE.code().equals(normalizeInstanceFormKey(instance))
                || !Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus())
                || !isWorkflowManager(instance.getFormKey(), operatorUserId))
        {
            throw new ServiceException("当前用户无权回退已完成流程");
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int targetIndex = completedQualityReleaseReturnIndex(instance, nodes);
        JSONObject targetNode = nodes.getJSONObject(targetIndex);
        SysWorkflowTask logTask = transientTask(instance);
        prepareNodeEntryAssignees(instance, targetNode, targetIndex,
                OPERATOR_STRATEGY_ALL.equals(operatorStrategy(targetNode)) || isManualAssigneeNode(targetNode));
        instance.setInstanceStatus(WorkflowInstanceStatus.RUNNING.getCode());
        instance.setCurrentAction(WORKFLOW_ACTION_ROLLBACK);
        instance.setRollbackContextJson(null);
        instance.setRemark(trim(operator));
        instance.setUpdateBy(updateBy);
        applyNode(instance, nodes, targetIndex);
        setTaskTarget(logTask, instance);
        persistWorkflowInstance(instance);
        createNodeTasks(instance, targetNode, true);
        createCcNotificationTasks(instance, targetNode, targetIndex, instance.getCurrentNodeRound(),
                WorkflowCcTiming.NODE_ENTERED);
        insertLog(instance, logTask, WorkflowLogEventType.ROLLBACK, WorkflowLogResultType.ROLLED_BACK,
                0, operatorUserId, operator, "已完成流程回退", normalizedOpinion);
        return instance;
    }

    private int completedQualityReleaseReturnIndex(SysWorkflowInstance instance, JSONArray nodes)
    {
        int endIndex = nodes.size() - 1;
        if (endIndex != 9 || !"COMPLETED".equals(nodeCode(nodes.getJSONObject(endIndex), endIndex)))
        {
            throw new ServiceException("质量监装放行完成节点配置不正确");
        }
        List<SysWorkflowLog> logs = workflowLogMapper.selectWorkflowLogsByInstanceId(instance.getInstanceId());
        SysWorkflowLog latest = null;
        for (SysWorkflowLog log : logs == null ? List.<SysWorkflowLog>of() : logs)
        {
            if (log != null && "COMPLETED".equals(log.getToNodeCode())
                    && Integer.valueOf(WorkflowLogResultType.ADVANCED.getCode()).equals(log.getResultType())
                    && isForwardSubmitLog(log)
                    && (latest == null || log.getLogId() > latest.getLogId()))
            {
                latest = log;
            }
        }
        int target = latest == null || latest.getNodeIndex() == null ? -1 : latest.getNodeIndex();
        if ((target != 4 && target != 8) || !"COMPLETED".equals(instance.getCurrentNodeCode()))
        {
            throw new ServiceException("未找到流程完成前实际办理的节点");
        }
        return target;
    }

    /** 当前执行任务完成并结束实例，保留实际办理人和未执行节点事实。 */
    @Override
    @Transactional
    public SysWorkflowInstance finishUnqualifiedWitnessNotice(Long instanceId, Long userId, String operator)
    {
        SysWorkflowInstance instance = requireLocked(instanceId);
        JSONObject node = readNodes(instance.getConfigSnapshot()).getJSONObject(instance.getCurrentNodeIndex());
        JSONArray sections = node.getJSONArray("sectionKeys");
        if (!BusinessFormKey.isWitnessNotice(instance.getFormKey())
                || !Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus())
                || sections == null || !sections.contains("exec_entry") || !hasAction(node, "submit"))
            throw new ServiceException("只有见证通知当前执行节点可以不合格结束");
        SysWorkflowTask task = requirePendingTask(instance, userId);
        task.setTaskStatus(WorkflowTaskStatus.DONE.getCode());
        task.setActionCode("submit");
        task.setOpinion("见证不合格，结束本次通知并重新下达");
        task.setUpdateBy(operator);
        persistWorkflowTask(task);
        cancelPendingWorkflowTasks(instanceId, instance.getCurrentNodeRound(), task.getTaskId(),
                WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(), "见证不合格结束", operator);
        cancelPendingWorkflowNotices(instanceId, instance.getCurrentNodeRound(),
                WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(), "见证不合格结束", operator);
        instance.setCurrentAction("submit");
        instance.setRollbackContextJson(null);
        instance.setInstanceStatus(WorkflowInstanceStatus.TERMINATED.getCode());
        instance.setUpdateBy(operator);
        archiveCommunicationTodos(instanceId);
        persistWorkflowInstance(instance);
        insertLog(instance, task, WorkflowLogEventType.SUBMIT, WorkflowLogResultType.TERMINATED,
                0, userId, operator, "见证不合格结束", task.getOpinion());
        return instance;
    }

    /** 由流程管理员终止运行中实例，并在同一事务取消待办和写入审计日志。 */
    @Override
    @Transactional
    public SysWorkflowInstance terminateWorkflowInstance(Long instanceId, Long operatorUserId, String operator,
            String reason, String updateBy)
    {
        // 终止和待办取消必须和实例状态、审计日志在同一事务提交。
        String normalizedReason = normalizeOpinion(reason);
        if (StringUtils.isEmpty(normalizedReason))
        {
            throw new ServiceException("终止原因不能为空");
        }
        SysWorkflowInstance instance = requireLocked(instanceId);
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能终止");
        }
        if (!isWorkflowManager(normalizeInstanceFormKey(instance), operatorUserId))
        {
            throw new ServiceException("当前用户不是流程管理员，不能终止流程");
        }
        cancelPendingWorkflowTasks(instanceId, instance.getCurrentNodeRound(), null,
                WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(), "流程已终止", updateBy);
        cancelPendingWorkflowNotices(instanceId, instance.getCurrentNodeRound(),
                WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(), "流程已终止", updateBy);
        instance.setCurrentAction("terminate");
        instance.setRollbackContextJson(null);
        instance.setInstanceStatus(WorkflowInstanceStatus.TERMINATED.getCode());
        archiveCommunicationTodos(instanceId);
        instance.setRemark(trim(operator));
        instance.setUpdateBy(updateBy);
        persistWorkflowInstance(instance);
        insertLog(instance, null, WorkflowLogEventType.TERMINATE, WorkflowLogResultType.TERMINATED,
                0, operatorUserId, operator, "流程已终止", normalizedReason);
        return instance;
    }

    @Override
    public boolean canWithdrawWorkflowInstance(Long instanceId, Long userId)
    {
        SysWorkflowInstance instance = instanceId == null ? null : selectWorkflowInstanceById(instanceId);
        return canWithdrawWorkflowInstance(instance, userId);
    }

    @Override
    @Transactional
    public SysWorkflowInstance withdrawWorkflowInstance(Long instanceId, Long operatorUserId, String operator, String updateBy)
    {
        // 撤回是同一实例内回到上一节点继续流转，不能复用显式取消实例的语义。
        SysWorkflowInstance instance = requireLocked(instanceId);
        if (!canWithdrawWorkflowInstance(instance, operatorUserId))
        {
            throw new ServiceException("当前用户不是上一节点实际办理人，不能撤回");
        }
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能撤回");
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int currentNodeIndex = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        List<SysWorkflowTask> cancelledTasks = selectEffectivePendingWorkflowTasks(instance);
        cancelPendingWorkflowTasks(instanceId, instance.getCurrentNodeRound(), null,
                WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(), "流程已撤回", updateBy);
        cancelPendingWorkflowNotices(instanceId, instance.getCurrentNodeRound(),
                WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(), "流程已撤回", updateBy);
        SysWorkflowTask logTask = transientTask(instance);
        int targetNodeIndex = currentNodeIndex - 1;
        JSONObject targetNode = nodes.getJSONObject(targetNodeIndex);
        prepareNodeEntryAssignees(instance, targetNode, targetNodeIndex,
                OPERATOR_STRATEGY_ALL.equals(operatorStrategy(targetNode)) || isManualAssigneeNode(targetNode));
        instance.setCurrentAction("withdraw");
        instance.setRollbackContextJson(null);
        instance.setRemark(trim(operator));
        instance.setUpdateBy(updateBy);
        applyNode(instance, nodes, targetNodeIndex);
        setTaskTarget(logTask, instance);
        persistWorkflowInstance(instance);
        createNodeTasks(instance, targetNode, true);
        createCcNotificationTasks(instance, targetNode, targetNodeIndex, instance.getCurrentNodeRound(),
                WorkflowCcTiming.NODE_ENTERED);
        insertLog(instance, logTask, WorkflowLogEventType.WITHDRAW, WorkflowLogResultType.CANCELLED,
                0, operatorUserId, operator, "流程已撤回", null);
        insertWithdrawCancelledLogs(instance, cancelledTasks);
        return instance;
    }

    @Override
    @Transactional
    public SysWorkflowInstance cancelWorkflowInstance(Long instanceId, Long operatorUserId, String operator, String updateBy)
    {
        // 撤回只取消当前轮次待办和实例现态，已办任务与日志保留为审计历史。
        SysWorkflowInstance instance = requireLocked(instanceId);
        if (!canWithdrawWorkflowInstance(instance, operatorUserId))
        {
            throw new ServiceException("当前用户不是上一节点实际办理人，不能撤回");
        }
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("流程实例已结束，不能撤回");
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int currentNodeIndex = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        List<SysWorkflowTask> cancelledTasks = selectEffectivePendingWorkflowTasks(instance);
        cancelPendingWorkflowTasks(instanceId, instance.getCurrentNodeRound(), null,
                WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(), "流程已撤回", updateBy);
        cancelPendingWorkflowNotices(instanceId, instance.getCurrentNodeRound(),
                WorkflowTaskStatus.CANCELLED.getCode(), WorkflowTaskStatus.PENDING.getCode(), "流程已撤回", updateBy);
        SysWorkflowTask logTask = transientTask(instance);
        instance.setCurrentAction("withdraw");
        instance.setRollbackContextJson(null);
        instance.setRemark(trim(operator));
        instance.setUpdateBy(updateBy);
        if (currentNodeIndex <= 0)
        {
            instance.setInstanceStatus(WorkflowInstanceStatus.CANCELLED.getCode());
            archiveCommunicationTodos(instanceId);
            persistWorkflowInstance(instance);
            insertLog(instance, null, WorkflowLogEventType.WITHDRAW, WorkflowLogResultType.CANCELLED,
                    0, operatorUserId, operator, "流程已撤回", null);
            insertWithdrawCancelledLogs(instance, cancelledTasks);
            return instance;
        }
        JSONObject targetNode = nodes.getJSONObject(currentNodeIndex - 1);
        if (isManualAssigneeNode(targetNode))
        {
            prepareNodeEntryAssignees(instance, targetNode, currentNodeIndex - 1, true);
        }
        applyNode(instance, nodes, currentNodeIndex - 1);
        setTaskTarget(logTask, instance);
        persistWorkflowInstance(instance);
        createNodeTasks(instance, nodes.getJSONObject(currentNodeIndex - 1), true);
        createCcNotificationTasks(instance, nodes.getJSONObject(currentNodeIndex - 1), currentNodeIndex - 1,
                instance.getCurrentNodeRound(), WorkflowCcTiming.NODE_ENTERED);
        insertLog(instance, logTask, WorkflowLogEventType.WITHDRAW, WorkflowLogResultType.CANCELLED,
                0, operatorUserId, operator, "流程已撤回", null);
        insertWithdrawCancelledLogs(instance, cancelledTasks);
        return instance;
    }

    private boolean canWithdrawWorkflowInstance(SysWorkflowInstance instance, Long userId)
    {
        if (instance == null || userId == null
                || !Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            return false;
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int currentIndex = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        Integer currentRound = instance.getCurrentNodeRound();
        if (currentIndex <= 0 || currentIndex >= nodes.size() || currentRound == null || currentRound <= 1)
        {
            return false;
        }
        // 当前节点勾选撤回才允许进入撤回判权，上一节点日志只用于确定撤回操作者。
        if (!hasAction(nodes.getJSONObject(currentIndex), WORKFLOW_ACTION_WITHDRAW))
        {
            return false;
        }
        Long actualSubmitter = previousAdvancedOperator(instance.getInstanceId(), currentIndex - 1, currentRound - 1);
        return userId.equals(actualSubmitter);
    }

    private Long previousAdvancedOperator(Long instanceId, int nodeIndex, int nodeRound)
    {
        Long operatorUserId = null;
        Long latestLogId = null;
        WorkflowReadSnapshot snapshot = workflowReadSnapshot.get();
        List<SysWorkflowLog> logs = snapshot != null && snapshot.ids().contains(instanceId)
                ? snapshot.logs().getOrDefault(instanceId, List.of())
                : workflowLogMapper.selectWorkflowLogsByInstanceId(instanceId);
        if (logs == null)
        {
            return null;
        }
        for (SysWorkflowLog log : logs)
        {
            if (log == null
                    || !Integer.valueOf(nodeIndex).equals(log.getNodeIndex())
                    || !Integer.valueOf(nodeRound).equals(log.getNodeRound())
                    || !Integer.valueOf(WorkflowLogResultType.ADVANCED.getCode()).equals(log.getResultType())
                    || !isForwardSubmitLog(log))
            {
                continue;
            }
            if (latestLogId == null || (log.getLogId() != null && log.getLogId() > latestLogId))
            {
                latestLogId = log.getLogId();
                operatorUserId = log.getOperatorUserId();
            }
        }
        return operatorUserId;
    }

    private boolean isForwardSubmitLog(SysWorkflowLog log)
    {
        return Integer.valueOf(WorkflowLogEventType.SUBMIT.getCode()).equals(log.getEventType())
                || Integer.valueOf(WorkflowLogEventType.APPROVE.getCode()).equals(log.getEventType());
    }

    @Override
    public List<SysWorkflowTask> selectWorkflowTaskHistory(Long instanceId)
    {
        requireExisting(instanceId);
        WorkflowReadSnapshot snapshot = workflowReadSnapshot.get();
        if (snapshot != null && snapshot.ids().contains(instanceId))
            return snapshot.tasks().getOrDefault(instanceId, List.of());
        return workflowTaskMapper.selectWorkflowTaskHistory(instanceId);
    }


    @Override
    @Transactional
    public SysWorkflowMessage communicateWorkflowInstance(Long instanceId, int expectedNodeIndex, Long replyToMessageId,
            List<Long> recipientUserIds, String content, String attachmentJson, Long operatorUserId, String operator,
            String updateBy)
    {
        SysWorkflowInstance instance = requireLocked(instanceId);
        requireExpectedNode(instance, expectedNodeIndex);
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
        {
            throw new ServiceException("\u6d41\u7a0b\u5b9e\u4f8b\u5df2\u7ed3\u675f\uff0c\u4e0d\u80fd\u7ee7\u7eed\u6c9f\u901a");
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        JSONObject current = nodes.getJSONObject(instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex());
        if (!hasAction(current, WORKFLOW_ACTION_COMMUNICATE))
        {
            throw new ServiceException("\u5f53\u524d\u8282\u70b9\u672a\u914d\u7f6e\u6c9f\u901a\u6309\u94ae");
        }
        SysWorkflowTask task = selectRawPendingTask(instance, operatorUserId);
        requireWorkflowMenuView(instance, operatorUserId);
        String normalizedContent = normalizeMessageContent(content);
        // 接收人授权必须先于任何消息写入，不能借本次消息自动获得查看权限。
        JSONObject validation = validateMessageRecipients(instance, recipientUserIds);
        if (!validation.getJSONArray("invalidUserIds").isEmpty())
            throw new ServiceException(validation.getString("message"));
        List<SysUser> recipients = resolveMessageRecipients(recipientUserIds);
        SysWorkflowMessage replyToMessage = resolveReplyToMessage(instance.getInstanceId(), replyToMessageId);
        SysWorkflowMessageRecipient replyRecipient = null;
        if (replyToMessage != null)
        {
            // 先锁实例、再锁本人接收记录；回复不能替别人办结，也不能绕过原发送人。
            replyRecipient = workflowMessageMapper.selectRecipientForUpdate(replyToMessageId, operatorUserId);
            if (replyRecipient == null || !instanceId.equals(replyRecipient.getInstanceId()))
                throw new ServiceException("当前用户不是该沟通消息的接收人，不能回复");
            if (Integer.valueOf(WorkflowMessageHandleStatus.ARCHIVED.getCode()).equals(replyRecipient.getHandleStatus()))
                throw new ServiceException("该沟通消息已归档，无需回复");
            if (!recipientUserIds.contains(replyToMessage.getSenderUserId()))
                throw new ServiceException("回复必须包含原消息发送人");
        }

        SysWorkflowMessage message = new SysWorkflowMessage();
        message.setInstanceId(instance.getInstanceId());
        message.setConfigId(instance.getConfigId());
        message.setFormKey(instance.getFormKey());
        message.setBusinessId(instance.getBusinessId());
        message.setBusinessNo(instance.getBusinessNo());
        message.setNodeRound(instance.getCurrentNodeRound());
        message.setNodeIndex(instance.getCurrentNodeIndex());
        message.setNodeCode(instance.getCurrentNodeCode());
        message.setNodeName(instance.getCurrentNodeName());
        message.setSenderUserId(operatorUserId);
        message.setSenderUserName(StringUtils.defaultIfEmpty(
                displayUserName(selectOperationUser(operatorUserId)), trim(operator)));
        message.setRootMessageId(replyToMessage == null ? null : effectiveRootMessageId(replyToMessage));
        message.setReplyToMessageId(replyToMessage == null ? null : replyToMessage.getMessageId());
        message.setContent(normalizedContent);
        message.setAttachmentJson(trim(attachmentJson));
        message.setDelFlag(DEL_FLAG_NORMAL);
        message.setCreateBy(updateBy);
        workflowMessageMapper.insertWorkflowMessage(message);
        if (message.getRootMessageId() == null)
        {
            // Mapper 已在插入时原子写入根ID，返回对象同步数据库事实。
            message.setRootMessageId(message.getMessageId());
        }

        List<SysWorkflowMessageRecipient> rows = new ArrayList<>();
        for (SysUser recipientUser : recipients)
        {
            SysWorkflowMessageRecipient row = new SysWorkflowMessageRecipient();
            row.setMessageId(message.getMessageId());
            row.setInstanceId(instance.getInstanceId());
            row.setRecipientUserId(recipientUser.getUserId());
            row.setRecipientUserName(displayUserName(recipientUser));
            row.setReadStatus(READ_STATUS_UNREAD);
            row.setDelFlag(DEL_FLAG_NORMAL);
            rows.add(row);
        }
        workflowMessageMapper.insertWorkflowMessageRecipients(rows);
        // 与消息同事务递增接收人的内容版本，使其他账号的铃铛轮询及时刷新待办。
        for (SysWorkflowMessageRecipient recipient : rows)
            notificationMapper.touchUserState(recipient.getRecipientUserId(), 0);
        if (replyRecipient != null && Integer.valueOf(WorkflowMessageHandleStatus.PENDING.getCode()).equals(replyRecipient.getHandleStatus()))
        {
            if (workflowMessageMapper.completeRecipientReply(replyRecipient.getRecipientId(), operatorUserId, message.getMessageId()) != 1)
                throw new ServiceException("沟通待办状态已变化，请刷新后重试");
            notificationMapper.touchUserState(operatorUserId, 0);
        }
        insertLog(instance, task, WorkflowLogEventType.COMMUNICATE, WorkflowLogResultType.HANDLED,
                0, operatorUserId, operator, "\u53d1\u9001\u6c9f\u901a\u7559\u8a00\u7ed9" + messageRecipientSummary(recipients), normalizedContent);
        return message;
    }

    /** 与流程终态共用事务归档未回复事项，只刷新接收人计数，不伪造回复或流程办理日志。 */
    private void archiveCommunicationTodos(Long instanceId)
    {
        if (workflowWriteBatch.get() != null)
        {
            workflowWriteBatch.get().archiveInstances.add(instanceId);
            return;
        }
        for (Long userId : workflowMessageMapper.selectPendingRecipientUserIds(instanceId))
            notificationMapper.touchUserState(userId, 0);
        workflowMessageMapper.archivePendingRecipients(instanceId);
    }

    /** Validates a reply target and returns it so replies stay under the original communication thread. */
    private SysWorkflowMessage resolveReplyToMessage(Long instanceId, Long replyToMessageId)
    {
        if (replyToMessageId == null) return null;
        SysWorkflowMessage message = workflowMessageMapper.selectWorkflowMessageById(replyToMessageId);
        if (message == null || !replyToMessageId.equals(message.getMessageId()))
        {
            throw new ServiceException("回复的沟通留言不存在");
        }
        if (!instanceId.equals(message.getInstanceId()))
        {
            throw new ServiceException("回复的沟通留言不属于当前流程实例");
        }
        return message;
    }

    /** Old records have no root column; treating their own message id as root avoids unsafe historical merging. */
    private Long effectiveRootMessageId(SysWorkflowMessage message)
    {
        return message.getRootMessageId() == null ? message.getMessageId() : message.getRootMessageId();
    }

    @Override
    public List<SysWorkflowMessage> selectWorkflowMessagesByInstanceId(Long instanceId, Long userId)
    {
        SysWorkflowInstance instance = requireExisting(instanceId);
        // userId 为空仅供已完成业务详情鉴权的内部历史聚合调用。
        if (userId != null) requireWorkflowMenuView(instance, userId);
        // 内部历史聚合已做业务鉴权；仍按真实登录人投影自己的接收记录，不能使用前端传来的身份。
        Long viewerId = userId;
        var authentication = SecurityUtils.getAuthentication();
        if (viewerId == null && authentication != null && authentication.getPrincipal() instanceof LoginUser login)
            viewerId = login.getUserId();
        List<SysWorkflowMessage> messages = workflowMessageMapper.selectWorkflowMessagesByInstanceId(instanceId, viewerId);
        if (messages == null) return List.of();
        boolean running = Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus());
        JSONObject node = currentSnapshotNode(instance);
        boolean allowed = running && node != null && hasAction(node, WORKFLOW_ACTION_COMMUNICATE)
                && viewerId != null && canViewWorkflowMenu(normalizeInstanceFormKey(instance), userMapper.selectUserById(viewerId));
        for (SysWorkflowMessage message : messages)
        {
            message.setCurrentUserHandleStatusLabel(WorkflowMessageHandleStatus.label(message.getCurrentUserHandleStatus()));
            boolean received = message.getCurrentUserRecipientId() != null;
            boolean archived = Integer.valueOf(WorkflowMessageHandleStatus.ARCHIVED.getCode()).equals(message.getCurrentUserHandleStatus());
            message.setCanReply(received && allowed && !archived);
            message.setReplyDisabledReason(!received ? "当前用户不是该消息接收人"
                    : !running || archived ? "流程已结束，无需回复" : !allowed ? "当前流程节点未开放沟通或没有查看权限" : null);
        }
        return messages;
    }

    /** 只读校验沟通接收人；前端预检与最终发送共用同一授权边界。 */
    @Override
    public JSONObject validateWorkflowCommunicationRecipients(Long instanceId, List<Long> recipientUserIds, Long userId)
    {
        SysWorkflowInstance instance = requireExisting(instanceId);
        requireWorkflowMenuView(instance, userId);
        return validateMessageRecipients(instance, recipientUserIds);
    }

    private void requireWorkflowMenuView(SysWorkflowInstance instance, Long userId)
    {
        if (!canViewWorkflowMenu(normalizeInstanceFormKey(instance),
                userId == null ? null : selectOperationUser(userId)))
            throw new ServiceException("当前用户没有该流程所在菜单的查看权限");
    }

    /** 只认可真实查看权限或已存在的动态查看授权，list/edit 权限不替代 query。 */
    private boolean canViewWorkflowMenu(Integer formKey, SysUser user)
    {
        if (!isActiveMessageUser(user)) return false;
        WorkflowWriteBatch changes = workflowWriteBatch.get();
        if (changes == null) return readWorkflowMenuPermission(formKey, user);
        // 同表单查看权限只依赖当前身份及本次锁定的既有参与事实；发送前校验，新消息不授予权限。
        return changes.messageMenuPermissions.computeIfAbsent(formKey, key -> new LinkedHashMap<>())
                .computeIfAbsent(user.getUserId(), key -> readWorkflowMenuPermission(formKey, user));
    }

    /** 保留原菜单、角色和动态参与权限口径。 */
    private boolean readWorkflowMenuPermission(Integer formKey, SysUser user)
    {
        BusinessFormKey form = BusinessFormKey.fromCode(formKey);
        SysMenu menu = form == null || com.liangyu.system.service.BusinessFormMenuService.resolve(form) == null ? null
                : menuService.selectMenuById(com.liangyu.system.service.BusinessFormMenuService.resolve(form));
        if (menu == null || !UserConstants.NORMAL.equals(menu.getStatus())) return false;
        // 复用本次已锁定的历史参与事实，与动态菜单的 existsWorkflowParticipant 口径一致。
        // 新建任务尚无 taskId，不能凭本次新增接收记录为沟通获得原先没有的查看资格。
        WorkflowReadSnapshot snapshot = workflowReadSnapshot.get();
        if (workflowWriteBatch.get() != null && snapshot != null)
            for (SysWorkflowInstance instance : snapshot.instances().values())
                if (Objects.equals(formKey, instance.getFormKey()))
                    for (SysWorkflowTask task : snapshot.tasks().getOrDefault(instance.getInstanceId(), List.of()))
                        if (task.getTaskId() != null && Objects.equals(user.getUserId(), task.getAssigneeUserId())
                                && (Integer.valueOf(RECORD_TYPE_TASK).equals(task.getRecordType())
                                    || Integer.valueOf(RECORD_TYPE_CC_NOTICE).equals(task.getRecordType()))
                                && (!Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(task.getTaskStatus())
                                    || task.getNotifyStatus() == null || Integer.valueOf(NOTIFY_STATUS_ACTIVE).equals(task.getNotifyStatus())))
                            return true;
        if (user.isAdmin() || (user.getRoles() != null && user.getRoles().stream().anyMatch(role ->
                role != null && role.isAdmin() && UserConstants.ROLE_NORMAL.equals(role.getStatus())))) return true;
        Set<String> queryPermissions = new LinkedHashSet<>();
        List<SysMenu> permissionMenus = new ArrayList<>();
        permissionMenus.add(menu);
        List<SysMenu> children = menuService.selectMenuChildrenByParentId(menu.getMenuId());
        if (children != null) permissionMenus.addAll(children);
        for (SysMenu permissionMenu : permissionMenus)
        {
            if (!UserConstants.NORMAL.equals(permissionMenu.getStatus())) continue;
            if (permissionMenu != menu && !UserConstants.TYPE_BUTTON.equals(permissionMenu.getMenuType())) continue;
            for (String permission : trim(permissionMenu.getPerms()).split(","))
            {
                String queryPermission = trim(permission);
                if (queryPermission.endsWith(":query")) queryPermissions.add(queryPermission);
            }
        }
        Set<String> permissions = menuService.selectMenuPermsByUserId(user.getUserId());
        if (permissions != null && (permissions.contains(Constants.ALL_PERMISSION)
                || queryPermissions.stream().anyMatch(permissions::contains))) return true;
        // 使用登录同源的只读动态快照，不能调用可能发布流程快照的办理人查询。
        Set<String> dynamicPermissions = dynamicPermissionService.getObject().selectDynamicPermissions(user.getUserId());
        return queryPermissions.stream().anyMatch(dynamicPermissions::contains);
    }

    private boolean isActiveMessageUser(SysUser user)
    {
        return user != null && user.getUserId() != null && DEL_FLAG_NORMAL.equals(user.getDelFlag())
                && UserConstants.NORMAL.equals(user.getStatus()) && "Y".equals(user.getActiveFlag());
    }

    /** 批量返回无效接收人，允许选人预检只移除不合格人员；发送时仍整体拒绝。 */
    private JSONObject validateMessageRecipients(SysWorkflowInstance instance, List<Long> recipientUserIds)
    {
        if (recipientUserIds == null || recipientUserIds.isEmpty() || recipientUserIds.stream().anyMatch(id -> id == null))
            throw new ServiceException("请选择有效的沟通对象");
        Integer formKey = normalizeInstanceFormKey(instance);
        BusinessFormKey form = BusinessFormKey.fromCode(formKey);
        List<Long> invalidUserIds = new ArrayList<>();
        List<String> invalidNames = new ArrayList<>();
        for (Long userId : new LinkedHashSet<>(recipientUserIds))
        {
            SysUser user = selectOperationUser(userId);
            if (!canViewWorkflowMenu(formKey, user))
            {
                invalidUserIds.add(userId);
                invalidNames.add(user == null ? String.valueOf(userId) : displayUserName(user));
            }
        }
        JSONObject result = new JSONObject();
        result.put("invalidUserIds", invalidUserIds);
        if (!invalidUserIds.isEmpty())
            result.put("message", "沟通对象「" + String.join("、", invalidNames) + "」不存在、已停用或没有「"
                    + (form == null ? "当前业务" : form.formName()) + "」菜单的查看权限，请重新选择");
        return result;
    }

    @Override
    public List<SysWorkflowTask> selectPendingTaskNotices(Long userId)
    {
        if (userId == null) throw new ServiceException("用户ID不能为空");
        List<SysWorkflowTask> notices = new ArrayList<>(workflowTaskMapper.selectPendingTaskNotices(userId, WorkflowTaskStatus.PENDING.getCode(),
                RECORD_TYPE_TASK, RECORD_TYPE_CC_NOTICE, WorkflowTaskStatus.REJECTED.getCode(),
                WorkflowInstanceStatus.COMPLETED.getCode(), WorkflowInstanceStatus.TERMINATED.getCode(),
                WorkflowInstanceStatus.CANCELLED.getCode(), WorkflowInstanceStatus.COMPLETED.getTaskNodeLabel(),
                WorkflowInstanceStatus.TERMINATED.getTaskNodeLabel(), WorkflowInstanceStatus.CANCELLED.getTaskNodeLabel(),
                BusinessFormKey.NUCLEAR_QUALITY_PLAN.code(),
                BusinessFormKey.RCA.code(),
                BusinessFormKey.INTERNAL_WITNESS_PLAN.code(),
                BusinessFormKey.CNNC_QUALITY_PLAN_CHANGE.code()));
        notices.addAll(workflowMessageMapper.selectPendingMessageNotices(userId, READ_STATUS_UNREAD,
                BusinessFormKey.NUCLEAR_QUALITY_PLAN.code(),
                BusinessFormKey.RCA.code(),
                BusinessFormKey.INTERNAL_WITNESS_PLAN.code(),
                BusinessFormKey.CNNC_QUALITY_PLAN_CHANGE.code()));
        applyWorkflowTaskActionLabels(notices);
        notices.sort((left, right) -> {
            Date leftTime = left.getNotifyTime();
            Date rightTime = right.getNotifyTime();
            if (leftTime == null && rightTime == null) return 0;
            if (leftTime == null) return 1;
            if (rightTime == null) return -1;
            return rightTime.compareTo(leftTime);
        });
        return notices;
    }

    @Override
    public List<SysWorkflowTask> selectWorkflowTaskPage(Long userId, SysWorkflowTask query)
    {
        if (userId == null) throw new ServiceException("用户ID不能为空");
        SysWorkflowTask safeQuery = query == null ? new SysWorkflowTask() : query;
        normalizeWorkflowTaskPageScope(safeQuery);
        safeQuery.setFilter(trimToNull(safeQuery.getFilter()));
        safeQuery.setPriority(normalizeWorkbenchPriority(safeQuery.getPriority()));
        normalizeDeadlineFilter(safeQuery);
        if ("notice".equals(safeQuery.getScope()))
        {
            return applyWorkflowTaskActionLabels(workflowTaskMapper.selectWorkflowNoticePage(userId, safeQuery,
                WorkflowTaskStatus.PENDING.getCode(),
                WorkflowTaskStatus.DONE.getCode(), RECORD_TYPE_TASK, RECORD_TYPE_CC_NOTICE,
                WorkflowTaskStatus.REJECTED.getCode(), READ_STATUS_UNREAD,
                WorkflowInstanceStatus.COMPLETED.getCode(), WorkflowInstanceStatus.TERMINATED.getCode(),
                WorkflowInstanceStatus.CANCELLED.getCode(), WorkflowInstanceStatus.COMPLETED.getTaskNodeLabel(),
                WorkflowInstanceStatus.TERMINATED.getTaskNodeLabel(), WorkflowInstanceStatus.CANCELLED.getTaskNodeLabel(),
                BusinessFormKey.NUCLEAR_QUALITY_PLAN.code(),
                BusinessFormKey.RCA.code(),
                BusinessFormKey.INTERNAL_WITNESS_PLAN.code(),
                BusinessFormKey.CNNC_QUALITY_PLAN_CHANGE.code(),
                SysBusinessNotificationStatus.ACTIVE.getCode()));
        }
        return applyWorkflowTaskActionLabels(workflowTaskMapper.selectWorkflowTaskPage(userId, safeQuery,
                WorkflowTaskStatus.PENDING.getCode(),
                WorkflowTaskStatus.DONE.getCode(), RECORD_TYPE_TASK, RECORD_TYPE_CC_NOTICE,
                WorkflowTaskStatus.REJECTED.getCode(), READ_STATUS_UNREAD,
                WorkflowInstanceStatus.COMPLETED.getCode(), WorkflowInstanceStatus.TERMINATED.getCode(),
                WorkflowInstanceStatus.CANCELLED.getCode(), WorkflowInstanceStatus.COMPLETED.getTaskNodeLabel(),
                WorkflowInstanceStatus.TERMINATED.getTaskNodeLabel(), WorkflowInstanceStatus.CANCELLED.getTaskNodeLabel(),
                BusinessFormKey.NUCLEAR_QUALITY_PLAN.code(),
                BusinessFormKey.RCA.code(),
                BusinessFormKey.INTERNAL_WITNESS_PLAN.code(),
                BusinessFormKey.CNNC_QUALITY_PLAN_CHANGE.code()));
    }

    /** 兼容旧 overdueOnly 参数，并保证临期、逾期筛选互斥。 */
    private void normalizeDeadlineFilter(SysWorkflowTask query)
    {
        if (!"todo".equals(query.getScope()))
        {
            query.setDeadlineFilter(null);
            query.setOverdueOnly(false);
            return;
        }
        String filter = trimToNull(query.getDeadlineFilter());
        if (filter != null)
        {
            filter = filter.trim();
        }
        if ("dueSoon".equalsIgnoreCase(filter))
        {
            query.setDeadlineFilter("dueSoon");
            query.setOverdueOnly(false);
            return;
        }
        if ("overdue".equalsIgnoreCase(filter) || Boolean.TRUE.equals(query.getOverdueOnly()))
        {
            query.setDeadlineFilter("overdue");
            query.setOverdueOnly(true);
            return;
        }
        query.setDeadlineFilter(null);
        query.setOverdueOnly(false);
    }

    @Override
    public List<SysWorkflowTask> selectWorkflowTaskDynamics(Long userId, Integer limit)
    {
        if (userId == null) throw new ServiceException("用户ID不能为空");
        int safeLimit = Math.max(1, Math.min(limit == null ? 4 : limit, 20));
        return applyWorkflowTaskActionLabels(workflowTaskMapper.selectWorkflowTaskDynamics(
                userId, new SysWorkflowTask(), safeLimit,
                WorkflowTaskStatus.PENDING.getCode(), WorkflowTaskStatus.DONE.getCode(),
                RECORD_TYPE_TASK, RECORD_TYPE_CC_NOTICE, WorkflowTaskStatus.REJECTED.getCode(), READ_STATUS_UNREAD,
                WorkflowInstanceStatus.COMPLETED.getCode(), WorkflowInstanceStatus.TERMINATED.getCode(),
                WorkflowInstanceStatus.CANCELLED.getCode(), WorkflowInstanceStatus.COMPLETED.getTaskNodeLabel(),
                WorkflowInstanceStatus.TERMINATED.getTaskNodeLabel(), WorkflowInstanceStatus.CANCELLED.getTaskNodeLabel(),
                BusinessFormKey.NUCLEAR_QUALITY_PLAN.code(), BusinessFormKey.RCA.code(),
                BusinessFormKey.INTERNAL_WITNESS_PLAN.code(), BusinessFormKey.CNNC_QUALITY_PLAN_CHANGE.code(),
                SysBusinessNotificationStatus.ACTIVE.getCode()));
    }

    @Override
    public SysWorkflowTask selectWorkflowTaskSummary(Long userId)
    {
        if (userId == null) throw new ServiceException("用户ID不能为空");
        Date todayStart = dayStart(0);
        SysWorkflowTask summary = workflowTaskMapper.selectWorkflowTaskSummary(userId,
                WorkflowTaskStatus.PENDING.getCode(), WorkflowTaskStatus.DONE.getCode(),
                WorkflowTaskStatus.REJECTED.getCode(),
                RECORD_TYPE_TASK, RECORD_TYPE_CC_NOTICE, READ_STATUS_UNREAD,
                BusinessFormKey.RCA.code(), BusinessFormKey.WITNESS_NOTICE.code(),
                BusinessFormKey.INTERNAL_WITNESS_PLAN.code(), SfInternalWitnessPlanStatus.MANUALLY_CLOSED.getCode(),
                SfWitnessNoticeStatus.CLOSED.getCode(), SfWitnessNoticeStatus.TERMINATED.getCode(), SfWitnessNoticeStatus.UNQUALIFIED.getCode(),
                dayStart(-1), todayStart, dayStart(1),
                monthStart(-1), monthStart(0), monthStart(1),
                SysBusinessNotificationStatus.ACTIVE.getCode());
        SysWorkflowTask safeSummary = summary == null ? new SysWorkflowTask() : summary;
        SysWorkflowTask communication = workflowMessageMapper.selectCommunicationSummary(userId,
                dayStart(-1), todayStart, dayStart(1), monthStart(0), monthStart(1));
        if (communication != null)
        {
            safeSummary.setTodoTotal(count(safeSummary.getTodoTotal()) + count(communication.getTodoTotal()));
            safeSummary.setUnreadTodoTotal(count(safeSummary.getUnreadTodoTotal()) + count(communication.getUnreadTodoTotal()));
            safeSummary.setDoneTotal(count(safeSummary.getDoneTotal()) + count(communication.getDoneTotal()));
            safeSummary.setDoneThisMonth(count(safeSummary.getDoneThisMonth()) + count(communication.getDoneThisMonth()));
            safeSummary.setTodoNewDeltaYesterday(count(safeSummary.getTodoNewDeltaYesterday()) + count(communication.getTodoNewDeltaYesterday()));
            int total = count(safeSummary.getDoneTotal()) + count(safeSummary.getTodoTotal());
            safeSummary.setCompletionRate(total == 0 ? 0 : (int) Math.round(count(safeSummary.getDoneTotal()) * 100.0 / total));
        }
        return safeSummary;
    }

    /** 汇总查询的空聚合按零处理，不把 null 传播给角标和工作台统计。 */
    private int count(Integer value)
    {
        return value == null ? 0 : value;
    }

    /** 为列表展示补充动作中文名；RCA 协填等非流程动作保持原有字段口径。 */
    private List<SysWorkflowTask> applyWorkflowTaskActionLabels(List<SysWorkflowTask> tasks)
    {
        if (tasks == null) return List.of();
        List<Long> legacyNoticeIds = tasks.stream().filter(Objects::nonNull)
                .filter(task -> Integer.valueOf(4).equals(task.getFormKey()))
                .map(SysWorkflowTask::getBusinessId).filter(Objects::nonNull).distinct().toList();
        Set<Long> legacySupplierIds = witnessBatchMapper == null || legacyNoticeIds.isEmpty() ? Set.of()
                : new java.util.HashSet<>(witnessBatchMapper.selectSupplierNoticeIds(legacyNoticeIds));
        if (!legacySupplierIds.isEmpty())
        {
            Long menuId = com.liangyu.system.service.BusinessFormMenuService.resolve(BusinessFormKey.SUPPLIER_WITNESS_NOTICE);
            SysMenu menu = menuId == null ? null : menuService.selectMenuById(menuId);
            if (menu != null) for (SysWorkflowTask task : tasks)
                if (Integer.valueOf(4).equals(task.getFormKey()) && legacySupplierIds.contains(task.getBusinessId()))
                {
                    task.setFormComponent(menu.getComponent()); task.setFormPerms(menu.getPerms());
                    task.setFormName(menu.getMenuName());
                }
        }

        List<Long> batchInstanceIds = tasks.stream().filter(Objects::nonNull)
                .filter(task -> BusinessFormKey.isWitnessNotice(task.getFormKey())
                        || Objects.equals(task.getFormKey(), BusinessFormKey.INTERNAL_WITNESS_PLAN.code()))
                .map(SysWorkflowTask::getInstanceId).filter(Objects::nonNull).distinct().toList();
        Map<Long, String> batchIds = new java.util.HashMap<>();
        if (witnessBatchMapper != null && !batchInstanceIds.isEmpty())
            for (Map<String, Object> row : witnessBatchMapper.selectWorkflowBatchIds(batchInstanceIds,
                    BusinessFormKey.WITNESS_NOTICE.code(), BusinessFormKey.INTERNAL_WITNESS_PLAN.code()))
                batchIds.put(((Number) row.get("instanceId")).longValue(), String.valueOf(row.get("batchId")));
        for (SysWorkflowTask task : tasks)
        {
            if (task == null) continue;
            task.setBatchId(batchIds.get(task.getInstanceId()));
            if ("workflowMessage".equals(task.getNoticeSource()))
            {
                task.setHandleStatusLabel(WorkflowMessageHandleStatus.label(task.getHandleStatus()));
                task.setActionLabel("沟通回复（" + task.getHandleStatusLabel() + "）");
            }
            if (Integer.valueOf(RECORD_TYPE_TASK).equals(task.getRecordType()))
            {
                task.setActionLabel(workflowActionLabel(task.getActionCode()));
            }
            task.setReturnActionLabel(workflowActionLabel(task.getReturnActionCode()));
        }
        return tasks;
    }

    /** 统一列表 tab 参数，避免前端大小写或空格导致“已办”误落到待办查询。 */
    private void normalizeWorkflowTaskPageScope(SysWorkflowTask query)
    {
        String scope = query.getScope();
        if (StringUtils.isEmpty(scope))
        {
            query.setScope("todo");
            return;
        }
        scope = scope.trim().toLowerCase(Locale.ROOT);
        query.setScope("notice".equals(scope) || "done".equals(scope) ? scope : "todo");
    }

    /** 工作台优先级只使用现有逾期能力派生，不接受前端传入的任意 SQL 条件。 */
    private String normalizeWorkbenchPriority(String priority)
    {
        if (StringUtils.isEmpty(priority))
        {
            return null;
        }
        String value = priority.trim().toLowerCase(Locale.ROOT);
        return "high".equals(value) || "normal".equals(value) ? value : null;
    }

    @Override
    public int markWorkflowTaskRead(Long taskId, Long userId)
    {
        if (taskId == null || userId == null) throw new ServiceException("任务和用户ID不能为空");
        return workflowTaskMapper.markWorkflowTaskRead(taskId, userId, WorkflowTaskStatus.PENDING.getCode(),
                READ_STATUS_READ);
    }

    @Override
    public int markWorkflowTaskUnread(Long taskId, Long userId)
    {
        if (taskId == null || userId == null) throw new ServiceException("任务和用户ID不能为空");
        return workflowTaskMapper.markWorkflowTaskUnread(taskId, userId, WorkflowTaskStatus.PENDING.getCode(),
                READ_STATUS_UNREAD);
    }

    @Override
    public int markWorkflowTasksRead(Long[] taskIds, Long userId)
    {
        if (taskIds == null || taskIds.length == 0 || userId == null) throw new ServiceException("任务和用户ID不能为空");
        return workflowTaskMapper.markWorkflowTasksRead(taskIds, userId, WorkflowTaskStatus.PENDING.getCode(),
                READ_STATUS_READ);
    }


    @Override
    @Transactional
    public int markWorkflowMessageNoticeRead(Long recipientId, Long userId)
    {
        if (recipientId == null || userId == null) throw new ServiceException("通知和用户ID不能为空");
        int changed = workflowMessageMapper.markWorkflowMessageRecipientRead(recipientId, userId);
        // 阅读状态只刷新本人内容版本，不能改变独立办理状态。
        if (changed > 0) notificationMapper.touchUserState(userId, 0);
        return changed;
    }

    @Override
    @Transactional
    public int markWorkflowMessageNoticeUnread(Long recipientId, Long userId)
    {
        if (recipientId == null || userId == null) throw new ServiceException("通知和用户ID不能为空");
        int changed = workflowMessageMapper.markWorkflowMessageRecipientUnread(recipientId, userId);
        // 阅读状态只刷新本人内容版本，不能改变独立办理状态。
        if (changed > 0) notificationMapper.touchUserState(userId, 0);
        return changed;
    }

    @Override
    @Transactional
    public int markWorkflowMessageNoticesRead(Long[] recipientIds, Long userId)
    {
        if (recipientIds == null || recipientIds.length == 0 || userId == null) throw new ServiceException("通知和用户ID不能为空");
        int changed = workflowMessageMapper.markWorkflowMessageRecipientsRead(recipientIds, userId);
        // 阅读状态只刷新本人内容版本，不能改变独立办理状态。
        if (changed > 0) notificationMapper.touchUserState(userId, 0);
        return changed;
    }
    @Override
    public int markAllWorkflowTasksRead(Long userId)
    {
        if (userId == null) throw new ServiceException("用户ID不能为空");
        return workflowTaskMapper.markAllWorkflowTasksRead(userId, WorkflowTaskStatus.PENDING.getCode(),
                READ_STATUS_READ, WorkflowTaskRecordType.CC_NOTICE.getCode(), BusinessFormKey.RCA.code());
    }

    @Override
    public List<SysWorkflowLog> selectWorkflowLogList(SysWorkflowLog workflowLog)
    {
        return workflowLogMapper.selectWorkflowLogList(workflowLog == null ? new SysWorkflowLog() : workflowLog);
    }

    @Override
    public List<SysWorkflowLog> selectWorkflowLogsByInstanceId(Long instanceId)
    {
        requireExisting(instanceId);
        return workflowLogMapper.selectWorkflowLogsByInstanceId(instanceId);
    }

    @Override
    @Transactional
    public void recordFormSave(Long instanceId, Long operatorUserId, String operator, String source,
            List<WorkflowFormFieldChange> changes)
    {
        // 无字段变化不落日志，避免"点了保存但没改"淹没流转记录。
        if (instanceId == null || changes == null || changes.isEmpty()) return;
        SysWorkflowInstance instance = requireExisting(instanceId);
        recordFormSaveAtNode(instance, operatorUserId, operator, source, changes);
    }

    /** 来源节点快照只由业务服务在事务内提供，避免流转后把提交生成的数据记到目标节点。 */
    @Override
    @Transactional
    public void recordFormSaveAtNode(SysWorkflowInstance instance, Long operatorUserId, String operator, String source,
            List<WorkflowFormFieldChange> changes)
    {
        if (instance == null || instance.getInstanceId() == null || changes == null || changes.isEmpty()) return;
        if (!Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus())) return;
        // 协填人员只有通知记录没有真实待办，查不到任务时按实例当前节点落日志，仍保留操作人和字段明细。
        SysWorkflowTask task = workflowWriteBatch.get() != null ? selectPendingTask(instance, operatorUserId)
                : workflowTaskMapper.selectPendingWorkflowTask(instance.getInstanceId(),
                        instance.getCurrentNodeRound(), operatorUserId, RECORD_TYPE_TASK,
                        WorkflowTaskStatus.PENDING.getCode(), NOTIFY_STATUS_ACTIVE);
        JSONObject detail = new JSONObject();
        detail.put("source", source);
        detail.put("changes", changes);
        insertLog(instance, task, WorkflowLogEventType.SAVE, WorkflowLogResultType.HANDLED, 0, operatorUserId,
                operator, WorkflowFormDiff.summarize(source, changes), null, detail.toJSONString());
    }

    @Override
    public int deleteWorkflowInstanceByIds(Long[] instanceIds)
    {
        if (instanceIds == null || instanceIds.length == 0)
        {
            throw new ServiceException("请选择流程实例");
        }
        return workflowInstanceMapper.deleteWorkflowInstanceByIds(instanceIds);
    }

    private void applyNode(SysWorkflowInstance instance, JSONArray nodes, int index)
    {
        JSONObject node = nodes.getJSONObject(index);
        if (isManualAssigneeNode(node) || Boolean.TRUE.equals(node.getBoolean("internalAttendanceAssigneeSource")))
        {
            if (!hasAssignees(node))
            {
                throw new ServiceException("请选择指定办理人后再提交");
            }
            // 只补充本轮运行人员；冻结的策略、动作和节点定义不随提交改变。
            JSONObject snapshot = JSON.parseObject(instance.getConfigSnapshot());
            snapshot.put("nodes", nodes);
            instance.setConfigSnapshot(snapshot.toJSONString());
        }
        instance.setCurrentNodeIndex(index);
        instance.setCurrentNodeCode(nodeCode(node, index));
        instance.setCurrentNodeRound(instance.getCurrentNodeRound() == null ? 1 : instance.getCurrentNodeRound() + 1);
        instance.setCurrentNodeName(node.getString("name"));
        instance.setCurrentNodeType(WorkflowNodeType.fromValue(node.get("type")).getCode());
        instance.setCurrentNodeRole(node.getString("role"));
        Assignee assignee = resolveAssignee(node);
        instance.setCurrentAssignee(assignee.code);
        instance.setCurrentAssigneeName(assignee.name);
    }

    private String nodeCode(JSONObject node, int index)
    {
        String code = trim(node.getString("nodeCode"));
        return StringUtils.isEmpty(code) ? "NODE_" + (index + 1) : code.toUpperCase();
    }

    private SysWorkflowInstance requireLocked(Long instanceId)
    {
        if (instanceId == null) throw new ServiceException("流程实例ID不能为空");
        if (workflowWriteBatch.get() != null)
        {
            SysWorkflowInstance locked = workflowReadSnapshot.get().instances().get(instanceId);
            if (locked == null) throw new ServiceException("整批事务不能办理未锁定的流程实例");
            return locked;
        }
        if (qualityReleaseOwnerPolicy != null)
        {
            SysWorkflowInstance before = workflowInstanceMapper.selectWorkflowInstanceById(instanceId);
            if (qualityReleaseOwnerPolicy.snapshot(before) != null)
            {
                var release = qualityReleaseOwnerPolicy.release(before.getBusinessId());
                qualityReleaseOwnerPolicy.lockBoundAgreement(release);
                qualityReleaseOwnerPolicy.lockRelease(before.getBusinessId());
            }
        }
        SysWorkflowInstance instance = workflowInstanceMapper.selectWorkflowInstanceByIdForUpdate(instanceId);
        if (instance == null) throw new ServiceException("流程实例不存在");
        // 整批服务已按固定顺序锁定全部成员；通用接口不得单独流转、转办或沟通批次中的一张。
        if (BusinessFormKey.isWitnessNotice(normalizeInstanceFormKey(instance))
                && !com.liangyu.system.utils.WitnessNoticeBatchContext.active() && witnessBatchMapper != null)
        {
            var notice = witnessBatchMapper.selectWitnessNoticeById(instance.getBusinessId());
            if (notice != null && notice.getBatchId() != null)
                throw new ServiceException("该通知单属于固定批次，请在批量办理页面整批操作");
        }
        synchronizeQualityReleaseOwnerTasks(instance);
        return instance;
    }

    private SysWorkflowTask requirePendingTask(SysWorkflowInstance instance, Long userId)
    {
        SysWorkflowTask task = selectPendingTask(instance, userId);
        if (task == null)
        {
            throw new ServiceException("当前任务已办理或节点已流转，请刷新后重试");
        }
        return task;
    }

    /**
     * Legacy RCA assist-fill tasks were stored as added assignees, but they are field-fill todos rather than handlers.
     */
    private boolean isRcaAssistFillTask(SysWorkflowInstance instance, SysWorkflowTask task)
    {
        String nodeCode = StringUtils.defaultIfEmpty(trim(instance == null ? null : instance.getCurrentNodeCode()),
                trim(task == null ? null : task.getNodeCode()));
        return instance != null && task != null && BusinessFormKey.RCA.code().equals(instance.getFormKey())
                && !isCurrentNodeSnapshotAssignee(instance, task)
                && ("ANALYSIS".equalsIgnoreCase(nodeCode) || "DUTY_MEASURE".equalsIgnoreCase(nodeCode))
                && CURRENT_NODE_ADDED_ASSIGNEE_REMARK.equals(trim(task.getRemark()));
    }

    private boolean isCurrentNodeSnapshotAssignee(SysWorkflowInstance instance, SysWorkflowTask task)
    {
        if (instance == null || task == null || !Integer.valueOf(RECORD_TYPE_TASK).equals(task.getRecordType())
                || task.getAssigneeUserId() == null)
        {
            return false;
        }
        JSONObject current = currentSnapshotNode(instance);
        return current != null && containsAssignee(current.getJSONArray("assignees"), task.getAssigneeUserId());
    }

    private JSONObject currentSnapshotNode(SysWorkflowInstance instance)
    {
        if (instance == null || instance.getCurrentNodeIndex() == null)
        {
            return null;
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int index = instance.getCurrentNodeIndex();
        return index >= 0 && index < nodes.size() ? nodes.getJSONObject(index) : null;
    }

    private void requireExpectedNode(SysWorkflowInstance instance, int expectedNodeIndex)
    {
        if (!Integer.valueOf(expectedNodeIndex).equals(instance.getCurrentNodeIndex()))
        {
            throw new ServiceException("当前任务已办理或节点已流转，请刷新后重试");
        }
    }

    private String normalizeOpinion(String opinion)
    {
        String value = trim(opinion);
        if (value != null && value.length() > 1000)
        {
            throw new ServiceException("办理意见不能超过1000字");
        }
        return value;
    }

    private String normalizeMessageContent(String content)
    {
        String value = trim(content);
        if (StringUtils.isEmpty(value))
        {
            throw new ServiceException("\u7559\u8a00\u5185\u5bb9\u4e0d\u80fd\u4e3a\u7a7a");
        }
        if (value.length() > 1000)
        {
            throw new ServiceException("\u7559\u8a00\u5185\u5bb9\u4e0d\u80fd\u8d85\u8fc71000\u5b57");
        }
        return value;
    }

    private List<SysUser> resolveMessageRecipients(List<Long> recipientUserIds)
    {
        if (recipientUserIds == null || recipientUserIds.isEmpty())
        {
            throw new ServiceException("\u8bf7\u9009\u62e9\u7559\u8a00\u5bf9\u8c61");
        }
        LinkedHashSet<Long> userIds = new LinkedHashSet<>();
        for (Long userId : recipientUserIds)
        {
            if (userId != null)
            {
                userIds.add(userId);
            }
        }
        if (userIds.isEmpty())
        {
            throw new ServiceException("\u8bf7\u9009\u62e9\u7559\u8a00\u5bf9\u8c61");
        }
        List<SysUser> users = new ArrayList<>();
        for (Long userId : userIds)
        {
            SysUser user = selectOperationUser(userId);
            if (!isActiveMessageUser(user))
            {
                throw new ServiceException("\u7559\u8a00\u5bf9\u8c61\u4e0d\u5b58\u5728\u6216\u5df2\u505c\u7528\uff1a" + userId);
            }
            users.add(user);
        }
        return users;
    }

    private String displayUserName(SysUser user)
    {
        if (user == null) return "";
        String nickName = trim(user.getNickName());
        if (!StringUtils.isEmpty(nickName)) return nickName;
        String userName = trim(user.getUserName());
        if (!StringUtils.isEmpty(userName)) return userName;
        return user.getUserId() == null ? "" : String.valueOf(user.getUserId());
    }
    private String messageRecipientSummary(List<SysUser> recipients)
    {
        List<String> names = new ArrayList<>();
        for (SysUser user : recipients)
        {
            names.add(displayUserName(user));
        }
        return String.join(", ", names);
    }
    private void updateCancelledTaskTarget(SysWorkflowInstance instance, SysWorkflowTask task)
    {
        if (workflowWriteBatch.get() != null)
        {
            for (SysWorkflowTask cancelled : workflowReadSnapshot.get().tasks().getOrDefault(instance.getInstanceId(), List.of()))
                if (Objects.equals(task.getNodeRound(), cancelled.getNodeRound())
                        && Integer.valueOf(RECORD_TYPE_TASK).equals(cancelled.getRecordType())
                        && Integer.valueOf(WorkflowTaskStatus.CANCELLED.getCode()).equals(cancelled.getTaskStatus()))
                {
                    setTaskTarget(cancelled, instance);
                    workflowWriteBatch.get().tasks.put(cancelled.getTaskId(), cancelled);
                }
            return;
        }
        workflowTaskMapper.updateCancelledWorkflowTaskTarget(task.getInstanceId(), task.getNodeRound(),
                instance.getCurrentNodeCode(), instance.getCurrentNodeName(), WorkflowTaskStatus.CANCELLED.getCode(),
                RECORD_TYPE_TASK);
    }

    private String workflowActionLabel(String action)
    {
        if (StringUtils.isEmpty(action)) return null;
        try
        {
            return WorkflowLogEventType.fromAction(action).getLabel();
        }
        catch (ServiceException ignored)
        {
            return null;
        }
    }

    private int nextNodeIndexForAdvance(SysWorkflowInstance instance, JSONObject rollbackContext, int currentNodeIndex)
    {
        if (rollbackContext != null
                && currentNodeIndex == rollbackContext.getIntValue("toNodeIndex")
                && ROLLBACK_RESUBMIT_DIRECT_CURRENT.equals(trim(rollbackContext.getString("resubmitMode"))))
        {
            return rollbackContext.getIntValue("fromNodeIndex");
        }
        return currentNodeIndex + 1;
    }

    /** 唯一允许跳跃的业务分支：审批确认未开启监装时直接到固定结束节点。 */
    private int requireQualityReleaseDirectEnd(SysWorkflowInstance instance, JSONArray nodes, int currentIndex,
            Integer requestedEndIndex)
    {
        if (!BusinessFormKey.QUALITY_RELEASE.code().equals(normalizeInstanceFormKey(instance))
                || currentIndex != 4 || requestedEndIndex == null || requestedEndIndex != 9
                || nodes.size() != 10 || !"APPROVAL_CONFIRM".equals(nodeCode(nodes.getJSONObject(4), 4))
                || !"COMPLETED".equals(nodeCode(nodes.getJSONObject(9), 9)))
        {
            throw new ServiceException("质量监装放行跳过节点配置不正确");
        }
        return requestedEndIndex;
    }

    private boolean shouldUseHistoricalAllAssignees(JSONObject rollbackContext, int currentNodeIndex, JSONObject targetNode)
    {
        return rollbackContext != null
                && currentNodeIndex == rollbackContext.getIntValue("toNodeIndex")
                && ROLLBACK_RESUBMIT_DIRECT_CURRENT.equals(trim(rollbackContext.getString("resubmitMode")))
                && OPERATOR_STRATEGY_ALL.equals(operatorStrategy(targetNode));
    }

    private JSONObject activeRollbackContext(SysWorkflowInstance instance)
    {
        String value = trim(instance == null ? null : instance.getRollbackContextJson());
        if (StringUtils.isEmpty(value))
        {
            return null;
        }
        try
        {
            JSONObject context = JSON.parseObject(value);
            return Boolean.FALSE.equals(context.getBoolean("active")) ? null : context;
        }
        catch (Exception e)
        {
            throw new ServiceException("流程回退上下文格式不正确，请联系管理员");
        }
    }

    private JSONObject buildRollbackContext(SysWorkflowInstance instance, JSONObject current, int currentNodeIndex,
            JSONObject target, int targetNodeIndex, SysWorkflowTask task, Long operatorUserId, String operator)
    {
        JSONObject rule = rollbackRule(current);
        JSONObject context = new JSONObject();
        context.put("active", true);
        context.put("fromNodeIndex", currentNodeIndex);
        context.put("fromNodeCode", nodeCode(current, currentNodeIndex));
        context.put("fromNodeName", current.getString("name"));
        context.put("fromNodeRound", instance.getCurrentNodeRound());
        context.put("toNodeIndex", targetNodeIndex);
        context.put("toNodeCode", nodeCode(target, targetNodeIndex));
        context.put("toNodeName", target.getString("name"));
        context.put("rollbackTaskId", task == null ? null : task.getTaskId());
        context.put("rollbackByUserId", operatorUserId);
        context.put("rollbackByName", trim(operator));
        context.put("resubmitMode", StringUtils.defaultIfEmpty(trim(rule.getString("resubmitMode")), "normal"));
        context.put("createdAt", new Date());
        return context;
    }

    private int resolveRollbackTargetIndex(JSONArray nodes, int currentNodeIndex, String targetNodeCode)
    {
        JSONObject current = nodes.getJSONObject(currentNodeIndex);
        JSONObject rule = rollbackRule(current);
        String range = StringUtils.defaultIfEmpty(trim(rule.getString("range")), ROLLBACK_RANGE_ALL_PREVIOUS);
        List<Integer> previous = previousNonEndNodeIndexes(nodes, currentNodeIndex);
        if (previous.isEmpty())
        {
            throw new ServiceException("当前节点前无可回退节点");
        }
        if (ROLLBACK_RANGE_PREVIOUS.equals(range))
        {
            return previous.get(previous.size() - 1);
        }
        if (ROLLBACK_RANGE_SPECIFIED.equals(range))
        {
            String configured = trim(rule.getString("targetNodeCode"));
            int target = findPreviousNodeIndexByCode(nodes, currentNodeIndex, configured);
            if (target < 0)
            {
                throw new ServiceException("当前节点回退配置的指定节点不正确");
            }
            String requested = trim(targetNodeCode);
            if (!StringUtils.isEmpty(requested) && !nodeCode(nodes.getJSONObject(target), target).equals(requested.toUpperCase(Locale.ROOT)))
            {
                throw new ServiceException("回退目标节点不符合当前节点配置");
            }
            return target;
        }
        if (ROLLBACK_RANGE_ALL_PREVIOUS.equals(range))
        {
            String requested = trim(targetNodeCode);
            if (StringUtils.isEmpty(requested))
            {
                throw new ServiceException("请选择回退目标节点");
            }
            int target = findPreviousNodeIndexByCode(nodes, currentNodeIndex, requested);
            if (target < 0)
            {
                throw new ServiceException("回退目标节点必须是当前节点之前的非结束节点");
            }
            return target;
        }
        throw new ServiceException("当前节点回退范围配置不合法");
    }

    private JSONObject rollbackRule(JSONObject node)
    {
        JSONObject rule = node == null ? null : node.getJSONObject("rollbackRule");
        if (rule == null)
        {
            throw new ServiceException("当前节点未配置回退规则");
        }
        return rule;
    }

    private List<Integer> previousNonEndNodeIndexes(JSONArray nodes, int beforeIndex)
    {
        List<Integer> indexes = new ArrayList<>();
        for (int i = 0; i < beforeIndex; i++)
        {
            if (!isEndNode(nodes.getJSONObject(i)))
            {
                indexes.add(i);
            }
        }
        return indexes;
    }

    private int findPreviousNodeIndexByCode(JSONArray nodes, int beforeIndex, String targetNodeCode)
    {
        String expected = trim(targetNodeCode);
        if (StringUtils.isEmpty(expected))
        {
            return -1;
        }
        expected = expected.toUpperCase(Locale.ROOT);
        for (int i = 0; i < beforeIndex; i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (!isEndNode(node) && expected.equals(nodeCode(node, i)))
            {
                return i;
            }
        }
        return -1;
    }

    /** 正向进入清空动态人选；反向进入必须从最近一轮真实任务恢复，不能使用发起人兜底。 */
    private void prepareNodeEntryAssignees(SysWorkflowInstance instance, JSONObject node, int nodeIndex,
            boolean useHistoricalAssignees)
    {
        if (applyInternalAttendanceAssignees(instance, node)) return;
        if (applyQualityReleaseOwnerNode(instance, node, true)) return;
        if (useHistoricalAssignees && isManualAssigneeNode(node))
        {
            node.put("assignees", resolveLatestManualAssignees(instance, nodeIndex, node));
            return;
        }
        if (isManualAssigneeNode(node))
        {
            node.put("assignees", new JSONArray());
            return;
        }
        if (useHistoricalAssignees && OPERATOR_STRATEGY_ALL.equals(operatorStrategy(node)))
        {
            node.put("assignees", resolveHistoricalAssigneeArray(instance, nodeIndex, node));
            return;
        }
        resolveNodeEntryAssignees(node, instance.getFormKey(), instance.getBusinessId());
    }

    /** 反向进入时恢复最近一轮真实办理任务；协填、抄送和已删除任务不得扩大办理人集合。 */
    private JSONArray resolveLatestManualAssignees(SysWorkflowInstance instance, int nodeIndex, JSONObject node)
    {
        List<SysWorkflowTask> history = selectWorkflowTaskHistory(instance.getInstanceId());
        List<SysWorkflowTask> actual = (history == null ? List.<SysWorkflowTask>of() : history).stream()
                .filter(task -> task != null && Integer.valueOf(nodeIndex).equals(task.getNodeIndex())
                        && Integer.valueOf(RECORD_TYPE_TASK).equals(task.getRecordType())
                        && DEL_FLAG_NORMAL.equals(task.getDelFlag()) && task.getAssigneeUserId() != null
                        && !WORKFLOW_ACTION_TRANSFER.equals(task.getActionCode())
                        && !CURRENT_NODE_ADDED_ASSIGNEE_REMARK.equals(task.getRemark()))
                .toList();
        int latestRound = actual.stream().map(SysWorkflowTask::getNodeRound).filter(Objects::nonNull)
                .max(Integer::compareTo).orElse(-1);
        Map<Long, JSONObject> assignees = new LinkedHashMap<>();
        actual.stream().filter(task -> Integer.valueOf(latestRound).equals(task.getNodeRound()))
                .forEach(task -> addHistoricalAssignee(assignees, task));
        if (assignees.isEmpty())
        {
            throw new ServiceException("流程节点「" + node.getString("name") + "」未找到历史办理人，不能退回或撤回");
        }
        JSONArray result = new JSONArray();
        result.addAll(assignees.values());
        return result;
    }

    private JSONArray resolveHistoricalAssigneeArray(SysWorkflowInstance instance, int nodeIndex, JSONObject node)
    {
        List<SysWorkflowTask> history = selectWorkflowTaskHistory(instance.getInstanceId());
        if (history == null)
        {
            history = List.of();
        }
        int latestRound = -1;
        for (SysWorkflowTask item : history)
        {
            if (isHistoricalHandledTask(item, nodeIndex))
            {
                latestRound = Math.max(latestRound, item.getNodeRound() == null ? -1 : item.getNodeRound());
            }
        }
        Map<Long, JSONObject> assignees = new LinkedHashMap<>();
        for (SysWorkflowTask item : history)
        {
            if (isHistoricalHandledTask(item, nodeIndex)
                    && Integer.valueOf(latestRound).equals(item.getNodeRound()))
            {
                addHistoricalAssignee(assignees, item);
            }
        }
        if (assignees.isEmpty())
        {
            addHistoricalLogAssignees(assignees, instance, nodeIndex);
        }
        if (assignees.isEmpty())
        {
            throw new ServiceException("流程节点「" + node.getString("name") + "」未找到历史实际办理人，不能回退到所有人节点");
        }
        JSONArray array = new JSONArray();
        array.addAll(assignees.values());
        return array;
    }

    private void addHistoricalLogAssignees(Map<Long, JSONObject> assignees, SysWorkflowInstance instance, int nodeIndex)
    {
        // 首节点“所有人”首次提交可能没有真实待办任务，只能从正向提交日志恢复实际推进人。
        List<SysWorkflowLog> logs = workflowLogMapper.selectWorkflowLogsByInstanceId(instance.getInstanceId());
        int latestRound = -1;
        for (SysWorkflowLog log : logs == null ? List.<SysWorkflowLog>of() : logs)
        {
            if (isHistoricalForwardLog(log, nodeIndex))
            {
                latestRound = Math.max(latestRound, log.getNodeRound() == null ? -1 : log.getNodeRound());
            }
        }
        List<Long> userIds = new ArrayList<>();
        for (SysWorkflowLog log : logs == null ? List.<SysWorkflowLog>of() : logs)
        {
            Long userId = log == null ? null : log.getOperatorUserId();
            if (isHistoricalForwardLog(log, nodeIndex) && Integer.valueOf(latestRound).equals(log.getNodeRound())
                    && userId != null && !userIds.contains(userId))
            {
                userIds.add(userId);
            }
        }
        if (!userIds.isEmpty())
        {
            addResolvedAssignees(assignees, selectWorkflowAssigneeUsers(userIds), null, null);
        }
    }

    private boolean isHistoricalForwardLog(SysWorkflowLog log, int nodeIndex)
    {
        return log != null
                && Integer.valueOf(nodeIndex).equals(log.getNodeIndex())
                && Integer.valueOf(WorkflowLogResultType.ADVANCED.getCode()).equals(log.getResultType())
                && isForwardSubmitLog(log);
    }

    private boolean isHistoricalHandledTask(SysWorkflowTask task, int nodeIndex)
    {
        if (task == null || !Integer.valueOf(RECORD_TYPE_TASK).equals(task.getRecordType())
                || !Integer.valueOf(nodeIndex).equals(task.getNodeIndex()))
        {
            return false;
        }
        return Integer.valueOf(WorkflowTaskStatus.DONE.getCode()).equals(task.getTaskStatus())
                || Integer.valueOf(WorkflowTaskStatus.REJECTED.getCode()).equals(task.getTaskStatus());
    }

    private void addHistoricalAssignee(Map<Long, JSONObject> assignees, SysWorkflowTask task)
    {
        Long userId = task.getAssigneeUserId();
        if (userId == null || assignees.containsKey(userId))
        {
            return;
        }
        JSONObject item = new JSONObject();
        item.put("userId", userId);
        item.put("userName", task.getAssigneeUserName());
        item.put("nickName", task.getAssigneeUserName());
        item.put("roleId", task.getAssigneeRoleId());
        item.put("roleName", task.getAssigneeRoleName());
        assignees.put(userId, item);
    }

    private boolean isStarterSubmitWithoutTask(SysWorkflowInstance instance, String action)
    {
        return WORKFLOW_ACTION_SUBMIT.equals(action)
                && (instance.getCurrentNodeIndex() == null || Integer.valueOf(0).equals(instance.getCurrentNodeIndex()))
                && (!isAllNode(currentSnapshotNode(instance)) || instance.getCurrentNodeRound() == null
                    || Integer.valueOf(1).equals(instance.getCurrentNodeRound()))
                && !hasPendingWorkflowTasks(instance);
    }

    private boolean hasPendingWorkflowTasks(SysWorkflowInstance instance)
    {
        if (instance == null || instance.getInstanceId() == null || instance.getCurrentNodeRound() == null)
        {
            return false;
        }
        return !selectEffectivePendingWorkflowTasks(instance).isEmpty();
    }

    private SysWorkflowTask transientTask(SysWorkflowInstance instance)
    {
        // 首节点提交没有真实待办，用临时任务快照保留日志的来源节点。
        SysWorkflowTask task = new SysWorkflowTask();
        task.setInstanceId(instance.getInstanceId());
        task.setNodeRound(instance.getCurrentNodeRound());
        task.setNodeIndex(instance.getCurrentNodeIndex());
        task.setNodeCode(instance.getCurrentNodeCode());
        task.setNodeName(instance.getCurrentNodeName());
        task.setSignMode(WorkflowSignMode.OR_SIGN.getCode());
        return task;
    }

    private void setTaskTarget(SysWorkflowTask task, SysWorkflowInstance instance)
    {
        if (task == null) return;
        task.setToNodeCode(instance.getCurrentNodeCode());
        task.setToNodeName(instance.getCurrentNodeName());
    }

    private void updateTaskTarget(SysWorkflowInstance instance, SysWorkflowTask task)
    {
        if (task == null) return;
        setTaskTarget(task, instance);
        persistWorkflowTask(task);
        updateCancelledTaskTarget(instance, task);
    }

    private void insertCancelledLogs(SysWorkflowInstance instance, SysWorkflowTask handledTask,
            List<SysWorkflowTask> candidates, String operator)
    {
        // 或签或退回会批量取消同轮其他待办，逐人记录才能保留完整审计轨迹。
        if (handledTask == null || candidates == null) return;
        for (SysWorkflowTask cancelled : candidates)
        {
            if (cancelled.getTaskId() == null || cancelled.getTaskId().equals(handledTask.getTaskId())) continue;
            cancelled.setToNodeCode(instance.getCurrentNodeCode());
            cancelled.setToNodeName(instance.getCurrentNodeName());
            insertLog(instance, cancelled, WorkflowLogEventType.SYSTEM_CANCEL, WorkflowLogResultType.CANCELLED,
                    1, null, "系统", "因" + operator + "已办理，" + cancelled.getAssigneeUserName() + "的待办已取消", null);
        }
    }

    private void insertWithdrawCancelledLogs(SysWorkflowInstance instance, List<SysWorkflowTask> candidates)
    {
        if (candidates == null) return;
        for (SysWorkflowTask cancelled : candidates)
        {
            setTaskTarget(cancelled, instance);
            insertLog(instance, cancelled, WorkflowLogEventType.SYSTEM_CANCEL, WorkflowLogResultType.CANCELLED,
                    1, null, "系统", "因流程撤回，" + cancelled.getAssigneeUserName() + "的待办已取消", null);
        }
    }

    private void insertLog(SysWorkflowInstance instance, SysWorkflowTask task, WorkflowLogEventType event,
            WorkflowLogResultType result, int operatorType, Long operatorUserId, String operator,
            String content, String opinion)
    {
        insertLog(instance, task, event, result, operatorType, operatorUserId, operator, content, opinion, null);
    }

    private void insertLog(SysWorkflowInstance instance, SysWorkflowTask task, WorkflowLogEventType event,
            WorkflowLogResultType result, int operatorType, Long operatorUserId, String operator,
            String content, String opinion, String detailJson)
    {
        // 所有快照与任务/实例状态在同一事务写入，避免流程成功但审计日志缺失。
        SysWorkflowLog log = new SysWorkflowLog();
        log.setInstanceId(instance.getInstanceId());
        log.setTaskId(task == null ? null : task.getTaskId());
        log.setConfigId(instance.getConfigId());
        log.setFlowCode(instance.getFlowCode());
        log.setFlowName(instance.getFlowName());
        log.setFlowVersion(instance.getVersion());
        log.setFormKey(instance.getFormKey());
        log.setBusinessId(instance.getBusinessId());
        log.setBusinessNo(instance.getBusinessNo());
        log.setNodeRound(task == null ? instance.getCurrentNodeRound() : task.getNodeRound());
        log.setNodeIndex(task == null || task.getNodeIndex() == null ? instance.getCurrentNodeIndex() : task.getNodeIndex());
        log.setNodeCode(task == null || StringUtils.isEmpty(task.getNodeCode()) ? instance.getCurrentNodeCode() : task.getNodeCode());
        log.setNodeName(task == null || StringUtils.isEmpty(task.getNodeName()) ? instance.getCurrentNodeName() : task.getNodeName());
        log.setNodeType(logNodeType(instance, task));
        log.setToNodeCode(task == null ? instance.getCurrentNodeCode() : task.getToNodeCode());
        log.setToNodeName(task == null ? instance.getCurrentNodeName() : task.getToNodeName());
        SysUser operatorUser = workflowLogOperatorUser(operatorType, operatorUserId, operator);
        log.setOperatorType(operatorType);
        log.setOperatorUserId(operatorUserId == null && operatorUser != null ? operatorUser.getUserId() : operatorUserId);
        log.setOperatorUserName(workflowLogOperatorAccount(operatorUser, operator));
        log.setOperatorRoleId(task == null ? null : task.getAssigneeRoleId());
        log.setOperatorRoleName(task == null ? null : task.getAssigneeRoleName());
        log.setEventType(event.getCode());
        log.setResultType(result.getCode());
        String target = task == null ? null : trim(task.getToNodeName());
        log.setProcessContent(StringUtils.isEmpty(target) ? content : content + "，流转至" + target);
        log.setOpinion(opinion);
        log.setDetailJson(detailJson);
        log.setDetailJson(com.liangyu.system.utils.WitnessNoticeBatchContext.logDetail(log));
        log.setRecordType(RECORD_TYPE_TASK);
        log.setDelFlag(DEL_FLAG_NORMAL);
        if (workflowWriteBatch.get() == null) workflowLogMapper.insertWorkflowLog(log);
        else workflowWriteBatch.get().logs.add(log);
    }

    private SysUser workflowLogOperatorUser(int operatorType, Long operatorUserId, String operator)
    {
        // 人工流程日志展示用户名称；系统日志保持固定“系统”，避免把系统文案当账号反查。
        if (operatorType != 0) return null;
        if (operatorUserId != null)
        {
            // 日志只需本次权威读取的账号/昵称；菜单授权仍独立读取含角色的完整身份。
            WorkflowWriteBatch changes = workflowWriteBatch.get();
            SysUser auditIdentity = changes == null ? null : changes.operators.get(operatorUserId);
            return auditIdentity == null ? workflowUserById(operatorUserId) : auditIdentity;
        }
        String userName = trim(operator);
        return StringUtils.isEmpty(userName) ? null : userMapper.selectUserByUserName(userName);
    }

    /** 当前事务未修改用户资料，办理日志和响应判权共用同一权威用户读取，不跨请求缓存权限。 */
    private SysUser workflowUserById(Long userId)
    {
        WorkflowWriteBatch changes = workflowWriteBatch.get();
        // 审计用 operator 摘要不含角色，不能用于菜单授权；消息身份必须首次读取完整当前角色。
        return changes == null ? userMapper.selectUserById(userId)
                : changes.messageUsers.computeIfAbsent(userId, userMapper::selectUserById);
    }

    /** 流程日志持久化账号；昵称仅在查询响应阶段解析，避免身份字段随昵称变化。 */
    private String workflowLogOperatorAccount(SysUser user, String operator)
    {
        if (user == null) return trim(operator);
        String userName = trim(user.getUserName());
        return StringUtils.isEmpty(userName) ? trim(operator) : userName;
    }

    /** 转办审计只展示昵称；历史账号缺少昵称时保留可追溯的用户 ID。 */
    private String transferDisplayName(SysUser user, Long userId)
    {
        String nickName = user == null ? "" : trim(user.getNickName());
        return StringUtils.isEmpty(nickName) ? "未设置昵称（ID:" + userId + "）" : nickName;
    }

    private String userDisplayName(SysUser user)
    {
        if (user == null)
        {
            return null;
        }
        String nickName = trim(user.getNickName());
        return StringUtils.isEmpty(nickName) ? trim(user.getUserName()) : nickName;
    }

    private Integer logNodeType(SysWorkflowInstance instance, SysWorkflowTask task)
    {
        // 实例可能已流转到目标节点，因此从冻结快照按原任务序号恢复处理节点类型。
        Integer index = task == null ? instance.getCurrentNodeIndex() : task.getNodeIndex();
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        if (index == null || index < 0 || index >= nodes.size()) return instance.getCurrentNodeType();
        return WorkflowNodeType.fromValue(nodes.getJSONObject(index).get("type")).getCode();
    }

    private void createNodeTasks(SysWorkflowInstance instance, JSONObject node)
    {
        createNodeTasks(instance, node, false);
    }

    private void createNodeTasks(SysWorkflowInstance instance, JSONObject node, boolean fallbackToCreator)
    {
        // 每位明确用户一条任务，角色和部门快照仅用于展示，不参与运行时再次匹配。
        if (isEndNode(node)) return;
        if (shouldResolveNodeEntryAssignees(node))
        {
            resolveNodeEntryAssignees(instance, node);
        }
        JSONArray assignees = node.getJSONArray("assignees");
        if (assignees == null || assignees.isEmpty())
        {
            if (fallbackToCreator)
            {
                SysWorkflowTask task = creatorFallbackTask(instance, node, resolveTaskDeadline(node, new Date()));
                insertWorkflowTasks(List.of(task));
                return;
            }
            if (Integer.valueOf(0).equals(instance.getCurrentNodeIndex())) return;
            throw new ServiceException("流程节点「" + node.getString("name") + "」未解析到可用办理人");
        }
        WorkflowTaskDeadline deadline = resolveTaskDeadline(node, new Date());
        List<SysWorkflowTask> tasks = new ArrayList<>();
        for (int i = 0; i < assignees.size(); i++)
        {
            JSONObject assignee = assignees.getJSONObject(i);
            SysWorkflowTask task = new SysWorkflowTask();
            task.setInstanceId(instance.getInstanceId());
            task.setRecordType(RECORD_TYPE_TASK);
            task.setNodeRound(instance.getCurrentNodeRound());
            task.setNodeIndex(instance.getCurrentNodeIndex());
            task.setNodeCode(instance.getCurrentNodeCode());
            task.setNodeName(instance.getCurrentNodeName());
            task.setSignMode(WorkflowSignMode.fromCode(node.getInteger("signMode"), node.getString("name")).getCode());
            task.setAssigneeUserId(assignee.getLong("userId"));
            JSONArray ownerDefaults = node.getJSONArray("ownerDefaultUserIds");
            if (ownerDefaults != null && ownerDefaults.toJavaList(Long.class).contains(task.getAssigneeUserId()))
            {
                task.setNoticeEnabled(Objects.equals(node.getLong("ownerNoticeUserId"), task.getAssigneeUserId()) ? 1 : 0);
                task.setRemark(OWNER_TASK_REMARK);
            }
            task.setAssigneeUserName(StringUtils.isEmpty(assignee.getString("nickName"))
                    ? assignee.getString("userName") : assignee.getString("nickName"));
            task.setAssigneeRoleId(assignee.getLong("roleId"));
            task.setAssigneeRoleName(assignee.getString("roleName"));
            task.setTaskStatus(WorkflowTaskStatus.PENDING.getCode());
            task.setFormKey(instance.getFormKey());
            applyTaskDeadline(task, deadline);
            task.setDelFlag(DEL_FLAG_NORMAL);
            tasks.add(task);
        }
        insertWorkflowTasks(tasks);
    }

    private SysWorkflowTask creatorFallbackTask(SysWorkflowInstance instance, JSONObject node, WorkflowTaskDeadline deadline)
    {
        // 退回/撤回到未配置办理人的节点时，按业务规则把待办交回流程发起人。
        String createBy = trim(instance.getCreateBy());
        SysUser user = instance.getCreateUserId() == null
                ? (StringUtils.isEmpty(createBy) ? null : userMapper.selectUserByUserName(createBy))
                : userMapper.selectUserById(instance.getCreateUserId());
        if (user == null || user.getUserId() == null)
        {
            throw new ServiceException("流程节点「" + node.getString("name") + "」未配置办理人，且无法找到流程发起人");
        }
        SysWorkflowTask task = new SysWorkflowTask();
        task.setInstanceId(instance.getInstanceId());
        task.setRecordType(RECORD_TYPE_TASK);
        task.setNodeRound(instance.getCurrentNodeRound());
        task.setNodeIndex(instance.getCurrentNodeIndex());
        task.setNodeCode(instance.getCurrentNodeCode());
        task.setNodeName(instance.getCurrentNodeName());
        task.setSignMode(WorkflowSignMode.fromCode(node.getInteger("signMode"), node.getString("name")).getCode());
        task.setAssigneeUserId(user.getUserId());
        task.setAssigneeUserName(StringUtils.isEmpty(user.getNickName()) ? user.getUserName() : user.getNickName());
        task.setTaskStatus(WorkflowTaskStatus.PENDING.getCode());
        task.setFormKey(instance.getFormKey());
        applyTaskDeadline(task, deadline);
        task.setDelFlag(DEL_FLAG_NORMAL);
        return task;
    }

    /**
     * 正常办结时只取本次发起后真实出现于日志的节点，每个节点使用最近一次到达轮次。
     * 重发起沿用实例 ID，因此以最近 START 轮次隔离旧生命周期。
     */
    private void createFlowFinishedCcNotifications(SysWorkflowInstance instance, JSONArray nodes)
    {
        if (!hasConfiguredCc(nodes, WorkflowCcTiming.FLOW_FINISHED)) return;
        List<SysWorkflowLog> logs;
        if (workflowWriteBatch.get() == null) logs = workflowLogMapper.selectWorkflowLogsByInstanceId(instance.getInstanceId());
        else
        {
            logs = new ArrayList<>(workflowReadSnapshot.get().logs().getOrDefault(instance.getInstanceId(), List.of()));
            for (SysWorkflowLog log : workflowWriteBatch.get().logs)
                if (instance.getInstanceId().equals(log.getInstanceId())) logs.add(log);
        }
        if (logs == null || logs.isEmpty())
        {
            return;
        }
        int startRound = 1;
        for (SysWorkflowLog log : logs)
        {
            if (Integer.valueOf(WorkflowLogEventType.START.getCode()).equals(log.getEventType())
                    && log.getNodeRound() != null)
            {
                startRound = Math.max(startRound, log.getNodeRound());
            }
        }
        Map<Integer, Integer> latestRounds = new LinkedHashMap<>();
        for (SysWorkflowLog log : logs)
        {
            Integer index = log.getNodeIndex();
            Integer round = log.getNodeRound();
            if (index != null && index >= 0 && index < nodes.size() && round != null && round >= startRound)
            {
                latestRounds.merge(index, round, Math::max);
            }
        }
        for (Map.Entry<Integer, Integer> entry : latestRounds.entrySet())
        {
            createCcNotificationTasks(instance, nodes.getJSONObject(entry.getKey()), entry.getKey(),
                    entry.getValue(), WorkflowCcTiming.FLOW_FINISHED);
        }
    }

    /** 没有对应抄送配置时不加载历史；有配置时仍保留原节点类型、时机及稳定接收人边界。 */
    private boolean hasConfiguredCc(JSONArray nodes, WorkflowCcTiming timing)
    {
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            WorkflowNodeType type = WorkflowNodeType.fromValue(node.get("type"));
            JSONArray people = node.getJSONArray("ccAssignees");
            if ((type == WorkflowNodeType.FILL || type == WorkflowNodeType.APPROVAL) && isEnabled(node.get("ccEnabled"))
                    && people != null && !people.isEmpty() && (timing == null || timing.getCode().equals(
                            StringUtils.defaultIfEmpty(node.getString("ccTiming"), WorkflowCcTiming.NODE_COMPLETED.getCode())))) return true;
        }
        return false;
    }

    /**
     * 抄送只写通知记录，不授予办理权。实例行锁及历史记录共同防止重试和旧实例提前发送造成重复。
     */
    private void createCcNotificationTasks(SysWorkflowInstance instance, JSONObject node, int nodeIndex,
            Integer nodeRound, WorkflowCcTiming timing)
    {
        // 独立协作待办不受抄送开关控制，所有进入路径（含退回重办）共用此入口。
        if (timing == WorkflowCcTiming.NODE_ENTERED) createWitnessSupplementTasks(instance);
        WorkflowNodeType nodeType = WorkflowNodeType.fromValue(node.get("type"));
        if ((nodeType != WorkflowNodeType.FILL && nodeType != WorkflowNodeType.APPROVAL)
                || !isEnabled(node.get("ccEnabled")))
        {
            return;
        }
        String configuredTiming = StringUtils.defaultIfEmpty(node.getString("ccTiming"),
                WorkflowCcTiming.NODE_COMPLETED.getCode());
        if (!timing.getCode().equals(configuredTiming))
        {
            return;
        }
        JSONArray assignees = node.getJSONArray("ccAssignees");
        if (assignees == null || assignees.isEmpty())
        {
            return;
        }
        String sourceCode = nodeCode(node, nodeIndex);
        // 历史抄送无论已读、取消或已删除均保留唯一键，故不能只查待办。
        List<SysWorkflowTask> existing = workflowWriteBatch.get() == null
                ? workflowTaskMapper.selectCcNotificationHistory(instance.getInstanceId(), RECORD_TYPE_CC_NOTICE)
                : workflowWriteBatch.get().ccHistory.getOrDefault(instance.getInstanceId(), List.of());
        LinkedHashSet<Long> sentUserIds = new LinkedHashSet<>();
        for (SysWorkflowTask old : existing == null ? List.<SysWorkflowTask>of() : existing)
        {
            // 进入和完成按轮次去重；办结只发送一次，旧版本提前生成的抄送也算已发送。
            if (Integer.valueOf(RECORD_TYPE_CC_NOTICE).equals(old.getRecordType())
                    && "cc".equals(old.getActionCode()) && Integer.valueOf(nodeIndex).equals(old.getNodeIndex())
                    && sourceCode.equals(old.getNodeCode())
                    && (timing == WorkflowCcTiming.FLOW_FINISHED || nodeRound.equals(old.getNodeRound())))
            {
                sentUserIds.add(old.getAssigneeUserId());
            }
        }
        WorkflowTaskDeadline notificationDeadline = emptyTaskDeadline(new Date());
        List<SysWorkflowTask> tasks = new ArrayList<>();
        for (int i = 0; i < assignees.size(); i++)
        {
            JSONObject assignee = assignees.getJSONObject(i);
            Long userId = assignee.getLong("userId");
            if (userId == null || !sentUserIds.add(userId))
            {
                continue;
            }
            SysWorkflowTask task = new SysWorkflowTask();
            task.setInstanceId(instance.getInstanceId());
            task.setRecordType(RECORD_TYPE_CC_NOTICE);
            task.setNodeRound(nodeRound);
            task.setNodeIndex(nodeIndex);
            task.setNodeCode(sourceCode);
            task.setNodeName(node.getString("name"));
            task.setSignMode(WorkflowSignMode.OR_SIGN.getCode());
            task.setAssigneeUserId(userId);
            task.setAssigneeUserName(StringUtils.isEmpty(assignee.getString("nickName"))
                    ? assignee.getString("userName") : assignee.getString("nickName"));
            task.setAssigneeRoleId(assignee.getLong("roleId"));
            task.setAssigneeRoleName(assignee.getString("roleName"));
            task.setTaskStatus(WorkflowTaskStatus.PENDING.getCode());
            task.setActionCode("cc");
            task.setFormKey(instance.getFormKey());
            applyTaskDeadline(task, notificationDeadline);
            task.setRemark("cc:" + timing.getCode());
            task.setDelFlag(DEL_FLAG_NORMAL);
            tasks.add(task);
        }
        if (!tasks.isEmpty())
        {
            insertWorkflowTasks(tasks);
        }
    }
    private void createWitnessSupplementTasks(SysWorkflowInstance instance)
    {
        if (!BusinessFormKey.isWitnessNotice(instance.getFormKey())
                || !WitnessNoticeSupplementSupport.isActive(instance)) return;
        if (WitnessNoticeSupplementSupport.isManual(instance) && !WitnessNoticeSupplementSupport.isInvited(instance)) return;
        Long managerUserId = WitnessNoticeSupplementSupport.projectManagerUserId(instance);
        if (managerUserId == null) return;
        Set<Long> requested = new LinkedHashSet<>(List.of(managerUserId));
        Map<Long, SysWorkflowTask> reusable = new LinkedHashMap<>();
        for (SysWorkflowTask old : safeTasks(selectCurrentRoundTasks(instance, RECORD_TYPE_CC_NOTICE)))
            if (WitnessNoticeSupplementSupport.TASK_ACTION.equals(old.getActionCode()))
            {
                if (WitnessNoticeSupplementSupport.isManual(instance)
                        && Integer.valueOf(WorkflowTaskStatus.CANCELLED.getCode()).equals(old.getTaskStatus()))
                    reusable.put(old.getAssigneeUserId(), old);
                else requested.remove(old.getAssigneeUserId());
            }
        if (requested.isEmpty()) return;
        List<SysWorkflowTask> tasks = new ArrayList<>();
        // 项目经理后来停用时不阻断主流程；只为当前有效的指派人员创建待办。
        for (SysUser user : selectWorkflowAssigneeUsers(new ArrayList<>(requested)))
        {
            SysWorkflowTask previous = reusable.get(user.getUserId());
            if (previous != null)
            {
                reactivateCurrentNodeTask(previous, instance, user, WorkflowSignMode.OR_SIGN.getCode(),
                        WitnessNoticeSupplementSupport.TASK_ACTION, WitnessNoticeSupplementSupport.TASK_REMARK,
                        emptyTaskDeadline(new Date()), instance.getUpdateBy());
                previous.setNoticeEnabled(1);
                workflowTaskMapper.reactivateWorkflowTask(previous);
                continue;
            }
            SysWorkflowTask task = new SysWorkflowTask();
            task.setInstanceId(instance.getInstanceId());
            task.setRecordType(RECORD_TYPE_CC_NOTICE);
            task.setNodeRound(instance.getCurrentNodeRound());
            task.setNodeIndex(instance.getCurrentNodeIndex());
            task.setNodeCode(instance.getCurrentNodeCode());
            task.setNodeName(instance.getCurrentNodeName());
            task.setSignMode(WorkflowSignMode.OR_SIGN.getCode());
            task.setAssigneeUserId(user.getUserId());
            task.setAssigneeUserName(userDisplayName(user));
            task.setTaskStatus(WorkflowTaskStatus.PENDING.getCode());
            task.setActionCode(WitnessNoticeSupplementSupport.TASK_ACTION);
            task.setFormKey(instance.getFormKey());
            task.setNoticeEnabled(1);
            applyTaskDeadline(task, emptyTaskDeadline(new Date()));
            task.setRemark(WitnessNoticeSupplementSupport.TASK_REMARK);
            task.setDelFlag(DEL_FLAG_NORMAL);
            tasks.add(task);
        }
        if (!tasks.isEmpty()) insertWorkflowTasks(tasks);
    }

    /** 只有主节点真正通过才办结补充待办；暂存、上传以及未完成会签均不办结。 */
    private void finishWitnessSupplementTasks(SysWorkflowInstance instance, String updateBy)
    {
        if (!BusinessFormKey.isWitnessNotice(instance.getFormKey())
                || !WitnessNoticeSupplementSupport.isActive(instance)) return;
        for (SysWorkflowTask task : safeTasks(selectCurrentRoundTasks(instance, RECORD_TYPE_CC_NOTICE)))
        {
            if (!WitnessNoticeSupplementSupport.TASK_ACTION.equals(task.getActionCode())
                    || !Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(task.getTaskStatus())) continue;
            task.setTaskStatus(WorkflowTaskStatus.DONE.getCode());
            if (WitnessNoticeSupplementSupport.isManual(instance)) task.setOperateTime(new Date());
            task.setUpdateBy(updateBy);
            persistWorkflowTask(task);
        }
    }

    /** 任务统计只按预计算截止时间过滤；节点未配置时限时不参与临期/逾期索引查询。 */
    private WorkflowTaskDeadline resolveTaskDeadline(JSONObject node, Date notifyTime)
    {
        Date safeNotifyTime = notifyTime == null ? new Date() : notifyTime;
        Integer deadlineDays = node == null ? null : node.getInteger("deadlineDays");
        if (deadlineDays == null || deadlineDays <= 0)
        {
            return emptyTaskDeadline(safeNotifyTime);
        }
        int advanceDays = currentDueSoonAdvanceDays();
        LocalDateTime notifyDateTime = toLocalDateTime(safeNotifyTime);
        LocalDateTime dueTime = SysNotificationRuleEngine.workflowTaskDueTime(notifyDateTime, deadlineDays);
        LocalDateTime dueSoonTime = SysNotificationRuleEngine.workflowTaskDueSoonTime(
                notifyDateTime, dueTime, deadlineDays, advanceDays, advanceDays > 0);
        int stage = SysNotificationRuleEngine.workflowTaskDeadlineStage(notifyDateTime, dueTime, dueSoonTime);
        return new WorkflowTaskDeadline(safeNotifyTime, toDate(dueTime), toDate(dueSoonTime), stage);
    }

    private WorkflowTaskDeadline emptyTaskDeadline(Date notifyTime)
    {
        return new WorkflowTaskDeadline(notifyTime == null ? new Date() : notifyTime,
                null, null, SysNotificationRuleEngine.DEADLINE_STAGE_NORMAL);
    }

    /** RCA协填截止时间在发出邀请时冻结，后续设置变更不回算历史任务。 */
    private WorkflowTaskDeadline resolveRcaAssistFillDeadline(String actionCode, Date notifyTime)
    {
        Date safeNotifyTime = notifyTime == null ? new Date() : notifyTime;
        SysNotificationRuleCode ruleCode;
        if (RCA_ACTION_ANALYSIS_FILL.equals(trim(actionCode)))
        {
            ruleCode = SysNotificationRuleCode.RCA_ANALYSIS_FILL_TIMEOUT;
        }
        else if (RCA_ACTION_MEASURE_FILL.equals(trim(actionCode)))
        {
            ruleCode = SysNotificationRuleCode.RCA_MEASURE_FILL_TIMEOUT;
        }
        else
        {
            return emptyTaskDeadline(safeNotifyTime);
        }
        SysNotificationRule rule = notificationMapper.selectRuleByCode(ruleCode.name());
        if (rule == null || !Integer.valueOf(1).equals(rule.getEnabledFlag())
                || rule.getAdvanceDays() == null || rule.getAdvanceDays() <= 0)
        {
            return emptyTaskDeadline(safeNotifyTime);
        }
        LocalDateTime notifyDateTime = toLocalDateTime(safeNotifyTime);
        LocalDateTime dueTime = SysNotificationRuleEngine.workflowTaskDueTime(
                notifyDateTime, rule.getAdvanceDays());
        int stage = SysNotificationRuleEngine.workflowTaskDeadlineStage(notifyDateTime, dueTime, null);
        return new WorkflowTaskDeadline(safeNotifyTime, toDate(dueTime), null, stage);
    }

    private int currentDueSoonAdvanceDays()
    {
        WorkflowWriteBatch changes = workflowWriteBatch.get();
        if (changes != null && changes.runtimeContextLoaded) return changes.advanceDays;
        SysNotificationRule rule = notificationMapper.selectRuleByCode(SysNotificationRuleCode.TODO_DUE_SOON.name());
        if (rule == null || !Integer.valueOf(1).equals(rule.getEnabledFlag()) || rule.getAdvanceDays() == null)
        {
            return 0;
        }
        return Math.max(0, rule.getAdvanceDays());
    }

    private void applyTaskDeadline(SysWorkflowTask task, WorkflowTaskDeadline deadline)
    {
        if (task == null || deadline == null)
        {
            return;
        }
        task.setNotifyTime(deadline.notifyTime());
        task.setNotifyStatus(NOTIFY_STATUS_ACTIVE);
        task.setDueTime(deadline.dueTime());
        task.setDueSoonTime(deadline.dueSoonTime());
        task.setDeadlineRemindStage(deadline.stage());
    }

    private LocalDateTime toLocalDateTime(Date value)
    {
        return LocalDateTime.ofInstant(value.toInstant(), SYSTEM_ZONE);
    }

    private Date toDate(LocalDateTime value)
    {
        return value == null ? null : Date.from(value.atZone(SYSTEM_ZONE).toInstant());
    }

    private record WorkflowTaskDeadline(Date notifyTime, Date dueTime, Date dueSoonTime, Integer stage)
    {
    }

    private Date dayStart(int offsetDays)
    {
        Calendar calendar = Calendar.getInstance();
        truncateTime(calendar);
        calendar.add(Calendar.DAY_OF_MONTH, offsetDays);
        return calendar.getTime();
    }

    private Date monthStart(int offsetMonths)
    {
        Calendar calendar = Calendar.getInstance();
        truncateTime(calendar);
        calendar.set(Calendar.DAY_OF_MONTH, 1);
        calendar.add(Calendar.MONTH, offsetMonths);
        return calendar.getTime();
    }

    private void truncateTime(Calendar calendar)
    {
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
    }

    private void refreshAssigneeSummary(SysWorkflowInstance instance)
    {
        List<SysWorkflowTask> tasks = selectEffectivePendingWorkflowTasks(instance);
        List<String> ids = new ArrayList<>();
        List<String> names = new ArrayList<>();
        if (tasks != null)
        {
            for (SysWorkflowTask task : tasks)
            {
                addValue(ids, String.valueOf(task.getAssigneeUserId()));
                addValue(names, task.getAssigneeUserName());
            }
        }
        instance.setCurrentAssignee(String.join(",", ids));
        instance.setCurrentAssigneeName(String.join(",", names));
    }

    private Assignee resolveAssignee(JSONObject node)
    {
        // 节点摘要直接读取已冻结人员，不在运行时按角色、部门或姓名重新解析。
        if (isEndNode(node))
        {
            return new Assignee("系统", "系统");
        }
        JSONArray snapshots = node.getJSONArray("assignees");
        if (snapshots != null && !snapshots.isEmpty())
        {
            List<String> userIds = new ArrayList<>();
            List<String> names = new ArrayList<>();
            for (int i = 0; i < snapshots.size(); i++)
            {
                JSONObject assignee = snapshots.getJSONObject(i);
                addValue(userIds, assignee.getString("userId"));
                addValue(names, StringUtils.isEmpty(assignee.getString("nickName"))
                        ? assignee.getString("userName") : assignee.getString("nickName"));
            }
            if (!userIds.isEmpty())
            {
                return new Assignee(String.join(",", userIds), names.isEmpty() ? String.join(",", userIds) : String.join(",", names));
            }
        }
        if (snapshots != null)
        {
            return new Assignee("", "");
        }
        List<String> assigneeIds = new ArrayList<>();
        List<String> assigneeNames = new ArrayList<>();
        addConfiguredAssigneeValues(node, assigneeIds, assigneeNames);
        if (!assigneeIds.isEmpty())
        {
            return new Assignee(String.join(",", assigneeIds), assigneeNames.isEmpty() ? String.join(",", assigneeIds) : String.join(",", assigneeNames));
        }
        if (!assigneeNames.isEmpty())
        {
            String text = String.join(",", assigneeNames);
            return new Assignee(text, text);
        }
        String roleId = trim(node.getString("roleId"));
        String role = node.getString("role");
        return new Assignee(StringUtils.isEmpty(roleId) ? role : roleId, role);
    }

    private String freezeAssigneeSnapshot(String configJson)
    {
        // 冻结后的 assignees/ccAssignees 是实例运行唯一依据，不再按姓名或组织回查。
        JSONObject config = JSON.parseObject(configJson);
        JSONArray nodes = config.getJSONArray("nodes");
        if (nodes == null || nodes.isEmpty())
        {
            throw new ServiceException("流程配置未包含节点");
        }
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (!isEndNode(node))
            {
                if (node.containsKey("witnessAlternateUserIds"))
                {
                    Map<Long, JSONObject> alternates = new LinkedHashMap<>();
                    addAssignees(alternates, toLongList(node.getJSONArray("witnessAlternateUserIds")), null);
                    JSONArray people = new JSONArray();
                    people.addAll(alternates.values());
                    node.put("assignees", people);
                    continue;
                }
                String strategy = operatorStrategy(node);
                JSONArray assignees = resolveAssigneeSnapshots(node);
                if (requiresPublishedAssignees(strategy) && assignees.isEmpty())
                {
                    throw new ServiceException("流程节点「" + node.getString("name") + "」未解析到可用办理人");
                }
                node.put("assignees", assignees);
                JSONArray ccAssignees = resolveCcAssigneeSnapshots(node);
                if (!ccAssignees.isEmpty())
                {
                    node.put("ccAssignees", ccAssignees);
                }
            }
        }
        return config.toJSONString();
    }

    private JSONArray resolveCcAssigneeSnapshots(JSONObject node)
    {
        if (!isEnabled(node.get("ccEnabled")))
        {
            return new JSONArray();
        }
        Map<Long, JSONObject> assignees = new LinkedHashMap<>();
        addAssignees(assignees, toLongList(node.getJSONArray("ccTargetIds")), null);
        JSONArray array = new JSONArray();
        array.addAll(assignees.values());
        return array;
    }

    private JSONArray resolveAssigneeSnapshots(JSONObject node)
    {
        String strategy = operatorStrategy(node);
        if (OPERATOR_STRATEGY_ALL.equals(strategy) || OPERATOR_STRATEGY_INITIATOR.equals(strategy)
                || OPERATOR_STRATEGY_INITIATOR_DEPARTMENT_ASSIGNEE.equals(strategy)
                || OPERATOR_STRATEGY_PREVIOUS_NODE_SPECIFIED.equals(strategy)
                || OPERATOR_STRATEGY_POST.equals(strategy))
        {
            return new JSONArray();
        }
        Map<Long, JSONObject> assignees = new LinkedHashMap<>();
        addConfiguredAssigneeSnapshots(assignees, node);
        JSONArray array = new JSONArray();
        array.addAll(assignees.values());
        return array;
    }

    private void addConfiguredAssigneeSnapshots(Map<Long, JSONObject> assignees, JSONObject node)
    {
        // 运行快照只读取当前激活策略，配置页未保存的切换缓存不能参与待办生成。
        for (JSONObject config : orderedOperatorConfigs(node))
        {
            addAssigneeSnapshots(assignees, config);
        }
    }

    private void addAssigneeSnapshots(Map<Long, JSONObject> assignees, JSONObject config)
    {
        JSONArray rules = getOperatorRules(config);
        if (rules != null)
        {
            for (int i = 0; i < rules.size(); i++)
            {
                JSONObject rule = rules.getJSONObject(i);
                List<Long> staffIds = toLongList(rule.getJSONArray("staffIds"));
                if (!staffIds.isEmpty())
                {
                    addAssignees(assignees, staffIds, getLong(rule, "roleId"), rule.getString("role"));
                }
            }
        }
        List<Long> operatorUserIds = toLongList(config.getJSONArray("operatorUserIds"));
        if (!operatorUserIds.isEmpty())
        {
            addAssignees(assignees, operatorUserIds, getLong(config, "roleId"), config.getString("role"));
        }
    }

    private void addConfiguredAssigneeValues(JSONObject node, List<String> assigneeIds, List<String> assigneeNames)
    {
        for (JSONObject config : orderedOperatorConfigs(node))
        {
            addAssigneeValues(config, assigneeIds, assigneeNames);
        }
    }

    private JSONObject activeOperatorConfig(JSONObject node)
    {
        String strategy = operatorStrategy(node);
        JSONObject configs = node.getJSONObject("operatorConfigs");
        JSONObject config = WorkflowOperatorStrategy.fromValue(strategy).configuration(configs, node.get("operatorStrategy"));
        return config == null ? node : config;
    }

    private String operatorStrategy(JSONObject node)
    {
        return WorkflowOperatorStrategy.fromValue(node.get("operatorStrategy")).key();
    }

    private List<JSONObject> orderedOperatorConfigs(JSONObject node)
    {
        return List.of(activeOperatorConfig(node));
    }

    private void addAssigneeValues(JSONObject config, List<String> assigneeIds, List<String> assigneeNames)
    {
        JSONArray rules = getOperatorRules(config);
        if (rules != null)
        {
            for (int i = 0; i < rules.size(); i++)
            {
                JSONObject rule = rules.getJSONObject(i);
                addArray(assigneeIds, rule.getJSONArray("staffIds"));
                addArray(assigneeNames, rule.getJSONArray("staff"));
                addArray(assigneeNames, rule.getJSONArray("staffs"));
            }
        }
        addArray(assigneeIds, config.getJSONArray("operatorUserIds"));
        addArray(assigneeNames, config.getJSONArray("operatorUsers"));
    }

    private void resolveNodeEntryAssignees(SysWorkflowInstance instance, JSONObject node)
    {
        resolveNodeEntryAssignees(node, instance.getFormKey(), instance.getBusinessId());
    }

    private boolean shouldResolveNodeEntryAssignees(JSONObject node)
    {
        // 正常前进已在更新实例前解析；这里兜底处理退回、撤回等直接创建待办的入口。
        String strategy = operatorStrategy(node);
        JSONArray assignees = node.getJSONArray("assignees");
        return !Boolean.TRUE.equals(node.getBoolean("assigneesOverridden"))
                && OPERATOR_STRATEGY_ALL.equals(strategy)
                && (assignees == null || assignees.isEmpty());
    }

    private void resolveNodeEntryAssignees(JSONObject node, Integer formKey, Long businessId)
    {
        // 所有人模式在节点进入/预览时按当前按钮权限解析；提交人部门模式已在发起时冻结。
        if (isEndNode(node) || Boolean.TRUE.equals(node.getBoolean("assigneesOverridden")))
        {
            return;
        }
        String strategy = operatorStrategy(node);
        BusinessFormKey form = BusinessFormKey.fromCode(formKey);
        if (OPERATOR_STRATEGY_ALL.equals(strategy))
        {
            node.put("assignees", resolveAllAssigneeArray(form, node));
            return;
        }
    }

    private JSONArray resolveAllAssigneeArray(BusinessFormKey form, JSONObject node)
    {
        if (form == null || com.liangyu.system.service.BusinessFormMenuService.resolve(form) == null)
        {
            throw new ServiceException("流程节点「" + node.getString("name") + "」未配置可用业务菜单，不能选择所有人办理");
        }
        Map<Long, JSONObject> assignees = new LinkedHashMap<>();
        List<SysUser> users = userMapper.selectWorkflowActionAssignees(com.liangyu.system.service.BusinessFormMenuService.resolve(form), workflowMenuActionKeys(form, node));
        if (users != null)
        {
            addResolvedAssignees(assignees, users, null, null);
        }
        if (assignees.isEmpty())
        {
            throw new ServiceException("流程节点「" + node.getString("name") + "」未解析到拥有流程按钮权限的办理人");
        }
        JSONArray array = new JSONArray();
        array.addAll(assignees.values());
        return array;
    }

    private boolean requiresPublishedAssignees(String strategy)
    {
        return !OPERATOR_STRATEGY_ALL.equals(strategy) && !OPERATOR_STRATEGY_INITIATOR.equals(strategy)
                && !OPERATOR_STRATEGY_INITIATOR_DEPARTMENT_ASSIGNEE.equals(strategy)
                && !OPERATOR_STRATEGY_PREVIOUS_NODE_SPECIFIED.equals(strategy)
                && !OPERATOR_STRATEGY_POST.equals(strategy);
    }

    private List<String> toStringList(JSONArray values)
    {
        List<String> result = new ArrayList<>();
        if (values == null)
        {
            return result;
        }
        for (int i = 0; i < values.size(); i++)
        {
            String value = trim(values.getString(i));
            if (!StringUtils.isEmpty(value) && !"cc".equals(value))
            {
                result.add(value);
            }
        }
        return result;
    }

    private void resolveInitiatorAssignees(JSONArray nodes, String createBy)
    {
        resolvePostAssignees(nodes);
        if (!requiresInitiatorResolution(nodes))
        {
            return;
        }
        SysUser initiator = StringUtils.isEmpty(trim(createBy)) ? null : userMapper.selectUserByUserName(createBy);
        if (initiator == null || initiator.getUserId() == null)
        {
            throw new ServiceException("流程发起人未解析到有效用户");
        }
        resolveInitiatorAssignees(nodes, initiator);
    }

    private void resolveInitiatorAssignees(JSONArray nodes, Long userId)
    {
        resolvePostAssignees(nodes);
        if (!requiresInitiatorResolution(nodes))
        {
            return;
        }
        SysUser initiator = userId == null ? null : userMapper.selectUserById(userId);
        if (initiator == null || initiator.getUserId() == null)
        {
            throw new ServiceException("流程发起人未解析到有效用户");
        }
        resolveInitiatorAssignees(nodes, initiator);
    }

    /** 发起时一次性解析发起人本人及部门链规则，写入实例快照后不再受调岗影响。 */
    private void resolveInitiatorAssignees(JSONArray nodes, SysUser initiator)
    {
        JSONArray initiatorAssignees = null;
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (isEndNode(node))
            {
                continue;
            }
            String strategy = operatorStrategy(node);
            if (OPERATOR_STRATEGY_INITIATOR.equals(strategy))
            {
                if (initiatorAssignees == null)
                {
                    initiatorAssignees = resolveAssigneeArrayByUserId(initiator.getUserId());
                }
                node.put("assignees", copyAssigneeArray(initiatorAssignees));
            }
            else if (OPERATOR_STRATEGY_INITIATOR_DEPARTMENT_ASSIGNEE.equals(strategy))
            {
                node.put("assignees", resolveInitiatorDepartmentAssigneeArray(node, initiator));
            }
        }
    }

    private boolean requiresInitiatorResolution(JSONArray nodes)
    {
        if (nodes == null)
        {
            return false;
        }
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (isEndNode(node)) continue;
            String strategy = operatorStrategy(node);
            if (OPERATOR_STRATEGY_INITIATOR.equals(strategy)
                    || OPERATOR_STRATEGY_INITIATOR_DEPARTMENT_ASSIGNEE.equals(strategy))
            {
                return true;
            }
        }
        return false;
    }

    private JSONArray resolveInitiatorDepartmentAssigneeArray(JSONObject node, SysUser initiator)
    {
        Long deptId = initiator.getDeptId();
        SysDept department = deptId == null || deptMapper == null ? null : deptMapper.selectDeptById(deptId);
        if (department == null || department.getDeptId() == null || !DEL_FLAG_NORMAL.equals(department.getDelFlag())
                || !STATUS_ENABLED.equals(department.getStatus()))
        {
            throw new ServiceException("流程发起人未配置正常启用的直属部门，不能按提交人部门分发");
        }
        Set<Long> departmentChain = new LinkedHashSet<>();
        departmentChain.add(department.getDeptId());
        for (String ancestor : StringUtils.defaultString(department.getAncestors()).split(","))
        {
            Long ancestorId = toLong(trim(ancestor));
            if (ancestorId != null && ancestorId > 0)
            {
                departmentChain.add(ancestorId);
            }
        }
        Map<Long, JSONObject> assignees = new LinkedHashMap<>();
        JSONArray rules = getOperatorRules(activeOperatorConfig(node));
        for (int i = 0; rules != null && i < rules.size(); i++)
        {
            JSONObject rule = rules.getJSONObject(i);
            Long ruleDeptId = getLong(rule, "scopeId");
            if (ruleDeptId != null && departmentChain.contains(ruleDeptId))
            {
                addAssignees(assignees, toLongList(rule.getJSONArray("staffIds")), null, null);
            }
        }
        if (assignees.isEmpty())
        {
            throw new ServiceException("流程节点「" + node.getString("name") + "」未配置流程发起人部门「"
                    + department.getDeptName() + "」或其上级部门的有效办理人");
        }
        JSONArray array = new JSONArray();
        array.addAll(assignees.values());
        return array;
    }

    /** 按岗位的办理人在发起时取岗位当前人员并写入实例快照，之后调岗不影响在途流程；节点无人可办时整体阻断。 */
    private void resolvePostAssignees(JSONArray nodes)
    {
        for (int i = 0; nodes != null && i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (isEndNode(node) || !OPERATOR_STRATEGY_POST.equals(operatorStrategy(node)))
            {
                continue;
            }
            JSONObject config = activeOperatorConfig(node);
            List<String> postKeys = WorkflowPostGroupSupport.collectKeys(workflowPostMapper,
                    config.getJSONArray("postKeys"), config.getJSONArray("postIds"));
            Map<Long, JSONObject> assignees = new LinkedHashMap<>();
            List<String> emptyPostKeys = addPostAssignees(assignees, postKeys);
            if (assignees.isEmpty())
            {
                throw new ServiceException("流程节点「" + node.getString("name") + "」的办理岗位「" + postLabels(postKeys)
                        + "」下没有可用人员，请联系流程管理员处理");
            }
            if (!emptyPostKeys.isEmpty())
            {
                LOGGER.warn("流程节点「{}」的办理岗位「{}」下没有可用人员，已由其余岗位人员办理", node.getString("name"),
                        postLabels(emptyPostKeys));
            }
            JSONArray array = new JSONArray();
            array.addAll(assignees.values());
            node.put("assignees", array);
        }
    }

    /** 抄送岗位人员与直接选择的抄送人合并去重；抄送只是通知，岗位无人时告警并跳过，不阻断发起。 */
    private void resolvePostCcAssignees(JSONArray nodes)
    {
        for (int i = 0; nodes != null && i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            List<String> postKeys = isEndNode(node) || !isEnabled(node.get("ccEnabled"))
                    ? List.of() : WorkflowPostGroupSupport.collectKeys(workflowPostMapper,
                            node.getJSONArray("ccPostKeys"), node.getJSONArray("ccPostIds"));
            if (postKeys.isEmpty())
            {
                continue;
            }
            Map<Long, JSONObject> ccAssignees = new LinkedHashMap<>();
            JSONArray existing = node.getJSONArray("ccAssignees");
            for (int j = 0; existing != null && j < existing.size(); j++)
            {
                JSONObject item = existing.getJSONObject(j);
                Long userId = getLong(item, "userId");
                if (userId != null)
                {
                    ccAssignees.putIfAbsent(userId, item);
                }
            }
            List<String> emptyPostKeys = addPostAssignees(ccAssignees, postKeys);
            if (!emptyPostKeys.isEmpty())
            {
                LOGGER.warn("流程节点「{}」的抄送岗位「{}」下没有可用人员，已跳过该岗位", node.getString("name"),
                        postLabels(emptyPostKeys));
            }
            if (!ccAssignees.isEmpty())
            {
                JSONArray array = new JSONArray();
                array.addAll(ccAssignees.values());
                node.put("ccAssignees", array);
            }
        }
    }

    /** 把岗位分组（同部门全部同名启用岗位）下的可用用户并入目标名单，返回没有可用人员的分组键。 */
    private List<String> addPostAssignees(Map<Long, JSONObject> target, List<String> postKeys)
    {
        Map<String, List<WorkflowPostUser>> groupUsers = WorkflowPostGroupSupport.selectUsers(workflowPostMapper, postKeys);
        List<Long> userIds = new ArrayList<>();
        groupUsers.values().forEach(users -> users.forEach(user ->
        {
            if (!userIds.contains(user.getUserId()))
            {
                userIds.add(user.getUserId());
            }
        }));
        addAssignees(target, userIds, null);
        return postKeys.stream().filter(key -> !groupUsers.containsKey(key)).toList();
    }

    private String postLabels(List<String> postKeys)
    {
        return postKeys.isEmpty() ? "" : WorkflowPostGroupSupport.labels(workflowPostMapper, postKeys);
    }

    private JSONArray resolveAssigneeArrayByUserId(Long userId)
    {
        if (userId == null)
        {
            throw new ServiceException("流程发起人办理人未解析到有效用户");
        }
        Map<Long, JSONObject> assignees = new LinkedHashMap<>();
        addAssignees(assignees, List.of(userId), null);
        if (assignees.isEmpty())
        {
            throw new ServiceException("流程发起人办理人未解析到正常启用用户");
        }
        JSONArray array = new JSONArray();
        array.addAll(assignees.values());
        return array;
    }

    private JSONArray copyAssigneeArray(JSONArray source)
    {
        JSONArray copy = new JSONArray();
        for (int i = 0; i < source.size(); i++)
        {
            copy.add(JSON.parseObject(source.getJSONObject(i).toJSONString()));
        }
        return copy;
    }

    private void applyNodeAssigneeOverrides(JSONArray nodes, Map<Integer, List<Long>> nodeAssigneeOverrides)
    {
        if (nodeAssigneeOverrides == null || nodeAssigneeOverrides.isEmpty())
        {
            return;
        }
        for (Map.Entry<Integer, List<Long>> entry : nodeAssigneeOverrides.entrySet())
        {
            Integer index = entry.getKey();
            if (index == null || index < 0 || index >= nodes.size())
            {
                throw new ServiceException("Invalid workflow node assignee override");
            }
            JSONObject node = nodes.getJSONObject(index);
            Map<Long, JSONObject> assignees = new LinkedHashMap<>();
            addAssignees(assignees, entry.getValue(), node.getString("role"));
            if (assignees.isEmpty())
            {
                String nodeName = StringUtils.defaultIfEmpty(trim(node.getString("name")), String.valueOf(index + 1));
                throw new ServiceException("Workflow node " + nodeName + " has no available assignee");
            }
            JSONArray overridden = new JSONArray();
            overridden.addAll(assignees.values());
            node.put("assignees", overridden);
            node.put("assigneesOverridden", true);
        }
    }

    private void addAssignees(Map<Long, JSONObject> target, List<Long> userIds, String roleName)
    {
        addAssignees(target, userIds, null, roleName);
    }

    private void addAssignees(Map<Long, JSONObject> target, List<Long> userIds, Long roleId, String roleName)
    {
        // 发布时校验用户仍存在且可用，同时保存名称和角色用于历史展示。
        if (userIds == null || userIds.isEmpty())
        {
            return;
        }
        addResolvedAssignees(target, selectWorkflowAssigneeUsers(userIds), roleId, roleName);
    }

    private void addResolvedAssignees(Map<Long, JSONObject> target, List<SysUser> users, Long roleId, String roleName)
    {
        for (SysUser user : users)
        {
            if (user.getUserId() == null || target.containsKey(user.getUserId()))
            {
                continue;
            }
            JSONObject item = new JSONObject();
            item.put("userId", user.getUserId());
            item.put("userName", user.getUserName());
            item.put("nickName", user.getNickName());
            item.put("deptId", user.getDeptId());
            if (user.getDept() != null)
            {
                item.put("deptName", user.getDept().getDeptName());
            }
            if (!StringUtils.isEmpty(roleName))
            {
                item.put("roleName", roleName);
            }
            if (roleId != null)
            {
                item.put("roleId", roleId);
            }
            target.put(user.getUserId(), item);
        }
    }

    /** 动态选人仅对非完成节点生效；完成节点没有办理人策略字段。 */
    private boolean isManualAssigneeNode(JSONObject node)
    {
        return node != null && !isEndNode(node)
                && OPERATOR_STRATEGY_PREVIOUS_NODE_SPECIFIED.equals(operatorStrategy(node));
    }

    /** 提交边界校验本次请求中的全部选人；记忆名单不能绕过当前用户有效性校验。 */
    private JSONArray resolveManualTargetAssignees(JSONObject targetNode, List<Long> selectedIds)
    {
        if (selectedIds == null || selectedIds.isEmpty())
        {
            throw new ServiceException("请选择指定办理人后再提交");
        }
        if (selectedIds.stream().anyMatch(id -> id == null || id <= 0))
        {
            throw new ServiceException("指定办理人无效或不可用");
        }
        List<Long> ids = new ArrayList<>(new LinkedHashSet<>(selectedIds));
        List<SysUser> users = selectWorkflowAssigneeUsers(ids);
        if (users == null || users.size() != ids.size())
        {
            throw new ServiceException("指定办理人无效或不可用");
        }
        Map<Long, JSONObject> assignees = new LinkedHashMap<>();
        addResolvedAssignees(assignees, users, null, null);
        // 角色摘要只供选人回显，不能写入任务 roleName，避免改变 RCA 协填/转办的既有身份判定。
        users.forEach(user -> assignees.get(user.getUserId()).put("selectionRoleName", user.getRoleName()));
        JSONArray result = new JSONArray();
        result.addAll(assignees.values());
        return result;
    }

    /** 合并已校验的追加人员，只返回实际新增部分用于记忆，避免把基础办理人保存为用户选择。 */
    private JSONArray appendAdditionalTargetAssignees(JSONObject node, JSONArray selectedAssignees)
    {
        JSONArray additional = new JSONArray();
        Map<Long, JSONObject> assignees = new LinkedHashMap<>();
        JSONArray existing = node.getJSONArray("assignees");
        if (existing != null)
        {
            for (int i = 0; i < existing.size(); i++)
            {
                JSONObject item = existing.getJSONObject(i);
                Long userId = getLong(item, "userId");
                if (userId != null && !assignees.containsKey(userId))
                {
                    assignees.put(userId, item);
                }
            }
        }
        for (int i = 0; i < selectedAssignees.size(); i++)
        {
            JSONObject item = selectedAssignees.getJSONObject(i);
            Long userId = item.getLong("userId");
            if (assignees.putIfAbsent(userId, item) == null) additional.add(item);
        }
        JSONArray merged = new JSONArray();
        merged.addAll(assignees.values());
        node.put("assignees", merged);
        return additional;
    }

    private boolean hasAction(JSONObject node, String action)
    {
        JSONArray actions = node.getJSONArray("actions");
        if (actions == null || actions.isEmpty())
        {
            return false;
        }
        return actions.contains(action);
    }

    private JSONArray readNodes(String configJson)
    {
        if (StringUtils.isEmpty(configJson))
        {
            throw new ServiceException("流程配置不能为空");
        }
        JSONArray nodes = JSON.parseObject(configJson).getJSONArray("nodes");
        if (nodes == null || nodes.isEmpty())
        {
            throw new ServiceException("流程配置未包含节点");
        }
        return nodes;
    }

    /** 新实例只接受快照中显式的合法模式，避免旧配置在运行时被隐式解释为或签。 */
    private void requireExplicitSignModes(JSONArray nodes)
    {
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (isEndNode(node)) continue;
            Integer signMode = node.getInteger("signMode");
            if (!WorkflowSignMode.isValid(signMode))
                throw new ServiceException("第" + (i + 1) + "个节点必须明确配置或签或会签模式");
        }
    }

    private JSONArray getOperatorRules(JSONObject node)
    {
        Object value = node.get("operatorRules");
        if (value instanceof JSONArray)
        {
            return (JSONArray) value;
        }
        if (value instanceof JSONObject)
        {
            JSONArray array = new JSONArray();
            array.add(value);
            return array;
        }
        return null;
    }

    private void addArray(List<String> target, JSONArray source)
    {
        if (source == null)
        {
            return;
        }
        for (int i = 0; i < source.size(); i++)
        {
            String value = trim(source.getString(i));
            if (!StringUtils.isEmpty(value) && !target.contains(value))
            {
                target.add(value);
            }
        }
    }

    private void addValue(List<String> target, String value)
    {
        value = trim(value);
        if (!StringUtils.isEmpty(value) && !target.contains(value))
        {
            target.add(value);
        }
    }

    private List<Long> toLongList(JSONArray source)
    {
        List<Long> values = new ArrayList<>();
        if (source == null)
        {
            return values;
        }
        for (int i = 0; i < source.size(); i++)
        {
            Long value = toLong(source.get(i));
            if (value != null && !values.contains(value))
            {
                values.add(value);
            }
        }
        return values;
    }

    private Long getLong(JSONObject object, String key)
    {
        return object == null ? null : toLong(object.get(key));
    }

    private Long toLong(Object value)
    {
        if (value instanceof Number)
        {
            return ((Number) value).longValue();
        }
        if (value instanceof String && !StringUtils.isEmpty((String) value))
        {
            try
            {
                return Long.valueOf(((String) value).trim());
            }
            catch (NumberFormatException e)
            {
                return null;
            }
        }
        return null;
    }

    private boolean isEndNode(JSONObject node)
    {
        if (node == null)
        {
            return false;
        }
        try
        {
            return WorkflowNodeType.END == WorkflowNodeType.fromValue(node.get("type"));
        }
        catch (IllegalArgumentException e)
        {
            return false;
        }
    }

    private boolean isApprovalNode(JSONObject node)
    {
        if (node == null)
        {
            return false;
        }
        try
        {
            return WorkflowNodeType.APPROVAL == WorkflowNodeType.fromValue(node.get("type"));
        }
        catch (IllegalArgumentException e)
        {
            return false;
        }
    }

    private boolean isEnabled(Object value)
    {
        String text = trim(String.valueOf(value));
        return Boolean.TRUE.equals(value) || "true".equalsIgnoreCase(text) || "1".equals(text);
    }

    private Integer requireFormKey(Long formType)
    {
        return requireFormKey(null, formType);
    }

    private Integer requireFormKey(Integer formKey)
    {
        return requireFormKey(formKey, null);
    }

    private Integer requireFormKey(Integer formKey, Long formType)
    {
        BusinessFormKey businessForm = formKey == null ? com.liangyu.system.service.BusinessFormMenuService.resolveForm(formType) : BusinessFormKey.fromCode(formKey);
        if (businessForm == null)
        {
            throw new ServiceException("关联表单不能为空");
        }
        return businessForm.code();
    }

    private Integer normalizeInstanceFormKey(SysWorkflowInstance instance)
    {
        return requireFormKey(instance == null ? null : instance.getFormKey());
    }

    private SysWorkflowInstance requireExisting(Long instanceId)
    {
        if (instanceId == null)
        {
            throw new ServiceException("流程实例ID不能为空");
        }
        SysWorkflowInstance instance = selectWorkflowInstanceById(instanceId);
        if (instance == null)
        {
            throw new ServiceException("流程实例不存在");
        }
        return instance;
    }

    private void normalizeQuery(SysWorkflowInstance workflowInstance)
    {
        if (workflowInstance == null)
        {
            return;
        }
        workflowInstance.setFlowCode(trimToNull(workflowInstance.getFlowCode()));
        workflowInstance.setFlowName(trimToNull(workflowInstance.getFlowName()));
        workflowInstance.setBusinessNo(trimToNull(workflowInstance.getBusinessNo()));
        workflowInstance.setFilter(trimToNull(workflowInstance.getFilter()));
        workflowInstance.getParams().put("filterInstanceStatusCodes",
                WorkflowInstanceStatus.matchingCodes(workflowInstance.getFilter()));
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

    private static class Assignee
    {
        private final String code;

        private final String name;

        private Assignee(String code, String name)
        {
            this.code = code;
            this.name = name;
        }
    }

    /** 仅新发起的厂内实例启用；原发布配置及旧实例不变。 */
    private void initializeInternalAttendanceAssignees(Integer formKey, JSONArray nodes)
    {
        if (!BusinessFormKey.WITNESS_NOTICE.code().equals(formKey)) return;
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            JSONArray sections = node.getJSONArray("sectionKeys");
            if (sections == null || !sections.contains("exec_entry")) continue;
            node.put("internalAttendanceAssigneeSource", true);
            // 实例内绕过原选人策略，模式、时限及抄送等仍沿用配置。
            node.put("operatorStrategy", WorkflowOperatorStrategy.ROLE.getCode());
            node.put("assigneesOverridden", true);
            node.put("assignees", new JSONArray());
            node.put("assigneeSourceLabel", "内部出席人员");
        }
    }

    /** 每次客户出席节点向执行节点提交时实时解析；预览只修改独立的 JSON 副本。 */
    private boolean applyInternalAttendanceAssignees(SysWorkflowInstance instance, JSONObject node)
    {
        if (!BusinessFormKey.WITNESS_NOTICE.code().equals(instance.getFormKey())
                || !Boolean.TRUE.equals(node.getBoolean("internalAttendanceAssigneeSource"))) return false;
        if (!Integer.valueOf(1).equals(instance.getCurrentNodeIndex())) return true;
        var notice = witnessBatchMapper.selectWitnessNoticeById(instance.getBusinessId());
        if (notice == null || StringUtils.isBlank(notice.getWorkArea()))
            throw new ServiceException("通知单未配置工区，请先维护工区及质控人员");
        Map<Long, JSONObject> people = new LinkedHashMap<>();
        for (var user : workAreaStaffMapper.selectActiveQualityUsersByWorkArea(notice.getWorkArea()))
        {
            if (user.getUserId() == null) continue;
            people.putIfAbsent(user.getUserId(), new JSONObject().fluentPut("userId", user.getUserId())
                    .fluentPut("userName", user.getUserName())
                    .fluentPut("nickName", StringUtils.defaultIfBlank(user.getNickName(), user.getUserName())));
        }
        if (people.isEmpty())
            throw new ServiceException("当前工区未配置有效质控人员，请先维护工区质控人员后再提交");
        JSONArray assignees = new JSONArray();
        assignees.addAll(people.values());
        node.put("assignees", assignees);
        // 独立保留基础名单，追加办理人不能混入业务出席名单。
        node.put("internalAttendanceAssignees", JSON.parseArray(assignees.toJSONString()));
        return true;
    }

    /** 见证通知启动时冻结A及节点预设人员；后续退回仍使用同一名单。 */
    private void initializeWitnessNoticeOwners(Integer formKey, Long businessId, JSONObject root)
    {
        if (!BusinessFormKey.isWitnessNotice(formKey) || BusinessFormKey.SUPPLIER_WITNESS_NOTICE.code().equals(formKey)) return;
        JSONArray nodes = root.getJSONArray("nodes");
        if (nodes.stream().noneMatch(value -> ((JSONObject) value).containsKey("witnessAlternateUserIds"))) return;
        var notice = witnessBatchMapper.selectWitnessNoticeById(businessId);
        initializeWitnessNoticeOwners(notice.getJobNo(), root);
    }

    private void initializeWitnessNoticeOwners(String jobNo, JSONObject root)
    {
        JSONArray nodes = root.getJSONArray("nodes");
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (!node.containsKey("witnessAlternateUserIds")) continue;
            var agreement = witnessAgreementMapper.selectCurrentSupervisionAgreementByJobNo(jobNo);
            if (agreement == null || StringUtils.isEmpty(agreement.getOwnerNames()))
                throw new ServiceException("未找到监造协议负责人A，请先维护协议台账");
            Long primary;
            try { primary = Long.valueOf(agreement.getOwnerNames().split("/", -1)[0].trim()); }
            catch (NumberFormatException error) { throw new ServiceException("监造协议负责人A无效，请重新选择负责人"); }
            LinkedHashSet<Long> ids = new LinkedHashSet<>();
            ids.add(primary);
            ids.addAll(toLongList(node.getJSONArray("witnessAlternateUserIds")));
            Map<Long, JSONObject> people = new LinkedHashMap<>();
            addAssignees(people, new ArrayList<>(ids), null);
            if (!people.keySet().containsAll(ids))
                throw new ServiceException("协议负责人A或预设办理人员已停用，请维护后重新提交");
            JSONArray assignees = new JSONArray();
            for (Long id : ids) assignees.add(people.get(id));
            node.put("assignees", assignees);
            node.put("assigneesOverridden", true);
            node.put("operatorStrategy", WorkflowOperatorStrategy.ROLE.getCode());
            node.put("signMode", WorkflowSignMode.OR_SIGN.getCode());
            node.put("ownerNoticeUserId", primary);
            node.put("ownerDefaultUserIds", new ArrayList<>(ids));
            node.put("witnessAgreementId", agreement.getAgreementId());
            node.put("assigneeSourceLabel", "协议负责人A及节点预设人员；仅通知A");
            node.put("ccEnabled", false);
            node.remove("ccAssignees");
        }
    }

    /** 初次发起冻结原名单，旧实例和其他业务不生成此标识。 */
    private void initializeQualityReleaseOwners(Integer formKey, Long businessId, JSONObject root, boolean bind)
    {
        if (qualityReleaseOwnerPolicy == null || !BusinessFormKey.QUALITY_RELEASE.code().equals(formKey) || businessId == null) return;
        var release = qualityReleaseOwnerPolicy.release(businessId);
        if (release == null) throw new ServiceException("质量监装放行单不存在");
        if (bind)
        {
            String expectedJobNo = qualityReleaseOwnerPolicy.lockBeforeSubmit(release, null);
            qualityReleaseOwnerPolicy.lockRelease(businessId);
            release = qualityReleaseOwnerPolicy.release(businessId);
            if (expectedJobNo != null && !expectedJobNo.equals(QualityReleaseOwnerPolicy.jobNo(release.getFormJson())))
                throw new ServiceException("工号已被其他操作修改，请刷新后重新发起");
        }
        JSONObject policy = qualityReleaseOwnerPolicy.initialSnapshot(release);
        root.put(QualityReleaseOwnerPolicy.SNAPSHOT_KEY, policy);
        JSONArray owners = qualityReleaseOwnerPolicy.effectiveAssignees(policy);
        JSONArray nodes = root.getJSONArray("nodes");
        for (int i = 0; i < nodes.size(); i++)
            if (QualityReleaseOwnerPolicy.specialNode(nodes.getJSONObject(i))) qualityReleaseOwnerPolicy.applyNode(nodes.getJSONObject(i), owners);
        if (bind) qualityReleaseOwnerPolicy.bind(release, policy);
    }

    /** 每次进入/预览目标节点重新取原名单交集，人工追加人员仍由原流程机制叠加。 */
    private boolean applyQualityReleaseOwnerNode(SysWorkflowInstance instance, JSONObject node, boolean requireOwners)
    {
        if (qualityReleaseOwnerPolicy == null || !QualityReleaseOwnerPolicy.specialNode(node)) return false;
        JSONObject policy = qualityReleaseOwnerPolicy.snapshot(instance);
        if (policy == null) return false;
        JSONArray owners = qualityReleaseOwnerPolicy.effectiveAssignees(policy);
        if (requireOwners && owners.isEmpty()) throw new ServiceException(qualityReleaseOwnerPolicy.emptyReason(policy));
        qualityReleaseOwnerPolicy.applyNode(node, owners);
        return true;
    }

    /** 预览清楚区分全部有权办理的人与自动待办提醒接收人。 */
    private void addOwnerNotificationPreview(JSONObject preview, JSONObject node)
    {
        JSONArray recipients = new JSONArray();
        Long recipient = node.getLong("ownerNoticeUserId");
        for (Object value : previewAssignees(node))
            if (value instanceof JSONObject user && Objects.equals(recipient, user.getLong("userId"))) recipients.add(user);
        preview.put("notificationAssignees", recipients);
        preview.put("assigneeSourceLabel", node.getString("assigneeSourceLabel"));
    }

    /** 台账写入后立即同步当前节点；无人时保留保存结果并返回业务警告。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void syncQualityReleaseOwners(List<Long> agreementIds)
    {
        if (qualityReleaseOwnerPolicy == null || agreementIds == null) return;
        for (Long agreementId : agreementIds.stream().filter(Objects::nonNull).distinct().sorted().toList())
        {
            qualityReleaseOwnerPolicy.lockAgreement(agreementId);
            for (var release : qualityReleaseOwnerPolicy.affectedReleases(agreementId))
            {
                qualityReleaseOwnerPolicy.lockRelease(release.getReleaseId());
                SysWorkflowInstance instance = requireLocked(release.getWorkflowInstanceId());
                JSONObject policy = qualityReleaseOwnerPolicy.snapshot(instance);
                com.liangyu.system.utils.WorkflowOwnerWarnings.remove(release.getReleaseId());
                if (policy != null && qualityReleaseOwnerPolicy.effectiveAssignees(policy).isEmpty())
                    com.liangyu.system.utils.WorkflowOwnerWarnings.add(release, qualityReleaseOwnerPolicy.emptyReason(policy));
            }
        }
    }

    /** 账号停用、删除、恢复及覆盖导入使用同一同步入口。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void syncQualityReleaseOwnersForUsers(List<Long> userIds)
    {
        if (qualityReleaseOwnerPolicy == null || userIds == null) return;
        Set<Long> agreements = new LinkedHashSet<>();
        for (Long id : userIds.stream().filter(Objects::nonNull).distinct().toList())
            agreements.addAll(qualityReleaseOwnerPolicy.affectedAgreements(id));
        syncQualityReleaseOwners(new ArrayList<>(agreements));
    }

    /**
     * 只修改自动分配的原负责人任务，已完成/转办及人工追加不被替补覆盖。
     * 同轮任务复用唯一键，仅复活本规则取消的任务；截止时间不因提醒接收人变更而延长。
     */
    private void synchronizeQualityReleaseOwnerTasks(SysWorkflowInstance instance)
    {
        if (qualityReleaseOwnerPolicy == null || instance == null
                || !Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus())) return;
        JSONObject policy = qualityReleaseOwnerPolicy.snapshot(instance);
        if (policy == null) return;
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        JSONObject node = nodes.getJSONObject(instance.getCurrentNodeIndex());
        if (!QualityReleaseOwnerPolicy.specialNode(node)) return;
        JSONArray effective = qualityReleaseOwnerPolicy.effectiveAssignees(policy);
        Set<Long> eligible = effective.stream().map(value -> ((JSONObject) value).getLong("userId"))
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        Long primary = eligible.isEmpty() ? null : eligible.iterator().next();
        List<SysWorkflowTask> tasks = selectCurrentRoundTasks(instance);
        Map<Long, SysWorkflowTask> byUser = new LinkedHashMap<>();
        for (SysWorkflowTask task : tasks) byUser.put(task.getAssigneeUserId(), task);
        boolean changed = false;
        Date now = new Date();
        for (SysWorkflowTask task : tasks)
        {
            if (!OWNER_TASK_REMARK.equals(task.getRemark())) continue;
            boolean pending = Integer.valueOf(WorkflowTaskStatus.PENDING.getCode()).equals(task.getTaskStatus());
            boolean policyCancelled = Integer.valueOf(WorkflowTaskStatus.CANCELLED.getCode()).equals(task.getTaskStatus())
                    && QualityReleaseOwnerPolicy.REMOVED_ACTION.equals(task.getActionCode());
            if (!pending && !policyCancelled) continue;
            boolean valid = eligible.contains(task.getAssigneeUserId());
            int desiredStatus = valid ? WorkflowTaskStatus.PENDING.getCode() : WorkflowTaskStatus.CANCELLED.getCode();
            int desiredNotice = valid && Objects.equals(primary, task.getAssigneeUserId()) ? 1 : 0;
            if (Integer.valueOf(desiredStatus).equals(task.getTaskStatus())
                    && Integer.valueOf(desiredNotice).equals(task.getNoticeEnabled())) continue;
            if (valid && (policyCancelled || desiredNotice == 1 && !Integer.valueOf(1).equals(task.getNoticeEnabled())))
            {
                // 毫秒级新批次让恢复/替补产生新邮件，但不改due_time/due_soon_time。
                task.setNotifyTime(new Date(Math.max(now.getTime(), task.getNotifyTime() == null ? 0 : task.getNotifyTime().getTime() + 1)));
                task.setReadStatus(READ_STATUS_UNREAD);
                task.setReadTime(null);
                task.setOperateTime(null);
            }
            task.setTaskStatus(desiredStatus);
            task.setNoticeEnabled(desiredNotice);
            task.setActionCode(valid ? null : QualityReleaseOwnerPolicy.REMOVED_ACTION);
            task.setUpdateBy("系统");
            workflowTaskMapper.syncOwnerWorkflowTask(task);
            changed = true;
        }
        List<SysWorkflowTask> additions = new ArrayList<>();
        SysWorkflowTask deadlineSource = tasks.isEmpty() ? null : tasks.get(0);
        for (Object value : effective)
        {
            JSONObject owner = (JSONObject) value;
            if (byUser.containsKey(owner.getLong("userId"))) continue;
            SysWorkflowTask task = new SysWorkflowTask();
            task.setInstanceId(instance.getInstanceId());
            task.setNodeRound(instance.getCurrentNodeRound());
            task.setNodeIndex(instance.getCurrentNodeIndex());
            task.setNodeCode(instance.getCurrentNodeCode());
            task.setNodeName(instance.getCurrentNodeName());
            task.setRecordType(RECORD_TYPE_TASK);
            task.setSignMode(WorkflowSignMode.OR_SIGN.getCode());
            task.setAssigneeUserId(owner.getLong("userId"));
            task.setAssigneeUserName(StringUtils.defaultIfEmpty(owner.getString("nickName"), owner.getString("userName")));
            task.setTaskStatus(WorkflowTaskStatus.PENDING.getCode());
            task.setNoticeEnabled(Objects.equals(primary, task.getAssigneeUserId()) ? 1 : 0);
            task.setNotifyTime(now);
            task.setNotifyStatus(NOTIFY_STATUS_ACTIVE);
            task.setReadStatus(READ_STATUS_UNREAD);
            task.setFormKey(instance.getFormKey());
            task.setRemark(OWNER_TASK_REMARK);
            task.setDelFlag(DEL_FLAG_NORMAL);
            if (deadlineSource != null)
            {
                task.setDueTime(deadlineSource.getDueTime());
                task.setDueSoonTime(deadlineSource.getDueSoonTime());
                task.setDeadlineRemindStage(deadlineSource.getDeadlineRemindStage());
            }
            additions.add(task);
        }
        if (!additions.isEmpty()) { insertWorkflowTasks(additions); changed = true; }
        if (!changed) return;
        refreshAssigneeSummary(instance);
        persistWorkflowInstance(instance);
        JSONObject detail = new JSONObject();
        detail.put("agreementId", policy.getLong("agreementId"));
        detail.put("eligibleUserIds", new ArrayList<>(eligible));
        detail.put("notificationUserId", primary);
        insertLog(instance, null, WorkflowLogEventType.OWNER_SYNC, WorkflowLogResultType.HANDLED,
                1, null, "系统", "监造协议台账负责人变更，已同步办理资格和待办提醒", null, detail.toJSONString());
    }

}
