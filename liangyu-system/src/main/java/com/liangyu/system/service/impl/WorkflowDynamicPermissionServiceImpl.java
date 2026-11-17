package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.github.pagehelper.PageHelper;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.domain.SysWorkflowConfigSnapshot;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.WorkflowOperatorStrategy;
import com.liangyu.system.enums.SfInternalWitnessPlanStatus;
import com.liangyu.system.enums.WorkflowTaskStatus;
import com.liangyu.system.mapper.SysWorkflowConfigMapper;
import com.liangyu.system.mapper.SysWorkflowConfigSnapshotMapper;
import com.liangyu.system.mapper.SysWorkflowMessageMapper;
import com.liangyu.system.mapper.SysWorkflowTaskMapper;
import com.liangyu.system.service.ISysMenuService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import com.liangyu.system.service.IWorkflowDynamicPermissionService;
import com.liangyu.system.utils.WitnessNoticeSupplementSupport;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 流程动态菜单与权限服务。
 *
 * 功能职责：将流程配置人员、冻结实例历史参与人和沟通接收人映射为现有菜单路由和查询权限。
 * 输入：业务表单编码、用户 ID 以及系统菜单树。
 * 输出：动态权限集合、合并后的菜单树或单项权限判断结果。
 * 约束：任务与实例未删除期间，历史任务与抄送参与人保留对应单据的查看入口；办理权限仍按当前流程规则单独判断。
 */
@Service("workflowDynamicPermissionService")
public class WorkflowDynamicPermissionServiceImpl implements IWorkflowDynamicPermissionService
{
    private static final Long MENU_ROOT_ID = 0L;

    private static final int RECORD_TYPE_TASK = 0;

    private static final int RECORD_TYPE_CC_NOTICE = 2;

    private static final Long WORKFLOW_TASK_MENU_ID = 1981L;


    private final ISysWorkflowInstanceService workflowInstanceService;
    private final ISysMenuService menuService;
    private final SysWorkflowConfigMapper workflowConfigMapper;
    private final SysWorkflowConfigSnapshotMapper workflowConfigSnapshotMapper;
    private final SysWorkflowMessageMapper workflowMessageMapper;
    private final SysWorkflowTaskMapper workflowTaskMapper;

    @Autowired
    public WorkflowDynamicPermissionServiceImpl(ISysWorkflowInstanceService workflowInstanceService,
            ISysMenuService menuService, SysWorkflowConfigMapper workflowConfigMapper,
            SysWorkflowConfigSnapshotMapper workflowConfigSnapshotMapper,
            SysWorkflowMessageMapper workflowMessageMapper,
            SysWorkflowTaskMapper workflowTaskMapper)
    {
        this.workflowInstanceService = workflowInstanceService;
        this.menuService = menuService;
        this.workflowConfigMapper = workflowConfigMapper;
        this.workflowConfigSnapshotMapper = workflowConfigSnapshotMapper;
        this.workflowMessageMapper = workflowMessageMapper;
        this.workflowTaskMapper = workflowTaskMapper;
    }

    @Override
    public Set<String> selectDynamicPermissions(Long userId)
    {
        if (userId == null)
        {
            return Collections.emptySet();
        }
        DynamicPermissionSnapshot snapshot = buildDynamicPermissionSnapshot(userId);
        Set<String> permissions = new LinkedHashSet<>();
        boolean hasWorkflowEntry = false;
        for (BusinessFormKey form : BusinessFormKey.values())
        {
            if (!snapshot.canView(form.code()))
            {
                continue;
            }
            hasWorkflowEntry = true;
            SysMenu menu = enabledRouteMenu(com.liangyu.system.service.BusinessFormMenuService.resolve(form));
            if (menu == null)
            {
                continue;
            }
            addPermissions(permissions, menu.getPerms());
            List<SysMenu> children = menuService.selectMenuChildrenByParentId(menu.getMenuId());
            for (SysMenu child : children)
            {
                if (isEnabledButton(child))
                {
                    addQueryPermissions(permissions, child.getPerms());
                }
            }
            if (snapshot.canHandle(form.code()))
            {
                for (SysMenu child : children)
                {
                    if (isEnabledButton(child))
                    {
                        addActionPermissions(permissions, child.getPerms());
                    }
                }
            }
            if (snapshot.canTerminate(form.code()))
            {
                for (SysMenu child : children)
                {
                    if (isEnabledButton(child))
                    {
                        addManagerEntryPermissions(permissions, child.getPerms());
                    }
                }
            }
        }
        if (hasWorkflowEntry)
        {
            // 流程参与人需要统一待办入口；具体业务单据入口仍按各表单菜单单独授权。
            addMenuPermissions(permissions, WORKFLOW_TASK_MENU_ID);
        }
        return permissions;
    }

