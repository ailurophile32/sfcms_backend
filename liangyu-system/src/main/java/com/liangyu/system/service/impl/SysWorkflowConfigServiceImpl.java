package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.domain.WorkflowPostOption;
import com.liangyu.system.domain.WorkflowPostUser;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.SfRcaStage;
import com.liangyu.system.enums.WorkflowConfigStatus;
import com.liangyu.system.enums.WorkflowAction;
import com.liangyu.system.enums.WorkflowCcTiming;
import com.liangyu.system.enums.WorkflowNodeType;
import com.liangyu.system.enums.WorkflowOperatorStrategy;
import com.liangyu.system.enums.WorkflowSignMode;
import com.liangyu.system.mapper.SysDeptMapper;
import com.liangyu.system.mapper.SysWorkflowConfigMapper;
import com.liangyu.system.mapper.SysWorkflowConfigSnapshotMapper;
import com.liangyu.system.mapper.SysWorkflowPostMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.service.ISysWorkflowConfigService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.utils.OptionSearchUtils;
import java.nio.charset.StandardCharsets;
import com.liangyu.common.utils.security.BusinessIntegrity;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 流程配置实现：统一完成配置归一化、发布校验、版本指纹和运行快照生成。
 * 页面保存的展示结构不能直接作为运行依据，发布前必须转换为稳定数值编码和用户ID。
 */
@Service
public class SysWorkflowConfigServiceImpl implements ISysWorkflowConfigService
{
    private static final String STATUS_ENABLED = WorkflowConfigStatus.ENABLED.getCode();
    private static final String STATUS_DISABLED = WorkflowConfigStatus.DISABLED.getCode();
    private static final int SIGN_MODE_OR = WorkflowSignMode.OR_SIGN.getCode();
    private static final int SIGN_MODE_ALL = WorkflowSignMode.ALL_SIGN.getCode();
    private static final String DEL_FLAG_NORMAL = "0";
    private static final long WORKFLOW_CONFIG_MENU_ID = 151L;
    private static final Pattern FLOW_CODE_PATTERN = Pattern.compile("^[A-Z][A-Z0-9_]{2,31}$");
    private static final Pattern NODE_CODE_PATTERN = Pattern.compile("^[A-Z][A-Z0-9_]{1,63}$");
    private static final String OPERATOR_STRATEGY_ALL = WorkflowOperatorStrategy.ALL.key();
    private static final String OPERATOR_STRATEGY_ROLE = WorkflowOperatorStrategy.ROLE.key();
    private static final String OPERATOR_STRATEGY_INITIATOR = WorkflowOperatorStrategy.INITIATOR.key();
    private static final String OPERATOR_STRATEGY_INITIATOR_DEPARTMENT_ASSIGNEE = WorkflowOperatorStrategy.INITIATOR_DEPARTMENT_ASSIGNEE.key();
    private static final String OPERATOR_STRATEGY_PREVIOUS_NODE_SPECIFIED = WorkflowOperatorStrategy.PREVIOUS_NODE_SPECIFIED.key();
    private static final String OPERATOR_STRATEGY_POST = WorkflowOperatorStrategy.POST.key();
    private static final List<String> SPECIFIED_OPERATOR_STRATEGIES = List.of(WorkflowOperatorStrategy.ROLE.key(),
            WorkflowOperatorStrategy.WORK_AREA.key(), WorkflowOperatorStrategy.DEPARTMENT.key(),
            WorkflowOperatorStrategy.EXTERNAL_COMPANY.key());

    private final SysWorkflowConfigMapper workflowConfigMapper;

    private final ISysWorkflowInstanceService workflowInstanceService;

    private final SysUserMapper userMapper;

    private final SysDeptMapper deptMapper;

    private final SysWorkflowConfigSnapshotMapper workflowConfigSnapshotMapper;

    @Autowired(required = false)
    private SysWorkflowPostMapper workflowPostMapper;

    @Autowired
    public SysWorkflowConfigServiceImpl(SysWorkflowConfigMapper workflowConfigMapper,
            ISysWorkflowInstanceService workflowInstanceService, SysUserMapper userMapper,
            SysDeptMapper deptMapper, SysWorkflowConfigSnapshotMapper workflowConfigSnapshotMapper)
    {
        this.workflowConfigMapper = workflowConfigMapper;
        this.workflowInstanceService = workflowInstanceService;
        this.userMapper = userMapper;
        this.deptMapper = deptMapper;
        this.workflowConfigSnapshotMapper = workflowConfigSnapshotMapper;
    }

    public SysWorkflowConfigServiceImpl(SysWorkflowConfigMapper workflowConfigMapper,
            ISysWorkflowInstanceService workflowInstanceService, SysUserMapper userMapper,
            SysWorkflowConfigSnapshotMapper workflowConfigSnapshotMapper)
    {
        this(workflowConfigMapper, workflowInstanceService, userMapper, null, workflowConfigSnapshotMapper);
    }

    @Override
    public List<SysWorkflowConfig> selectWorkflowConfigList(SysWorkflowConfig workflowConfig)
    {
        normalizeQuery(workflowConfig);
        List<SysWorkflowConfig> rows = workflowConfigMapper.selectWorkflowConfigList(workflowConfig);
        if (rows != null)
        {
            for (SysWorkflowConfig row : rows)
            {
                normalizeWorkflowConfigForDisplay(row);
            }
        }
        return rows;
    }

    @Override
    public SysWorkflowConfig selectWorkflowConfigById(Long configId)
    {
        SysWorkflowConfig workflowConfig = workflowConfigMapper.selectWorkflowConfigById(configId);
        return normalizeWorkflowConfigForDisplay(workflowConfig);
    }

    @Override
    public Map<String, Object> selectWorkflowConfigMeta()
    {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("menuId", WORKFLOW_CONFIG_MENU_ID);
        List<Map<String, Object>> formTypes = new ArrayList<>();
        for (BusinessFormKey form : BusinessFormKey.values())
        {
            if (com.liangyu.system.service.BusinessFormMenuService.resolve(form) == null)
            {
                continue;
            }
            Map<String, Object> option = option(form.formName(), com.liangyu.system.service.BusinessFormMenuService.resolve(form));
            option.put("formKey", form.code());
            formTypes.add(option);
        }
        meta.put("formTypes", formTypes);
        List<Map<String, Object>> nodeTypes = new ArrayList<>();
        for (WorkflowNodeType type : WorkflowNodeType.values())
        {
            nodeTypes.add(option(type.getLabel(), type.getCode()));
        }
        meta.put("nodeTypes", nodeTypes);
        meta.put("flowEditorNodeTypes", flowEditorNodeTypes());
        meta.put("operatorAssigneeModes", options(
                strategyOption(WorkflowOperatorStrategy.ALL),
                option("指定办理人", "specified"),
                strategyOption(WorkflowOperatorStrategy.INITIATOR),
                strategyOption(WorkflowOperatorStrategy.INITIATOR_DEPARTMENT_ASSIGNEE),
                strategyOption(WorkflowOperatorStrategy.PREVIOUS_NODE_SPECIFIED),
                strategyOption(WorkflowOperatorStrategy.POST)));
        meta.put("operatorStrategies", options(
                strategyOption(WorkflowOperatorStrategy.ROLE),
                strategyOption(WorkflowOperatorStrategy.WORK_AREA),
                strategyOption(WorkflowOperatorStrategy.DEPARTMENT),
                strategyOption(WorkflowOperatorStrategy.EXTERNAL_COMPANY)));
        meta.put("actions", WorkflowAction.configurableOptions());
        List<Map<String, Object>> ccTimings = new ArrayList<>();
        for (WorkflowCcTiming timing : WorkflowCcTiming.values())
        {
            ccTimings.add(option(timing.getLabel(), timing.getCode()));
        }
        meta.put("ccTimings", ccTimings);
        meta.put("signModeOptions", options(
                option("或签", SIGN_MODE_OR),
                option("会签", SIGN_MODE_ALL)));
        meta.put("statusOptions", options(option("启用", STATUS_ENABLED), option("停用", STATUS_DISABLED)));
        meta.put("defaultFormType", com.liangyu.system.service.BusinessFormMenuService.resolve(BusinessFormKey.NUCLEAR_QUALITY_PLAN));
        return meta;
    }

    /** 办理人选项统一从持久化枚举生成，前端不维护另一套业务文案。 */
    private Map<String, Object> strategyOption(WorkflowOperatorStrategy strategy)
    {
        return option(strategy.getLabel(), strategy.getCode());
    }

    @Override
    public SysWorkflowConfig buildWorkflowConfigDraft(Long formType)
    {
        BusinessFormKey businessForm = com.liangyu.system.service.BusinessFormMenuService.resolveForm(formType);
        if (businessForm == null)
        {
            throw new ServiceException("关联表单不合法");
        }
        SysWorkflowConfig draft = new SysWorkflowConfig();
        draft.setFormType(com.liangyu.system.service.BusinessFormMenuService.resolve(businessForm));
        draft.setFormKey(businessForm.code());
        draft.setFormTypeName(businessForm.formName());
        draft.setVersion("");
        draft.setStatus(STATUS_DISABLED);
        draft.setConfigJson(JSON.toJSONString(defaultConfigJson(businessForm)));
        return draft;
    }

    @Override
    public int insertWorkflowConfig(SysWorkflowConfig workflowConfig)
    {
        checkBody(workflowConfig);
        // 新配置没有发布事实，不接受客户端指定版本或复制来源版本。
        workflowConfig.setVersion("");
        normalize(workflowConfig);
        validateBase(workflowConfig);
        validateConfigActions(workflowConfig.getConfigJson());
        validateConfigJson(workflowConfig.getConfigJson(), workflowConfig.getFormKey());
        workflowConfig.setDelFlag(DEL_FLAG_NORMAL);
        workflowConfig.setConfigFingerprint(null);
        return workflowConfigMapper.insertWorkflowConfig(workflowConfig);
    }

    @Override
    public int updateWorkflowConfig(SysWorkflowConfig workflowConfig)
    {
        checkBody(workflowConfig);
        if (workflowConfig.getConfigId() == null)
        {
            throw new ServiceException("流程ID不能为空");
        }
        normalize(workflowConfig);
        validateBase(workflowConfig);
        validateConfigActions(workflowConfig.getConfigJson());
        validateConfigJson(workflowConfig.getConfigJson(), workflowConfig.getFormKey());
        return workflowConfigMapper.updateWorkflowConfig(workflowConfig);
    }

    @Override
    public SysWorkflowConfig copyWorkflowConfig(Long configId, String createBy)
    {
        SysWorkflowConfig source = requireExisting(configId);
        SysWorkflowConfig copy = new SysWorkflowConfig();
        copy.setFlowCode(nextCopyCode(source.getFlowCode()));
        copy.setFlowName(source.getFlowName() + "副本");
        copy.setFormKey(source.getFormKey());
        copy.setFormType(source.getFormType());
        copy.setManagerUserId(source.getManagerUserId());
        copy.setManagerUserName(source.getManagerUserName());
        copy.setStatus(STATUS_DISABLED);
        copy.setConfigJson(source.getConfigJson());
        copy.setRemark(source.getRemark());
        copy.setCreateBy(createBy);
        insertWorkflowConfig(copy);
        return copy;
    }

    @Override
    @Transactional
    public int updateWorkflowConfigStatus(Long[] configIds, String status, String updateBy)
    {
        if (!STATUS_ENABLED.equals(status) && !STATUS_DISABLED.equals(status))
        {
            throw new ServiceException("状态不正确");
        }
        if (configIds == null || configIds.length == 0)
        {
            throw new ServiceException("请选择流程配置");
        }
        if (STATUS_ENABLED.equals(status))
        {
            for (Long configId : configIds)
            {
                SysWorkflowConfig workflowConfig = requireExisting(configId);
                checkEnabledConflict(workflowConfig);
            }
        }
        return workflowConfigMapper.updateWorkflowConfigStatus(configIds, status, updateBy);
    }

    @Override
    @Transactional
    public int publishWorkflowConfig(Long configId, String updateBy)
    {
        SysWorkflowConfig workflowConfig = new SysWorkflowConfig();
        workflowConfig.setConfigId(configId);
        workflowInstanceService.publishWorkflowConfigSnapshot(workflowConfig, updateBy);
        // 无变化发布同样成功，不用受影响行数误报失败。
        return 1;
    }

