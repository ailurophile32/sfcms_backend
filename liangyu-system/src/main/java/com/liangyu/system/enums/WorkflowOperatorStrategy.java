package com.liangyu.system.enums;

import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;

/** 办理人策略的新写入使用数值编码；读取历史配置/快照兼容原文字键，不改写历史事实。 */
public enum WorkflowOperatorStrategy
{
    ALL(0, "所有人", "all"),
    ROLE(1, "按角色", "role"),
    WORK_AREA(2, "按工区", "workArea"),
    DEPARTMENT(3, "按部门", "department"),
    EXTERNAL_COMPANY(4, "按外部公司", "externalCompany"),
    INITIATOR(5, "流程发起人", "initiator"),
    INITIATOR_DEPARTMENT_ASSIGNEE(6, "按提交人部门分发", "initiatorDepartmentAssignee"),
    PREVIOUS_NODE_SPECIFIED(7, "由上一节点指定", "previousNodeSpecified"),
    /** 保存岗位ID而非用户ID，发起时取岗位当前人员并冻结到实例快照。 */
    POST(8, "按岗位", "post");

    private final int code;
    private final String label;
    private final String legacyKey;

    WorkflowOperatorStrategy(int code, String label, String legacyKey)
    {
        this.code = code;
        this.label = label;
        this.legacyKey = legacyKey;
    }

    public int getCode()
    {
        return code;
    }

    public String getLabel()
    {
        return label;
    }

    /** JSON 对象键只能是字符串，operatorConfigs 使用数值编码的十进制键。 */
    public String key()
    {
        return Integer.toString(code);
    }

    /** 数值键优先，兼容同义旧键；不丢失原配置中的人员和规则，也不修改传入JSON。 */
    public JSONObject configuration(JSONObject configs)
    {
        if (configs == null) return null;
        JSONObject current = configs.getJSONObject(key());
        return current != null ? current : configs.getJSONObject(legacyKey);
    }

    /** 原策略所指向的配置优先，避免同时存在两种键时切换到另一份人员名单。 */
    public JSONObject configuration(JSONObject configs, Object sourceKey)
    {
        if (configs == null) return null;
        JSONObject selected = sourceKey == null ? null : configs.getJSONObject(String.valueOf(sourceKey).trim());
        return selected != null ? selected : configuration(configs);
    }

    /** 接受原本有效的文字策略和数值字符串；未知/停用策略绝不回落为其他办理方式。 */
    public static WorkflowOperatorStrategy fromValue(Object value)
    {
        if (value instanceof Number number)
        {
            for (WorkflowOperatorStrategy strategy : values())
            {
                if (number.doubleValue() == strategy.code) return strategy;
            }
        }
        else if (value instanceof String text)
        {
            String key = text.trim();
            for (WorkflowOperatorStrategy strategy : values())
                if (strategy.key().equals(key) || strategy.legacyKey.equals(key)) return strategy;
            if ("departmentAssignee".equals(key) || "workAreaAssignee".equals(key))
                throw new ServiceException("办理人策略已停用：" + key);
        }
        throw new ServiceException("办理人策略无效，请检查流程配置：" + value);
    }
}