    @Override
    public List<SysMenu> mergeDynamicMenus(List<SysMenu> menus, Long userId)
    {
        List<SysMenu> merged = menus == null ? new ArrayList<>() : menus;
        if (userId == null)
        {
            return merged;
        }
        Map<Long, SysMenu> menuById = new LinkedHashMap<>();
        indexMenus(merged, menuById);
        DynamicPermissionSnapshot snapshot = buildDynamicPermissionSnapshot(userId);
        boolean hasWorkflowEntry = false;
        for (BusinessFormKey form : BusinessFormKey.values())
        {
            if (snapshot.canView(form.code()))
            {
                hasWorkflowEntry = true;
                mergeMenuChain(merged, menuById, com.liangyu.system.service.BusinessFormMenuService.resolve(form));
            }
        }
        if (hasWorkflowEntry)
        {
            // 顶部提醒按下发菜单解析路由，因此动态业务菜单也要带出统一待办页。
            mergeMenuChain(merged, menuById, WORKFLOW_TASK_MENU_ID);
        }
        sortMenus(merged);
        return merged;
    }

    @Override
    public boolean hasWorkflowViewPermission(Integer formKey)
    {
        try
        {
            return hasWorkflowViewPermission(formKey, SecurityUtils.getUserId());
        }
        catch (Exception e)
        {
            return false;
        }
    }

    @Override
    public boolean hasWorkflowViewPermission(Integer formKey, Long userId)
    {
        if (Integer.valueOf(8).equals(formKey) && userId != null
                && workflowTaskMapper.existsLegacySupplierParticipant(userId)) return true;
        if (BusinessFormKey.isWitnessNotice(formKey) && userId != null
                && workflowTaskMapper.existsWorkflowSupplementParticipant(formKey, userId)) return true;
        return hasStandardWorkflowViewPermission(formKey, userId);
    }

    @Override
    public boolean isWitnessSupplementOnlyViewer(Long userId)
    {
        if (userId == null || SecurityUtils.isAdmin(userId)) return false;
        // Controller 已启动业务分页；权限 SQL 不能消耗它或继承 n.* 的业务排序别名。
        var page = PageHelper.getLocalPage();
        PageHelper.clearPage();
        try
        {
            Set<String> rolePermissions = menuService.selectMenuPermsByUserId(userId);
            if (rolePermissions != null && SecurityUtils.hasPermi(rolePermissions, com.liangyu.system.utils.SupplierBusinessScope.permission("planManagement:witnessNotice:query"))) return false;
            return !hasStandardWorkflowViewPermission(com.liangyu.system.utils.SupplierBusinessScope.supplier() ? 8 : 4, userId);
        }
        finally
        {
            if (page != null) PageHelper.setLocalPage(page);
        }
    }