    @Override
    public List<WorkflowPostOption> selectWorkflowPostOptions(String keyword, String ids, Integer pageNum, Integer pageSize)
    {
        Map<String, WorkflowPostOption> merged = new LinkedHashMap<>();
        if (workflowPostMapper == null)
        {
            return new ArrayList<>();
        }
        List<WorkflowPostOption> matches = workflowPostMapper.selectWorkflowPostGroups(
                OptionSearchUtils.normalizeFilter(keyword), null, OptionSearchUtils.normalizePageSize(pageSize),
                OptionSearchUtils.pageOffset(pageNum, pageSize));
        if (matches != null)
        {
            matches.forEach(group -> merged.put(group.getKey(), group));
        }
        WorkflowPostGroupSupport.selectGroups(workflowPostMapper, splitPostKeys(ids)).forEach(merged::putIfAbsent);
        return new ArrayList<>(merged.values());
    }

    @Override
    public List<WorkflowPostOption> selectWorkflowPostUsers(String ids)
    {
        List<String> keys = splitPostKeys(ids);
        Map<String, WorkflowPostOption> groups = WorkflowPostGroupSupport.selectGroups(workflowPostMapper, keys);
        Map<String, List<WorkflowPostUser>> users = WorkflowPostGroupSupport.selectUsers(workflowPostMapper, keys);
        Map<String, Integer> inactiveCounts = new LinkedHashMap<>();
        List<WorkflowPostOption> parsed = WorkflowPostGroupSupport.parseKeys(keys);
        List<WorkflowPostOption> counts = workflowPostMapper == null || parsed.isEmpty()
                ? List.of() : workflowPostMapper.selectWorkflowPostGroupInactiveCounts(parsed);
        for (WorkflowPostOption count : counts == null ? List.<WorkflowPostOption>of() : counts)
        {
            inactiveCounts.put(count.getKey(), count.getInactiveUserCount());
        }
        List<WorkflowPostOption> result = new ArrayList<>();
        for (String key : keys)
        {
            WorkflowPostOption group = groups.get(key);
            if (group != null)
            {
                group.setUsers(users.getOrDefault(key, new ArrayList<>()));
                group.setInactiveUserCount(inactiveCounts.getOrDefault(key, 0));
                result.add(group);
            }
        }
        return result;
    }

    /** 分组键已做 URL 编码不含逗号，可直接按逗号拆分；非法键忽略。 */
    private List<String> splitPostKeys(String ids)
    {
        List<String> keys = new ArrayList<>();
        for (String text : StringUtils.defaultString(ids).split(","))
        {
            WorkflowPostOption group = WorkflowPostOption.parseGroupKey(text);
            if (group != null && !keys.contains(group.getKey()))
            {
                keys.add(group.getKey());
            }
        }
        return keys;
    }

    @Override
    public List<String> selectWorkflowPublishWarnings(Long configId)
    {
        // 抄送岗位在发起时才取人；发布时仅提示配置人当前空缺，不阻断发布。
        List<String> warnings = new ArrayList<>();
        SysWorkflowConfig workflowConfig = configId == null ? null : workflowConfigMapper.selectWorkflowConfigById(configId);
        if (workflowConfig == null || StringUtils.isEmpty(workflowConfig.getConfigJson()) || workflowPostMapper == null)
        {
            return warnings;
        }
        JSONArray nodes = parseConfigJson(workflowConfig.getConfigJson()).getJSONArray("nodes");
        for (int i = 0; nodes != null && i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (isEndNode(trim(node.getString("type"))) || !isEnabled(node.get("ccEnabled")))
            {
                continue;
            }
            List<String> keys = WorkflowPostGroupSupport.collectKeys(workflowPostMapper,
                    node.getJSONArray("ccPostKeys"), node.getJSONArray("ccPostIds"));
            if (keys.isEmpty())
            {
                continue;
            }
            Map<String, List<WorkflowPostUser>> users = WorkflowPostGroupSupport.selectUsers(workflowPostMapper, keys);
            for (String key : keys)
            {
                if (!users.containsKey(key))
                {
                    warnings.add("节点「" + trim(node.getString("name")) + "」的抄送岗位「"
                            + WorkflowPostGroupSupport.labels(workflowPostMapper, List.of(key))
                            + "」当前没有可用人员，流程发起时将跳过该岗位");
                }
            }
        }
        return warnings;
    }

    @Override
    public void prepareWorkflowConfigForPublish(SysWorkflowConfig workflowConfig)
    {
        normalize(workflowConfig);
        validateBase(workflowConfig);
        validateConfigJson(workflowConfig.getConfigJson(), workflowConfig.getFormKey());
    }

    @Override
    public int deleteWorkflowConfigByIds(Long[] configIds)
    {
        if (configIds == null || configIds.length == 0)
        {
            throw new ServiceException("请选择流程配置");
        }
        for (Long configId : configIds)
        {
            SysWorkflowConfig workflowConfig = workflowConfigMapper.selectWorkflowConfigById(configId);
            if (workflowConfig != null && STATUS_ENABLED.equals(workflowConfig.getStatus()))
            {
                throw new ServiceException("请先停用流程后再删除");
            }
        }
        return workflowConfigMapper.deleteWorkflowConfigByIds(configIds);
    }

    @SafeVarargs
    private final List<Map<String, Object>> options(Map<String, Object>... options)
    {
        List<Map<String, Object>> values = new ArrayList<>();
        for (Map<String, Object> option : options)
        {
            values.add(option);
        }
        return values;
    }

    private Map<String, Object> option(String label, Object value)
    {
        Map<String, Object> option = new LinkedHashMap<>();
        option.put("label", label);
        option.put("value", value);
        return option;
    }

    private List<Map<String, Object>> flowEditorNodeTypes()
    {
        return options(
                flowEditorNodeType("START", "开始节点", "开始节点", "开始", false, true,
                        new JSONObject(), new JSONArray()),
                flowEditorNodeType("APPROVAL", "审批节点", "审批节点", "审批节点", true, false,
                        JSON.parseObject("{\"passBtn\":{\"enable\":\"是\"},\"rejectBtn\":{\"enable\":\"是\"}}"),
                        array("edit", "delete")),
                flowEditorNodeType("PROCESS", "处理节点", "处理节点", "处理节点", true, false,
                        JSON.parseObject("{\"saveBtn\":{\"enable\":\"是\"}}"),
                        array("edit", "delete"), "处理节点1", "处理节点2", "处理节点3"),
                flowEditorNodeType("BRANCH", "分支节点", "分支节点", "分支节点", true, false,
                        JSON.parseObject("{\"conditionRules\":[{}]}"), array("edit", "delete")),
                flowEditorNodeType("SUB_FLOW", "子流程节点", "子流程节点", "子流程节点", true, false,
                        new JSONObject(), array("edit", "delete")),
                flowEditorNodeType("END", "结束节点", "结束节点", "结束", false, true,
                        new JSONObject(), new JSONArray()));
    }

    private Map<String, Object> flowEditorNodeType(String kind, String label, String renderKey,
            String defaultName, boolean addable, boolean fixed, JSONObject defaultConfig,
            JSONArray availableOperations, String... variants)
    {
        Map<String, Object> nodeType = option(label, renderKey);
        nodeType.put("kind", kind);
        nodeType.put("renderKey", renderKey);
        nodeType.put("defaultName", defaultName);
        nodeType.put("addable", addable);
        nodeType.put("fixed", fixed);
        nodeType.put("defaultConfig", defaultConfig);
        nodeType.put("availableOperations", availableOperations);
        nodeType.put("variants", array((Object[]) variants));
        return nodeType;
    }

