package com.liangyu.system.enums;

import java.util.ArrayList;
import java.util.List;

/** 流程节点可使用的动作编码及其展示文案。 */
public enum WorkflowAction
{
    /** 提交。 */
    SUBMIT("submit", "提交", true),
    /** 撤回。 */
    WITHDRAW("withdraw", "撤回", true),
    /** 驳回。 */
    REJECT("reject", "驳回", true),
    /** 回退。 */
    ROLLBACK("rollback", "回退", true),
    /** 转办。 */
    TRANSFER("transfer", "转办", true),
    /** 沟通。 */
    COMMUNICATE("communicate", "沟通", true),
    /** 抄送。 */
    CC("cc", "抄送", false),
    /** 上传。 */
    UPLOAD("upload", "上传", false),
    /** 打印。 */
    PRINT("print", "打印", false),
    /** 关闭。 */
    CLOSE("close", "关闭", false),
    /** 下载。 */
    DOWNLOAD("download", "下载", false),
    /** 生成通知单。 */
    GENERATE_NOTICE("generateNotice", "生成通知单", false),
    /** 加签。 */
    ADD_SIGN("addSign", "加签", false);

    private final String code;
    private final String label;
    private final boolean configurable;

    WorkflowAction(String code, String label, boolean configurable)
    {
        this.code = code;
        this.label = label;
        this.configurable = configurable;
    }

    /** 返回现有配置 JSON 和接口使用的动作编码。 */
    public String getCode()
    {
        return code;
    }

    /** 返回动作展示文案。 */
    public String getLabel()
    {
        return label;
    }

    /** 判断动作是否允许在流程编辑器中手工选择。 */
    public boolean isConfigurable()
    {
        return configurable;
    }

    /** 判断动作编码是否受后端支持。 */
    public static boolean contains(String code)
    {
        for (WorkflowAction action : values())
        {
            if (action.code.equals(code))
            {
                return true;
            }
        }
        return false;
    }

    /** 判断动作是否允许写入发布配置。 */
    public static boolean isAllowedInConfig(String code)
    {
        for (WorkflowAction action : values())
        {
            if (action.code.equals(code))
            {
                // generateNotice 是厂内见证计划节点3的系统动作，只允许保留在配置 JSON 中，不进入通用编辑器选项。
                return action.configurable || action == CC || action == GENERATE_NOTICE;
            }
        }
        return false;
    }

    /** 返回流程编辑器可配置的动作选项。 */
    public static List<Option> configurableOptions()
    {
        List<Option> options = new ArrayList<>();
        for (WorkflowAction action : values())
        {
            if (action.configurable)
            {
                options.add(new Option(action.label, action.code));
            }
        }
        return options;
    }

    /** 流程编辑器使用的动作下拉选项。 */
    public static class Option
    {
        private final String label;
        private final String value;

        /** 创建展示文案与动作编码的只读选项。 */
        public Option(String label, String value)
        {
            this.label = label;
            this.value = value;
        }

        /** 返回选项展示文案。 */
        public String getLabel()
        {
            return label;
        }

        /** 返回选项动作编码。 */
        public String getValue()
        {
            return value;
        }
    }
}
