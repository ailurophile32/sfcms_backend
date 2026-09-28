package com.liangyu.system.enums;

/** 供方见证计划不可变操作日志的动作编码；2/3/4 仅用于解释历史流转记录。 */
public enum SfSupplierWitnessPlanAction
{
    CREATE(0, "新建"),
    UPDATE(1, "修改"),
    ISSUE(2, "下达"),
    CONFIRM(3, "确认"),
    REJECT(4, "退回"),
    NOTICE_CREATE(5, "下发通知单"),
    NOTICE_SUBMIT(6, "通知单提交"),
    NOTICE_COMPLETE(7, "见证完成"),
    NOTICE_INVALIDATE(8, "通知单失效"),
    DELETE(9, "删除"),
    IMPORT_CREATE(10, "导入新增"),
    IMPORT_UPDATE(11, "导入更新"),
    COPY(12, "复制新增");

    private final int code;
    private final String label;

    SfSupplierWitnessPlanAction(int code, String label)
    {
        this.code = code;
        this.label = label;
    }

    public int getCode()
    {
        return code;
    }

    public String getLabel()
    {
        return label;
    }

    public static String label(Integer code)
    {
        if (code != null)
        {
            for (SfSupplierWitnessPlanAction value : values())
            {
                if (value.code == code)
                {
                    return value.label;
                }
            }
        }
        return "未知操作";
    }
}