    private JSONObject defaultConfigJson(BusinessFormKey businessForm)
    {
        // 默认配置只作为新建草稿起点，保存和发布时仍执行完整校验。
        JSONObject config = new JSONObject();
        config.put("sections", defaultSections(businessForm));
        config.put("nodes", applyDefaultFirstAssigneeMode(defaultNodes(businessForm)));
        // 仅新建模板补默认驳回；已有配置保存、发布时必须尊重用户明确取消的动作。
        JSONArray nodes = config.getJSONArray("nodes");
        boolean first = true;
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            JSONArray actions = node.getJSONArray("actions");
            boolean end = isEndNode(trim(node.getString("type")));
            if (first || end) actions.remove(WorkflowAction.REJECT.getCode());
            else if (!actions.contains(WorkflowAction.REJECT.getCode())) actions.add(WorkflowAction.REJECT.getCode());
            node.put("allowReject", actions.contains(WorkflowAction.REJECT.getCode()));
            if (!end) first = false;
        }
        config.put("areaQualityMap", new JSONArray());
        return config;
    }

    private JSONArray applyDefaultFirstAssigneeMode(JSONArray nodes)
    {
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (!isEndNode(trim(node.getString("type"))))
            {
                node.put("operatorStrategy", WorkflowOperatorStrategy.ALL.getCode());
                node.put("operatorConfigs", new JSONObject());
                return nodes;
            }
        }
        return nodes;
    }

    private SysWorkflowConfig normalizeWorkflowConfigForDisplay(SysWorkflowConfig workflowConfig)
    {
        if (workflowConfig == null || StringUtils.isEmpty(workflowConfig.getConfigJson()))
        {
            return workflowConfig;
        }
        JSONObject config = parseConfigJson(workflowConfig.getConfigJson());
        upgradeLegacyPostConfigs(config.getJSONArray("nodes"));
        JSONObject normalized = removeCnncPrepareNodeForDisplay(workflowConfig, config);
        workflowConfig.setConfigJson(JSON.toJSONString(normalized));
        return workflowConfig;
    }

    private boolean isCnncQualityPlanChangeConfig(SysWorkflowConfig workflowConfig)
    {
        return Objects.equals(workflowConfig.getFormKey(), BusinessFormKey.CNNC_QUALITY_PLAN_CHANGE.code())
                || StringUtils.defaultString(workflowConfig.getFormTypeName()).contains("中核质量计划变更")
                || StringUtils.defaultString(workflowConfig.getFlowName()).contains("中核质量计划变更");
    }

    private JSONObject removeCnncPrepareNodeForDisplay(SysWorkflowConfig workflowConfig, JSONObject config)
    {
        if (!isCnncQualityPlanChangeConfig(workflowConfig))
        {
            return config;
        }
        return removeCnncPrepareNode(config);
    }

    private JSONObject removeCnncPrepareNode(JSONObject config)
    {
        JSONObject next = JSON.parseObject(JSON.toJSONString(config));
        JSONArray sections = next.getJSONArray("sections");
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
            next.put("sections", values);
        }
        JSONArray nodes = next.getJSONArray("nodes");
        if (nodes != null)
        {
            JSONArray values = new JSONArray();
            for (int i = 0; i < nodes.size(); i++)
            {
                JSONObject node = nodes.getJSONObject(i);
                String nodeCode = trim(node.getString("nodeCode")).toUpperCase();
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
            next.put("nodes", values);
        }
        return next;
    }

    private JSONArray defaultSections(BusinessFormKey businessForm)
    {
        JSONArray sections = new JSONArray();
        switch (businessForm)
        {
            case WORK_CONTACT:
                sections.add(section("stage1_info", "信息录入", true));
                sections.add(section("stage2_pm", "项目经理协调", true));
                sections.add(section("stage3_biz", "业务部门处理", true));
                sections.add(section("stage4_audit", "审核", true));
                break;
            case QUALITY_RELEASE:
                sections.add(section("logistics_basic", "物流发起", true));
                sections.add(section("prep_files", "放行准备", true));
                sections.add(section("external_files", "质量放行", true));
                sections.add(section("approval_parallel", "审批放行", false));
                sections.add(section("monitor_approval", "审批确认", true));
                sections.add(section("monitor_preparation", "监装准备", true));
                sections.add(section("monitor_return", "监装执行", true));
                sections.add(section("monitor_confirmation", "监装审批放行", false));
                sections.add(section("monitor_release_approval", "监装审批确认", true));
                break;
            case RCA:
                sections.add(section("problem", "问题登记", true));
                sections.add(section("analysis", "组织原因分析", true));
                sections.add(section("measure_plan", "制定纠正方案", true));
                sections.add(section("measure_plan_approval", "纠正方案审批", true));
                sections.add(section("duty_measure", "纠正措施", true));
                sections.add(section("close_verify", "关闭验证", true));
                break;
            case WITNESS_NOTICE:
            case SUPPLIER_WITNESS_NOTICE:
                sections.add(section("notice_entry", "见证通知信息录入", true));
                sections.add(section("cust_attend", "客户出席人员安排", true));
                sections.add(section("int_attend", "内部出席人员安排", true));
                sections.add(section("exec_entry", "见证执行信息录入", true));
                sections.add(section("notice_close", "审核关闭", true));
                break;
            case INTERNAL_WITNESS_PLAN:
                sections.add(section("plan_basic", "计划基础信息", true));
                sections.add(section("notice_ready", "通知准备", false));
                break;
            case CNNC_QUALITY_PLAN_CHANGE:
                sections.add(section("change_apply", "变更申请", true));
                sections.add(section("supplier_review", "审核确认", true));
                sections.add(section("supplier_approval", "批准确认", true));
                sections.add(section("supervision_confirm", "监造确认", true));
                break;
            case NUCLEAR_QUALITY_PLAN:
            default:
                sections.add(section("cover", "封面信息", true));
                sections.add(section("process", "质量计划明细", true));
                sections.add(section("change", "升版记录", false));
                sections.add(section("review", "评审意见", true));
                break;
        }
        return sections;
    }

    private JSONArray defaultNodes(BusinessFormKey businessForm)
    {
        // 各业务表单保留明确节点模板，避免前端硬编码流程业务语义。
        JSONArray nodes = new JSONArray();
        if (businessForm == BusinessFormKey.NUCLEAR_QUALITY_PLAN)
        {
            nodes.add(node("IMPORT_DISTRIBUTION", "导入分发", "填报", "监造工程师", WorkflowOperatorStrategy.DEPARTMENT,
                    array("cover", "process"), array("submit", "withdraw", "transfer", "communicate", "upload"), false, 0, "分发至工艺编制"));
            nodes.add(node("PROCESS_PREPARATION", "工艺编制", "填报", "制造厂接口人", WorkflowOperatorStrategy.ROLE,
                    array("cover", "process", "change"), array("submit", "withdraw", "transfer", "communicate", "upload"), false, 7, "分发至工艺内部编审核"));
            nodes.add(node("PROCESS_INTERNAL_REVIEW", "工艺内部编审核", "审批", "工艺工程师", WorkflowOperatorStrategy.DEPARTMENT,
                    array("review"), array("submit", "reject", "transfer", "communicate"), true, 3, "分发至工艺内部编批准"));
            nodes.add(node("PROCESS_INTERNAL_APPROVAL", "工艺内部编批准", "审批", "部门负责人", WorkflowOperatorStrategy.DEPARTMENT,
                    array("review"), array("submit", "reject", "transfer", "communicate"), true, 3, "分发至质控会签"));
            nodes.add(node("QUALITY_COUNTERSIGN", "质控会签", "审批", "质量主管", WorkflowOperatorStrategy.DEPARTMENT,
                    array("review"), array("submit", "reject", "transfer", "communicate"), true, 3, "提交"));
            nodes.add(node("COMPLETED", "完成", "结束", "系统", WorkflowOperatorStrategy.ROLE,
                    new JSONArray(), new JSONArray(), false, 0));
            return nodes;
        }
        if (businessForm == BusinessFormKey.WORK_CONTACT)
        {
            nodes.add(node("信息录入", "填报", "监造工程师", WorkflowOperatorStrategy.DEPARTMENT,
                    array("stage1_info"), array("submit", "withdraw", "transfer", "communicate", "upload", "cc"), false, 0, false, null, new JSONArray()));
            nodes.add(node("项目经理协调", "审批", "项目经理", WorkflowOperatorStrategy.ROLE,
                    array("stage2_pm"), array("submit", "reject", "transfer", "communicate", "cc"), true, 2, false, null, new JSONArray()));
            nodes.add(node("业务部门处理", "填报", "部门负责人", WorkflowOperatorStrategy.DEPARTMENT,
                    array("stage3_biz"), array("submit", "withdraw", "transfer", "communicate", "upload", "cc"), false, 5, false, null, new JSONArray()));
            nodes.add(node("审核", "审批", "监造工程师", WorkflowOperatorStrategy.DEPARTMENT,
                    array("stage4_audit"), array("submit", "reject", "communicate", "print", "cc", "close"), true, 3, false, null, new JSONArray()));
            nodes.add(node("COMPLETED", "完成", "结束", "系统", WorkflowOperatorStrategy.ROLE,
                    new JSONArray(), new JSONArray(), false, 0));
            return nodes;
        }
        if (businessForm == BusinessFormKey.QUALITY_RELEASE)
        {
            nodes.add(node("LOGISTICS_START", "物流发起", "填报", "物流部", WorkflowOperatorStrategy.DEPARTMENT,
                    array("logistics_basic"), array("submit", "withdraw", "transfer", "communicate", "upload", "cc"), false, 0));
            nodes.add(node("RELEASE_PREPARATION", "放行准备", "填报", "监造专员", WorkflowOperatorStrategy.DEPARTMENT,
                    array("prep_files"), array("submit", "withdraw", "transfer", "communicate", "upload", "cc"), false, 3));
            nodes.add(node("EXTERNAL_INSPECTION", "质量放行", "填报", "外检现场", WorkflowOperatorStrategy.ROLE,
                    array("external_files"), array("submit", "withdraw", "transfer", "communicate", "upload", "download"), false, 5));
            nodes.add(node("APPROVAL_RELEASE", "审批放行", "填报", "项目经理", WorkflowOperatorStrategy.ROLE,
                    array("approval_parallel"),
                    array("submit", "withdraw", "reject", "transfer", "communicate", "upload"), true, 3));
            nodes.add(node("APPROVAL_CONFIRM", "审批确认", "审批", "监造专员", WorkflowOperatorStrategy.ROLE,
                    array("monitor_approval"),
                    array("submit", "reject", "communicate", "print", "cc", "close"), true, 3));
            nodes.add(node("MONITOR_PREPARATION", "监装准备", "填报", "监造专员", WorkflowOperatorStrategy.DEPARTMENT,
                    array("monitor_preparation"), array("submit", "withdraw", "reject", "transfer", "communicate", "upload"), true, 3));
            nodes.add(node("MONITOR_RETURN", "监装执行", "填报", "外检现场", WorkflowOperatorStrategy.ROLE,
                    array("monitor_return"), array("submit", "withdraw", "reject", "transfer", "communicate", "upload", "download"), true, 5));
            nodes.add(node("MONITOR_APPROVAL_RELEASE", "监装审批放行", "填报", "项目经理", WorkflowOperatorStrategy.ROLE,
                    array("monitor_confirmation"),
                    array("submit", "withdraw", "reject", "transfer", "communicate", "upload"), true, 3));
            nodes.add(node("MONITOR_APPROVAL_CONFIRM", "监装审批确认", "审批", "监造专员", WorkflowOperatorStrategy.ROLE,
                    array("monitor_release_approval"),
                    array("submit", "reject", "withdraw", "rollback", "communicate", "close"), true, 3));
            nodes.add(node("COMPLETED", "完成", "结束", "系统", WorkflowOperatorStrategy.ROLE,
                    new JSONArray(), new JSONArray(), false, 0));
            return nodes;
        }
        if (businessForm == BusinessFormKey.RCA)
        {
            nodes.add(node("PROBLEM", "问题登记", "填报", "监造工程师", WorkflowOperatorStrategy.ROLE,
                    array("problem"), array("submit", "withdraw", "transfer", "communicate", "upload", "cc"), false, 0, "提交至组织原因分析"));
            JSONObject analysis = node("ANALYSIS", "组织原因分析", "填报", "监造专员", WorkflowOperatorStrategy.ROLE,
                    array("analysis"), array("submit", "withdraw", "transfer", "communicate", "upload", "cc"), false, 7, "提交至制定纠正方案");
            analysis.put("signMode", 1);
            nodes.add(analysis);
            JSONObject plan = node("MEASURE_PLAN", "制定纠正方案", "填报", "", WorkflowOperatorStrategy.ROLE,
                    array("measure_plan"), array("submit", "withdraw", "transfer", "communicate", "cc"), false, 0, "提交至纠正方案审批");
            plan.put("signMode", 0);
            nodes.add(plan);
            JSONObject approval = node("MEASURE_PLAN_APPROVAL", "纠正方案审批", "审批", "", WorkflowOperatorStrategy.ROLE,
                    array("measure_plan_approval"), array("submit", "reject", "transfer", "communicate", "cc"), true, 0, "通过");
            approval.put("signMode", 0);
            nodes.add(approval);
            JSONObject combined = node("DUTY_MEASURE", "纠正措施", "填报", "监造专员", WorkflowOperatorStrategy.ROLE,
                    array("duty_measure"), array("submit", "withdraw", "rollback", "transfer", "communicate", "cc"), false, 14, "提交至关闭验证");
            combined.put("signMode", 1);
            combined.put("rollbackRule", new JSONObject().fluentPut("range", "specified")
                    .fluentPut("targetNodeCode", "MEASURE_PLAN").fluentPut("resubmitMode", "normal"));
            nodes.add(combined);
            nodes.add(node("CLOSE_VERIFY", "关闭验证", "填报", "监造专员", WorkflowOperatorStrategy.ROLE,
                    array("close_verify"), array("submit", "reject", "communicate", "print", "cc", "close"), true, 3, "提交"));
            nodes.add(node("COMPLETED", "完成", "结束", "系统", WorkflowOperatorStrategy.ROLE, new JSONArray(), new JSONArray(), false, 0));
            return nodes;
        }
        if (businessForm.isWitnessNotice())
        {
            nodes.add(node("见证通知信息录入", "填报", "监造工程师", WorkflowOperatorStrategy.ROLE,
                    array("notice_entry"), array("submit", "withdraw", "transfer", "communicate", "upload"), false, 0, false, null, new JSONArray()));
            nodes.add(node("客户出席人员安排", "填报", "监造工程师", WorkflowOperatorStrategy.ROLE,
                    array("cust_attend"), array("submit", "withdraw", "transfer", "communicate", "cc"), false, 3, false, null, new JSONArray()));
            nodes.add(node("内部出席人员安排", "填报", "制造质控", WorkflowOperatorStrategy.ROLE,
                    array("int_attend"), array("submit", "withdraw", "transfer", "communicate", "cc"), false, 3, false, null, new JSONArray()));
            nodes.add(node("见证执行信息录入", "填报", "制造质控", WorkflowOperatorStrategy.ROLE,
                    array("exec_entry"), array("submit", "withdraw", "transfer", "communicate", "upload"), false, 5, false, null, new JSONArray()));
            nodes.add(node("审核关闭", "审批", "监造工程师", WorkflowOperatorStrategy.ROLE,
                    array("notice_close"), array("submit", "reject", "communicate", "print", "cc", "close"), true, 3, false, null, new JSONArray()));
            nodes.add(node("完成", "结束", "系统", WorkflowOperatorStrategy.ROLE, new JSONArray(), new JSONArray(), false, 0, false, null, new JSONArray()));
            return nodes;
        }
        if (businessForm == BusinessFormKey.INTERNAL_WITNESS_PLAN)
        {
            nodes.add(node("提交", "填报", "监造工程师", WorkflowOperatorStrategy.ROLE, array("plan_basic"), array("submit", "withdraw", "upload", "print"), false, 0, false, null, new JSONArray()));
            nodes.add(node("待发通知单", "审批", "监造工程师", WorkflowOperatorStrategy.ROLE, array("notice_ready"), array("submit", "reject", "rollback", "transfer", "cc", "communicate", "generateNotice"), true, 3, true, "node_completed", array("项目经理")));
            nodes.add(node("完成", "结束", "系统", WorkflowOperatorStrategy.ROLE, new JSONArray(), new JSONArray(), false, 0, false, null, new JSONArray()));
            return nodes;
        }
        if (businessForm == BusinessFormKey.CNNC_QUALITY_PLAN_CHANGE)
        {
            nodes.add(node("CHANGE_DRAFT", "变更申请编制", "填报", "供应商质量人员", WorkflowOperatorStrategy.ROLE,
                    array("change_apply"), array("submit", "withdraw", "transfer", "communicate", "upload"), false, 0, "提交至审核确认"));
            nodes.add(node("SUPPLIER_REVIEW", "审核确认", "审批", "供应商审核", WorkflowOperatorStrategy.ROLE,
                    array("supplier_review"), array("submit", "reject", "transfer", "communicate", "cc"), true, 3, "提交至批准确认"));
            nodes.add(node("SUPPLIER_APPROVAL", "批准确认", "审批", "供应商批准", WorkflowOperatorStrategy.ROLE,
                    array("supplier_approval"), array("submit", "reject", "transfer", "communicate", "cc"), true, 3, "提交至监造确认"));
            nodes.add(node("SUPERVISION_CONFIRM", "监造确认", "审批", "监造代表", WorkflowOperatorStrategy.ROLE,
                    array("supervision_confirm"), array("submit", "reject", "transfer", "communicate", "cc"), true, 3, "提交"));
            nodes.add(node("COMPLETED", "完成", "结束", "系统", WorkflowOperatorStrategy.ROLE,
                    new JSONArray(), new JSONArray(), false, 0));
            return nodes;
        }
        nodes.add(node("发起", "填报", "发起人", WorkflowOperatorStrategy.ROLE, array("basic"), array("submit", "withdraw"), false, 0, false, null, new JSONArray()));
        nodes.add(node("完成", "结束", "系统", WorkflowOperatorStrategy.ROLE, new JSONArray(), new JSONArray(), false, 0, false, null, new JSONArray()));
        return nodes;
    }

    private JSONObject node(String nodeCode, String name, String type, String role, WorkflowOperatorStrategy operatorStrategy,
            JSONArray sectionKeys, JSONArray actions, boolean allowReject, int deadlineDays)
    {
        return node(nodeCode, name, type, role, operatorStrategy, sectionKeys, actions, allowReject, deadlineDays, "");
    }

    private JSONObject node(String nodeCode, String name, String type, String role, WorkflowOperatorStrategy operatorStrategy,
            JSONArray sectionKeys, JSONArray actions, boolean allowReject, int deadlineDays, String submitButtonText)
    {
        JSONObject node = node(name, type, role, operatorStrategy, sectionKeys, actions,
                allowReject, deadlineDays, false, null, new JSONArray());
        node.put("nodeCode", nodeCode);
        node.put("submitButtonText", StringUtils.defaultString(trim(submitButtonText)));
        return node;
    }

    private JSONObject section(String key, String name, boolean required)
    {
        JSONObject section = new JSONObject();
        section.put("key", key);
        section.put("name", name);
        section.put("required", required);
        return section;
    }

    private JSONObject node(String name, String type, String role, WorkflowOperatorStrategy operatorStrategy, JSONArray sectionKeys,
            JSONArray actions, boolean allowReject, int deadlineDays, boolean ccEnabled, String ccTiming, JSONArray ccTargets)
    {
        JSONObject node = new JSONObject();
        node.put("name", name);
        node.put("type", defaultNodeType(type).getCode());
        node.put("role", role);
        node.put("operatorStrategy", operatorStrategy.getCode());
        node.put("sectionKeys", sectionKeys);
        node.put("actions", actions);
        node.put("allowReject", allowReject);
        node.put("deadlineDays", deadlineDays);
        if (ccEnabled)
        {
            node.put("ccEnabled", true);
            node.put("ccTiming", ccTiming);
            node.put("ccTargets", ccTargets);
        }
        return node;
    }

    /**
     * 解析服务端默认模板使用的节点类型展示值。
     * 输入：默认模板内部的节点类型标签或数值编码。
     * 输出：统一节点类型枚举。
     * 约束：仅兼容服务端模板，外部配置 JSON 仍由 normalizeNodeType 强制转换为数值编码。
     */
    private WorkflowNodeType defaultNodeType(String type)
    {
        String value = trim(type);
        for (WorkflowNodeType candidate : WorkflowNodeType.values())
        {
            if (candidate.getLabel().equals(value))
            {
                return candidate;
            }
        }
        return WorkflowNodeType.fromValue(value);
    }

    private JSONArray array(Object... values)
    {
        JSONArray array = new JSONArray();
        for (Object value : values)
        {
            array.add(value);
        }
        return array;
    }

    private void normalizeQuery(SysWorkflowConfig workflowConfig)
    {
        if (workflowConfig == null)
        {
            return;
        }
        workflowConfig.setFlowCode(trimToNull(workflowConfig.getFlowCode()));
        workflowConfig.setFlowName(trimToNull(workflowConfig.getFlowName()));
        workflowConfig.setVersion(trimToNull(workflowConfig.getVersion()));
        workflowConfig.setStatus(trimToNull(workflowConfig.getStatus()));
        workflowConfig.setFilter(trimToNull(workflowConfig.getFilter()));
    }

    private void normalize(SysWorkflowConfig workflowConfig)
    {
        workflowConfig.setFlowCode(trim(workflowConfig.getFlowCode()));
        workflowConfig.setFlowName(trim(workflowConfig.getFlowName()));
        BusinessFormKey businessForm = workflowConfig.getFormKey() == null
                ? com.liangyu.system.service.BusinessFormMenuService.resolveForm(workflowConfig.getFormType())
                : BusinessFormKey.fromCode(workflowConfig.getFormKey());
        if (businessForm != null)
        {
            workflowConfig.setFormKey(businessForm.code());
            workflowConfig.setFormType(com.liangyu.system.service.BusinessFormMenuService.resolve(businessForm));
            workflowConfig.setFormTypeName(businessForm.formName());
        }
        workflowConfig.setVersion(trim(workflowConfig.getVersion()));
        workflowConfig.setManagerUserName(StringUtils.defaultString(trim(workflowConfig.getManagerUserName())));
        workflowConfig.setStatus(STATUS_DISABLED.equals(workflowConfig.getStatus()) ? STATUS_DISABLED : STATUS_ENABLED);
        String configJson = normalizeConfigJson(trim(workflowConfig.getConfigJson()), businessForm);
        if (businessForm == BusinessFormKey.CNNC_QUALITY_PLAN_CHANGE)
        {
            configJson = JSON.toJSONString(removeCnncPrepareNode(parseConfigJson(configJson)));
        }
        workflowConfig.setConfigJson(configJson);
    }

    private String normalizeConfigJson(String configJson, BusinessFormKey businessForm)
    {
        // 保存和发布共用同一归一化入口，避免前端不同操作产生两种 JSON 契约。
        if (StringUtils.isEmpty(configJson))
        {
            return "";
        }
        JSONObject config = parseConfigJson(configJson);
        JSONArray nodes = config.getJSONArray("nodes");
        if (nodes != null)
        {
            boolean firstNonEndNodeSeen = false;
            for (int i = 0; i < nodes.size(); i++)
            {
                JSONObject node = nodes.getJSONObject(i);
                upgradeLegacyPostConfigs(JSONArray.of(node));
                normalizeNodeType(node, i + 1);
                normalizeNodeIdentity(node, i);
                if (node.containsKey("supplementUserIds"))
                {
                    try
                    {
                        JSONArray ids = node.getJSONArray("supplementUserIds");
                        if (ids == null) throw new IllegalArgumentException();
                        node.put("supplementUserIds", new JSONArray(ids.toJavaList(Long.class)));
                    }
                    catch (RuntimeException exception)
                    {
                        throw new ServiceException("意见及附件填写人必须为有效的人员ID列表");
                    }
                }
                normalizeSubmitButtonText(node);
                boolean firstNonEndNode = !isEndNode(trim(node.getString("type"))) && !firstNonEndNodeSeen;
                normalizeNodeActions(node, firstNonEndNode, businessForm);
                normalizeNodeOperatorConfig(node, firstNonEndNode);
                if (businessForm.isWitnessNotice() && node.getJSONArray("sectionKeys") != null
                        && node.getJSONArray("sectionKeys").contains("cust_attend"))
                {
                    JSONArray ids = node.getJSONArray("witnessAlternateUserIds");
                    node.put("witnessAlternateUserIds", ids == null ? new JSONArray() : ids);
                    node.put("signMode", WorkflowSignMode.OR_SIGN.getCode());
                    node.put("operatorStrategy", OPERATOR_STRATEGY_ROLE);
                    node.put("ccEnabled", false);
                    node.remove("ccTargetIds");
                    node.remove("ccPostIds");
                    node.remove("ccPostKeys");
                    node.remove("ccPosts");
                    JSONArray actions = node.getJSONArray("actions");
                    if (actions != null) actions.remove("cc");
                }
                else node.remove("witnessAlternateUserIds");
                if (!isEndNode(trim(node.getString("type"))))
                {
                    firstNonEndNodeSeen = true;
                }
                normalizeCcTiming(node, i + 1);
            }
        }
        return JSON.toJSONString(config);
    }

    private void normalizeNodeType(JSONObject node, int index)
    {
        try
        {
            node.put("type", WorkflowNodeType.fromValue(node.get("type")).getCode());
        }
        catch (IllegalArgumentException e)
        {
            throw new ServiceException("第" + index + "个节点类型不正确");
        }
    }

    private void normalizeNodeIdentity(JSONObject node, int index)
    {
        String nodeCode = trim(node.getString("nodeCode"));
        node.put("nodeCode", StringUtils.isEmpty(nodeCode) ? "NODE_" + (index + 1) : nodeCode);
        if (isEndNode(trim(node.getString("type"))))
        {
            node.remove("signMode");
            return;
        }
        Integer signMode = node.getInteger("signMode");
        if (signMode == null)
        {
            // 缺失值必须保留到发布校验，不能在规范化阶段静默改成或签。
            return;
        }
        if (!WorkflowSignMode.isValid(signMode))
        {
            throw new ServiceException("第" + (index + 1) + "个节点模式不正确");
        }
        node.put("signMode", signMode);
    }

    private void normalizeNodeActions(JSONObject node, boolean firstNonEndNode, BusinessFormKey businessForm)
    {
        String type = trim(node.getString("type"));
        if (isEndNode(type))
        {
            node.put("actions", new JSONArray());
            node.put("allowReject", false);
            node.put("role", "系统");
            node.remove("operatorStrategy");
            node.remove("operatorUsers");
            node.remove("operatorUserIds");
            node.remove("operatorRules");
            node.remove("operatorConfigs");
            node.remove("ccEnabled");
            node.remove("ccTiming");
            node.remove("ccTargets");
            node.remove("ccTargetIds");
            node.remove("ccPostIds");
            node.remove("ccPostKeys");
            node.remove("ccPosts");
            node.remove("submitButtonText");
            return;
        }
        JSONArray source = node.getJSONArray("actions");
        Set<String> unique = new LinkedHashSet<>();
        if (source != null)
        {
            for (int i = 0; i < source.size(); i++)
            {
                String action = trim(source.getString(i));
                if (!StringUtils.isEmpty(action) && WorkflowAction.isAllowedInConfig(action))
                {
                    unique.add(action);
                }
            }
        }
        boolean ccEnabled = isEnabled(node.get("ccEnabled")) || unique.contains(WorkflowAction.CC.getCode());
        if (ccEnabled)
        {
            unique.add(WorkflowAction.CC.getCode());
        }
        else
        {
            unique.remove(WorkflowAction.CC.getCode());
        }
        if (firstNonEndNode)
        {
            unique.remove(WorkflowAction.REJECT.getCode());
            unique.remove(WorkflowAction.ROLLBACK.getCode());
            node.remove("rollbackRule");
            node.put("allowReject", false);
        }
        if (isInternalWitnessNoticeReadyNode(node, businessForm))
        {
            // 厂内见证计划“待发通知单”待办创建通知单后，会以该动作推进来源计划流程快照。
            unique.add(WorkflowAction.GENERATE_NOTICE.getCode());
        }
        JSONArray actions = new JSONArray();
        actions.addAll(unique);
        node.put("actions", actions);
        node.put("allowReject", unique.contains(WorkflowAction.REJECT.getCode()));
        node.put("ccEnabled", ccEnabled);
        if (!ccEnabled)
        {
            node.put("ccTiming", "");
            node.put("ccTargets", new JSONArray());
            node.put("ccTargetIds", new JSONArray());
            node.remove("ccPostIds");
            node.put("ccPostKeys", new JSONArray());
            node.put("ccPosts", new JSONArray());
        }
    }

    /** 判断当前节点是否是厂内见证计划创建见证通知单的固定流程节点。 */
    private boolean isInternalWitnessNoticeReadyNode(JSONObject node, BusinessFormKey businessForm)
    {
        if (businessForm != BusinessFormKey.INTERNAL_WITNESS_PLAN)
        {
            return false;
        }
        if ("待发通知单".equals(trim(node.getString("name"))))
        {
            return true;
        }
        JSONArray sectionKeys = node.getJSONArray("sectionKeys");
        return sectionKeys != null && sectionKeys.contains("notice_ready");
    }

    private void normalizeNodeOperatorConfig(JSONObject node, boolean firstNonEndNode)
    {
        // 运行契约只保存当前激活办理人策略；前端未保存的切换缓存不能进入快照。
        if (isEndNode(trim(node.getString("type"))))
        {
            return;
        }
        WorkflowOperatorStrategy strategyValue = node.get("operatorStrategy") == null
                ? (firstNonEndNode ? WorkflowOperatorStrategy.ALL : WorkflowOperatorStrategy.ROLE)
                : WorkflowOperatorStrategy.fromValue(node.get("operatorStrategy"));
        String strategy = strategyValue.key();
        JSONObject operatorConfigs = normalizeOperatorConfigs(node, strategy);
        node.put("operatorStrategy", strategyValue.getCode());
        node.remove("operatorUsers");
        node.remove("operatorUserIds");
        node.remove("operatorRules");
        node.put("operatorConfigs", operatorConfigs);
    }

    private JSONObject normalizeOperatorConfigs(JSONObject node, String currentStrategy)
    {
        JSONObject configs = new JSONObject();
        JSONObject source = node.getJSONObject("operatorConfigs");
        if (OPERATOR_STRATEGY_POST.equals(currentStrategy))
        {
            // 按岗位只保存“部门 + 岗位名”分组键和名称快照，人员在流程发起时解析。
            JSONObject saved = WorkflowOperatorStrategy.POST.configuration(source, node.get("operatorStrategy"));
            WorkflowPostGroupSupport.upgradeLegacyIds(workflowPostMapper, saved, "postKeys", "postIds", "posts");
            JSONObject post = new JSONObject();
            post.put("postKeys", copyArray(saved == null ? null : saved.getJSONArray("postKeys")));
            post.put("posts", copyArray(saved == null ? null : saved.getJSONArray("posts")));
            configs.put(currentStrategy, post);
            return configs;
        }
        if (!isOperatorSelectionStrategy(currentStrategy))
        {
            return configs;
        }
        JSONObject current = WorkflowOperatorStrategy.fromValue(currentStrategy).configuration(source, node.get("operatorStrategy"));
        if (current == null)
        {
            current = new JSONObject();
            current.put("role", trim(node.getString("role")));
            if (node.get("roleId") != null)
            {
                current.put("roleId", node.get("roleId"));
            }
            current.put("operatorUsers", copyArray(node.getJSONArray("operatorUsers")));
            current.put("operatorUserIds", copyArray(node.getJSONArray("operatorUserIds")));
            current.put("operatorRules", copyArray(getOperatorRules(node)));
        }
        configs.put(currentStrategy, normalizeOperatorConfig(currentStrategy, current));
        return configs;
    }

    private JSONObject normalizeOperatorConfig(String strategy, JSONObject config)
    {
        JSONObject normalized = new JSONObject();
        normalized.put("role", trim(config.getString("role")));
        if (config.get("roleId") != null)
        {
            normalized.put("roleId", config.get("roleId"));
        }
        if (OPERATOR_STRATEGY_ROLE.equals(strategy))
        {
            normalized.put("operatorUsers", copyArray(config.getJSONArray("operatorUsers")));
            normalized.put("operatorUserIds", copyArray(config.getJSONArray("operatorUserIds")));
            normalized.put("operatorRules", new JSONArray());
        }
        else
        {
            normalized.put("operatorUsers", new JSONArray());
            normalized.put("operatorUserIds", new JSONArray());
            normalized.put("operatorRules", OPERATOR_STRATEGY_INITIATOR_DEPARTMENT_ASSIGNEE.equals(strategy)
                    ? copyArray(getOperatorRules(config)) : normalizeOperatorRules(getOperatorRules(config)));
            // 规则策略只使用规则行的角色，兼容清理旧配置误带的节点展示角色引用。
            normalized.put("role", "");
            normalized.remove("roleId");
            if (isSimpleOperatorRuleStrategy(strategy))
            {
                for (int i = 0; i < normalized.getJSONArray("operatorRules").size(); i++)
                {
                    JSONObject rule = normalized.getJSONArray("operatorRules").getJSONObject(i);
                    rule.remove("role");
                    rule.remove("roleId");
                }
            }
        }
        return normalized;
    }

    private boolean isOperatorSelectionStrategy(String strategy)
    {
        return SPECIFIED_OPERATOR_STRATEGIES.contains(strategy) || isSimpleOperatorRuleStrategy(strategy);
    }

    private boolean isSimpleOperatorRuleStrategy(String strategy)
    {
        return OPERATOR_STRATEGY_INITIATOR_DEPARTMENT_ASSIGNEE.equals(strategy);
    }

    private JSONArray normalizeOperatorRules(JSONArray rules)
    {
        JSONArray normalized = new JSONArray();
        if (rules == null)
        {
            return normalized;
        }
        for (int i = 0; i < rules.size(); i++)
        {
            JSONObject rule = rules.getJSONObject(i);
            if (hasOperatorRuleValue(rule))
            {
                normalized.add(rule);
            }
        }
        return normalized;
    }

    private boolean hasOperatorRuleValue(JSONObject rule)
    {
        return rule != null && (!StringUtils.isEmpty(trim(rule.getString("scope"))) || rule.get("scopeId") != null
                || !StringUtils.isEmpty(trim(rule.getString("role"))) || rule.get("roleId") != null
                || hasEffectiveValue(rule.getJSONArray("staff")) || hasEffectiveValue(rule.getJSONArray("staffIds")));
    }

    private JSONArray copyArray(JSONArray source)
    {
        JSONArray array = new JSONArray();
        if (source != null)
        {
            array.addAll(source);
        }
        return array;
    }

    private void normalizeCcTiming(JSONObject node, int index)
    {
        Object ccEnabled = node.get("ccEnabled");
        String timing = trim(node.getString("ccTiming"));
        if (isEnabled(ccEnabled) || !StringUtils.isEmpty(timing))
        {
            String code = WorkflowCcTiming.codeOf(StringUtils.isEmpty(timing) ? defaultCcTiming(node.getString("type")) : timing);
            if (code == null)
            {
                throw new ServiceException("第" + index + "个节点抄送触发时机不合法：" + timing);
            }
            node.put("ccTiming", code);
        }
    }

    private String defaultCcTiming(String type)
    {
        return "抄送".equals(trim(type)) ? "node_entered" : "node_completed";
    }

    private void validateBase(SysWorkflowConfig workflowConfig)
    {
        if (!FLOW_CODE_PATTERN.matcher(StringUtils.defaultString(workflowConfig.getFlowCode())).matches())
        {
            throw new ServiceException("流程编码必须为大写字母开头的3-32位标识");
        }
        if (StringUtils.isEmpty(workflowConfig.getFlowName()))
        {
            throw new ServiceException("流程名称不能为空");
        }
        if (workflowConfig.getFormKey() == null || BusinessFormKey.fromCode(workflowConfig.getFormKey()) == null)
        {
            throw new ServiceException("关联表单不能为空");
        }
        SysWorkflowConfig sameCode = workflowConfigMapper.selectWorkflowConfigByFlowCode(workflowConfig.getFlowCode());
        if (sameCode != null && !sameId(sameCode.getConfigId(), workflowConfig.getConfigId()))
        {
            throw new ServiceException("流程编码已存在");
        }
        if (STATUS_ENABLED.equals(workflowConfig.getStatus()))
        {
            checkEnabledConflict(workflowConfig);
        }
    }

    private void validateConfigJson(String configJson, Integer formKey)
    {
        // 固定业务流程先校验节点契约，再执行通用节点结构校验。
        if (StringUtils.isEmpty(configJson))
        {
            throw new ServiceException("流程配置不能为空");
        }
        JSONObject config;
        try
        {
            config = JSON.parseObject(configJson);
        }
        catch (Exception e)
        {
            throw new ServiceException("流程配置格式不正确");
        }
        JSONArray nodes = config.getJSONArray("nodes");
        if (nodes == null || nodes.isEmpty())
        {
            throw new ServiceException("请至少配置一个流程节点");
        }
        if (BusinessFormKey.NUCLEAR_QUALITY_PLAN.code().equals(formKey))
        {
            validateNuclearQualityPlanNodes(nodes);
        }
        if (BusinessFormKey.CNNC_QUALITY_PLAN_CHANGE.code().equals(formKey))
        {
            validateCnncQualityPlanChangeNodes(nodes);
        }
        if (BusinessFormKey.WORK_CONTACT.code().equals(formKey))
        {
            validateWorkContactNodes(nodes);
        }
        if (BusinessFormKey.QUALITY_RELEASE.code().equals(formKey))
        {
            validateQualityMonitorReleaseNodes(nodes);
        }
        if (BusinessFormKey.RCA.code().equals(formKey))
        {
            validateRcaNodes(config, nodes);
        }
        validateSections(config, nodes);
        Set<String> nodeCodes = new LinkedHashSet<>();
        boolean firstNonEndNodeSeen = false;
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            String nodeCode = trim(node.getString("nodeCode"));
            if (!NODE_CODE_PATTERN.matcher(StringUtils.defaultString(nodeCode)).matches())
            {
                throw new ServiceException("第" + (i + 1) + "个节点编码格式不正确");
            }
            if (!nodeCodes.add(nodeCode))
            {
                throw new ServiceException("流程节点编码不能重复：" + nodeCode);
            }
            boolean firstNonEndNode = !isEndNode(trim(node.getString("type"))) && !firstNonEndNodeSeen;
            validateNode(node, i + 1, firstNonEndNode, formKey);
            if (firstNonEndNode)
            {
                firstNonEndNodeSeen = true;
            }
        }
    }

    private void validateSections(JSONObject config, JSONArray nodes)
    {
        // 必填区块必须且只能由有效流程节点承接，防止业务内容永远无法办理。
        JSONArray sections = config.getJSONArray("sections");
        if (sections == null || sections.isEmpty())
        {
            return;
        }
        Set<String> sectionKeys = new LinkedHashSet<>();
        Map<String, String> sectionNames = new LinkedHashMap<>();
        Set<String> requiredKeys = new LinkedHashSet<>();
        Set<String> assignedKeys = new LinkedHashSet<>();
        for (int i = 0; i < sections.size(); i++)
        {
            JSONObject section = sections.getJSONObject(i);
            String key = trim(section.getString("key"));
            if (StringUtils.isEmpty(key))
            {
                continue;
            }
            sectionKeys.add(key);
            sectionNames.put(key, StringUtils.isEmpty(trim(section.getString("name"))) ? key : trim(section.getString("name")));
            if (!Boolean.FALSE.equals(section.getBoolean("required")))
            {
                requiredKeys.add(key);
            }
        }
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            JSONArray keys = node.getJSONArray("sectionKeys");
            if (keys == null || isEndNode(trim(node.getString("type"))))
            {
                continue;
            }
            for (int j = 0; j < keys.size(); j++)
            {
                String key = trim(keys.getString(j));
                if (StringUtils.isEmpty(key))
                {
                    continue;
                }
                if (!sectionKeys.contains(key))
                {
                    throw new ServiceException("第" + (i + 1) + "个节点关联区块不存在：" + key);
                }
                assignedKeys.add(key);
            }
        }
        for (String key : requiredKeys)
        {
            if (!assignedKeys.contains(key))
            {
                throw new ServiceException("必填区块「" + sectionNames.get(key) + "」未分配到流程节点");
            }
        }
    }

    private void validateConfigActions(String configJson)
    {
        if (StringUtils.isEmpty(configJson))
        {
            return;
        }
        JSONObject config;
        try
        {
            config = JSON.parseObject(configJson);
        }
        catch (Exception e)
        {
            throw new ServiceException("流程配置格式不正确");
        }
        JSONArray nodes = config.getJSONArray("nodes");
        if (nodes == null)
        {
            return;
        }
        boolean firstNonEndNodeSeen = false;
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            JSONArray actions = node.getJSONArray("actions");
            boolean firstNonEndNode = !isEndNode(trim(node.getString("type"))) && !firstNonEndNodeSeen;
            validateRequiredActions(node, i + 1, firstNonEndNode);
            if (actions != null && !actions.isEmpty())
            {
                validateActions(actions, i + 1);
            }
            validateRollbackRule(nodes, i);
            if (firstNonEndNode)
            {
                firstNonEndNodeSeen = true;
            }
        }
    }

    private void validateSupplementUsers(JSONObject node, Integer formKey)
    {
        if (!node.containsKey("supplementUserIds")) return;
        if (!BusinessFormKey.isWitnessNotice(formKey)
                || node.getJSONArray("sectionKeys") == null
                || !node.getJSONArray("sectionKeys").contains("cust_attend"))
            throw new ServiceException("意见及附件填写人只能配置在见证通知客户出席节点");
        JSONArray users = node.getJSONArray("supplementUserIds");
        if (users == null) throw new ServiceException("意见及附件填写人必须为人员列表");
        List<Long> ids = users.toJavaList(Long.class);
        if (ids.stream().anyMatch(id -> id == null || id <= 0) || new LinkedHashSet<>(ids).size() != ids.size())
            throw new ServiceException("意见及附件填写人ID无效或重复");
        validateUserIds(ids, "意见及附件填写人不存在或已停用，请重新选择");
        node.put("supplementUserIds", new JSONArray(ids));
    }

    private void validateNode(JSONObject node, int index, boolean firstNonEndNode, Integer formKey)
    {
        // 结束节点禁止人工办理配置；普通节点必须具备动作和明确用户ID。
        String name = trim(node.getString("name"));
        String type = trim(node.getString("type"));
        if (StringUtils.isEmpty(name))
        {
            throw new ServiceException("第" + index + "个节点名称不能为空");
        }
        if (StringUtils.isEmpty(type))
        {
            throw new ServiceException("第" + index + "个节点类型不能为空");
        }
        validateDeadlineDays(node, index);
        validateSupplementUsers(node, formKey);
        if (isEndNode(type))
        {
            JSONArray actions = node.getJSONArray("actions");
            String role = trim(node.getString("role"));
            if ((actions != null && !actions.isEmpty()) || (!StringUtils.isEmpty(role) && !"系统".equals(role)))
            {
                throw new ServiceException("结束节点不配置人工办理人或动作");
            }
            return;
        }
        Integer signMode = node.getInteger("signMode");
        if (!WorkflowSignMode.isValid(signMode))
        {
            throw new ServiceException("第" + index + "个节点必须明确配置或签或会签模式");
        }
        String strategy = StringUtils.defaultIfEmpty(trim(node.getString("operatorStrategy")),
                firstNonEndNode ? OPERATOR_STRATEGY_ALL : OPERATOR_STRATEGY_ROLE);
        validateOperatorStrategy(strategy, index);
        if (firstNonEndNode && (OPERATOR_STRATEGY_INITIATOR.equals(strategy)
                || OPERATOR_STRATEGY_INITIATOR_DEPARTMENT_ASSIGNEE.equals(strategy)
                || OPERATOR_STRATEGY_PREVIOUS_NODE_SPECIFIED.equals(strategy)
                || OPERATOR_STRATEGY_POST.equals(strategy)))
        {
            throw new ServiceException("第" + index + "个节点为首个办理节点，不能选择该办理人策略");
        }
        if (!firstNonEndNode && OPERATOR_STRATEGY_ALL.equals(strategy))
        {
            throw new ServiceException("第" + index + "个节点不是首个办理节点，不能选择所有人");
        }
        if (BusinessFormKey.INTERNAL_WITNESS_PLAN.code().equals(formKey)
                && OPERATOR_STRATEGY_PREVIOUS_NODE_SPECIFIED.equals(strategy))
        {
            throw new ServiceException("厂内见证计划不支持由上一节点指定办理人");
        }
        JSONArray actions = node.getJSONArray("actions");
        validateRequiredActions(node, index, firstNonEndNode);
        if (!hasEffectiveValue(actions))
        {
            throw new ServiceException("第" + index + "个节点动作不能为空");
        }
        validateActions(actions, index);
        if ((WorkflowNodeType.FILL.getCode() == Integer.parseInt(type)
                || WorkflowNodeType.APPROVAL.getCode() == Integer.parseInt(type)) && isEnabled(node.get("ccEnabled")))
        {
            validateCcTargets(node, index);
        }
        validateRollbackRuleInNode(node, index, null);
        validateAllAssigneeMode(formKey, strategy, index);
        if (BusinessFormKey.isWitnessNotice(formKey) && node.containsKey("witnessAlternateUserIds"))
        {
            List<Long> ids = node.getJSONArray("witnessAlternateUserIds").toJavaList(Long.class);
            if (BusinessFormKey.SUPPLIER_WITNESS_NOTICE.code().equals(formKey) && ids.isEmpty())
                throw new ServiceException("请配置供方客户出席节点的预设办理人员；供方不读取监造协议负责人");
            if (ids.stream().anyMatch(id -> id == null || id <= 0) || new LinkedHashSet<>(ids).size() != ids.size())
                throw new ServiceException("客户出席节点预设人员ID无效或重复");
            validateUserIds(ids, "客户出席节点预设人员不存在或已停用，请重新选择");
            return;
        }
        if (requiresExplicitAssignee(strategy) && !hasCompleteOperatorRule(node, strategy))
        {
            throw new ServiceException("第" + index + "个节点办理人规则不完整");
        }
        if (requiresExplicitAssignee(strategy))
        {
            validateAssigneeIds(node, index);
        }
    }

    private void validateAllAssigneeMode(Integer formKey, String strategy, int index)
    {
        if (!OPERATOR_STRATEGY_ALL.equals(strategy))
        {
            return;
        }
        // 首节点所有人按对应菜单新增权限实时核验发起资格，发布时只校验业务菜单映射。
        BusinessFormKey form = BusinessFormKey.fromCode(formKey);
        if (form == null || com.liangyu.system.service.BusinessFormMenuService.resolve(form) == null)
        {
            throw new ServiceException("第" + index + "个节点未配置可用业务菜单，不能选择所有人办理");
        }
    }

    private void validateOperatorStrategy(String strategy, int index)
    {
        if (!OPERATOR_STRATEGY_ALL.equals(strategy) && !OPERATOR_STRATEGY_INITIATOR.equals(strategy)
                && !OPERATOR_STRATEGY_INITIATOR_DEPARTMENT_ASSIGNEE.equals(strategy)
                && !OPERATOR_STRATEGY_PREVIOUS_NODE_SPECIFIED.equals(strategy)
                && !OPERATOR_STRATEGY_POST.equals(strategy)
                && !SPECIFIED_OPERATOR_STRATEGIES.contains(strategy))
        {
            throw new ServiceException("第" + index + "个节点办理人类型不合法：" + strategy);
        }
    }

    private boolean requiresExplicitAssignee(String strategy)
    {
        return !OPERATOR_STRATEGY_ALL.equals(strategy) && !OPERATOR_STRATEGY_INITIATOR.equals(strategy)
                && !OPERATOR_STRATEGY_PREVIOUS_NODE_SPECIFIED.equals(strategy);
    }

    private boolean hasCompleteOperatorRule(JSONObject node, String strategy)
    {
        JSONObject config = activeOperatorConfig(node);
        if (OPERATOR_STRATEGY_POST.equals(strategy))
        {
            return hasEffectiveValue(config.getJSONArray("postKeys"));
        }
        if (isSimpleOperatorRuleStrategy(strategy))
        {
            JSONArray rules = getOperatorRules(config);
            if (rules == null || rules.isEmpty())
            {
                return false;
            }
            for (int i = 0; i < rules.size(); i++)
            {
                JSONObject rule = rules.getJSONObject(i);
                if (!hasScopeValue(strategy, rule) || !hasEffectiveValue(rule.getJSONArray("staffIds")))
                {
                    return false;
                }
            }
            return true;
        }
        return hasOperatorAssignee(config);
    }

    private boolean hasScopeValue(String strategy, JSONObject rule)
    {
        if (rule == null)
        {
            return false;
        }
        if (OPERATOR_STRATEGY_INITIATOR_DEPARTMENT_ASSIGNEE.equals(strategy))
        {
            return toPositiveLong(rule.get("scopeId")) != null;
        }
        return true;
    }

    private List<String> actionCodes(JSONArray actions)
    {
        List<String> values = new ArrayList<>();
        if (actions == null)
        {
            return values;
        }
        for (int i = 0; i < actions.size(); i++)
        {
            String action = trim(actions.getString(i));
            if (!StringUtils.isEmpty(action) && !"cc".equals(action))
            {
                values.add(action);
            }
        }
        return values;
    }

    private void validateDeadlineDays(JSONObject node, int index)
    {
        Integer deadlineDays = node.getInteger("deadlineDays");
        if (deadlineDays != null && (deadlineDays < 0 || deadlineDays > 99))
        {
            throw new ServiceException("第" + index + "个节点办理期限必须在0-99天之间");
        }
    }

    private boolean hasEffectiveValue(JSONArray values)
    {
        if (values == null || values.isEmpty())
        {
            return false;
        }
        for (int i = 0; i < values.size(); i++)
        {
            if (!StringUtils.isEmpty(trim(values.getString(i))))
            {
                return true;
            }
        }
        return false;
    }

    private void validateActions(JSONArray actions, int nodeIndex)
    {
        for (int i = 0; i < actions.size(); i++)
        {
            String action = trim(actions.getString(i));
            if (StringUtils.isEmpty(action) || !WorkflowAction.isAllowedInConfig(action))
            {
                throw new ServiceException("第" + nodeIndex + "个节点动作不合法：" + action);
            }
        }
    }

    private void validateRequiredActions(JSONObject node, int nodeIndex, boolean firstNonEndNode)
    {
        // 保存和发布都必须显式校验必选动作，防止绕过前端写入坏配置。
        String type = trim(node.getString("type"));
        if (isEndNode(type))
        {
            return;
        }
        JSONArray actions = node.getJSONArray("actions");
        if (!containsAction(actions, WorkflowAction.SUBMIT.getCode()))
        {
            throw new ServiceException("第" + nodeIndex + "个节点必须勾选提交");
        }
        if (firstNonEndNode && containsAction(actions, WorkflowAction.ROLLBACK.getCode()))
        {
            throw new ServiceException("第" + nodeIndex + "个节点为首个办理节点，不能配置回退");
        }
        if (firstNonEndNode && containsAction(actions, WorkflowAction.REJECT.getCode()))
        {
            throw new ServiceException("第" + nodeIndex + "个节点为首个办理节点，不能配置驳回");
        }
    }

    private boolean containsAction(JSONArray actions, String expected)
    {
        if (actions == null)
        {
            return false;
        }
        for (int i = 0; i < actions.size(); i++)
        {
            if (expected.equals(trim(actions.getString(i))))
            {
                return true;
            }
        }
        return false;
    }

    private boolean isApprovalNode(String type)
    {
        try
        {
            return WorkflowNodeType.APPROVAL == WorkflowNodeType.fromValue(type);
        }
        catch (IllegalArgumentException e)
        {
            return false;
        }
    }

    private JSONObject parseConfigJson(String configJson)
    {
        try
        {
            return JSON.parseObject(configJson);
        }
        catch (Exception e)
        {
            throw new ServiceException("流程配置格式不正确");
        }
    }

    private boolean isEnabled(Object value)
    {
        String text = trim(String.valueOf(value));
        return Boolean.TRUE.equals(value) || "true".equalsIgnoreCase(text) || "1".equals(text);
    }

    private boolean hasOperatorRule(JSONObject node)
    {
        for (JSONObject config : orderedOperatorConfigs(node))
        {
            if (hasOperatorAssignee(config))
            {
                return true;
            }
        }
        return false;
    }

    private boolean hasOperatorAssignee(JSONObject config)
    {
        if (hasEffectiveValue(config.getJSONArray("operatorUserIds")))
        {
            return true;
        }
        JSONArray rules = getOperatorRules(config);
        if (rules == null)
        {
            return false;
        }
        for (int i = 0; i < rules.size(); i++)
        {
            JSONObject rule = rules.getJSONObject(i);
            if (hasEffectiveValue(rule.getJSONArray("staffIds")))
            {
                return true;
            }
        }
        return false;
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

    private void validateAssigneeIds(JSONObject node, int index)
    {
        // 发布后的最终办理人只认显式用户ID，角色和部门仅用于配置时筛选。
        String strategy = StringUtils.defaultIfEmpty(trim(node.getString("operatorStrategy")), OPERATOR_STRATEGY_ROLE);
        for (JSONObject config : orderedOperatorConfigs(node))
        {
            if (OPERATOR_STRATEGY_POST.equals(strategy))
            {
                validatePostKeys(config.get("postKeys"), "第" + index + "个节点办理岗位");
                continue;
            }
            if (OPERATOR_STRATEGY_INITIATOR_DEPARTMENT_ASSIGNEE.equals(strategy))
            {
                validateInitiatorDepartmentRules(config, index);
            }
            else
            {
                validateOperatorConfigIds(config, index);
            }
            validateDistinctOperatorAssignees(config, index);
        }
        if (WorkflowNodeType.CC.getCode() == node.getIntValue("type") && isEnabled(node.get("ccEnabled")))
        {
            validateUserIds(toLongList(node.getJSONArray("ccTargetIds")), "第" + index + "个节点抄送对象无效");
        }
    }

    /**
     * 抄送可同时配置具体人员和岗位，至少一项；人员必须使用原始数组中的稳定 ID，
     * 通用 toLongList 会丢弃非法项，不能用于输入校验。
     */
    private void validateCcTargets(JSONObject node, int index)
    {
        Object raw = node.get("ccTargetIds");
        Object rawPosts = node.get("ccPostKeys");
        boolean hasUsers = raw instanceof JSONArray && !((JSONArray) raw).isEmpty();
        boolean hasPosts = rawPosts instanceof JSONArray && !((JSONArray) rawPosts).isEmpty();
        if (!hasUsers && !hasPosts)
        {
            throw new ServiceException("第" + index + "个节点抄送对象须选择有效人员或岗位");
        }
        if (hasPosts)
        {
            validatePostKeys(rawPosts, "第" + index + "个节点抄送岗位");
        }
        if (!hasUsers)
        {
            return;
        }
        List<Long> userIds = new ArrayList<>();
        for (Object value : (JSONArray) raw)
        {
            String text = value == null ? "" : String.valueOf(value).trim();
            if (!text.matches("[1-9][0-9]*"))
            {
                throw new ServiceException("第" + index + "个节点抄送对象包含非法用户ID");
            }
            try
            {
                userIds.add(Long.parseLong(text));
            }
            catch (NumberFormatException e)
            {
                throw new ServiceException("第" + index + "个节点抄送对象包含超出范围的用户ID");
            }
        }
        validateUserIds(userIds, "第" + index + "个节点抄送对象包含不存在或已停用的用户");
    }

    /** 岗位分组键必须合法且分组内至少一条岗位启用；分组下是否有人在流程发起时判断，不在配置阶段阻断。 */
    private void validatePostKeys(Object raw, String label)
    {
        if (!(raw instanceof JSONArray array) || array.isEmpty())
        {
            throw new ServiceException(label + "不能为空或无效");
        }
        List<String> keys = new ArrayList<>();
        for (Object value : array)
        {
            WorkflowPostOption group = WorkflowPostOption.parseGroupKey(value == null ? null : String.valueOf(value));
            if (group == null)
            {
                throw new ServiceException(label + "不能为空或无效");
            }
            if (keys.contains(group.getKey()))
            {
                throw new ServiceException(label + "不能重复");
            }
            keys.add(group.getKey());
        }
        Map<String, WorkflowPostOption> groups = WorkflowPostGroupSupport.selectGroups(workflowPostMapper, keys);
        for (String key : keys)
        {
            WorkflowPostOption group = groups.get(key);
            if (group == null || !STATUS_ENABLED.equals(group.getStatus()))
            {
                throw new ServiceException(label + "包含不存在或已停用的岗位，请重新选择");
            }
        }
    }

    /** 旧配置只存岗位ID；读取和保存前统一换算为分组键，节点办理岗位与抄送岗位同口径。 */
    private void upgradeLegacyPostConfigs(JSONArray nodes)
    {
        for (int i = 0; nodes != null && i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (node == null)
            {
                continue;
            }
            WorkflowPostGroupSupport.upgradeLegacyIds(workflowPostMapper, node, "ccPostKeys", "ccPostIds", "ccPosts");
            JSONObject configs = node.getJSONObject("operatorConfigs");
            if (configs != null)
            {
                WorkflowPostGroupSupport.upgradeLegacyIds(workflowPostMapper,
                        WorkflowOperatorStrategy.POST.configuration(configs), "postKeys", "postIds", "posts");
            }
        }
    }

    private List<JSONObject> orderedOperatorConfigs(JSONObject node)
    {
        return List.of(activeOperatorConfig(node));
    }

    private void validateRollbackRule(JSONArray nodes, int nodeIndex)
    {
        validateRollbackRuleInNode(nodes.getJSONObject(nodeIndex), nodeIndex + 1, nodes);
    }

    private void validateRollbackRuleInNode(JSONObject node, int index, JSONArray nodes)
    {
        JSONArray actions = node.getJSONArray("actions");
        if (isEndNode(trim(node.getString("type"))) || !containsAction(actions, WorkflowAction.ROLLBACK.getCode()))
        {
            return;
        }
        JSONObject rule = node.getJSONObject("rollbackRule");
        if (rule == null)
        {
            throw new ServiceException("第" + index + "个节点回退规则不能为空");
        }
        String range = trim(rule.getString("range"));
        if (!"allPrevious".equals(range) && !"previous".equals(range) && !"specified".equals(range))
        {
            throw new ServiceException("第" + index + "个节点回退范围不合法");
        }
        String resubmitMode = trim(rule.getString("resubmitMode"));
        if (!StringUtils.isEmpty(resubmitMode) && !"normal".equals(resubmitMode) && !"directCurrent".equals(resubmitMode))
        {
            throw new ServiceException("第" + index + "个节点回退后重新提交方式不合法");
        }
        if (nodes == null)
        {
            return;
        }
        int previousCount = previousNonEndNodeIndexes(nodes, index - 1).size();
        if (previousCount == 0)
        {
            throw new ServiceException("第" + index + "个节点前无可回退节点");
        }
        if ("specified".equals(range))
        {
            String targetNodeCode = trim(rule.getString("targetNodeCode"));
            if (StringUtils.isEmpty(targetNodeCode))
            {
                throw new ServiceException("第" + index + "个节点回退范围为指定节点时必须选择回退目标");
            }
            if (findPreviousNodeIndexByCode(nodes, index - 1, targetNodeCode) < 0)
            {
                throw new ServiceException("第" + index + "个节点回退目标必须是当前节点之前的非结束节点");
            }
        }
    }

    private List<Integer> previousNonEndNodeIndexes(JSONArray nodes, int beforeIndex)
    {
        List<Integer> indexes = new ArrayList<>();
        for (int i = 0; i < beforeIndex; i++)
        {
            if (!isEndNode(trim(nodes.getJSONObject(i).getString("type"))))
            {
                indexes.add(i);
            }
        }
        return indexes;
    }

    private int findPreviousNodeIndexByCode(JSONArray nodes, int beforeIndex, String targetNodeCode)
    {
        String expected = trim(targetNodeCode).toUpperCase(Locale.ROOT);
        for (int i = 0; i < beforeIndex; i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (!isEndNode(trim(node.getString("type"))) && expected.equals(nodeCode(node, i)))
            {
                return i;
            }
        }
        return -1;
    }

    private String nodeCode(JSONObject node, int index)
    {
        String code = trim(node.getString("nodeCode"));
        return StringUtils.isEmpty(code) ? "NODE_" + (index + 1) : code.toUpperCase(Locale.ROOT);
    }

    private JSONObject activeOperatorConfig(JSONObject node)
    {
        String strategy = StringUtils.defaultIfEmpty(trim(node.getString("operatorStrategy")), OPERATOR_STRATEGY_ROLE);
        JSONObject configs = node.getJSONObject("operatorConfigs");
        JSONObject config = WorkflowOperatorStrategy.fromValue(strategy).configuration(configs, node.get("operatorStrategy"));
        return config == null ? node : config;
    }

    private void validateOperatorConfigIds(JSONObject config, int index)
    {
        validateUserIds(toLongList(config.getJSONArray("operatorUserIds")),
                "第" + index + "个节点办理人无效");
        JSONArray rules = getOperatorRules(config);
        if (rules == null)
        {
            return;
        }
        for (int i = 0; i < rules.size(); i++)
        {
            JSONObject rule = rules.getJSONObject(i);
            validateUserIds(toLongList(rule.getJSONArray("staffIds")), "第" + index + "个节点办理人无效");
        }
    }

    private void validateDistinctOperatorAssignees(JSONObject config, int index)
    {
        // 最终办理人按用户 ID 去重；部门、工区、角色等筛选范围不参与唯一性判断。
        Set<Long> seen = new LinkedHashSet<>();
        Long duplicate = firstDuplicateAssignee(seen, toLongListKeepingDuplicates(config.getJSONArray("operatorUserIds")));
        if (duplicate != null)
        {
            throw new ServiceException("第" + index + "个节点办理人不能重复：" + duplicate);
        }
        JSONArray rules = getOperatorRules(config);
        if (rules == null)
        {
            return;
        }
        for (int i = 0; i < rules.size(); i++)
        {
            JSONObject rule = rules.getJSONObject(i);
            duplicate = firstDuplicateAssignee(seen, toLongListKeepingDuplicates(rule.getJSONArray("staffIds")));
            if (duplicate != null)
            {
                throw new ServiceException("第" + index + "个节点办理人不能重复：" + duplicate);
            }
        }
    }

    private Long firstDuplicateAssignee(Set<Long> seen, List<Long> userIds)
    {
        for (Long userId : userIds)
        {
            if (!seen.add(userId))
            {
                return userId;
            }
        }
        return null;
    }

    /**
     * 按提交人部门分发必须逐行保存稳定部门 ID，并且办理人员仍是该部门当前直属启用人员。
     * 父子部门可各自配置，启动流程时会把发起人直属部门及其祖先部门的命中人员合并。
     */
    private void validateInitiatorDepartmentRules(JSONObject config, int index)
    {
        JSONArray rules = getOperatorRules(config);
        if (rules == null || rules.isEmpty())
        {
            throw new ServiceException("第" + index + "个节点办理人规则不完整");
        }
        Set<Long> selectedDeptIds = new LinkedHashSet<>();
        for (int i = 0; i < rules.size(); i++)
        {
            JSONObject rule = rules.getJSONObject(i);
            Long deptId = toPositiveLong(rule.get("scopeId"));
            if (deptId == null)
            {
                throw new ServiceException("第" + index + "个节点第" + (i + 1) + "条规则部门不能为空");
            }
            if (!selectedDeptIds.add(deptId))
            {
                throw new ServiceException("第" + index + "个节点部门不能重复配置");
            }
            if (deptMapper == null)
            {
                throw new ServiceException("部门办理人校验缺少部门数据源");
            }
            SysDept dept = deptMapper.selectDeptById(deptId);
            if (dept == null || dept.getDeptId() == null || !DEL_FLAG_NORMAL.equals(dept.getDelFlag())
                    || !STATUS_ENABLED.equals(dept.getStatus()))
            {
                throw new ServiceException("第" + index + "个节点第" + (i + 1) + "条规则部门无效");
            }
            List<Long> staffIds = requirePositiveIdArray(rule.get("staffIds"),
                    "第" + index + "个节点第" + (i + 1) + "条规则办理人员不能为空或无效");
            List<SysUser> users = userMapper.selectWorkflowAssignees(staffIds);
            Map<Long, SysUser> usersById = new LinkedHashMap<>();
            if (users != null)
            {
                for (SysUser user : users)
                {
                    if (user.getUserId() != null)
                    {
                        usersById.put(user.getUserId(), user);
                    }
                }
            }
            if (!usersById.keySet().containsAll(staffIds))
            {
                throw new ServiceException("第" + index + "个节点第" + (i + 1) + "条规则包含不存在或已停用的办理人员");
            }
            for (Long staffId : staffIds)
            {
                SysUser user = usersById.get(staffId);
                if (user == null || !deptId.equals(user.getDeptId()))
                {
                    throw new ServiceException("第" + index + "个节点第" + (i + 1) + "条规则办理人员必须直属所选部门");
                }
            }
        }
    }

    private List<Long> requirePositiveIdArray(Object raw, String message)
    {
        if (!(raw instanceof JSONArray) || ((JSONArray) raw).isEmpty())
        {
            throw new ServiceException(message);
        }
        List<Long> values = new ArrayList<>();
        for (Object value : (JSONArray) raw)
        {
            String text = value == null ? "" : String.valueOf(value).trim();
            if (!text.matches("[1-9][0-9]*"))
            {
                throw new ServiceException(message);
            }
            try
            {
                values.add(Long.parseLong(text));
            }
            catch (NumberFormatException e)
            {
                throw new ServiceException(message);
            }
        }
        return values;
    }

    private void validateUserIds(List<Long> userIds, String message)
    {
        if (userIds.isEmpty())
        {
            return;
        }
        List<SysUser> users = userMapper.selectWorkflowAssignees(userIds);
        Set<Long> foundIds = new LinkedHashSet<>();
        if (users != null)
        {
            for (SysUser user : users)
            {
                if (user.getUserId() != null)
                {
                    foundIds.add(user.getUserId());
                }
            }
        }
        if (!foundIds.containsAll(userIds))
        {
            throw new ServiceException(message);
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

    private List<Long> toLongListKeepingDuplicates(JSONArray source)
    {
        // 重复办理人校验需要保留同一数组内的重复 ID，不能复用通用去重解析。
        List<Long> values = new ArrayList<>();
        if (source == null)
        {
            return values;
        }
        for (int i = 0; i < source.size(); i++)
        {
            Long value = toLong(source.get(i));
            if (value != null)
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

    private Long toPositiveLong(Object value)
    {
        String text = value == null ? "" : String.valueOf(value).trim();
        if (!text.matches("[1-9][0-9]*"))
        {
            return null;
        }
        try
        {
            return Long.valueOf(text);
        }
        catch (NumberFormatException e)
        {
            return null;
        }
    }

    private boolean isEndNode(String type)
    {
        try
        {
            return WorkflowNodeType.END == WorkflowNodeType.fromValue(type);
        }
        catch (IllegalArgumentException e)
        {
            return false;
        }
    }

    private void normalizeSubmitButtonText(JSONObject node)
    {
        node.put("submitButtonText", StringUtils.defaultString(trim(node.getString("submitButtonText"))));
    }

    /**
     * 校验工作联系单固定业务节点契约。
     * 输入：已完成类型归一化的流程节点数组。
     * 输出：无返回值。
     * 约束：兼容历史四业务节点配置；结束节点可省略，存在时只能唯一且位于末尾。
     */
    private void validateWorkContactNodes(JSONArray nodes)
    {
        JSONArray businessNodes = new JSONArray();
        boolean endNodeSeen = false;
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (!isEndNode(trim(node.getString("type"))))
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

        Integer signMode = businessNodes.getJSONObject(0).getInteger("signMode");
        if (signMode != null && signMode != SIGN_MODE_OR)
        {
            throw new ServiceException("工作联系单流程首节点必须使用系统默认、或签或单人办理");
        }
    }

    /** 新意见整改单只接受七节点，执行回退必须重新经过方案审批。 */
    private void validateRcaNodes(JSONObject config, JSONArray nodes)
    {
        SfRcaStage.requireWorkflowNodes(nodes);
        // 任何来源的回退都不能让修改过的方案直达关闭验证，绕过方案审批。
        for (Object value : nodes)
        {
            JSONObject rule = ((JSONObject) value).getJSONObject("rollbackRule");
            if (rule != null && rule.getString("resubmitMode") != null && !"normal".equals(rule.getString("resubmitMode")))
                throw new ServiceException("意见整改单回退后必须按流程顺序重新审批");
        }
        JSONArray sections = config.getJSONArray("sections");
        Set<String> keys = new LinkedHashSet<>();
        if (sections != null) for (Object value : sections) keys.add(((JSONObject) value).getString("key"));
        if (sections == null || sections.size() != 6 || !keys.equals(new LinkedHashSet<>(Arrays.asList(
                "problem", "analysis", "measure_plan", "measure_plan_approval", "duty_measure", "close_verify"))))
            throw new ServiceException("意见整改单流程必须包含六个业务分区");
        JSONObject approval = nodes.getJSONObject(SfRcaStage.MEASURE_PLAN_APPROVAL.getCode());
        if (!containsAction(approval.getJSONArray("actions"), "reject") || !Boolean.TRUE.equals(approval.getBoolean("allowReject")))
            throw new ServiceException("纠正方案审批必须允许退回制定方案");
        JSONObject execution = nodes.getJSONObject(SfRcaStage.DUTY_MEASURE.getCode());
        JSONObject rule = execution.getJSONObject("rollbackRule");
        if (!containsAction(execution.getJSONArray("actions"), "rollback") || rule == null
                || !"specified".equals(rule.getString("range")) || !"MEASURE_PLAN".equals(rule.getString("targetNodeCode"))
                || !"normal".equals(rule.getString("resubmitMode")))
            throw new ServiceException("纠正措施回退必须指定制定纠正方案，并按流程顺序重新审批");
    }

    private void validateNuclearQualityPlanNodes(JSONArray nodes)
    {
        // 核电质量计划依赖固定阶段顺序同步业务状态，发布时必须保持节点契约。
        String[] expected = { "IMPORT_DISTRIBUTION", "PROCESS_PREPARATION", "PROCESS_INTERNAL_REVIEW",
                "PROCESS_INTERNAL_APPROVAL", "QUALITY_COUNTERSIGN", "COMPLETED" };
        if (nodes.size() != expected.length)
        {
            throw new ServiceException("核电质量计划流程必须包含导入分发、工艺编制、工艺内部编审核、工艺内部编批准、质控会签和完成六个节点");
        }
        for (int i = 0; i < expected.length; i++)
        {
            if (!expected[i].equals(trim(nodes.getJSONObject(i).getString("nodeCode")).toUpperCase()))
            {
                throw new ServiceException("核电质量计划流程节点顺序不正确");
            }
        }
    }

    /** 十节点固定顺序；附件选填不代表项目经理填报节点可以跳过。 */
    private void validateQualityMonitorReleaseNodes(JSONArray nodes)
    {
        String[] codes = { "LOGISTICS_START", "RELEASE_PREPARATION", "EXTERNAL_INSPECTION",
                "APPROVAL_RELEASE", "APPROVAL_CONFIRM", "MONITOR_PREPARATION", "MONITOR_RETURN",
                "MONITOR_APPROVAL_RELEASE", "MONITOR_APPROVAL_CONFIRM", "COMPLETED" };
        String[] sections = { "logistics_basic", "prep_files", "external_files", "approval_parallel",
                "monitor_approval", "monitor_preparation", "monitor_return", "monitor_confirmation",
                "monitor_release_approval" };
        if (nodes.size() != codes.length)
        {
            throw new ServiceException("质量监装放行流程必须包含九个办理节点和完成节点");
        }
        for (int i = 0; i < codes.length; i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (!codes[i].equals(trim(node.getString("nodeCode")).toUpperCase()))
            {
                throw new ServiceException("质量监装放行流程节点顺序或编码不正确");
            }
            WorkflowNodeType expectedType = i == 9 ? WorkflowNodeType.END
                    : i == 4 || i == 8 ? WorkflowNodeType.APPROVAL : WorkflowNodeType.FILL;
            if (WorkflowNodeType.fromValue(node.get("type")) != expectedType)
            {
                throw new ServiceException("质量监装放行流程第" + (i + 1) + "节点类型不正确");
            }
            if (i < sections.length)
            {
                JSONArray keys = node.getJSONArray("sectionKeys");
                if (keys == null || keys.size() != 1 || !sections[i].equals(keys.getString(0))
                        || Boolean.TRUE.equals(node.getBoolean("optional")))
                {
                    throw new ServiceException("质量监装放行流程第" + (i + 1) + "节点分区或必办设置不正确");
                }
            }
        }
    }

    private void validateCnncQualityPlanChangeNodes(JSONArray nodes)
    {
        // 中核质量计划变更按固定五节点编码驱动业务状态和签字字段。
        String[] expected = { "CHANGE_DRAFT", "SUPPLIER_REVIEW", "SUPPLIER_APPROVAL",
                "SUPERVISION_CONFIRM", "COMPLETED" };
        if (nodes.size() != expected.length)
        {
            throw new ServiceException("中核质量计划变更流程必须包含变更申请编制、审核确认、批准确认、监造确认和完成五个节点");
        }
        for (int i = 0; i < expected.length; i++)
        {
            if (!expected[i].equals(trim(nodes.getJSONObject(i).getString("nodeCode")).toUpperCase()))
            {
                throw new ServiceException("中核质量计划变更流程节点顺序不正确");
            }
        }
    }

    private void checkEnabledConflict(SysWorkflowConfig workflowConfig)
    {
        // 同一 form_key 只能存在一条启用配置，避免启动实例时选择不确定。
        SysWorkflowConfig conflict = workflowConfigMapper.selectEnabledWorkflowConfigByFormKey(workflowConfig.getFormKey(),
                workflowConfig.getConfigId());
        if (conflict != null)
        {
            throw new ServiceException("「" + formTypeText(workflowConfig) + "」已有启用流程「" + conflict.getFlowName() + "」，请先停用后再启用本流程");
        }
    }

    private String formTypeText(SysWorkflowConfig workflowConfig)
    {
        return StringUtils.isEmpty(workflowConfig.getFormTypeName())
                ? String.valueOf(workflowConfig.getFormType()) : workflowConfig.getFormTypeName();
    }

    private String fingerprint(String configJson)
    {
        return BusinessIntegrity.sign("workflow-runtime-v1", configJson);
    }

    @Override
    public String workflowRuntimeFingerprint(SysWorkflowConfig workflowConfig)
    {
        // 旧快照按同一规则归一化后比较，既不依赖旧指纹算法，也不改写历史记录。
        SysWorkflowConfig normalized = new SysWorkflowConfig();
        normalized.setFormKey(workflowConfig.getFormKey());
        normalized.setFormType(workflowConfig.getFormType());
        normalized.setManagerUserId(workflowConfig.getManagerUserId());
        normalized.setConfigJson(workflowConfig.getConfigJson());
        normalize(normalized);
        return fingerprint(JSON.toJSONString(canonicalJson(JSON.parseObject(runtimeConfigJson(normalized)))));
    }

    /** JSON 对象键排序，避免序列化顺序变化导致无实际变更的流程升版；数组保持业务顺序。 */
    private Object canonicalJson(Object value)
    {
        if (value instanceof Map<?, ?> map)
        {
            Map<String, Object> sorted = new TreeMap<>();
            map.forEach((key, item) -> sorted.put(String.valueOf(key), canonicalJson(item)));
            return sorted;
        }
        if (value instanceof List<?> list)
        {
            return list.stream().map(this::canonicalJson).toList();
        }
        return value;
    }

    private String runtimeConfigJson(String configJson)
    {
        // 指纹只覆盖影响实例运行的字段，忽略纯展示或编辑器缓存数据。
        JSONObject config = parseConfigJson(configJson);
        JSONObject runtime = new JSONObject();
        runtime.put("nodes", canonicalRuntimeNodes(config.getJSONArray("nodes")));
        JSONArray areaQualityMap = config.getJSONArray("areaQualityMap");
        if (areaQualityMap != null && !areaQualityMap.isEmpty())
        {
            runtime.put("areaQualityMap", areaQualityMap);
        }
        else
        {
            runtime.put("areaQualityMap", new JSONArray());
        }
        return JSON.toJSONString(runtime);
    }

    private String runtimeConfigJson(SysWorkflowConfig workflowConfig)
    {
        JSONObject runtime = JSON.parseObject(runtimeConfigJson(workflowConfig.getConfigJson()));
        runtime.put("formKey", workflowConfig.getFormKey());
        runtime.put("managerUserId", workflowConfig.getManagerUserId());
        return JSON.toJSONString(runtime);
    }

    private JSONArray canonicalRuntimeNodes(JSONArray nodes)
    {
        // 仅纳入运行字段；冻结人员、编辑器布局和其它展示缓存不能造成新版本。
        JSONArray normalized = new JSONArray();
        if (nodes == null)
        {
            return normalized;
        }
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject source = nodes.getJSONObject(i);
            JSONObject node = new JSONObject();
            for (String key : List.of("nodeCode", "name", "type", "signMode", "role", "roleId",
                    "operatorStrategy", "operatorConfigs", "operatorUserIds", "operatorRules", "sectionKeys",
                    "actions", "rollbackRule", "allowReject", "submitButtonText", "deadlineDays", "ccEnabled",
                    "ccTiming", "ccTargetIds", "ccPostKeys", "ccPostIds", "optional", "parallelRoles", "witnessAlternateUserIds", "supplementUserIds"))
            {
                if (source.containsKey(key))
                {
                    node.put(key, source.get(key));
                }
            }
            normalized.add(node);
        }
        return normalized;
    }

    private String nextCopyCode(String flowCode)
    {
        for (int i = 1; i < 100; i++)
        {
            String candidate = flowCode + "_COPY" + i;
            if (workflowConfigMapper.selectWorkflowConfigByFlowCode(candidate) == null)
            {
                return candidate;
            }
        }
        throw new ServiceException("复制流程编码生成失败");
    }

    private SysWorkflowConfig requireExisting(Long configId)
    {
        if (configId == null)
        {
            throw new ServiceException("流程ID不能为空");
        }
        SysWorkflowConfig workflowConfig = workflowConfigMapper.selectWorkflowConfigById(configId);
        if (workflowConfig == null)
        {
            throw new ServiceException("流程配置不存在");
        }
        return workflowConfig;
    }

    private void checkBody(SysWorkflowConfig workflowConfig)
    {
        if (workflowConfig == null)
        {
            throw new ServiceException("请求参数不能为空");
        }
    }

    private boolean sameId(Long left, Long right)
    {
        return left != null && left.equals(right);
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
}