    private boolean hasStandardWorkflowViewPermission(Integer formKey, Long userId)
    {
        if (userId == null)
        {
            return false;
        }
        if (Integer.valueOf(8).equals(formKey) && workflowTaskMapper.existsLegacySupplierStandardParticipant(userId)) return true;
        if (BusinessFormKey.WITNESS_NOTICE.code().equals(formKey) && hasInternalNoticeTask(userId))
        {
            return true;
        }
        if (workflowTaskMapper.existsWorkflowParticipant(
                formKey, userId, RECORD_TYPE_TASK, RECORD_TYPE_CC_NOTICE, WorkflowTaskStatus.PENDING.getCode()))
        {
            return true;
        }
        if (workflowMessageMapper.existsWorkflowMessageRecipientByFormKey(formKey, userId))
        {
            return true;
        }
        try
        {
            return workflowInstanceService.isWorkflowAssignee(formKey, userId)
                    || workflowInstanceService.isWorkflowCcRecipient(formKey, userId)
                    || workflowInstanceService.isWorkflowManager(formKey, userId);
        }
        catch (ServiceException e)
        {
            return false;
        }
    }

    @Override
    public boolean hasWorkflowActionPermission(Integer formKey)
    {
        try
        {
            return hasWorkflowActionPermission(formKey, SecurityUtils.getUserId());
        }
        catch (Exception e)
        {
            return false;
        }
    }

    @Override
    public boolean hasWorkflowActionPermission(Integer formKey, Long userId)
    {
        try
        {
            // 在途办理优先核验已有待办；不必先读取和解析用于新发起的发布配置。
            return userId != null && (workflowTaskMapper.existsPendingWorkflowAssignee(
                            formKey, userId, RECORD_TYPE_TASK, WorkflowTaskStatus.PENDING.getCode())
                    || workflowInstanceService.isWorkflowAssignee(formKey, userId)
                    || (Integer.valueOf(8).equals(formKey)
                        && workflowTaskMapper.existsLegacySupplierStandardParticipant(userId)
                        && hasWorkflowActionPermission(4, userId)));
        }
        catch (ServiceException e)
        {
            return false;
        }
    }

    @Override
    public boolean hasWorkflowStartPermission(Integer formKey)
    {
        try
        {
            return hasWorkflowStartPermission(formKey, SecurityUtils.getUserId());
        }
        catch (Exception e)
        {
            return false;
        }
    }

    @Override
    public boolean hasWorkflowStartPermission(Integer formKey, Long userId)
    {
        try
        {
            return userId != null && workflowInstanceService.isFirstNodeAssignee(formKey, userId);
        }
        catch (ServiceException e)
        {
            return false;
        }
    }

    @Override
    public boolean hasWorkflowTerminatePermission(Integer formKey)
    {
        try
        {
            return hasWorkflowTerminatePermission(formKey, SecurityUtils.getUserId());
        }
        catch (Exception e)
        {
            return false;
        }
    }

    @Override
    public boolean hasWorkflowTerminatePermission(Integer formKey, Long userId)
    {
        try
        {
            return userId != null && (workflowInstanceService.isWorkflowManager(formKey, userId)
                    || (Integer.valueOf(8).equals(formKey)
                        && workflowTaskMapper.existsLegacySupplierStandardParticipant(userId)
                        && workflowInstanceService.isWorkflowManager(4, userId)));
        }
        catch (ServiceException e)
        {
            return false;
        }
    }

