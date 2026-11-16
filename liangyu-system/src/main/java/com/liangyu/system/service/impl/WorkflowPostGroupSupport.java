package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.WorkflowPostOption;
import com.liangyu.system.domain.WorkflowPostUser;
import com.liangyu.system.mapper.SysWorkflowPostMapper;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 流程按岗位取人的分组工具：配置保存“部门 + 岗位名”分组键，发起时取分组内全部启用岗位的人员。
 * 旧配置只保存岗位ID，读取和发起时按岗位ID所在分组换算，保证同部门同名岗位的人员不遗漏。
 */
final class WorkflowPostGroupSupport
{
    private WorkflowPostGroupSupport()
    {
    }

    /** 合并分组键与旧岗位ID换算出的分组键，去重并保持顺序；非法键忽略。 */
    static List<String> collectKeys(SysWorkflowPostMapper mapper, JSONArray keys, JSONArray legacyIds)
    {
        Set<String> result = new LinkedHashSet<>();
        for (int i = 0; keys != null && i < keys.size(); i++)
        {
            WorkflowPostOption group = WorkflowPostOption.parseGroupKey(keys.getString(i));
            if (group != null)
            {
                result.add(group.getKey());
            }
        }
        for (WorkflowPostOption post : selectLegacyPosts(mapper, legacyIds))
        {
            result.add(post.getKey());
        }
        return new ArrayList<>(result);
    }

    /**
     * 把旧岗位ID字段升级为分组键和名称快照；没有旧字段时保持原样。
     *
     * @param target 承载岗位字段的节点或办理人配置
     * @param keysField 分组键字段
     * @param idsField 旧岗位ID字段
     * @param namesField 名称快照字段
     */
    static void upgradeLegacyIds(SysWorkflowPostMapper mapper, JSONObject target, String keysField, String idsField,
            String namesField)
    {
        JSONArray legacyIds = target == null ? null : target.getJSONArray(idsField);
        // 无法查询岗位时保留旧字段，避免把已配置的岗位静默清空。
        if (legacyIds == null || mapper == null)
        {
            return;
        }
        target.remove(idsField);
        if (legacyIds.isEmpty())
        {
            return;
        }
        List<String> keys = collectKeys(mapper, target.getJSONArray(keysField), legacyIds);
        Map<String, WorkflowPostOption> groups = selectGroups(mapper, keys);
        JSONArray names = new JSONArray();
        keys.forEach(key -> names.add(groups.containsKey(key) ? groups.get(key).getLabel() : key));
        target.put(keysField, new JSONArray(keys));
        target.put(namesField, names);
    }

    /** 解析分组键，非法键忽略。 */
    static List<WorkflowPostOption> parseKeys(Collection<String> keys)
    {
        List<WorkflowPostOption> groups = new ArrayList<>();
        for (String key : keys == null ? List.<String>of() : keys)
        {
            WorkflowPostOption group = WorkflowPostOption.parseGroupKey(key);
            if (group != null)
            {
                groups.add(group);
            }
        }
        return groups;
    }

    /** 按分组键查询分组（含停用分组），结果以分组键索引。 */
    static Map<String, WorkflowPostOption> selectGroups(SysWorkflowPostMapper mapper, Collection<String> keys)
    {
        Map<String, WorkflowPostOption> result = new LinkedHashMap<>();
        List<WorkflowPostOption> groups = parseKeys(keys);
        if (mapper == null || groups.isEmpty())
        {
            return result;
        }
        List<WorkflowPostOption> rows = mapper.selectWorkflowPostGroups(null, groups, null, null);
        for (WorkflowPostOption row : rows == null ? List.<WorkflowPostOption>of() : rows)
        {
            result.put(row.getKey(), row);
        }
        return result;
    }

    /** 按分组键查询可办理人员，结果以分组键索引；无人的分组不出现在结果中。 */
    static Map<String, List<WorkflowPostUser>> selectUsers(SysWorkflowPostMapper mapper, Collection<String> keys)
    {
        List<WorkflowPostOption> groups = parseKeys(keys);
        if (mapper == null || groups.isEmpty())
        {
            return new LinkedHashMap<>();
        }
        return indexUsers(mapper.selectWorkflowPostGroupUsers(groups));
    }

    /** 按分组键查询正常但未激活人员，结果以分组键索引。 */
    static Map<String, List<WorkflowPostUser>> selectInactiveUsers(SysWorkflowPostMapper mapper,
            Collection<String> keys)
    {
        List<WorkflowPostOption> groups = parseKeys(keys);
        if (mapper == null || groups.isEmpty())
        {
            return new LinkedHashMap<>();
        }
        return indexUsers(mapper.selectWorkflowPostGroupInactiveUsers(groups));
    }

    private static Map<String, List<WorkflowPostUser>> indexUsers(List<WorkflowPostUser> users)
    {
        Map<String, List<WorkflowPostUser>> result = new LinkedHashMap<>();
        for (WorkflowPostUser user : users == null ? List.<WorkflowPostUser>of() : users)
        {
            if (user.getUserId() != null)
            {
                result.computeIfAbsent(user.getGroupKey(), key -> new ArrayList<>()).add(user);
            }
        }
        return result;
    }

    /** 拼接分组展示名，用于错误和告警提示。 */
    static String labels(SysWorkflowPostMapper mapper, Collection<String> keys)
    {
        Map<String, WorkflowPostOption> groups = selectGroups(mapper, keys);
        List<String> labels = new ArrayList<>();
        for (String key : keys)
        {
            WorkflowPostOption group = groups.get(key);
            WorkflowPostOption parsed = WorkflowPostOption.parseGroupKey(key);
            labels.add(group != null ? group.getLabel() : parsed != null ? parsed.getLabel() : key);
        }
        return String.join("、", labels);
    }

    private static List<WorkflowPostOption> selectLegacyPosts(SysWorkflowPostMapper mapper, JSONArray legacyIds)
    {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; legacyIds != null && i < legacyIds.size(); i++)
        {
            String text = legacyIds.get(i) == null ? "" : String.valueOf(legacyIds.get(i)).trim();
            if (text.matches("[1-9][0-9]{0,17}"))
            {
                ids.add(Long.parseLong(text));
            }
        }
        if (mapper == null || ids.isEmpty())
        {
            return List.of();
        }
        List<WorkflowPostOption> posts = mapper.selectWorkflowPostOptions(null, ids, null, null);
        return posts == null ? List.of() : posts;
    }
}
