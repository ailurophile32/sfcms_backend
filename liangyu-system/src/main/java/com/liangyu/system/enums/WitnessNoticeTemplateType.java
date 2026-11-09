package com.liangyu.system.enums;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;

/** 通知单生成模板，仅用于本次下载，不落库；编码独立于核电质量计划模板。 */
public enum WitnessNoticeTemplateType
{
    REGULAR(0, "常规"),
    CGN(1, "广核"),
    CNNC(2, "中核");

    private final int code;
    private final String label;

    WitnessNoticeTemplateType(int code, String label)
    {
        this.code = code;
        this.label = label;
    }

    public int getCode() { return code; }
    public String getLabel() { return label; }

    /** 只接受已发布模板编码，避免非法输入回落到其它模板。 */
    public static WitnessNoticeTemplateType fromCode(int code)
    {
        for (WitnessNoticeTemplateType type : values()) if (type.code == code) return type;
        throw new ServiceException("通知单模板类型无效，请重新选择");
    }

    /** 前端直接消费服务端选项，不在页面维护业务枚举。 */
    public static JSONArray options()
    {
        JSONArray options = new JSONArray();
        for (WitnessNoticeTemplateType type : values())
        {
            JSONObject option = new JSONObject();
            option.put("value", type.code);
            option.put("label", type.label);
            options.add(option);
        }
        return options;
    }
}