    /**
     * 构建当前用户动态流程权限快照。
     *
     * 慢接口链路只需要知道“哪些业务表单可看/可办/可终止”，不需要逐表单发布快照和实例服务完整解析。
     * 这里把历史任务、待办、沟通接收和当前启用配置一次性读出，再在内存判定，避免 getInfo/getRouters
     * 对每个 BusinessFormKey 重复执行 exists/config/menu 查询。
     */
    private DynamicPermissionSnapshot buildDynamicPermissionSnapshot(Long userId)
    {
        DynamicPermissionSnapshot snapshot = new DynamicPermissionSnapshot();
        if (userId == null)
        {
            return snapshot;
        }
        snapshot.viewFormKeys.addAll(safeFormKeys(workflowTaskMapper.selectWorkflowParticipantFormKeys(
                userId, RECORD_TYPE_TASK, RECORD_TYPE_CC_NOTICE)));
        snapshot.viewFormKeys.addAll(safeFormKeys(workflowMessageMapper.selectWorkflowMessageRecipientFormKeys(userId)));
        if (workflowTaskMapper.existsWorkflowSupplementParticipant(BusinessFormKey.WITNESS_NOTICE.code(), userId))
            snapshot.viewFormKeys.add(BusinessFormKey.WITNESS_NOTICE.code());
        snapshot.actionFormKeys.addAll(safeFormKeys(workflowTaskMapper.selectPendingWorkflowAssigneeFormKeys(
                userId, RECORD_TYPE_TASK, WorkflowTaskStatus.PENDING.getCode())));
        if (snapshot.actionFormKeys.contains(BusinessFormKey.INTERNAL_WITNESS_PLAN.code())
                && hasInternalNoticeTask(userId))
        {
            snapshot.viewFormKeys.add(BusinessFormKey.WITNESS_NOTICE.code());
        }
        if (workflowTaskMapper.existsWorkflowSupplementParticipant(8, userId)
                || workflowTaskMapper.existsLegacySupplierParticipant(userId)) snapshot.viewFormKeys.add(8);
        List<SysWorkflowConfig> configs = workflowConfigMapper.selectEnabledWorkflowConfigs();
        if (configs == null)
        {
            return snapshot;
        }
        Map<Integer, SysWorkflowConfigSnapshot> snapshotByFormKey = latestSnapshotByFormKey();
        for (SysWorkflowConfig config : configs)
        {
            applyConfigPermissionSnapshot(snapshot, config, snapshotByFormKey.get(config.getFormKey()), userId);
        }
        if (workflowTaskMapper.existsLegacySupplierStandardParticipant(userId))
        {
            snapshot.viewFormKeys.add(8);
            if (snapshot.actionFormKeys.contains(4)) snapshot.actionFormKeys.add(8);
            if (snapshot.managerFormKeys.contains(4)) snapshot.managerFormKeys.add(8);
        }
        return snapshot;
    }

    private boolean hasInternalNoticeTask(Long userId)
    {
        return workflowTaskMapper.existsPendingInternalNoticeTask(userId,
                BusinessFormKey.INTERNAL_WITNESS_PLAN.code(),
                SfInternalWitnessPlanStatus.NOTICE_READY.getCode(), WorkflowTaskStatus.PENDING.getCode());
    }

    private Map<Integer, SysWorkflowConfigSnapshot> latestSnapshotByFormKey()
    {
        Map<Integer, SysWorkflowConfigSnapshot> result = new LinkedHashMap<>();
        List<SysWorkflowConfigSnapshot> snapshots = workflowConfigSnapshotMapper.selectLatestWorkflowConfigSnapshots();
        if (snapshots == null)
        {
            return result;
        }
        for (SysWorkflowConfigSnapshot snapshot : snapshots)
        {
            if (snapshot != null && snapshot.getFormKey() != null)
            {
                result.put(snapshot.getFormKey(), snapshot);
            }
        }
        return result;
    }

    private Set<Integer> safeFormKeys(List<Integer> formKeys)
    {
        Set<Integer> result = new LinkedHashSet<>();
        if (formKeys == null)
        {
            return result;
        }
        for (Integer formKey : formKeys)
        {
            if (formKey != null)
            {
                result.add(formKey);
            }
        }
        return result;
    }

