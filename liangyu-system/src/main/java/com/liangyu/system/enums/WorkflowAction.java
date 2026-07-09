package com.liangyu.system.enums;

import java.util.ArrayList;
import java.util.List;

public enum WorkflowAction
{
    SUBMIT("submit", "提交", true),
    WITHDRAW("withdraw", "撤回", true),
    REJECT("reject", "退回", true),
    TRANSFER("transfer", "转办", true),
    COMMUNICATE("communicate", "沟通", true),
    APPROVE("approve", "审批", false),
    CC("cc", "抄送", false),
    UPLOAD("upload", "上传", false),
    PRINT("print", "打印", false),
    CLOSE("close", "关闭", false),
    DOWNLOAD("download", "下载", false),
    GENERATE_NOTICE("generateNotice", "生成通知单", false),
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

    public String getCode()
    {
        return code;
    }

    public String getLabel()
    {
        return label;
    }

    public boolean isConfigurable()
    {
        return configurable;
    }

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

    public static boolean isAllowedInConfig(String code)
    {
        for (WorkflowAction action : values())
        {
            if (action.code.equals(code))
            {
                return action.configurable || action == APPROVE || action == CC;
            }
        }
        return false;
    }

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

    public static class Option
    {
        private final String label;
        private final String value;

        public Option(String label, String value)
        {
            this.label = label;
            this.value = value;
        }

        public String getLabel()
        {
            return label;
        }

        public String getValue()
        {
            return value;
        }
    }
}
