package com.liangyu.system.enums;

import com.liangyu.common.exception.ServiceException;

/** 流程日志事件编码；字符串动作仍用于现有配置契约。 */
public enum WorkflowLogEventType
{
    START(0, null, "发起"),
    SUBMIT(1, "submit", "提交"),
    APPROVE(2, "approve", "审批"),
    REJECT(3, "reject", "驳回"),
    WITHDRAW(4, "withdraw", "撤回"),
    TRANSFER(5, "transfer", "转办"),
    ADD_SIGN(6, "addSign", "加签"),
    CC(7, "cc", "抄送"),
    COMMUNICATE(8, "communicate", "沟通"),
    UPLOAD(9, "upload", "上传"),
    DOWNLOAD(10, "download", "下载"),
    PRINT(11, "print", "打印"),
    GENERATE_NOTICE(12, "generateNotice", "生成通知单"),
    CLOSE(13, "close", "关闭"),
    SYSTEM_CANCEL(14, null, "系统取消"),
    SYSTEM_COMPLETE(15, null, "系统办结"),
    TERMINATE(16, "terminate", "终止"),
    ROLLBACK(17, "rollback", "回退"),
    /** 节点内保存表单的字段变化；不是可配置按钮，不参与动作编码映射。 */
    SAVE(18, null, "保存"),
    /** 系统同步台账负责人，不是可配置流程动作。 */
    OWNER_SYNC(19, null, "负责人同步");

    private final int code;
    private final String action;
    private final String label;

    WorkflowLogEventType(int code, String action, String label)
    {
        this.code = code;
        this.action = action;
        this.label = label;
    }

    /** 返回数据库使用的事件编码。 */
    public int getCode() { return code; }
    /** 返回日志页面展示文案。 */
    public String getLabel() { return label; }

    /** 将现有字符串动作契约转换为日志数值事件。 */
    public static WorkflowLogEventType fromAction(String action)
    {
        for (WorkflowLogEventType type : values())
        {
            if (type.action != null && type.action.equals(action)) return type;
        }
        throw new ServiceException("不支持的流程日志动作：" + action);
    }
}