    private void applyConfigPermissionSnapshot(DynamicPermissionSnapshot snapshot, SysWorkflowConfig config,
            SysWorkflowConfigSnapshot publishedSnapshot, Long userId)
    {
        if (config == null || config.getFormKey() == null)
        {
            return;
        }
        Integer formKey = config.getFormKey();
        if (userId.equals(config.getManagerUserId()))
        {
            snapshot.viewFormKeys.add(formKey);
            snapshot.managerFormKeys.add(formKey);
        }
        try
        {
            if (canUsePublishedSnapshot(config, publishedSnapshot)
                    && applyPublishedSnapshotPermission(snapshot, formKey, publishedSnapshot, userId))
            {
                return;
            }
            JSONArray nodes = readConfigNodes(config.getConfigJson());
            if (BusinessFormKey.isWitnessNotice(formKey) && WitnessNoticeSupplementSupport.containsUser(nodes, userId))
                snapshot.viewFormKeys.add(formKey);
            if (containsConfiguredAssignee(nodes, userId))
            {
                snapshot.viewFormKeys.add(formKey);
                snapshot.actionFormKeys.add(formKey);
            }
            if (containsConfiguredCcRecipient(nodes, userId))
            {
                snapshot.viewFormKeys.add(formKey);
            }
        }
        catch (Exception ignored)
        {
            // 动态权限查询不能因为单条未发布或历史异常配置拖慢/打断登录；业务办理接口仍会严格校验配置。
        }
    }

    private boolean canUsePublishedSnapshot(SysWorkflowConfig config, SysWorkflowConfigSnapshot publishedSnapshot)
    {
        if (config == null || publishedSnapshot == null)
        {
            return false;
        }
        if (config.getConfigId() == null || !config.getConfigId().equals(publishedSnapshot.getConfigId()))
        {
            return false;
        }
        return config.getConfigFingerprint() == null
                || config.getConfigFingerprint().equals(publishedSnapshot.getConfigFingerprint());
    }

    private boolean applyPublishedSnapshotPermission(DynamicPermissionSnapshot snapshot, Integer formKey,
            SysWorkflowConfigSnapshot publishedSnapshot, Long userId)
    {
        if (publishedSnapshot == null || StringUtils.isEmpty(publishedSnapshot.getConfigSnapshot()))
        {
            return false;
        }
        JSONArray nodes = readConfigNodes(publishedSnapshot.getConfigSnapshot());
        if (BusinessFormKey.isWitnessNotice(formKey) && WitnessNoticeSupplementSupport.containsUser(nodes, userId))
            snapshot.viewFormKeys.add(formKey);
        if (containsPublishedAssignee(nodes, userId))
        {
            snapshot.viewFormKeys.add(formKey);
            snapshot.actionFormKeys.add(formKey);
        }
        if (containsPublishedCcRecipient(nodes, userId))
        {
            snapshot.viewFormKeys.add(formKey);
        }
        return true;
    }

    private JSONArray readConfigNodes(String configJson)
    {
        if (StringUtils.isEmpty(configJson))
        {
            return new JSONArray();
        }
        JSONArray nodes = JSON.parseObject(configJson).getJSONArray("nodes");
        return nodes == null ? new JSONArray() : nodes;
    }

