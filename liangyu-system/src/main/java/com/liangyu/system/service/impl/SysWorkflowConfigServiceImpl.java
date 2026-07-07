package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.WorkflowAction;
import com.liangyu.system.enums.WorkflowCcTiming;
import com.liangyu.system.mapper.SysWorkflowConfigMapper;
import com.liangyu.system.service.ISysWorkflowConfigService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SysWorkflowConfigServiceImpl implements ISysWorkflowConfigService
{
    private static final String STATUS_ENABLED = "0";
    private static final String STATUS_DISABLED = "1";
    private static final String DEL_FLAG_NORMAL = "0";
    private static final Pattern FLOW_CODE_PATTERN = Pattern.compile("^[A-Z][A-Z0-9_]{2,31}$");

    private final SysWorkflowConfigMapper workflowConfigMapper;

    private final ISysWorkflowInstanceService workflowInstanceService;

    @Autowired
    public SysWorkflowConfigServiceImpl(SysWorkflowConfigMapper workflowConfigMapper,
            ISysWorkflowInstanceService workflowInstanceService)
    {
        this.workflowConfigMapper = workflowConfigMapper;
        this.workflowInstanceService = workflowInstanceService;
    }

    @Override
    public List<SysWorkflowConfig> selectWorkflowConfigList(SysWorkflowConfig workflowConfig)
    {
        normalizeQuery(workflowConfig);
        return workflowConfigMapper.selectWorkflowConfigList(workflowConfig);
    }

    @Override
    public SysWorkflowConfig selectWorkflowConfigById(Long configId)
    {
        return workflowConfigMapper.selectWorkflowConfigById(configId);
    }

    @Override
    public int insertWorkflowConfig(SysWorkflowConfig workflowConfig)
    {
        checkBody(workflowConfig);
        normalize(workflowConfig);
        validateBase(workflowConfig);
        validateConfigActions(workflowConfig.getConfigJson());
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
        copy.setVersion(source.getVersion());
        copy.setFlowMode(source.getFlowMode());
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
        SysWorkflowConfig workflowConfig = requireExisting(configId);
        normalize(workflowConfig);
        workflowConfig.setStatus(STATUS_ENABLED);
        validateBase(workflowConfig);
        validateConfigJson(workflowConfig.getConfigJson());
        String fingerprint = fingerprint(workflowConfig.getConfigJson());
        checkVersionIncrement(workflowConfig, fingerprint);
        workflowConfig.setConfigFingerprint(workflowConfig.getVersion() + ":" + fingerprint);
        workflowConfig.setUpdateBy(updateBy);
        int rows = workflowConfigMapper.updateWorkflowConfigPublishInfo(workflowConfig);
        workflowInstanceService.publishWorkflowConfigSnapshot(workflowConfig, updateBy);
        return rows;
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

    private void normalizeQuery(SysWorkflowConfig workflowConfig)
    {
        if (workflowConfig == null)
        {
            return;
        }
        workflowConfig.setFlowCode(trimToNull(workflowConfig.getFlowCode()));
        workflowConfig.setFlowName(trimToNull(workflowConfig.getFlowName()));
        workflowConfig.setFormKey(trimToNull(workflowConfig.getFormKey()));
        workflowConfig.setVersion(trimToNull(workflowConfig.getVersion()));
        workflowConfig.setStatus(trimToNull(workflowConfig.getStatus()));
        workflowConfig.setFilter(trimToNull(workflowConfig.getFilter()));
    }

    private void normalize(SysWorkflowConfig workflowConfig)
    {
        workflowConfig.setFlowCode(trim(workflowConfig.getFlowCode()));
        workflowConfig.setFlowName(trim(workflowConfig.getFlowName()));
        workflowConfig.setFormKey(BusinessFormKey.resolveKey(trim(workflowConfig.getFormKey()), workflowConfig.getFormType()));
        BusinessFormKey businessForm = BusinessFormKey.fromKey(workflowConfig.getFormKey());
        if (businessForm != null)
        {
            if (workflowConfig.getFormType() == null)
            {
                workflowConfig.setFormType(businessForm.legacyMenuId());
            }
            if (StringUtils.isEmpty(workflowConfig.getFormTypeName()))
            {
                workflowConfig.setFormTypeName(businessForm.formName());
            }
        }
        workflowConfig.setVersion(trim(workflowConfig.getVersion()));
        workflowConfig.setFlowMode(StringUtils.isEmpty(workflowConfig.getFlowMode()) ? "串行" : trim(workflowConfig.getFlowMode()));
        workflowConfig.setStatus(STATUS_DISABLED.equals(workflowConfig.getStatus()) ? STATUS_DISABLED : STATUS_ENABLED);
        workflowConfig.setConfigJson(normalizeConfigJson(trim(workflowConfig.getConfigJson())));
    }

    private String normalizeConfigJson(String configJson)
    {
        if (StringUtils.isEmpty(configJson))
        {
            return "";
        }
        JSONObject config = parseConfigJson(configJson);
        JSONArray nodes = config.getJSONArray("nodes");
        if (nodes != null)
        {
            for (int i = 0; i < nodes.size(); i++)
            {
                normalizeCcTiming(nodes.getJSONObject(i), i + 1);
            }
        }
        return JSON.toJSONString(config);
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
        if (StringUtils.isEmpty(workflowConfig.getFormKey()) || BusinessFormKey.fromKey(workflowConfig.getFormKey()) == null)
        {
            throw new ServiceException("关联表单不能为空");
        }
        if (StringUtils.isEmpty(workflowConfig.getVersion()))
        {
            throw new ServiceException("版本号不能为空");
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

    private void validateConfigJson(String configJson)
    {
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
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            validateNode(node, i + 1);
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
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject node = nodes.getJSONObject(i);
            JSONArray actions = node.getJSONArray("actions");
            if (actions != null && !actions.isEmpty())
            {
                validateActions(actions, i + 1);
            }
        }
    }

    private void validateNode(JSONObject node, int index)
    {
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
        if (!hasOperatorRule(node))
        {
            throw new ServiceException("第" + index + "个节点办理人规则不完整");
        }
        JSONArray actions = node.getJSONArray("actions");
        if (!hasEffectiveValue(actions))
        {
            throw new ServiceException("第" + index + "个节点动作不能为空");
        }
        validateActions(actions, index);
        Object ccEnabled = node.get("ccEnabled");
        if (isEnabled(ccEnabled))
        {
            JSONArray ccTargets = node.getJSONArray("ccTargets");
            JSONArray ccTargetIds = node.getJSONArray("ccTargetIds");
            if (!hasEffectiveValue(ccTargets) && !hasEffectiveValue(ccTargetIds))
            {
                throw new ServiceException("第" + index + "个节点抄送对象不能为空");
            }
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
            if (StringUtils.isEmpty(action) || !WorkflowAction.contains(action))
            {
                throw new ServiceException("第" + nodeIndex + "个节点动作不合法：" + action);
            }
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
        if (hasOperatorAssignee(node))
        {
            return true;
        }
        JSONObject configs = node.getJSONObject("operatorConfigs");
        if (configs == null || configs.isEmpty())
        {
            return false;
        }
        for (String key : configs.keySet())
        {
            Object value = configs.get(key);
            if (value instanceof JSONObject && hasOperatorAssignee((JSONObject) value))
            {
                return true;
            }
        }
        return false;
    }

    private boolean hasOperatorAssignee(JSONObject config)
    {
        if (hasEffectiveValue(config.getJSONArray("operatorUserIds")) || hasEffectiveValue(config.getJSONArray("operatorUsers")))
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
            if (hasEffectiveValue(rule.getJSONArray("staffIds")) || hasEffectiveValue(rule.getJSONArray("staff")))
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

    private boolean isEndNode(String type)
    {
        return "结束".equals(type) || "end".equalsIgnoreCase(type);
    }

    private void checkEnabledConflict(SysWorkflowConfig workflowConfig)
    {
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

    private void checkVersionIncrement(SysWorkflowConfig workflowConfig, String currentHash)
    {
        String stored = workflowConfig.getConfigFingerprint();
        if (StringUtils.isEmpty(stored))
        {
            return;
        }
        String storedVersion = null;
        String storedHash = stored;
        int split = stored.indexOf(':');
        if (split > 0)
        {
            storedVersion = stored.substring(0, split);
            storedHash = stored.substring(split + 1);
        }
        if (storedHash.equals(currentHash))
        {
            return;
        }
        if (storedVersion == null || compareVersion(workflowConfig.getVersion(), storedVersion) <= 0)
        {
            throw new ServiceException("流程运行配置已变化，请递增版本号后发布");
        }
    }

    private int compareVersion(String left, String right)
    {
        int[] leftParts = parseVersion(left);
        int[] rightParts = parseVersion(right);
        int length = Math.max(leftParts.length, rightParts.length);
        for (int i = 0; i < length; i++)
        {
            int leftValue = i < leftParts.length ? leftParts[i] : 0;
            int rightValue = i < rightParts.length ? rightParts[i] : 0;
            if (leftValue != rightValue)
            {
                return leftValue - rightValue;
            }
        }
        return 0;
    }

    private int[] parseVersion(String version)
    {
        String text = StringUtils.defaultString(version).replaceFirst("^[vV]", "");
        String[] pieces = text.split("\\.");
        int[] values = new int[pieces.length];
        for (int i = 0; i < pieces.length; i++)
        {
            try
            {
                values[i] = Integer.parseInt(pieces[i].replaceAll("[^0-9]", ""));
            }
            catch (NumberFormatException e)
            {
                values[i] = 0;
            }
        }
        return values;
    }

    private String fingerprint(String configJson)
    {
        try
        {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(configJson.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte item : hash)
            {
                hex.append(String.format("%02x", item));
            }
            return hex.toString();
        }
        catch (NoSuchAlgorithmException e)
        {
            throw new ServiceException("生成流程配置指纹失败");
        }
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