    private boolean containsConfiguredAssignee(JSONArray nodes, Long userId)
    {
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            for (JSONObject config : orderedOperatorConfigs(node))
            {
                if (containsUserId(config.getJSONArray("operatorUserIds"), userId)
                        || containsRuleStaff(config, userId))
                {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean containsConfiguredCcRecipient(JSONArray nodes, Long userId)
    {
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            if (isEnabled(node.get("ccEnabled")) && containsUserId(node.getJSONArray("ccTargetIds"), userId))
            {
                return true;
            }
        }
        return false;
    }

    private boolean containsPublishedAssignee(JSONArray nodes, Long userId)
    {
        for (int i = 0; i < nodes.size(); i++)
        {
            if (containsAssigneeUserId(nodes.getJSONObject(i).getJSONArray("assignees"), userId))
            {
                return true;
            }
        }
        return false;
    }

    private boolean containsPublishedCcRecipient(JSONArray nodes, Long userId)
    {
        for (int i = 0; i < nodes.size(); i++)
        {
            if (containsAssigneeUserId(nodes.getJSONObject(i).getJSONArray("ccAssignees"), userId))
            {
                return true;
            }
        }
        return false;
    }

    private List<JSONObject> orderedOperatorConfigs(JSONObject node)
    {
        JSONObject active = activeOperatorConfig(node);
        return active == null ? Collections.emptyList() : List.of(active);
    }

    private JSONObject activeOperatorConfig(JSONObject node)
    {
        if (node == null)
        {
            return null;
        }
        if (node.get("operatorStrategy") == null) return null;
        WorkflowOperatorStrategy strategyValue = WorkflowOperatorStrategy.fromValue(node.get("operatorStrategy"));
        if (strategyValue == WorkflowOperatorStrategy.ALL || strategyValue == WorkflowOperatorStrategy.INITIATOR
                || strategyValue == WorkflowOperatorStrategy.PREVIOUS_NODE_SPECIFIED) return null;
        JSONObject configs = node.getJSONObject("operatorConfigs");
        JSONObject config = strategyValue.configuration(configs, node.get("operatorStrategy"));
        return config == null ? node : config;
    }

    private boolean containsRuleStaff(JSONObject config, Long userId)
    {
        JSONArray rules = getOperatorRules(config);
        if (rules == null)
        {
            return false;
        }
        for (int i = 0; i < rules.size(); i++)
        {
            if (containsUserId(rules.getJSONObject(i).getJSONArray("staffIds"), userId))
            {
                return true;
            }
        }
        return false;
    }

    private JSONArray getOperatorRules(JSONObject node)
    {
        if (node == null)
        {
            return null;
        }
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

    private boolean containsUserId(JSONArray values, Long userId)
    {
        if (values == null || userId == null)
        {
            return false;
        }
        for (int i = 0; i < values.size(); i++)
        {
            Long value = values.getLong(i);
            if (userId.equals(value))
            {
                return true;
            }
        }
        return false;
    }

    private boolean containsAssigneeUserId(JSONArray assignees, Long userId)
    {
        if (assignees == null || userId == null)
        {
            return false;
        }
        for (int i = 0; i < assignees.size(); i++)
        {
            JSONObject assignee = assignees.getJSONObject(i);
            if (assignee != null && userId.equals(assignee.getLong("userId")))
            {
                return true;
            }
        }
        return false;
    }

    private boolean isEnabled(Object value)
    {
        if (value instanceof Boolean)
        {
            return Boolean.TRUE.equals(value);
        }
        String text = StringUtils.trim(String.valueOf(value));
        return "1".equals(text) || "是".equals(text) || "true".equalsIgnoreCase(text) || "yes".equalsIgnoreCase(text);
    }

    private void mergeMenuChain(List<SysMenu> roots, Map<Long, SysMenu> menuById, Long menuId)
    {
        List<SysMenu> chain = selectMenuChain(menuId);
        SysMenu parent = null;
        for (SysMenu menu : chain)
        {
            SysMenu current = menuById.get(menu.getMenuId());
            if (current == null)
            {
                current = menu;
                menuById.put(current.getMenuId(), current);
                if (parent == null)
                {
                    roots.add(current);
                }
                else
                {
                    parent.getChildren().add(current);
                }
            }
            parent = current;
        }
    }

    private List<SysMenu> selectMenuChain(Long menuId)
    {
        LinkedList<SysMenu> chain = new LinkedList<>();
        Set<Long> visited = new HashSet<>();
        Long currentId = menuId;
        while (currentId != null && !MENU_ROOT_ID.equals(currentId))
        {
            if (!visited.add(currentId))
            {
                return Collections.emptyList();
            }
            SysMenu menu = enabledRouteMenu(currentId);
            if (menu == null)
            {
                return Collections.emptyList();
            }
            menu.setChildren(new ArrayList<>());
            chain.addFirst(menu);
            currentId = menu.getParentId();
        }
        return chain;
    }

    private SysMenu enabledRouteMenu(Long menuId)
    {
        SysMenu menu = menuService.selectMenuById(menuId);
        if (menu == null || !UserConstants.NORMAL.equals(menu.getStatus()))
        {
            return null;
        }
        if (!UserConstants.TYPE_DIR.equals(menu.getMenuType()) && !UserConstants.TYPE_MENU.equals(menu.getMenuType()))
        {
            return null;
        }
        return menu;
    }

    private boolean isEnabledButton(SysMenu menu)
    {
        return menu != null && UserConstants.NORMAL.equals(menu.getStatus())
                && UserConstants.TYPE_BUTTON.equals(menu.getMenuType());
    }

    private void addMenuPermissions(Set<String> permissions, Long menuId)
    {
        SysMenu menu = enabledRouteMenu(menuId);
        if (menu == null)
        {
            return;
        }
        addPermissions(permissions, menu.getPerms());
        List<SysMenu> children = menuService.selectMenuChildrenByParentId(menu.getMenuId());
        for (SysMenu child : children)
        {
            if (!isEnabledButton(child))
            {
                continue;
            }
            addPermissions(permissions, child.getPerms());
        }
    }

    private void addQueryPermissions(Set<String> permissions, String perms)
    {
        for (String perm : splitPerms(perms))
        {
            if (perm.endsWith(":query"))
            {
                permissions.add(perm);
            }
        }
    }

    private void addActionPermissions(Set<String> permissions, String perms)
    {
        for (String perm : splitPerms(perms))
        {
            if (!isStaticMenuButtonPermission(perm))
            {
                permissions.add(perm);
            }
        }
    }

    private boolean isStaticMenuButtonPermission(String perm)
    {
        return perm.endsWith(":add") || perm.endsWith(":copy") || perm.endsWith(":edit")
                || perm.endsWith(":remove") || perm.endsWith(":delete")
                || perm.endsWith(":import") || perm.endsWith(":export")
                || perm.endsWith(":print") || perm.endsWith(":attachment")
                || perm.endsWith(":backTemplate") || perm.endsWith(":createFromNuclear");
    }

    private void addManagerEntryPermissions(Set<String> permissions, String perms)
    {
        for (String perm : splitPerms(perms))
        {
            if (perm.endsWith(":query") || perm.endsWith(":list")
                    || perm.endsWith(":edit") || perm.endsWith(":terminate"))
            {
                permissions.add(perm);
            }
        }
    }

    private void addPermissions(Set<String> permissions, String perms)
    {
        permissions.addAll(splitPerms(perms));
    }

    private List<String> splitPerms(String perms)
    {
        if (StringUtils.isEmpty(perms))
        {
            return Collections.emptyList();
        }
        List<String> result = new ArrayList<>();
        for (String perm : perms.split(","))
        {
            String value = StringUtils.trim(perm);
            if (StringUtils.isNotEmpty(value))
            {
                result.add(value);
            }
        }
        return result;
    }

    private void indexMenus(List<SysMenu> menus, Map<Long, SysMenu> menuById)
    {
        if (menus == null)
        {
            return;
        }
        for (SysMenu menu : menus)
        {
            menuById.put(menu.getMenuId(), menu);
            indexMenus(menu.getChildren(), menuById);
        }
    }

    private void sortMenus(List<SysMenu> menus)
    {
        if (menus == null)
        {
            return;
        }
        menus.sort(Comparator.comparing(SysMenu::getOrderNum, Comparator.nullsLast(Integer::compareTo)));
        for (SysMenu menu : menus)
        {
            sortMenus(menu.getChildren());
        }
    }

    /** 当前用户动态流程入口权限快照，只服务登录权限和动态菜单构建这类只读慢链路。 */
    private static class DynamicPermissionSnapshot
    {
        private final Set<Integer> viewFormKeys = new LinkedHashSet<>();
        private final Set<Integer> actionFormKeys = new LinkedHashSet<>();
        private final Set<Integer> managerFormKeys = new LinkedHashSet<>();

        private boolean canView(Integer formKey)
        {
            return viewFormKeys.contains(formKey);
        }

        private boolean canHandle(Integer formKey)
        {
            return actionFormKeys.contains(formKey);
        }

        private boolean canTerminate(Integer formKey)
        {
            return managerFormKeys.contains(formKey);
        }
    }
}
